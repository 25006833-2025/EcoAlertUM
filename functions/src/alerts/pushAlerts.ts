import { TopicMessage, getMessaging } from "firebase-admin/messaging";
import { logger } from "firebase-functions";

import { Level, ReadingType } from "../ingest/readings";
import { AlertCandidate } from "./rules";
import { SyncResult } from "./syncAlerts";

/** Android notification channels. Must match AlertNotifier in the app. */
export const CHANNEL_ALERTS = "hazard_alerts";
export const CHANNEL_DANGER = "hazard_alerts_danger";

/** The word used in topic names and push titles. Firestore stores Advisory as "alert", so it is mapped here, in one place. */
export function levelWord(level: Level): "advisory" | "warning" | "danger" {
  switch (level) {
    case "alert":
      return "advisory";
    case "warning":
      return "warning";
    case "danger":
      return "danger";
    default:
      throw new Error(`No push for level ${level}`);
  }
}

/** FCM topic for an alert type and level, e.g. alerts_flood_level_warning (architecture.md decision 6). Same names as AlertTopics in the app. */
export function topicFor(type: ReadingType, level: Level): string {
  return `alerts_${type}_${levelWord(level)}`;
}

const LEVEL_TITLE = { advisory: "Advisory", warning: "Warning", danger: "Danger" } as const;

/** The push for one new or escalated alert. The title leads with the level word (FR2.1). */
export function buildPush(alertId: string, alert: AlertCandidate): TopicMessage {
  const word = levelWord(alert.level);
  return {
    topic: topicFor(alert.hazardType, alert.level),
    notification: {
      title: `${LEVEL_TITLE[word]}: ${alert.title.en}`,
      body: alert.message.en,
    },
    // The app reads alertId to open the alert when the notification is tapped.
    data: { alertId, level: word, hazardType: alert.hazardType },
    android: {
      priority: "high",
      notification: {
          channelId: word === "danger" ? CHANNEL_DANGER : CHANNEL_ALERTS,
          tag: alertId, // a newer push for the same alert replaces the old notification
          clickAction: "com.ecoalertum.android.OPEN_ALERT", // tapping opens MainActivity with alertId (see AndroidManifest)
        },
    },
  };
}

/** Only new and escalated alerts get a push, never "updated" (architecture.md step 7). */
export function pushesFor(results: SyncResult[], candidates: AlertCandidate[]): TopicMessage[] {
  const byRule = new Map(candidates.map((c) => [c.ruleId, c]));
  return results
    .filter((r) => r.change === "new" || r.change === "escalated")
    .flatMap((r) => {
      const candidate = byRule.get(r.ruleId);
      return candidate ? [buildPush(r.alertId, candidate)] : [];
    });
}

/** Sends one message. The real one uses FCM; tests pass a fake. */
export type PushSender = (message: TopicMessage) => Promise<void>;

/** FCM sender. With dryRun, FCM checks the message but delivers nothing (used on the emulator). */
export function fcmSender(dryRun: boolean): PushSender {
  return async (message) => {
    await getMessaging().send(message, dryRun);
  };
}

/** Sends every push. A failed send is logged and never stops the others or the ingestion run. */
export async function sendPushes(messages: TopicMessage[], send: PushSender): Promise<number> {
  let sent = 0;
  for (const message of messages) {
    try {
      await send(message);
      sent++;
    } catch (e) {
      logger.error("alert push failed", { topic: message.topic, error: String(e) });
    }
  }
  return sent;
}