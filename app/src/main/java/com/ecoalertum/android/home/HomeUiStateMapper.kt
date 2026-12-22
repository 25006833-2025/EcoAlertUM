package com.ecoalertum.android.home

import com.ecoalertum.android.core.data.model.Alert
import com.ecoalertum.android.core.data.model.AlertStatus
import com.ecoalertum.android.core.data.model.HazardReading
import com.ecoalertum.android.core.data.model.Level
import com.ecoalertum.android.core.data.model.ReadingType
import com.ecoalertum.android.core.data.repository.DataState
import com.ecoalertum.android.core.data.repository.ErrorReason
import com.ecoalertum.android.core.data.repository.OutdatedReason
import kotlin.math.roundToInt

/** Pure rules that turn repository states into [HomeUiState]. No Android code, so it is unit tested on the JVM. */
object HomeUiStateMapper {

    fun map(
        rain: DataState<List<HazardReading>>,
        flood: DataState<List<HazardReading>>,
        haze: DataState<List<HazardReading>>,
        alerts: DataState<List<Alert>>,
        nowMillis: Long,
        language: String,
    ): HomeUiState {
        if (listOf(rain, flood, haze, alerts).any { it is DataState.Error && it.reason == ErrorReason.NOT_SIGNED_IN }) {
            return HomeUiState.NotSignedIn
        }
        val weatherCard = cardState(rain) { weatherCard(it, nowMillis, language) }
        val floodCard = cardState(flood, ::floodCard)
        val airCard = cardState(haze, ::airCard)

        val cards = listOf(weatherCard, floodCard, airCard)
        val ready = cards.filterIsInstance<CardState.Ready<*>>()
        if (ready.isEmpty()) {
            return if (cards.any { it is CardState.Loading }) HomeUiState.Loading else HomeUiState.Error
        }
        val outdated = ready.filter { it.isOutdated }

        // Alerts count too (F2): saved alerts mark the banner, chip and hero just like a saved card.
        val alertsOutdated = alerts.isOutdatedOrUnknown()
        val alertsTime = alerts.lastUpdatedOrNull()
        val rainOutdated = (weatherCard as? CardState.Ready)?.isOutdated == true
        val baseHero = hero(alerts.dataOrCache().orEmpty(), rain.dataOrCache().orEmpty(), nowMillis, language)
        val heroOutdated = when (baseHero.kind) {
            HeroUiModel.Kind.ALERT -> alertsOutdated
            HeroUiModel.Kind.WEATHER_WARNING -> rainOutdated
            HeroUiModel.Kind.NONE -> alertsOutdated || rainOutdated
        }

        return HomeUiState.Content(
            hero = baseHero.copy(isOutdated = heroOutdated),
            weather = weatherCard,
            flood = floodCard,
            air = airCard,
            updatedAt = (ready.mapNotNull { it.lastUpdated } + listOfNotNull(alertsTime)).minOrNull(),
            isOutdated = outdated.isNotEmpty() || alertsOutdated,
            savedAt = (outdated.mapNotNull { it.lastUpdated } + listOfNotNull(alertsTime.takeIf { alertsOutdated }))
                .minOrNull(),
            bannerReason = bannerReason(
                listOf(rain to weatherCard, flood to floodCard, haze to airCard)
                    .filter { (_, card) -> (card as? CardState.Ready)?.isOutdated == true }
                    .map { (state, _) -> state.outdatedReason() } +
                    listOfNotNull(alerts.outdatedReason().takeIf { alertsOutdated }),
            ),
        )
    }

    /**
     * The most severe active alert or current MET warning. Ties go to the most recently issued.
     * Alerts are trusted on `status` (the backend expires them); warnings have no status, so their `validTo` is checked.
     */
    fun hero(alerts: List<Alert>, rainReadings: List<HazardReading>, nowMillis: Long, language: String): HeroUiModel {
        val alertCandidates = alerts
            .filter { it.status == AlertStatus.ACTIVE }
            .map {
                Candidate(
                    it.level,
                    it.issuedAt,
                    HeroUiModel(
                        level = it.level,
                        kind = HeroUiModel.Kind.ALERT,
                        title = it.title.get(language),
                        untilMillis = it.expiresAt.takeIf { t -> t > 0 },
                        alertId = it.id
                    )
                )
            }

        val warningCandidates = currentWarnings(rainReadings, nowMillis)
            .map { Candidate(it.level, it.issuedAt(), HeroUiModel(it.level, HeroUiModel.Kind.WEATHER_WARNING, it.stationName, it.validTo)) }

        return (alertCandidates + warningCandidates).maxWithOrNull(CANDIDATE_ORDER)?.hero
            ?: HeroUiModel(Level.NORMAL, HeroUiModel.Kind.NONE, title = null, untilMillis = null)
    }

