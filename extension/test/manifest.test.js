import test from "node:test";
import assert from "node:assert/strict";
import { existsSync, readFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const dir = join(dirname(fileURLToPath(import.meta.url)), "..");
const manifest = JSON.parse(readFileSync(join(dir, "manifest.json"), "utf8"));

test("the manifest points at files that exist", () => {
  const files = [manifest.background.service_worker, manifest.action.default_popup, manifest.options_ui.page];
  for (const f of files) assert.equal(existsSync(join(dir, f)), true, f);
});

test("the extension can only reach this computer", () => {
  assert.deepEqual(manifest.host_permissions, ["http://127.0.0.1/*"]);
});

test("it asks for no more than it needs", () => {
  assert.deepEqual([...manifest.permissions].sort(), ["alarms", "idle", "storage", "tabs"]);
});

test("it is manifest v3 with a module worker", () => {
  assert.equal(manifest.manifest_version, 3);
  assert.equal(manifest.background.type, "module");
});
