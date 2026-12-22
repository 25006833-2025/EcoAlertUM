/**
 * Creates or deletes the load-test student accounts (already verified, so no email is sent).
 *
 *   npm run accounts -- create --count 100                          (emulator)
 *   npm run accounts -- create --count 20 --target production --confirm-production
 *   npm run accounts -- delete --count 20 --target production --confirm-production
 */
import { getAuth } from "firebase-admin/auth";
import { adminApp } from "./admin.ts";
import { accountEmail, numberArg, parseArgs, password, targetFrom } from "./config.ts";

async function main() {
  const command = process.argv[2];
  const args = parseArgs(process.argv.slice(3));
  const target = targetFrom(args);
  const count = numberArg(args, "count", 100);
  const auth = getAuth(adminApp(target));

  if (command === "create") {
    const pass = password(target);
    let created = 0;
    for (let i = 0; i < count; i++) {
      const email = accountEmail(i);
      try {
        await auth.getUserByEmail(email);
      } catch {
        await auth.createUser({ email, password: pass, emailVerified: true, displayName: `Load test ${i + 1}` });
        created++;
      }
    }
    console.log(`${target}: ${created} created, ${count - created} already existed (${accountEmail(0)} ... ${accountEmail(count - 1)}).`);
  } else if (command === "delete") {
    let deleted = 0;
    for (let i = 0; i < count; i++) {
      try {
        const user = await auth.getUserByEmail(accountEmail(i));
        await auth.deleteUser(user.uid);
        deleted++;
      } catch {
        // not there
      }
    }
    console.log(`${target}: ${deleted} test accounts deleted.`);
  } else {
    throw new Error('Usage: npm run accounts -- create|delete --count N [--target production --confirm-production]');
  }
}

main().catch((error) => {
  console.error(error instanceof Error ? error.message : error);
  process.exit(1);
});