    /** MET only. No warning in effect means [Level.NORMAL]. */
    fun weatherCard(rainReadings: List<HazardReading>, nowMillis: Long, language: String): WeatherCard {
        val warning = currentWarnings(rainReadings, nowMillis)
            .maxWithOrNull(compareBy<HazardReading> { it.level }.thenBy { it.issuedAt() })
            ?: return WeatherCard(Level.NORMAL, title = null, detail = null)
        return WeatherCard(warning.level, warning.stationName, warning.summary.get(language).ifBlank { null })
    }

    /** The nearest river station; ties go to the more severe one. Null when there are no river readings. */
    fun floodCard(floodReadings: List<HazardReading>): FloodCard? {
        val station = floodReadings
            .filter { it.type == ReadingType.FLOOD_LEVEL }
            .minWithOrNull(
                compareBy<HazardReading> { it.stationDistanceKm ?: Double.MAX_VALUE }.thenByDescending { it.level },
            ) ?: return null
        return FloodCard(station.level, station.stationName, station.value)
    }

    /** Null when there is no air quality reading. */
    fun airCard(hazeReadings: List<HazardReading>): AirCard? {
        val reading = hazeReadings.firstOrNull { it.type == ReadingType.AIR_QUALITY } ?: return null
        val api = reading.value?.roundToInt()
        return AirCard(reading.level, api, AirQualityCategory.fromApi(api))
    }

    private fun <T> cardState(state: DataState<List<HazardReading>>, build: (List<HazardReading>) -> T?): CardState<T> =
        when (state) {
            DataState.Loading -> CardState.Loading
            is DataState.Success -> build(state.data)
                ?.let { CardState.Ready(it, state.lastUpdated, state.isOutdated) }
                ?: CardState.Unavailable
            // Saved data is still shown when the read fails (NFR1), marked as outdated.
            is DataState.Error -> state.cachedData?.let(build)
                ?.let { CardState.Ready(it, state.lastUpdated, isOutdated = true) }
                ?: CardState.Unavailable
        }

    /**
     * One reason for the banner (F4). Offline wins: when the phone can't reach the server we can't
     * tell whether a source is down. Otherwise every source past its limit, with its oldest time.
     */
    fun bannerReason(reasons: List<OutdatedReason?>): OutdatedReason? {
        if (reasons.any { it == OutdatedReason.Offline }) return OutdatedReason.Offline
        val down = reasons.filterIsInstance<OutdatedReason.SourcesDown>().flatMap { it.sources }
        if (down.isEmpty()) return null
        return OutdatedReason.SourcesDown(
            down.groupBy { it.source }
                .map { (source, all) -> OutdatedReason.SourceDown(source, all.mapNotNull { it.since }.minOrNull()) }
                .sortedBy { it.source.ordinal },
        )
    }

    private fun DataState<*>.outdatedReason(): OutdatedReason? = when (this) {
        DataState.Loading -> null
        is DataState.Success -> outdatedReason
        // Saved data shown after an error, or nothing saved while offline.
        is DataState.Error -> if (cachedData != null || reason == ErrorReason.NO_DATA_OFFLINE) OutdatedReason.Offline else null
    }

    /** Saved alerts, or alerts that could not be read at all (then "no alerts" can't be trusted). */
    private fun DataState<*>.isOutdatedOrUnknown(): Boolean = when (this) {
        DataState.Loading -> false
        is DataState.Success -> isOutdated
        is DataState.Error -> true
    }

    private fun DataState<*>.lastUpdatedOrNull(): Long? = when (this) {
        DataState.Loading -> null
        is DataState.Success -> lastUpdated
        is DataState.Error -> lastUpdated
    }

    private fun <T> DataState<T>.dataOrCache(): T? = when (this) {
        DataState.Loading -> null
        is DataState.Success -> data
        is DataState.Error -> cachedData
    }

    private fun currentWarnings(readings: List<HazardReading>, nowMillis: Long): List<HazardReading> =
        readings.filter { it.type == ReadingType.WEATHER_WARNING && (it.validTo == null || it.validTo > nowMillis) }

    private fun HazardReading.issuedAt(): Long = validFrom ?: observedAt

    private class Candidate(val level: Level, val issuedAt: Long, val hero: HeroUiModel)

    private val CANDIDATE_ORDER = compareBy<Candidate> { it.level }.thenBy { it.issuedAt }
}
