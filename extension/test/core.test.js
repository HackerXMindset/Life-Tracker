import test from "node:test";
import assert from "node:assert/strict";
import { DEFAULTS, ago, buildHeartbeat, isBlocked, isPresent, isTrackableUrl, matchesPattern, normalizeSettings, shouldReload } from "../core.js";

const base = { ...DEFAULTS, token: "abc" };
const tab = (over = {}) => ({ url: "https://www.example.com/a/b?q=1#top", title: "Hello", audible: false, incognito: false, ...over });

test("only ordinary websites are trackable", () => {
  assert.equal(isTrackableUrl("https://example.com/x"), true);
  assert.equal(isTrackableUrl("http://localhost:3000/"), true);
  for (const u of ["brave://settings", "chrome://newtab", "about:blank", "file:///c:/a.txt", "chrome-extension://abc/x.html", "", "not a url", undefined]) {
    assert.equal(isTrackableUrl(u), false, String(u));
  }
});

test("a pattern covers the site and its subdomains", () => {
  assert.equal(matchesPattern("example.com", "example.com"), true);
  assert.equal(matchesPattern("mail.example.com", "example.com"), true);
  assert.equal(matchesPattern("notexample.com", "example.com"), false);
  assert.equal(matchesPattern("example.com.evil.org", "example.com"), false);
});

test("a star pattern covers only what is under the site", () => {
  assert.equal(matchesPattern("mail.example.com", "*.example.com"), true);
  assert.equal(matchesPattern("example.com", "*.example.com"), false);
  assert.equal(matchesPattern("a.b.example.com", "*.example.com"), true);
});

test("matching ignores case", () => {
  assert.equal(isBlocked("Mail.Example.COM", ["example.com"]), true);
  assert.equal(isBlocked("example.com", ["EXAMPLE.com"]), true);
  assert.equal(isBlocked("example.com", []), false);
});

test("site mode sends the site name and nothing else about the page", () => {
  const b = buildHeartbeat(tab(), base, 1000);
  assert.deepEqual(b, { v: 1, ts: 1000, site: "www.example.com", audible: false });
});

test("page mode keeps path and title but drops the query and the hash", () => {
  const b = buildHeartbeat(tab(), { ...base, mode: "page" }, 5);
  assert.equal(b.url, "https://www.example.com/a/b");
  assert.equal(b.title, "Hello");
});

test("full mode keeps the whole address", () => {
  const b = buildHeartbeat(tab(), { ...base, mode: "full" }, 5);
  assert.equal(b.url, "https://www.example.com/a/b?q=1#top");
});

test("nothing is sent while paused", () => {
  assert.equal(buildHeartbeat(tab(), { ...base, paused: true }, 1), null);
});

test("private windows are skipped unless allowed, and flagged when allowed", () => {
  assert.equal(buildHeartbeat(tab({ incognito: true }), base, 1), null);
  const b = buildHeartbeat(tab({ incognito: true }), { ...base, includePrivate: true }, 1);
  assert.equal(b.private, true);
});

test("blocked sites and browser pages are skipped", () => {
  assert.equal(buildHeartbeat(tab(), { ...base, blocked: ["example.com"] }, 1), null);
  assert.equal(buildHeartbeat(tab({ url: "brave://settings" }), base, 1), null);
  assert.equal(buildHeartbeat(null, base, 1), null);
});

test("audible is passed along", () => {
  assert.equal(buildHeartbeat(tab({ audible: true }), base, 1).audible, true);
});

test("settings fall back one value at a time", () => {
  const s = normalizeSettings({ port: "70000", token: "  t  ", mode: "weird", blocked: "A.com\n\n b.org ,c.net", includePrivate: "yes", heartbeatSeconds: 1 });
  assert.equal(s.port, 65535);
  assert.equal(s.token, "t");
  assert.equal(s.mode, "site");
  assert.deepEqual(s.blocked, ["a.com", "b.org", "c.net"]);
  assert.equal(s.includePrivate, false);
  assert.equal(s.heartbeatSeconds, 10);
  assert.deepEqual(normalizeSettings(undefined), { ...DEFAULTS, blocked: [] });
  assert.equal(normalizeSettings({ port: "abc" }).port, DEFAULTS.port);
});

test("only the active idle state counts as present", () => {
  assert.equal(isPresent("active"), true);
  assert.equal(isPresent("idle"), false);
  assert.equal(isPresent("locked"), false);
});

test("watching a video counts as present, a locked screen never does", () => {
  assert.equal(isPresent("idle", tab({ audible: true })), true);
  assert.equal(isPresent("idle", tab({ audible: false })), false);
  assert.equal(isPresent("idle", null), false);
  assert.equal(isPresent("locked", tab({ audible: true })), false);
});

test("ago reads naturally", () => {
  assert.equal(ago(0, 4000), "4 s ago");
  assert.equal(ago(0, 180000), "3 min ago");
  assert.equal(ago(0, 3 * 3600000), "3 h ago");
  assert.equal(ago(5000, 1000), "0 s ago");
});

test("it reloads once for each new version the app has, and never in a loop", () => {
  assert.equal(shouldReload("0.1.70", "0.1.1", undefined), true);
  assert.equal(shouldReload("0.1.70", "0.1.70", "0.1.70"), false);
  // Loaded from another folder: reloading did not change its version.
  assert.equal(shouldReload("0.1.70", "0.1.1", "0.1.70"), false);
  assert.equal(shouldReload("0.1.71", "0.1.1", "0.1.70"), true);
  for (const bad of [undefined, null, "", "dev", "1.2.3.4.5", 7]) assert.equal(shouldReload(bad, "0.1.1", undefined), false, String(bad));
});
