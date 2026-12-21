import { DEFAULTS, normalizeSettings } from "./core.js";

const $ = (id) => document.getElementById(id);

async function load() {
  const { settings } = await chrome.storage.local.get("settings");
  const s = normalizeSettings({ ...DEFAULTS, ...settings });
  $("token").value = s.token;
  $("port").value = s.port;
  $("mode").value = s.mode;
  $("blocked").value = s.blocked.join("\n");
  $("includePrivate").checked = s.includePrivate;
  $("paused").checked = s.paused;
}

function read() {
  return normalizeSettings({
    token: $("token").value,
    port: $("port").value,
    mode: $("mode").value,
    blocked: $("blocked").value,
    includePrivate: $("includePrivate").checked,
    paused: $("paused").checked,
  });
}

$("save").addEventListener("click", async () => {
  const s = read();
  await chrome.storage.local.set({ settings: s });
  $("msg").textContent = "Saved.";
  await load();
});

$("test").addEventListener("click", async () => {
  const s = read();
  $("msg").textContent = "Trying...";
  try {
    const res = await fetch(`http://127.0.0.1:${s.port}/v1/ping`, { headers: { Authorization: `Bearer ${s.token}` } });
    $("msg").textContent = res.ok ? "Connected to Kairos." : res.status === 401 ? "Kairos is running but the pairing code is wrong." : `Kairos answered with an error (${res.status}).`;
  } catch {
    $("msg").textContent = "Cannot reach Kairos. Is the app running, and is the port the same?";
  }
});

load();
