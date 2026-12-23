// The browser side: notices which tab you are on and tells the Kairos app. The rules live in core.js.
import { DEFAULTS, buildHeartbeat, isPresent, isVersion, normalizeSettings, shouldReload } from "./core.js";

const IDLE_SECONDS = 180;
let lastSentKey = "";

async function loadSettings() {
  const { settings } = await chrome.storage.local.get("settings");
  return normalizeSettings({ ...DEFAULTS, ...settings });
}

async function setStatus(status) {
  await chrome.storage.local.set({ status: { ...status, at: Date.now() } });
}

// Returns true when this copy is older than the app's and cannot update itself. Reloads when it can.
async function checkVersion(res) {
  if (res.status !== 200) return false;
  const wanted = (await res.json().catch(() => null))?.extension;
  const own = chrome.runtime.getManifest().version;
  const { reloadedFor } = await chrome.storage.local.get("reloadedFor");
  if (shouldReload(wanted, own, reloadedFor)) {
    await chrome.storage.local.set({ reloadedFor: wanted });
    chrome.runtime.reload();
    return false;
  }
  return isVersion(wanted) && wanted !== own;
}

async function activeTab() {
  const win = await chrome.windows.getLastFocused({ populate: true }).catch(() => null);
  if (!win || !win.focused) return null;
  return (win.tabs || []).find((t) => t.active) || null;
}

async function report() {
  const settings = await loadSettings();
  if (settings.paused) return setStatus({ state: "paused" });
  if (!settings.token) return setStatus({ state: "needs-token" });
  const state = await chrome.idle.queryState(IDLE_SECONDS);
  const tab = await activeTab();
  if (!isPresent(state, tab)) return setStatus({ state: "away" });
  const beat = buildHeartbeat(tab, settings, Date.now());
  if (!beat) return setStatus({ state: "nothing-to-send" });
  try {
    const res = await fetch(`http://127.0.0.1:${settings.port}/v1/heartbeat`, {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: `Bearer ${settings.token}` },
      body: JSON.stringify(beat),
    });
    lastSentKey = beat.site;
    await setStatus(res.ok ? { state: "ok", site: beat.site, stale: await checkVersion(res) } : { state: "refused", code: res.status });
  } catch {
    await setStatus({ state: "no-app" });
  }
}

function schedule() {
  loadSettings().then((s) => chrome.alarms.create("beat", { periodInMinutes: Math.max(0.5, s.heartbeatSeconds / 60) }));
}

chrome.idle.setDetectionInterval(IDLE_SECONDS);
// A reload (after an update) can drop the alarm without firing either event below.
chrome.alarms.get("beat").then((a) => { if (!a) schedule(); });
chrome.runtime.onInstalled.addListener(() => { schedule(); report(); });
chrome.runtime.onStartup.addListener(() => { schedule(); report(); });
chrome.alarms.onAlarm.addListener((a) => { if (a.name === "beat") report(); });
chrome.tabs.onActivated.addListener(report);
chrome.tabs.onUpdated.addListener((_id, change) => { if (change.url || change.title || change.audible !== undefined || change.status === "complete") report(); });
chrome.windows.onFocusChanged.addListener(report);
chrome.idle.onStateChanged.addListener(report);
chrome.storage.onChanged.addListener((changes) => { if (changes.settings) { schedule(); report(); } });
