/**
 * One virtual student = one Firebase client app with its own Auth session and Firestore
 * connection, like one phone. Requests go through the security rules exactly as from the app.
 */
import { deleteApp, initializeApp, type FirebaseApp } from "firebase/app";
import { connectAuthEmulator, getAuth, signInWithEmailAndPassword, type Auth } from "firebase/auth";
import {
  collection,
  connectFirestoreEmulator,
  getDocsFromServer,
  initializeFirestore,
  limit,
  memoryLocalCache,
  orderBy,
  query,
  type Firestore,
} from "firebase/firestore";
import { connectFunctionsEmulator, getFunctions, httpsCallable, type Functions } from "firebase/functions";
import { EMULATOR, type Target, webConfig } from "./config.ts";

export interface VirtualStudent {
  app: FirebaseApp;
  auth: Auth;
  db: Firestore;
  functions: Functions;
}

export function createStudent(target: Target, name: string): VirtualStudent {
  const app = initializeApp(webConfig(target), name);
  const auth = getAuth(app);
  // Memory cache only, and every read below asks the server: we measure the backend, not a cache.
  const db = initializeFirestore(app, { localCache: memoryLocalCache() });
  const functions = getFunctions(app); // us-central1, as deployed
  if (target === "emulator") {
    connectAuthEmulator(auth, `http://${EMULATOR.host}:${EMULATOR.authPort}`, { disableWarnings: true });
    connectFirestoreEmulator(db, EMULATOR.host, EMULATOR.firestorePort);
    connectFunctionsEmulator(functions, EMULATOR.host, EMULATOR.functionsPort);
  }
  return { app, auth, db, functions };
}

export async function signIn(student: VirtualStudent, email: string, pass: string): Promise<void> {
  await signInWithEmailAndPassword(student.auth, email, pass);
}

/** The three reads the app makes on open (FirestoreAlertRepository, FirestoreHazardRepository). */
export const READS = {
  alerts: (db: Firestore) => getDocsFromServer(query(collection(db, "alerts"), orderBy("issuedAt", "desc"), limit(100))),
  hazardReadings: (db: Firestore) => getDocsFromServer(collection(db, "hazardReadings")),
  sourceStatus: (db: Firestore) => getDocsFromServer(collection(db, "sourceStatus")),
} as const;

export type ReadName = keyof typeof READS;

export function askAssistant(student: VirtualStudent, alertId: string) {
  return httpsCallable(student.functions, "askAssistant", { timeout: 70_000 })({
    mode: "explain",
    language: "en",
    alertId,
  });
}

export async function closeStudent(student: VirtualStudent): Promise<void> {
  await deleteApp(student.app);
}

/** Firebase error code ("permission-denied", "auth/too-many-requests") or the message. */
export function errorCode(error: unknown): string {
  if (error && typeof error === "object" && "code" in error) return String((error as { code: unknown }).code);
  return error instanceof Error ? error.message : String(error);
}
