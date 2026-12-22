/**
 * Firebase Admin SDK for setup only (test accounts, emulator data). The load itself goes through
 * the client SDK as a signed-in student, so security rules apply exactly as in the app.
 * Production uses Application Default Credentials: GOOGLE_APPLICATION_CREDENTIALS pointing at a
 * service account key, or `gcloud auth application-default login`.
 */
import { applicationDefault, initializeApp, type App } from "firebase-admin/app";
import { EMULATOR, type Target, webConfig } from "./config.ts";

export function adminApp(target: Target): App {
  if (target === "emulator") {
    process.env.FIRESTORE_EMULATOR_HOST = `${EMULATOR.host}:${EMULATOR.firestorePort}`;
    process.env.FIREBASE_AUTH_EMULATOR_HOST = `${EMULATOR.host}:${EMULATOR.authPort}`;
    return initializeApp({ projectId: EMULATOR.projectId }, "loadtest-admin");
  }
  return initializeApp({ credential: applicationDefault(), projectId: webConfig(target).projectId }, "loadtest-admin");
}
