/**
 * Where the load test points: the local Firebase emulators (default) or the real project.
 *
 * Production needs the app's web config in tools/loadtest/.env.loadtest.local (never committed):
 *   FIREBASE_API_KEY=...
 *   FIREBASE_AUTH_DOMAIN=ecoalertum.firebaseapp.com
 *   FIREBASE_PROJECT_ID=ecoalertum
 *   LOADTEST_PASSWORD=...   (the password given to the test accounts)
 * and every production command must also pass --confirm-production.
 */
import { existsSync, readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { dirname, join } from "node:path";

export type Target = "emulator" | "production";

export const ROOT = join(dirname(fileURLToPath(import.meta.url)), "..");

export const EMULATOR = {
  projectId: "ecoalertum",
  host: "127.0.0.1",
  authPort: 9099,
  firestorePort: 8080,
  functionsPort: 5001,
};

/**
 * Test accounts: ecoalert-loadtest-001@siswa.um.edu.my, -002, ... The unusual prefix makes a clash
 * with a real student's address very unlikely. Created with the Admin SDK as already verified, so
 * no email is ever sent; delete them after the run (npm run accounts -- delete).
 */
export const ACCOUNT_PREFIX = "ecoalert-loadtest-";
export const ACCOUNT_DOMAIN = "@siswa.um.edu.my";
export const EMULATOR_PASSWORD = "loadtest-emulator-only";

export function accountEmail(index: number): string {
  return `${ACCOUNT_PREFIX}${String(index + 1).padStart(3, "0")}${ACCOUNT_DOMAIN}`;
}

export interface WebConfig {
  apiKey: string;
  authDomain: string;
  projectId: string;
}

/** Reads KEY=value lines from .env.loadtest.local, then lets real environment variables override. */
function localEnv(): Record<string, string> {
  const path = join(ROOT, ".env.loadtest.local");
  const values: Record<string, string> = {};
  if (existsSync(path)) {
    for (const line of readFileSync(path, "utf8").split(/\r?\n/)) {
      const match = /^\s*([A-Z_]+)\s*=\s*(.*)\s*$/.exec(line);
      if (match) values[match[1]] = match[2];
    }
  }
  for (const key of ["FIREBASE_API_KEY", "FIREBASE_AUTH_DOMAIN", "FIREBASE_PROJECT_ID", "LOADTEST_PASSWORD"]) {
    const fromEnv = process.env[key];
    if (fromEnv) values[key] = fromEnv;
  }
  return values;
}

export function webConfig(target: Target): WebConfig {
  if (target === "emulator") {
    return { apiKey: "emulator-fake-key", authDomain: "localhost", projectId: EMULATOR.projectId };
  }
  const env = localEnv();
  const missing = ["FIREBASE_API_KEY", "FIREBASE_AUTH_DOMAIN", "FIREBASE_PROJECT_ID"].filter((k) => !env[k]);
  if (missing.length) throw new Error(`Missing in .env.loadtest.local: ${missing.join(", ")}`);
  return { apiKey: env.FIREBASE_API_KEY, authDomain: env.FIREBASE_AUTH_DOMAIN, projectId: env.FIREBASE_PROJECT_ID };
}

export function password(target: Target): string {
  if (target === "emulator") return EMULATOR_PASSWORD;
  const value = localEnv().LOADTEST_PASSWORD;
  if (!value) throw new Error("Missing LOADTEST_PASSWORD in .env.loadtest.local");
  return value;
}

/** Simple --name value / --flag parser. */
export function parseArgs(argv: string[]): Record<string, string | true> {
  const args: Record<string, string | true> = {};
  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    if (!arg.startsWith("--")) continue;
    const next = argv[i + 1];
    if (next === undefined || next.startsWith("--")) args[arg.slice(2)] = true;
    else args[arg.slice(2)] = next, i++;
  }
  return args;
}

export function targetFrom(args: Record<string, string | true>): Target {
  const target = (args.target ?? "emulator") as Target;
  if (target !== "emulator" && target !== "production") throw new Error(`Unknown --target ${String(target)}`);
  if (target === "production" && args["confirm-production"] !== true) {
    throw new Error("Production run refused: add --confirm-production once the run has been approved.");
  }
  return target;
}

export function numberArg(args: Record<string, string | true>, name: string, fallback: number): number {
  const value = args[name];
  if (value === undefined || value === true) return fallback;
  const n = Number(value);
  if (!Number.isFinite(n)) throw new Error(`--${name} must be a number`);
  return n;
}
