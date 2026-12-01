package com.ecoalertum.android.alerts

import com.ecoalertum.android.core.data.model.HazardType
import com.ecoalertum.android.core.data.model.Level
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertPreferencesViewModelTest {

    private class FakeStore(var saved: AlertPreferences = AlertPreferences()) : AlertPreferencesStore {
        override fun load() = saved
        override fun save(preferences: AlertPreferences) {
            saved = preferences
        }
    }

    private class FakeSubscriber : TopicSubscriber {
        var applied: Set<String>? = null
        override fun apply(wanted: Set<String>) {
            applied = wanted
        }
    }

    @Test
    fun startsWithTheSavedSettings() {
        val store = FakeStore(AlertPreferences(minLevel = Level.DANGER))
        val vm = AlertPreferencesViewModel(store, FakeSubscriber())
        assertEquals(Level.DANGER, vm.state.value.preferences.minLevel)
    }

    @Test
    fun nothingIsStoredOrSubscribedUntilSave() {
        val store = FakeStore()
        val subscriber = FakeSubscriber()
        val vm = AlertPreferencesViewModel(store, subscriber)

        vm.toggleHazard(HazardType.FLOOD, false)

        assertTrue(HazardType.FLOOD in store.saved.enabledHazards)
        assertNull(subscriber.applied)
    }

    @Test
    fun saveStoresTheSettingsAndUpdatesTopicsButKeepsDanger() {
        val store = FakeStore()
        val subscriber = FakeSubscriber()
        val vm = AlertPreferencesViewModel(store, subscriber)

        vm.toggleHazard(HazardType.FLOOD, false)
        vm.setMinLevel(Level.ADVISORY)
        vm.save()

        assertFalse(HazardType.FLOOD in store.saved.enabledHazards)
        assertEquals(AlertTopics.topicsFor(store.saved), subscriber.applied)
        assertTrue("alerts_flood_level_danger" in subscriber.applied!!)
        assertTrue(vm.state.value.saved)
    }
}