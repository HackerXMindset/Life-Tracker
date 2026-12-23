// The extension's rules, with no browser calls in them so they can be tested with plain Node.

export const PROTOCOL_VERSION = 1;

export const DEFAULTS = Object.freeze({
  port: 47821,
  token: "",
  // "site": only the site name. "page": site, path and title (no ?query or #part). "full": the whole address and title.
  mode: "site",
  includePrivate: false,
  blocked: [],
  paused: false,
  heartbeatSeconds: 30,
});

const MODES = ["site", "page", "full"];

function toList(value) {
  const parts = Array.isArray(value) ? value : String(value ?? "").split(/[\n,]/);
  return parts.map((p) => String(p).trim().toLowerCase()).filter((p) => p.length > 0);
}

function clampInt(value, min, max, fallback) {
  const n = Number.parseInt(value, 10);
  if (!Number.isFinite(n)) return fallback;
  return Math.min(max, Math.max(min, n));
}

/** Turns whatever was saved into valid settings. Anything missing or wrong falls back to the default for that one value. */
export function normalizeSettings(raw) {
  const r = raw && typeof raw === "object" ? raw : {};
  return {
    port: clampInt(r.port, 1024, 65535, DEFAULTS.port),
    token: typeof r.token === "string" ? r.token.trim() : DEFAULTS.token,
    mode: MODES.includes(r.mode) ? r.mode : DEFAULTS.mode,
    includePrivate: r.includePrivate === true,
    blocked: toList(r.blocked),
    paused: r.paused === true,
    heartbeatSeconds: clampInt(r.heartbeatSeconds, 10, 120, DEFAULTS.heartbeatSeconds),
  };
}

function parseUrl(url) {
  try {
    return new URL(url);
  } catch {
    return null;
  }
}

/** Only ordinary web pages count: not the new tab page, browser settings, files, or other extensions. */
export function isTrackableUrl(url) {
  const u = parseUrl(url);
  return u !== null && (u.protocol === "http:" || u.protocol === "https:") && u.hostname.length > 0;
}

/**
 * "example.com" matches example.com and every site under it (mail.example.com).
 * "*.example.com" matches only the sites under it, not example.com itself.
 */
export function matchesPattern(host, pattern) {
  const h = host.toLowerCase();
  const p = pattern.toLowerCase();
  if (p.startsWith("*.")) return h.endsWith(p.slice(1)) && h.length > p.length - 1;
  return h === p || h.endsWith("." + p);
}

export function isBlocked(host, patterns) {
  return patterns.some((p) => matchesPattern(host, p));
}

/**
 * What to tell the app about the tab in front, or null when nothing should be sent (paused, a private window that is not
 * allowed, a page that is not an ordinary website, or a blocked site).
 */
export function buildHeartbeat(tab, settings, nowMs) {
  if (settings.paused || !tab || !isTrackableUrl(tab.url)) return null;
  if (tab.incognito && !settings.includePrivate) return null;
  const u = parseUrl(tab.url);
  const site = u.hostname.toLowerCase();
  if (isBlocked(site, settings.blocked)) return null;
  const beat = { v: PROTOCOL_VERSION, ts: nowMs, site, audible: tab.audible === true };
  if (tab.incognito) beat.private = true;
  if (settings.mode === "page") {
    beat.url = u.origin + u.pathname;
    beat.title = tab.title ?? "";
  } else if (settings.mode === "full") {
    beat.url = u.href;
    beat.title = tab.title ?? "";
  }
  return beat;
}

/**
 * Is someone at the computer? Yes while they use it, and also while they only watch: no input for a while but the front tab is
 * playing sound. A locked screen is always no.
 */
export function isPresent(idleState, tab) {
  if (idleState === "active") return true;
  return idleState === "idle" && tab?.audible === true;
}

/** A version the browser would accept, such as 0.1.68. */
export function isVersion(v) {
  return typeof v === "string" && /^\d+(\.\d+){0,3}$/.test(v);
}

/**
 * The app says which version of the extension is in its folder. Reload once for each new one: if this copy was loaded from
 * somewhere else, reloading changes nothing, and it must not try again and again.
 */
export function shouldReload(wanted, own, triedFor) {
  return isVersion(wanted) && wanted !== own && wanted !== triedFor;
}

/** "4 s ago", "3 min ago", for the popup. */
export function ago(thenMs, nowMs) {
  const s = Math.max(0, Math.round((nowMs - thenMs) / 1000));
  if (s < 90) return `${s} s ago`;
  const m = Math.round(s / 60);
  if (m < 90) return `${m} min ago`;
  return `${Math.round(m / 60)} h ago`;
}
