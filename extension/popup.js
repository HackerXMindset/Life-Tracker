import { DEFAULTS, ago, normalizeSettings } from "./core.js";

const TEXT = {
  ok: (s) => `Sending: ${s.site}` + (s.stale ? ". This copy cannot update itself: load the folder shown in Kairos, Settings, Tracking, Extension updates." : ""),
  paused: () => "Paused.",
  "needs-token": () => "Not paired yet. Open Settings and paste the pairing code from Kairos.",
  away: () => "You are away from the keyboard. Nothing is sent.",
  "nothing-to-send": () => "This page is not recorded (not a website, a blocked site, or a private window).",
  refused: (s) => (s.code === 401 ? "Kairos refused the pairing code. Check it in Settings." : `Kairos refused the message (${s.code}).`),
  "no-app": () => "Cannot reach Kairos. Is the app running?",
};

async function show() {
  const { settings, status } = await chrome.storage.local.get(["settings", "status"]);
  const s = normalizeSettings({ ...DEFAULTS, ...settings });
  document.getElementById("pause").textContent = s.paused ? "Resume" : "Pause";
  const f = status && TEXT[status.state];
  document.getElementById("state").textContent = f ? f(status) : "Starting...";
  document.getElementById("when").textContent = status ? `Updated ${ago(status.at, Date.now())}` : "";
}

document.getElementById("pause").addEventListener("click", async () => {
  const { settings } = await chrome.storage.local.get("settings");
  const s = normalizeSettings({ ...DEFAULTS, ...settings });
  await chrome.storage.local.set({ settings: { ...s, paused: !s.paused } });
  show();
});
document.getElementById("options").addEventListener("click", () => chrome.runtime.openOptionsPage());
show();
chrome.storage.onChanged.addListener(show);
