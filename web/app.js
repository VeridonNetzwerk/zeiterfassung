"use strict";

/* =====================================================================
   Zeiterfassung – Webinterface (Vanilla-SPA, ohne Build-Step)
   Nutzt dieselbe REST-API wie die Android-App: Sitzungs-Cookie
   (credentials: "same-origin") plus X-CSRF-Token bei ändernden Anfragen.
   ===================================================================== */

const appRoot = document.getElementById("app");

/* ==================== Design: hell, dunkel oder wie das System ==================== */

const THEMEN = { system: trKey("Same as system"), light: trKey("Light"), dark: trKey("Dark") };

function aktuellesThema() {
  const t = localStorage.getItem("ze-thema");
  return THEMEN[t] ? t : "system";
}

function setzeThema(t) {
  localStorage.setItem("ze-thema", t);
  document.documentElement.dataset.theme = t;
  if (typeof wendeFarbeAn === "function") wendeFarbeAn();
}

document.documentElement.dataset.theme = aktuellesThema();

/* Akzentfarben wie in der App: [hell, hell-Fläche, dunkel, dunkel-Fläche]. */
const FARBEN = {
  gruen: { name: trKey("Green"), werte: null },
  petrol: { name: trKey("Petrol"), werte: ["#00686D", "#C3EBEC", "#7FD3D6", "#0B4F53"] },
  blau: { name: trKey("Blue"), werte: ["#1F5CA6", "#D5E3F8", "#9EC3F3", "#1C4372"] },
  lila: { name: trKey("Purple"), werte: ["#6747A6", "#E5DBF8", "#CBB7F5", "#47317C"] },
  beere: { name: trKey("Berry"), werte: ["#A42F57", "#F8D8E2", "#F3A8C0", "#762342"] },
  orange: { name: trKey("Orange"), werte: ["#9C4E0B", "#FBDFC6", "#F4B37C", "#6B380C"] },
};

function aktuelleFarbe() {
  const f = localStorage.getItem("ze-farbe");
  return FARBEN[f] ? f : "gruen";
}

/** Mischt zwei Hex-Farben: anteil 0 = a, 1 = b. */
function mische(a, b, anteil) {
  const z = (hex) => [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16));
  const [x, y] = [z(a), z(b)];
  return "#" + x.map((v, i) => Math.round(v + (y[i] - v) * anteil).toString(16).padStart(2, "0")).join("");
}

/** Setzt die Akzentfarbe als CSS-Variablen; Grün nutzt die Werte aus style.css. */
function wendeFarbeAn() {
  const st = document.documentElement.style;
  const namen = ["--green", "--green-soft", "--green-tint", "--bg", "--surface", "--line", "--border", "--on-green", "--text"];
  namen.forEach((n) => st.removeProperty(n));
  const werte = FARBEN[aktuelleFarbe()].werte;
  if (!werte) return;
  const thema = aktuellesThema();
  const dunkel = thema === "dark" || (thema === "system" && matchMedia("(prefers-color-scheme: dark)").matches);
  const [hell, hellF, dunk, dunkF] = werte;
  if (dunkel) {
    st.setProperty("--green", dunk);
    st.setProperty("--green-soft", mische("#1A1C1B", dunkF, 0.75));
    st.setProperty("--green-tint", mische("#141615", dunkF, 0.3));
    st.setProperty("--bg", mische("#111312", dunkF, 0.18));
    st.setProperty("--surface", mische("#1A1C1B", dunkF, 0.22));
    st.setProperty("--line", mische("#252826", dunkF, 0.3));
    st.setProperty("--border", mische("#3C403D", dunkF, 0.35));
    st.setProperty("--on-green", mische("#000000", dunkF, 0.6));
  } else {
    st.setProperty("--green", hell);
    st.setProperty("--green-soft", hellF);
    st.setProperty("--green-tint", mische("#F1F2F1", hellF, 0.45));
    st.setProperty("--bg", mische("#F7F7F6", hellF, 0.22));
    st.setProperty("--line", mische("#F0F1F0", hellF, 0.3));
    st.setProperty("--border", mische("#D9DBD9", hellF, 0.45));
    st.setProperty("--text", mische("#1C1D1C", hell, 0.12));
  }
}

function setzeFarbe(f) {
  localStorage.setItem("ze-farbe", f);
  wendeFarbeAn();
}

wendeFarbeAn();
matchMedia("(prefers-color-scheme: dark)").addEventListener("change", wendeFarbeAn);

/* ==================== Kleine DOM-Hilfen ==================== */

/**
 * Baut ein DOM-Element.
 *   h("div", { class: "karte" }, "Text", weiteresElement)
 * Attribute: "on*-Werte sind Ereignishandler, "dataset" wird gemerged,
 * null/false/undefined-Werte werden übersprungen. Texte landen als
 * Textknoten (kein HTML wird eingefügt, alles ist sicher escapept).
 */
function h(tag, attrs, ...kinder) {
  const el = document.createElement(tag);
  for (const [key, wert] of Object.entries(attrs || {})) {
    if (wert == null || wert === false) continue;
    if (key === "class") el.className = wert;
    else if (key === "dataset") Object.assign(el.dataset, wert);
    // Über CSSOM setzen: style-Attribute würden von der Content-Security-Policy blockiert.
    else if (key === "style") el.style.cssText = String(wert);
    else if (key.startsWith("on") && typeof wert === "function") el.addEventListener(key.slice(2), wert);
    else el.setAttribute(key, wert === true ? "" : String(wert));
  }
  h.anhaenge(el, kinder);
  return el;
}

h.anhaenge = function (el, kinder) {
  for (const kind of kinder) {
    if (kind == null || kind === false || kind === "") continue;
    if (Array.isArray(kind)) h.anhaenge(el, kind);
    else if (kind instanceof Node) el.appendChild(kind);
    else el.appendChild(document.createTextNode(String(kind)));
  }
};

/** Ersetzt den Inhalt eines Elements mit neuen Kindern. */
function leerUndFuell(el, ...kinder) {
  el.textContent = "";
  h.anhaenge(el, kinder);
}

/** UUID für neu angelegte Datensätze (Fallback ohne Secure Context). */
function uuid() {
  if (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function") {
    return crypto.randomUUID();
  }
  const bytes = new Uint8Array(16);
  if (typeof crypto !== "undefined" && crypto.getRandomValues) crypto.getRandomValues(bytes);
  else for (let i = 0; i < 16; i++) bytes[i] = Math.floor(Math.random() * 256);
  bytes[6] = (bytes[6] & 0x0f) | 0x40;
  bytes[8] = (bytes[8] & 0x3f) | 0x80;
  const hex = Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("");
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
}

/* ==================== Sprache und Land (wie shared/I18n.kt und Countries.kt) ==================== */

const SPRACHEN = {
  en: "English", de: "Deutsch", es: "Español", fr: "Français", it: "Italiano", ja: "日本語", ko: "한국어",
  nl: "Nederlands", pl: "Polski", "pt-BR": "Português (Brasil)", ru: "Русский", tr: "Türkçe",
  "zh-CN": "简体中文", "zh-TW": "繁體中文",
};

/** Aktive Sprache, Land, Region und Währung; laender kommt aus /countries.json. */
const region = { sprache: "en", land: "", gebiet: "", waehrung: "EUR", laender: {}, texte: {}, feiertage: new Map() };

/** Übersetzt einen englischen Text; {0}, {1} … werden ersetzt. Ohne Übersetzung bleibt er englisch. */
function tr(text, ...werte) {
  const t = region.texte[text] || text;
  return t.replace(/\{(\d)\}/g, (alles, i) => (i in werte ? String(werte[i]) : alles));
}

/** Merkt einen Text für die Übersetzung vor, der erst später mit tr() angezeigt wird. */
function trKey(text) { return text; }

/** Sprachkennung für Datum, Uhrzeit und Zahlen, z. B. "de-AT". */
function gebiet() {
  const basis = { "zh-CN": "zh-Hans", "zh-TW": "zh-Hant", "pt-BR": "pt" }[region.sprache] || region.sprache;
  const land = region.land || { "zh-CN": "CN", "zh-TW": "TW", "pt-BR": "BR" }[region.sprache];
  return land ? `${basis}-${land}` : basis;
}

/** Passende Sprache zur Einstellung des Browsers. */
function browserSprache() {
  for (const l of navigator.languages || [navigator.language || "en"]) {
    const t = String(l).toLowerCase();
    if (t.startsWith("zh")) return /hant|tw|hk|mo/.test(t) ? "zh-TW" : "zh-CN";
    if (t.startsWith("pt")) return "pt-BR";
    if (SPRACHEN[t.split("-")[0]]) return t.split("-")[0];
  }
  return "en";
}

function browserLand() {
  try { return new Intl.Locale(navigator.language).maximize().region || ""; } catch { return ""; }
}

async function holeJson(pfad) {
  try {
    const res = await fetch(pfad);
    return res.ok ? await res.json() : null;
  } catch { return null; }
}

/** Noch nichts erfasst und kein Land gewählt: frische Installation. */
function brauchtEinrichtung() {
  const d = zustand.dataset;
  return !!d && !d.einstellungen.country && d.leer;
}

/**
 * Stellt Sprache, Formate, Währung und Feiertage ein. Wer schon vor der Länderwahl
 * Daten hatte, bleibt bei Deutschland und Euro (wie Region.resolve).
 */
async function setzeRegion(einst, leer) {
  const sprache = SPRACHEN[einst.language] ? einst.language : browserSprache();
  if (sprache !== region.sprache || !region.geladen) {
    region.texte = (sprache !== "en" && await holeJson(`/lang/${sprache}.json`)) || {};
    region.sprache = sprache;
    region.geladen = true;
  }
  document.documentElement.lang = sprache;
  if (Object.keys(region.laender).length === 0) region.laender = (await holeJson("/countries.json")) || {};
  const land = einst.country || (leer ? (region.laender[browserLand()] ? browserLand() : "") : "DE");
  const gebietNeu = einst.region || "";
  if (land !== region.land || gebietNeu !== region.gebiet) {
    region.feiertage = land ? await holeFeiertage(land, gebietNeu) : new Map();
  }
  region.land = land;
  region.gebiet = gebietNeu;
  region.waehrung = einst.currency || (region.laender[land] || {}).currency || "EUR";
}

/** Feiertage als Map: ISO-Datum → { eigen, englisch }. */
async function holeFeiertage(land, gebietCode) {
  const daten = await holeJson(`/holidays/${land}.json`);
  const map = new Map();
  if (!daten) return map;
  for (const [datum, name, nur] of daten.days) {
    if (nur && !nur.includes(gebietCode)) continue;
    const n = daten.names[name];
    map.set(datum, { eigen: n[0], englisch: n[n.length - 1] });
  }
  return map;
}

function feiertagName(iso) {
  const f = region.feiertage.get(iso);
  return f ? (region.sprache === "en" ? f.englisch : f.eigen) : null;
}

/** Erster Tag der Woche: 1 = Montag … 7 = Sonntag. */
function ersterTag() {
  return (region.laender[region.land] || {}).firstDay || 1;
}

/** Die Wochentage 1 bis 7 in der Reihenfolge des Landes. */
function wochenfolge() {
  return [0, 1, 2, 3, 4, 5, 6].map((i) => ((ersterTag() - 1 + i) % 7) + 1);
}

function landName(code) {
  try { return new Intl.DisplayNames([gebiet()], { type: "region" }).of(code) || code; } catch { return code; }
}

/** Gesetzliche Mindestpausen, nur für Länder mit geprüfter Quelle. */
function pausenRegelText() {
  const b = (region.laender[region.land] || {}).breaks;
  if (!b) return null;
  return tr("Minimum break by law ({0}): {1}", landName(region.land),
    b.rules.map(([std, min]) => tr("{0} min for more than {1} h", min, std)).join(", "));
}

/* ==================== Formatierung (1:1 nach shared/Format.kt) ==================== */

function pad2(n) { return String(n).padStart(2, "0"); }

/** 750 → "12:30"; negativ mit Unicode-Minus wie Format.hm. */
function hm(minuten) {
  const a = Math.abs(minuten);
  return (minuten < 0 ? "−" : "") + `${Math.floor(a / 60)}:${pad2(a % 60)}`;
}

/** 750 → "+12:30", −60 → "−1:00", 0 → "±0:00" (Format.signedHm). */
function signedHm(minuten) {
  if (minuten > 0) return "+" + hm(minuten);
  if (minuten < 0) return hm(minuten);
  return "±0:00";
}

/** 49700 → "497,00 €", "$497.00" oder "¥497"; gespeichert wird immer in Hundertsteln (Format.money). */
function euro(cents) {
  const f = new Intl.NumberFormat(gebiet(), { style: "currency", currency: region.waehrung,
    minimumFractionDigits: nachkommastellen(), maximumFractionDigits: nachkommastellen() });
  return (cents < 0 ? "−" : "") + f.format(Math.abs(cents) / 100);
}

/** Nachkommastellen der Währung, höchstens 2 (Yen und Won haben keine). */
function nachkommastellen() {
  const n = new Intl.NumberFormat("en", { style: "currency", currency: region.waehrung }).resolvedOptions().maximumFractionDigits;
  return Math.min(2, n);
}

function waehrungszeichen() {
  return new Intl.NumberFormat(gebiet(), { style: "currency", currency: region.waehrung })
    .formatToParts(0).find((t) => t.type === "currency").value;
}

/** Dezimalzeichen des Landes. */
function komma() {
  return new Intl.NumberFormat(gebiet()).formatToParts(1.5).find((t) => t.type === "decimal").value;
}

/** Betrag ohne Tausender für Eingabefelder: 123456 → "1234,56". */
function euroEingabe(cents) {
  const a = Math.abs(cents);
  return (cents < 0 ? "−" : "") + String(Math.floor(a / 100)) + (nachkommastellen() ? komma() + pad2(a % 100) : "");
}

/** "14,20", "14.20", "1.234,50" oder "1,234.50" → Hundertstel; null bei ungültiger Eingabe (Format.parseMoney). */
function parseEuro(eingabe) {
  let t = String(eingabe).replace(/−/g, "-").replace(/[^\d.,-]/g, "").replace(/^\.+|\.+$/g, "");
  const minus = t.startsWith("-");
  if (minus) t = t.slice(1);
  if (!t || t.includes("-")) return null;
  const sep = Math.max(t.lastIndexOf("."), t.lastIndexOf(","));
  const dezimal = sep >= 0 && t.length - sep - 1 <= 2;
  const gruppen = (dezimal ? t.slice(0, sep) : t).split(/[.,]/);
  if (gruppen.length > 1 && gruppen.slice(1).some((g) => g.length !== 3)) return null;
  const ganze = Number(gruppen.join("") || "0");
  const rest = dezimal ? Number((t.slice(sep + 1) + "00").slice(0, 2)) : 0;
  if (!Number.isSafeInteger(ganze)) return null;
  return (minus ? -1 : 1) * (ganze * 100 + rest);
}

/** "12:30" / "12,5" / "−7" / "7 h" → Minuten; null bei ungültiger Eingabe (Format.parseHours). */
function parseStunden(eingabe) {
  let t = String(eingabe).trim().replace(/−/g, "-").replace(/h/g, "").trim();
  const neg = t.startsWith("-");
  t = t.replace(/^[-+]/, "");
  let m;
  if (t.includes(":")) {
    const [hs, ms] = t.split(":");
    const hv = hs === "" ? 0 : Number(hs);
    if (!Number.isInteger(hv)) return null;
    if (!/^\d{1,2}$/.test(ms)) return null;
    const mv = Number(ms);
    if (mv < 0 || mv > 59) return null;
    m = hv * 60 + mv;
  } else {
    const d = Number(t.replace(",", "."));
    if (!Number.isFinite(d)) return null;
    m = Math.round(d * 60);
  }
  return neg ? -m : m;
}

function formatDatum(millis) {
  return new Intl.DateTimeFormat(gebiet(), { year: "numeric", month: "2-digit", day: "2-digit" }).format(new Date(millis));
}

function formatZeit(millis) {
  return new Intl.DateTimeFormat(gebiet(), { timeStyle: "short" }).format(new Date(millis));
}

/** ISO-Datum als lokales Date (ohne Zeitzonen-Sprung). */
function dateVonIso(iso) {
  const [j, m, t] = String(iso).split("-").map(Number);
  return new Date(j, m - 1, t || 1);
}

/** "2026-12-21" → "21.12.2026" in der Schreibweise des Landes. */
function isoDatum(iso) {
  return /^\d{4}-\d{2}-\d{2}$/.test(String(iso)) ? formatDatum(dateVonIso(iso).getTime()) : String(iso);
}

/** "16:30" aus dem Arbeitsplan in der Schreibweise des Landes. */
function uhrzeit(hhmmText) {
  const t = hhmm(hhmmText);
  return t ? formatZeit(new Date(2026, 0, 1, t[0], t[1]).getTime()) : hhmmText;
}

/** "Montag, 21. Dezember 2026" */
function tagDatum(iso) {
  return new Intl.DateTimeFormat(gebiet(), { dateStyle: "full" }).format(dateVonIso(iso));
}

function wochentagKurz(d) {
  return new Intl.DateTimeFormat(gebiet(), { weekday: "short" }).format(d);
}

/** 1 = Montag … 7 = Sonntag */
function wochentagName(tag) {
  const t = new Intl.DateTimeFormat(gebiet(), { weekday: "long" }).format(new Date(2024, 0, tag));
  return t.charAt(0).toLocaleUpperCase(gebiet()) + t.slice(1);
}

function monatKurz(ym) {
  return new Intl.DateTimeFormat(gebiet(), { month: "short" }).format(dateVonIso(ym));
}

function formatDateTime(millis) {
  return `${formatDatum(millis)} ${formatZeit(millis)}`;
}

/** Bytes lesbar machen, deutsch, z. B. „1,2 MB”. */
function formatBytes(bytes) {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1).replace(".", komma())} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(1).replace(".", komma())} MB`;
}

/** "2026-11" → "November 2026". */
function monthName(ym) {
  const t = new Intl.DateTimeFormat(gebiet(), { month: "long", year: "numeric" }).format(dateVonIso(ym));
  return t.charAt(0).toLocaleUpperCase(gebiet()) + t.slice(1);
}

function heuteYm() {
  const d = new Date();
  return `${d.getFullYear()}-${pad2(d.getMonth() + 1)}`;
}

function heuteIso() {
  const d = new Date();
  return `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())}`;
}

/** Lokales Datum als "YYYY-MM-DD" aus Epoch-Millisekunden. */
function isoVonMillis(millis) {
  const d = new Date(millis);
  return `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())}`;
}

/** Monat verschieben: ymVerschiebe("2026-01", -1) → "2025-12". */
function ymVerschiebe(ym, delta) {
  const [j, m] = ym.split("-").map(Number);
  const d = new Date(j, m - 1 + delta, 1);
  return `${d.getFullYear()}-${pad2(d.getMonth() + 1)}`;
}

/** Epoch-Millisekunden aus Datumsfeld (YYYY-MM-DD) und Zeitfeld (HH:MM). */
function epochVonFeldern(dateIso, zeit) {
  if (!dateIso || !zeit) return null;
  const [j, m, t] = dateIso.split("-").map(Number);
  const [hh, mm] = zeit.split(":").map(Number);
  if (!j || !m || !t) return null;
  return new Date(j, m - 1, t, hh, mm, 0, 0).getTime();
}

/** Lokaler Monat eines Zeitstempels als "YYYY-MM". */
function ymVonMillis(millis) {
  const d = new Date(millis);
  return `${d.getFullYear()}-${pad2(d.getMonth() + 1)}`;
}

function istYm(wert) {
  return typeof wert === "string" && /^\d{4}-\d{2}$/.test(wert);
}

/* ==================== Zustand ==================== */

const zustand = {
  session: null,          // { username, csrf, kind, deviceName, ... } aus GET /session
  dataset: null,          // { schichten, loehn, buchungen, zahlungen, einstellungen }
  anfrageJahr: new Date().getFullYear(),
  anfrageYm: heuteYm(),
  gewaehlterTag: heuteIso(),
  online: true,
};

/** Baut den Datenbestand aus den Sync-Records (wie Dataset.fromRecords in Kotlin). */
function datasetAusRecords(records) {
  const live = records.filter((r) => !r.deleted && r.data);
  const hole = (typ) => live.filter((r) => r.type === typ).map((r) => r.data);
  zustand.dataset = {
    schichten: hole("shift"),
    loehn: hole("wage").sort((a, b) => String(a.validFrom).localeCompare(String(b.validFrom))),
    buchungen: hole("adjustment").sort((a, b) => String(a.date).localeCompare(String(b.date))),
    zahlungen: hole("payment"),
    einstellungen: hole("settings")[0] || { id: "global", employerName: "", reminderHours: 9 },
    abwesenheiten: hole("absence").sort((a, b) => String(a.date).localeCompare(String(b.date))),
  };
  const e = zustand.dataset.einstellungen;
  zustand.dataset.leer = !live.some((r) => r.type !== "settings") && !e.employerName && !(e.schedule || []).length;
}

/* ==================== API-Client ==================== */

class ApiError extends Error {
  constructor(status, meldung) {
    super(meldung);
    this.status = status;
  }
}

/**
 * Alle Anfragen laufen hier: Cookies werden mitgesendet, bei ändernden
 * Anfragen (POST/DELETE) geht der CSRF-Header aus dem /session-Ergebnis mit.
 * Serverfehler sind immer { error: "Klarer deutscher Text" }.
 */
async function api(pfad, { methode = "GET", body = null, datei = null } = {}) {
  const init = { method: methode, credentials: "same-origin" };
  if (methode !== "GET") {
    // Jede ändernde Anfrage bekommt den CSRF-Header, auch ohne Body.
    init.headers = {};
    if (zustand.session) init.headers["X-CSRF-Token"] = zustand.session.csrf;
    if (datei) {
      init.headers["Content-Type"] = "application/octet-stream";
      init.body = datei;
    }
    if (body !== null) {
      init.headers["Content-Type"] = "application/json";
      init.body = JSON.stringify(body);
    }
  }
  let res;
  try {
    res = await fetch(pfad, init);
  } catch {
    setOnline(false);
    throw new ApiError(0, tr("Server is unreachable."));
  }
  setOnline(true);
  // Sitzung abgelaufen oder Gerät widerrufen → zurück zur Anmeldung.
  if (res.status === 401 && zustand.session) {
    zustand.session = null;
    zeigeAuth("login");
    throw new ApiError(401, tr("Session expired. Please sign in again."));
  }
  if (res.status === 204) return null;
  const text = await res.text();
  let daten = null;
  if (text) {
    try { daten = JSON.parse(text); } catch { daten = null; }
  }
  if (!res.ok) {
    const meldung = daten && typeof daten.error === "string" ? tr(daten.error) : tr("Request failed ({0}).", res.status);
    throw new ApiError(res.status, meldung);
  }
  return daten;
}

/* ==================== Sync ==================== */

/** Holt alle Datensätze (einfach und korrekt: immer von vorn). */
async function neuLaden() {
  const antwort = await api("/api/v1/sync?since=0");
  datasetAusRecords(antwort.changes || []);
  await setzeRegion(zustand.dataset.einstellungen, zustand.dataset.leer);
}

/**
 * Schickt eine Änderung sofort an den Server und lädt die Ansicht neu.
 * Typen: "shift", "wage", "adjustment", "payment", "settings".
 */
async function changeSichern(typ, id, daten, geloescht = false) {
  await api("/api/v1/sync", {
    methode: "POST",
    body: {
      since: 0,
      changes: [{
        type: typ,
        id,
        data: daten,
        updatedAt: Date.now(),
        deleted: geloescht,
        device: "web",
      }],
    },
  });
  await neuLaden();
}

/* ==================== Schicht-Rechnung (nach shared/Calculator.kt) ==================== */

/** Pausendauer einer Schicht in Millisekunden. */
function pauseMillis(s, jetzt) {
  return (s.breaks || []).reduce((sum, b) => {
    if (b.minutes != null) return sum + b.minutes * 60000;
    if (b.start != null && b.end != null) return sum + Math.max(0, b.end - b.start);
    if (b.start != null) return sum + Math.max(0, (s.end ?? jetzt) - b.start);
    return sum;
  }, 0);
}

/** Pausen als Text wie Format.breaks: "12:00–12:30, 16:00–16:15" bzw. "30 min". */
function pausenText(s) {
  return (s.breaks || []).map((b) => {
    if (b.minutes != null) return `${b.minutes} min${b.auto ? ` (${tr("automatic")})` : ""}`;
    if (b.start != null && b.end != null) return `${formatZeit(b.start)}–${formatZeit(b.end)}`;
    if (b.start != null) return `${formatZeit(b.start)}–…`;
    return "";
  }).filter(Boolean).join(", ");
}

/** Gesamtpausen einer Schicht in Minuten. */
function pauseMinuten(s, jetzt = Date.now()) {
  return Math.round(pauseMillis(s, jetzt) / 60000);
}

/** Arbeitszeit einer Schicht in Minuten (Ende − Beginn − Pausen, nie negativ). */
function arbitMillis(s, jetzt = Date.now()) {
  const bis = s.end ?? jetzt;
  return Math.max(0, bis - s.start - pauseMillis(s, jetzt));
}

function arbitMinuten(s, jetzt = Date.now()) {
  return Math.floor(arbitMillis(s, jetzt) / 60000);
}

/**
 * Prüft eine Schicht vor dem direkten Speichern (wie Calculator.validate).
 * Gibt eine deutsche Fehlermeldung zurück oder null.
 */
function pruefSchicht(schicht, andere, jetzt) {
  if (schicht.end != null && schicht.end <= schicht.start) return tr("The end is before the start.");
  if (schicht.end != null && schicht.end - schicht.start > 24 * 60 * 60 * 1000) {
    return tr("A shift can last at most 24 hours.");
  }
  if (schicht.end != null && schicht.end - schicht.start < 60000) return tr("A shift must last at least 1 minute.");
  if (schicht.start > jetzt + 60000) return tr("The shift starts in the future.");
  const gesamt = (schicht.end ?? jetzt) - schicht.start;
  if (pauseMillis(schicht, jetzt) > gesamt) return tr("The breaks are longer than the shift.");
  const mitZeit = (schicht.breaks || []).filter((b) => b.start != null).sort((a, b) => a.start - b.start);
  for (const b of mitZeit) {
    if (b.end != null && b.end <= b.start) return tr("A break ends before it begins ({0}).", formatZeit(b.start));
    if (b.start < schicht.start || (b.end ?? b.start) > (schicht.end ?? jetzt)) {
      return tr("The break at {0} is not within the shift.", formatZeit(b.start));
    }
  }
  for (let i = 1; i < mitZeit.length; i++) {
    if ((mitZeit[i - 1].end ?? jetzt) > mitZeit[i].start) return tr("Breaks overlap ({0}).", formatZeit(mitZeit[i].start));
  }
  const rest = andere.filter((o) => o.id !== schicht.id);
  if (schicht.end == null && rest.some((o) => o.end == null)) return tr("A shift is already running.");
  const sEnde = schicht.end ?? jetzt;
  const kollision = rest.find((o) => schicht.start < (o.end ?? jetzt) && o.start < sEnde);
  if (kollision) return tr("Overlaps with the shift on {0}.", formatDateTime(kollision.start));
  return null;
}

/* ==================== Gemeinsame Bausteine ==================== */

/** Seitenkopf mit Titel und optionaler Navigation (Monats-/Jahrespfeile). */
function seitenkopf(titel, navigator) {
  return h("div", { class: "seitenkopf" }, h("h1", {}, titel), navigator || null);
}

/** Runde Pfeilknöpfe um einen Titel (Monat oder Jahr wechseln). */
function umnavigator(titel, onZurueck, onWeiter) {
  return h("div", { class: "umnavigator" },
    h("button", { class: "pfeil", type: "button", "aria-label": tr("Back"), onclick: onZurueck }, "‹"),
    h("span", { class: "titel" }, titel),
    h("button", { class: "pfeil", type: "button", "aria-label": tr("Next"), disabled: !onWeiter, onclick: onWeiter }, "›"));
}

/** Fehlermeldung im Hauptbereich anzeigen. */
function zeigeFehler(main, fehler) {
  leerUndFuell(main, h("div", { class: "fehler_box", role: "alert" }, fehler.message || fehler));
}

/** Ein Feld eines Formulars: Beschriftung, Eingabe, optionaler Hinweis. */
function feld(labelText, eingabe, hinweis) {
  return h("div", { class: "feld" },
    h("label", {}, labelText),
    eingabe,
    hinweis ? h("span", { class: "hinweis" }, hinweis) : null);
}

/** Passwortfeld mit Auge zum Ein- und Ausblenden. */
function mitAuge(eingabe) {
  const knopf = h("button", { type: "button", class: "auge", "aria-label": tr("Show password"), "aria-pressed": "false", onclick: () => {
    const zeigen = eingabe.type === "password";
    eingabe.type = zeigen ? "text" : "password";
    knopf.setAttribute("aria-pressed", String(zeigen));
  } }, "👁");
  return h("div", { class: "mit_auge" }, eingabe, knopf);
}

/* ==================== Anmeldung und Ersteinrichtung ==================== */

/**
 * Zeigt das Anmeldeformular oder (beim ersten Aufruf, hasUser:false)
 * das Einrichtungsformular. Fehler: 401, 429 und 400 werden als
 * deutscher Text aus der {error}-Antwort angezeigt.
 */
function zeigeAuth(modus) {
  const istSetup = modus === "setup";
  const fehlerBox = h("div", { class: "fehler_box", role: "alert", hidden: true });
  const feldBenutzer = h("input", { type: "text", autocomplete: "username", required: true });
  const feldPasswort = h("input", {
    type: "password",
    autocomplete: istSetup ? "new-password" : "current-password",
    required: true,
  });
  const knopf = h("button", { class: "btn", type: "submit" }, istSetup ? tr("Set up account") : tr("Sign in"));

  const formular = h("form", { onsubmit: async (event) => {
    event.preventDefault();
    knopf.disabled = true;
    fehlerBox.hidden = true;
    try {
      const benutzername = feldBenutzer.value.trim();
      const passwort = feldPasswort.value;
      if (istSetup) await api("/api/v1/setup", { methode: "POST", body: { username: benutzername, password: passwort } });
      else await api("/api/v1/login", { methode: "POST", body: { username: benutzername, password: passwort } });
      await startApp();
    } catch (e) {
      if (e.status === 401 && !istSetup) leerUndFuell(fehlerBox, tr("Username or password is incorrect."));
      else leerUndFuell(fehlerBox, e.message || tr("Sign-in failed."));
      fehlerBox.hidden = false;
      knopf.disabled = false;
    }
  } },
    feld(tr("Username"), feldBenutzer),
    feld(tr("Password"), mitAuge(feldPasswort), istSetup ? tr("At least 10 characters.") : null),
    fehlerBox,
    knopf);

  leerUndFuell(appRoot,
    h("div", { class: "auth" },
      h("div", { class: "auth-karte" },
        h("div", { class: "auth-logo" }, h("img", { class: "marke", src: "logo.svg", alt: "" }), "Zeiterfassung"),
        h("h1", {}, istSetup ? tr("Initial setup") : tr("Sign in")),
        h("p", { class: "hint" }, istSetup
          ? tr("Create the only account on this instance. Username and password, the password at least 10 characters.")
          : tr("Sign in with your account.")),
        formular)));
}

/* ==================== Sprache und Land wählen, Einrichtung ==================== */

/** Auswahlliste aus [Wert, Text]-Paaren. */
function auswahl(paare, wert, onchange) {
  const el = h("select", { onchange }, paare.map(([k, t]) => h("option", { value: k }, t)));
  el.value = wert;
  return el;
}

/** Karte für Sprache, Land, Region, Währung, Zeitzone und bezahlte Feiertage. */
function regionKarte(knopfText, danach, beiSprache) {
  const e = zustand.dataset.einstellungen;
  const sortiert = (paare) => paare.sort((a, b) => a[1].localeCompare(b[1], gebiet()));
  const fehlerBox = h("div", { class: "fehler_box", role: "alert", hidden: true });
  const gebietBox = h("div", {});
  let feldGebiet = null;

  const waehrungen = [...new Set(Object.values(region.laender).map((l) => l.currency))].sort();
  let waehrungsName = (c) => c;
  try {
    const n = new Intl.DisplayNames([gebiet()], { type: "currency" });
    waehrungsName = (c) => `${c} · ${n.of(c)}`;
  } catch { /* nur der Code */ }

  const zeigeGebiete = (land, wert) => {
    const liste = Object.entries((region.laender[land] || {}).regions || {});
    feldGebiet = liste.length ? auswahl([["", tr("Whole country")], ...sortiert(liste)], wert) : null;
    leerUndFuell(gebietBox, feldGebiet ? feld(tr("State or region"), feldGebiet) : null);
  };
  const feldSprache = auswahl(Object.entries(SPRACHEN), region.sprache, () => {
    if (beiSprache) beiSprache({ language: feldSprache.value, country: feldLand.value, region: feldGebiet ? feldGebiet.value : "", currency: feldWaehrung.value });
  });
  const feldLand = auswahl([["", "–"], ...sortiert(Object.keys(region.laender).map((c) => [c, landName(c)]))], region.land, () => {
    zeigeGebiete(feldLand.value, "");
    const l = region.laender[feldLand.value];
    if (l) feldWaehrung.value = l.currency;
  });
  const feldWaehrung = auswahl(waehrungen.map((c) => [c, waehrungsName(c)]), region.waehrung);
  const hier = Intl.DateTimeFormat().resolvedOptions().timeZone;
  const zone = e.timeZone || hier;
  const zonen = typeof Intl.supportedValuesOf === "function" ? Intl.supportedValuesOf("timeZone") : [];
  const feldZone = auswahl([...new Set([zone, hier, ...zonen])].sort().map((z) => [z, z.replace(/_/g, " ")]), zone);
  const feldBezahlt = h("input", { type: "checkbox", checked: !!e.holidaysPaidFrom });
  zeigeGebiete(region.land, region.gebiet);

  return h("div", { class: "karte" },
    h("h2", {}, tr("Language & country")),
    h("p", { class: "unter" }, tr("The country sets public holidays, date format and the first day of the week.")),
    fehlerBox,
    h("form", { onsubmit: async (event) => {
      event.preventDefault();
      fehlerBox.hidden = true;
      try {
        if (!feldLand.value) throw new Error(tr("Please choose a country."));
        await changeSichern("settings", "global", {
          ...zustand.dataset.einstellungen,
          id: "global",
          language: feldSprache.value,
          country: feldLand.value,
          region: feldGebiet ? feldGebiet.value : "",
          currency: feldWaehrung.value,
          timeZone: feldZone.value,
          // Ab dem laufenden Monat; abgeschlossene Monate bleiben, wie sie sind.
          holidaysPaidFrom: feldBezahlt.checked ? (e.holidaysPaidFrom || `${heuteYm()}-01`) : "",
        });
        await danach();
      } catch (fehler) {
        leerUndFuell(fehlerBox, fehler.message);
        fehlerBox.hidden = false;
      }
    } },
      h("div", { class: "feld-reihe" }, feld(tr("Language"), feldSprache), feld(tr("Country"), feldLand)),
      gebietBox,
      h("div", { class: "feld-reihe" }, feld(tr("Currency"), feldWaehrung), feld(tr("Time zone"), feldZone)),
      h("div", {}, h("label", { class: "plan_tag" }, feldBezahlt, tr("Public holidays are paid"))),
      h("p", { class: "unter" }, tr("A holiday on one of your scheduled days then counts like a worked day, from this month on.")),
      h("div", { class: "knopf_reihe" }, h("button", { class: "btn", type: "submit" }, knopfText))));
}

/** Nach dem Anlegen des Kontos: erst Sprache und Land, dann die Arbeitszeiten (überspringbar). */
function zeigeEinrichtung() {
  const rahmen = (titel, text, ...inhalt) => {
    leerUndFuell(appRoot, h("main", { class: "einrichtung" },
      h("div", { class: "auth-logo" }, h("img", { class: "marke", src: "logo.svg", alt: "" }), "Zeiterfassung"),
      h("h1", {}, titel), h("p", { class: "hint" }, text), inhalt));
    window.scrollTo(0, 0);
  };
  const fertig = () => { location.hash = "#regeln"; zeigeShell(); };
  rahmen(tr("Welcome"), tr("Where do you work? You can change everything later."),
    regionKarte(tr("Next"), () => rahmen(tr("When do you usually work?"), tr("This is optional. Reminders and sick or vacation days use these times."),
      planKarte(fertig),
      h("button", { class: "btn-weise links", type: "button", onclick: fertig }, tr("Skip"))),
    // Die Texte wechseln sofort mit der gewählten Sprache.
    async (wahl) => { await setzeRegion(wahl, true); zeigeEinrichtung(); }));
}

/* ==================== App-Gerüst ==================== */

const NAVIGATION = [
  { seite: "heute", titel: trKey("Today") },
  { seite: "uebersicht", titel: trKey("Overview") },
  { seite: "kalender", titel: trKey("Calendar") },
  { seite: "monate", titel: trKey("Months") },
  { seite: "konto", titel: trKey("Overtime account") },
  { seite: "regeln", titel: trKey("Wage & rules") },
  { seite: "export", titel: trKey("Export") },
  { seite: "backups", titel: trKey("Backups") },
  { seite: "einstellungen", titel: trKey("Settings") },
];

/** Globaler Hinweis oben: grün „Alle Daten auf dem Server”, rot bei Fehler. */
function aktualisiereStatus(fehlerText) {
  const el = document.getElementById("status");
  if (!el) return;
  if (fehlerText) {
    el.className = "status fehler";
    leerUndFuell(el, h("span", { class: "punkt", "aria-hidden": "true" }), fehlerText);
  } else {
    el.className = "status";
    leerUndFuell(el, h("span", { class: "punkt", "aria-hidden": "true" }), tr("All data on the server"));
  }
}

function setOnline(ok) {
  zustand.online = ok;
  if (!ok) aktualisiereStatus(tr("Server not responding – changes are pending."));
  else if (document.getElementById("status")) aktualisiereStatus(null);
}

/** Nach Anmeldung oder Ersteinrichtung: Sitzung holen, Daten laden, Gerüst zeigen. */
async function startApp() {
  try {
    zustand.session = await api("/api/v1/session");
  } catch {
    zustand.session = null;
    zeigeAuth("login");
    return;
  }
  try {
    await neuLaden();
    aktualisiereStatus(null);
  } catch (e) {
    aktualisiereStatus(e.message);
  }
  if (brauchtEinrichtung()) zeigeEinrichtung();
  else zeigeShell();
}

/** Das Gerüst: links das Menü, rechts der Inhalt, oben der Statushinweis. */
function zeigeShell() {
  const nav = h("nav", { "aria-label": tr("Main navigation") },
    NAVIGATION.map((eintrag) => h("a", {
      href: `#${eintrag.seite}`,
      dataset: { seite: eintrag.seite },
    }, tr(eintrag.titel))));

  const abmelden = h("button", {
    class: "btn-weise btn-klein",
    type: "button",
    "aria-label": tr("Sign out"),
    onclick: async () => {
      try { await api("/api/v1/logout", { methode: "POST" }); } catch { /* egal: lokal abmelden */ }
      zustand.session = null;
      zeigeAuth("login");
    },
  }, tr("Sign out"));

  const seitenleiste = h("aside", { class: "seitenleiste" },
    h("div", { class: "logo" }, h("img", { class: "marke", src: "logo.svg", alt: "" }), "Zeiterfassung"),
    nav,
    h("div", { class: "unten" },
      h("span", { class: "benutzer" }, zustand.session ? zustand.session.username : ""),
      abmelden));

  const statusBalken = h("div", { class: "status", id: "status", role: "status" });
  const haupt = h("main", { class: "haupt", id: "haupt" });

  leerUndFuell(appRoot,
    h("div", { class: "shell" }, seitenleiste, h("div", { class: "inhalt" }, statusBalken, haupt)));

  zeigeRoute();
}

/* ==================== Mini-Routing (Hash-basiert) ==================== */

const SEITEN = {
  heute: zeigeHeute,
  uebersicht: zeigeUebersicht,
  kalender: zeigeKalender,
  monate: zeigeMonate,
  konto: zeigeKonto,
  regeln: zeigeRegeln,
  export: zeigeExport,
  backups: zeigeBackups,
  einstellungen: zeigeEinstellungen,
};

/** "#monate?ym=2026-11" → { seite: "monate", parameter: URLSearchParams }. */
function parseHash() {
  const roh = (location.hash || "#heute").slice(1);
  const [pfad, frage] = roh.split("?");
  return { seite: pfad || "uebersicht", parameter: new URLSearchParams(frage || "") };
}

function zeigeRoute() {
  const { seite, parameter } = parseHash();
  const aktiv = SEITEN[seite] ? seite : "heute";
  if (zustand.ticker) { clearInterval(zustand.ticker); zustand.ticker = null; }
  document.querySelectorAll(".seitenleiste nav a").forEach((a) => {
    a.classList.toggle("aktiv", a.dataset.seite === aktiv);
  });
  const main = document.getElementById("haupt");
  if (!main) return;
  if (!SEITEN[seite]) {
    location.hash = "#heute";
    return;
  }
  main.textContent = "";
  try {
    SEITEN[seite](main, parameter);
  } catch (e) {
    zeigeFehler(main, e);
  }
}

window.addEventListener("hashchange", zeigeRoute);

/* ==================== Seite: Übersicht ==================== */

async function zeigeUebersicht(main, parameter) {
  const jahr = Number(parameter.get("jahr"));
  if (Number.isInteger(jahr) && jahr > 1970 && jahr < 2200) zustand.anfrageJahr = jahr;

  leerUndFuell(main,
    seitenkopf(tr("Overview"), umnavigator(String(zustand.anfrageJahr),
      () => { location.hash = `#uebersicht?jahr=${zustand.anfrageJahr - 1}`; },
      () => { location.hash = `#uebersicht?jahr=${zustand.anfrageJahr + 1}`; })),
    h("p", { class: "gedaempft" }, tr("Loading overview …")));

  let uebersicht;
  try {
    uebersicht = await api(`/api/v1/overview?year=${zustand.anfrageJahr}`);
  } catch (e) {
    zeigeFehler(main, e);
    return;
  }

  const kinder = [
    seitenkopf(tr("Overview"), umnavigator(String(uebersicht.year),
      () => { location.hash = `#uebersicht?jahr=${uebersicht.year - 1}`; },
      () => { location.hash = `#uebersicht?jahr=${uebersicht.year + 1}`; })),
  ];

  // Warnung, wenn sich Schichten überschneiden (Konflikt aus dem Sync).
  if (uebersicht.overlaps && uebersicht.overlaps.length) {
    kinder.push(h("div", { class: "warn_box", role: "alert" },
      tr("Overlapping shifts: {0}.", uebersicht.overlaps.length), " ",
      h("a", { href: "#kalender" }, tr("Fix in calendar"))));
  }

  // Wie in der App: Monat mit Fortschritt, Überstundenkonto, darunter Woche und offener Betrag.
  const zahlKarte = (titel, zahl, zusatz, klasse = "") => h("section", { class: `karte zahlkarte ${klasse}` },
    h("h2", {}, titel),
    h("p", { class: "zahl_gross tnum" }, zahl),
    zusatz ? h("p", { class: "gedaempft" }, zusatz) : null);
  const stunden = (text) => [text, h("small", {}, " h")];
  kinder.push(h("div", { class: "uebersicht" },
    monatsKarte(),
    zahlKarte(tr("Overtime account"), stunden(signedHm(uebersicht.overtimePreviewMinutes)),
      tr("Balance {0} · incl. current month", signedHm(uebersicht.overtimeBalanceMinutes)), "karte-gelb"),
    zahlKarte(tr("This week"), stunden(hm(uebersicht.weekMinutes))),
    zahlKarte(tr("Owed by employer"), h("span", { class: uebersicht.openCents > 0 ? "warn" : "" }, euro(uebersicht.openCents)),
      uebersicht.openCents > 0 ? tr("paid too little") : tr("nothing owed"))));

  kinder.push(balkenChart(uebersicht));
  kinder.push(monatsTabelle(uebersicht));
  leerUndFuell(main, kinder);
}

/**
 * Balkendiagramm pro Monat (reines CSS/HTML, keine Chart-Lib):
 * grün = auszahlbar, gelb = aufs Konto, gestrichelte Linie bei der Grenze.
 */
function balkenChart(uebersicht) {
  // Immer zwölf Plätze, damit wenige Monate nicht zu riesigen Balken werden.
  const monate = Array.from({ length: 12 }, (_, i) => {
    const ym = `${uebersicht.year}-${pad2(i + 1)}`;
    return uebersicht.months.find((m) => m.yearMonth === ym) || { yearMonth: ym, totalMinutes: 0, payableMinutes: 0, toAccountMinutes: 0, closed: true };
  });

  const grenze = uebersicht.currentMonth.capMinutes;
  const plotHoehe = 180; // px für die Balken, darunter bleiben die Beschriftungen
  const labelHoehe = 24;
  const maxMinuten = Math.max(60,
    grenze != null ? grenze : 0,
    ...monate.map((m) => m.totalMinutes));

  const Balken = [];
  for (const m of monate) {
    const hoeheGruen = Math.round((Math.min(m.totalMinutes, m.payableMinutes) / maxMinuten) * plotHoehe);
    const hoeheGelb = Math.round((m.toAccountMinutes / maxMinuten) * plotHoehe);
    const laeuft = !m.closed;
    Balken.push(h("div", { class: `balken_saeule${laeuft ? " laeuft" : ""}` },
      m.totalMinutes > 0 ? h("span", { class: "balken_wert tnum" }, hm(m.totalMinutes)) : null,
      h("div", { class: `balken_stapel${hoeheGelb === 0 ? " einzig" : ""}` },
        hoeheGelb > 0 ? h("div", { class: "konto", style: `height:${hoeheGelb}px`, title: tr("{0} h to overtime", hm(m.toAccountMinutes)) }) : null,
        h("div", { class: "ausgezahlt", style: `height:${hoeheGruen}px`, title: tr("{0} h payable", hm(m.payableMinutes)) }),
      ),
      h("em", { class: "balken_label" }, monatKurz(m.yearMonth))));
  }

  const grenzlinie = grenze != null
    ? h("div", { class: "grenzlinie", style: `bottom:${labelHoehe + Math.round((grenze / maxMinuten) * plotHoehe)}px` })
    : null;

  return h("div", { class: "karte" },
    h("h2", {}, tr("Hours per month")),
    h("p", { class: "unter" }, tr("The lower part is payable, yellow goes to the overtime account. The current month is semi-transparent.")),
    h("div", { class: "balken_chart", role: "img", "aria-label": tr("Bar chart of hours per month {0}", uebersicht.year) },
      grenzlinie, Balken),
    h("div", { class: "legende" },
      h("span", {}, h("i", { style: "background:var(--green)" }), tr("Payable")),
      h("span", {}, h("i", { style: "background:#E9B949" }), tr("to overtime")),
      grenze != null ? h("span", {}, "- - ", tr("Limit {0} h", hm(grenze))) : null));
}

/** Tabelle aller Monate mit Differenz; jede Zeile verlinkt auf die Monatsansicht. */
function monatsTabelle(uebersicht) {
  const zeilen = [...uebersicht.months].sort((a, b) => b.yearMonth.localeCompare(a.yearMonth)).map((m) => {
    const differenz = m.differenceCents;
    let differenzZelle;
    if (differenz == null) {
      differenzZelle = h("td", { class: "zahl gedaempft" }, "–");
    } else if (differenz < 0) {
      differenzZelle = h("td", { class: "zahl warn" },
        euro(differenz), m.missingMinutes != null ? " · " + tr("{0} h short", hm(m.missingMinutes)) : "");
    } else {
      differenzZelle = h("td", { class: "zahl ok" }, `${euro(differenz)} ✓`);
    }

    let erhaltenZelle;
    if (m.receivedCents != null) {
      // Nur mit Haken, wenn nichts fehlt; sonst rot markieren.
      erhaltenZelle = (differenz != null && differenz < 0)
        ? h("td", { class: "zahl warn tnum" }, euro(m.receivedCents))
        : h("td", { class: "zahl ok tnum" }, `${euro(m.receivedCents)} ✓`);
    } else if (!m.closed) {
      erhaltenZelle = h("td", { class: "zahl gedaempft" }, tr("still running"));
    } else {
      erhaltenZelle = h("td", { class: "zahl gedaempft" }, tr("not entered"));
    }

    return h("tr", {},
      h("td", {}, h("a", { href: `#monate?ym=${m.yearMonth}` }, monthName(m.yearMonth))),
      h("td", { class: "zahl tnum" }, hm(m.totalMinutes ?? m.workedMinutes)),
      h("td", { class: "zahl tnum" }, hm(m.payableMinutes)),
      h("td", { class: "zahl tnum" }, signedHm(m.toAccountMinutes)),
      h("td", { class: "zahl tnum" }, m.expectedCents != null ? euro(m.expectedCents) : "–"),
      erhaltenZelle,
      differenzZelle);
  });

  return h("div", { class: "tabelle_wrap" },
    h("table", {},
      h("thead", {}, h("tr", {},
        h("th", {}, tr("Month")),
        h("th", { class: "zahl" }, tr("Worked")),
        h("th", { class: "zahl" }, tr("Payable")),
        h("th", { class: "zahl" }, tr("Overtime")),
        h("th", { class: "zahl" }, tr("Expected")),
        h("th", { class: "zahl" }, tr("Received")),
        h("th", { class: "zahl" }, tr("Difference")))),
      h("tbody", {}, zeilen)));
}

/* ==================== Seite: Kalender ==================== */

/** Gruppiert Schichten nach dem lokalen Datum ihres Beginns. */
function schichtenNachTag(schichten) {
  const map = new Map();
  for (const s of schichten) {
    const d = new Date(s.start);
    const iso = `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())}`;
    if (!map.has(iso)) map.set(iso, []);
    map.get(iso).push(s);
  }
  for (const list of map.values()) list.sort((a, b) => a.start - b.start);
  return map;
}

async function zeigeKalender(main, parameter) {
  const ymParam = parameter.get("ym");
  if (istYm(ymParam)) zustand.anfrageYm = ymParam;
  const ym = zustand.anfrageYm;
  const tagParam = parameter.get("tag");
  if (tagParam && /^\d{4}-\d{2}-\d{2}$/.test(tagParam)) zustand.gewaehlterTag = tagParam;
  const tag = zustand.gewaehlterTag;

  // Ohne Verbindung bleibt der Kalender benutzbar, nur der Fortschritt fehlt.
  const fortschritt = await api(`/api/v1/month/${ym}`).catch(() => null);

  const nachTag = schichtenNachTag(zustand.dataset.schichten);

  // Monatsraster (7 Spalten, Wochenbeginn nach Land).
  const [jahr, monat] = ym.split("-").map(Number);
  const ersterWochentag = (new Date(jahr, monat - 1, 1).getDay() + 6) % 7 + 1; // 1 = Montag
  const luecke = (ersterWochentag - ersterTag() + 7) % 7;
  const tageImMonat = new Date(jahr, monat, 0).getDate();
  const heute = heuteIso();

  const zellen = wochenfolge().map((t) => h("div", { class: "wochentag" }, wochentagKurz(new Date(2024, 0, t))));
  for (let i = 0; i < luecke; i++) zellen.push(h("div", { class: "tagzelle leer", "aria-hidden": "true" }));
  for (let day = 1; day <= tageImMonat; day++) {
    const iso = `${ym}-${pad2(day)}`;
    const schichtenDesTages = nachTag.get(iso) || [];
    const laeuftEine = schichtenDesTages.some((s) => s.end == null);
    const abwesend = zustand.dataset.abwesenheiten.find((a) => a.date === iso);
    const klassen = ["tagzelle"];
    if (abwesend && schichtenDesTages.length === 0) klassen.push("abwesend");
    const feiertag = feiertagName(iso);
    if (feiertag) klassen.push("feiertag");
    if (iso === heute) klassen.push("heute");
    if (iso === tag) klassen.push("ausgewaehlt");
    zellen.push(h("button", {
      type: "button",
      class: klassen.join(" "),
      "aria-label": `${formatDatum(new Date(jahr, monat - 1, day).getTime())}, ` + tr("Shifts: {0}", schichtenDesTages.length) + (feiertag ? `, ${feiertag}` : ""),
      title: feiertag,
      "aria-pressed": iso === tag ? "true" : "false",
      onclick: () => { location.hash = `#kalender?ym=${ym}&tag=${iso}`; },
    },
      String(day),
      schichtenDesTages.length > 0 ? h("span", { class: `schicht_balken${laeuftEine ? " laeuft" : ""}`, "aria-hidden": "true" }) : null));
  }

  // Detailbereich des gewählten Tages.
  const schichtenDesTages = (nachTag.get(tag) || []).slice();
  const gesamtMinuten = schichtenDesTages.reduce((sum, s) => sum + arbitMinuten(s), 0);
  const [dj, dm, dt_] = tag.split("-").map(Number);
  const dow = new Date(dj, dm - 1, dt_).getDay();

  const abwesenheitenDesTages = zustand.dataset.abwesenheiten.filter((a) => a.date === tag);
  const detail = h("div", { class: "karte" },
    h("h2", {}, tagDatum(tag)),
    feiertagName(tag) ? h("p", { class: "feiertag_name" }, feiertagName(tag)) : null,
    gesamtMinuten > 0 ? h("p", { class: "unter" }, tr("Worked: {0} h", hm(gesamtMinuten))) : null,
    schichtenDesTages.length === 0 && abwesenheitenDesTages.length === 0
      ? h("p", { class: "gedaempft" }, tr("No shifts on this day."))
      : h("div", { class: "liste" },
          abwesenheitenDesTages.map((a) => abwesenheitZeile(a)),
          schichtenDesTages.map((s) => schichtZeile(s))),
    h("div", { class: "knopf_reihe" },
      h("button", {
        class: "btn",
        type: "button",
        "aria-label": tr("Add shift"),
        onclick: () => openShiftDialog(null, tag),
      }, tr("Add shift")),
      h("button", {
        class: "btn btn-weise",
        type: "button",
        onclick: () => abwesenheitDialog(tag, "VACATION"),
      }, tr("Sick, vacation or holiday"))));

  leerUndFuell(main,
    seitenkopf(tr("Calendar"), umnavigator(monthName(ym),
      () => { location.hash = `#kalender?ym=${ymVerschiebe(ym, -1)}&tag=${heuteIso()}`; },
      () => { location.hash = `#kalender?ym=${ymVerschiebe(ym, 1)}&tag=${heuteIso()}`; })),
    fortschritt ? h("section", { class: "karte zahlkarte monat_karte" }, monatsFortschritt(fortschritt.summary)) : null,
    h("div", { class: "karte" }, h("div", { class: "kalender_raster" }, zellen)),
    detail);
}

/** Eine Schicht als Listenzeile mit Bearbeiten, Löschen und Verlauf. */
function schichtZeile(s) {
  const erfassungChip = s.origin === "MANUAL"
    ? h("span", { class: "chip gelb" }, tr("added later"))
    : h("span", { class: "chip" }, tr("clocked live"));
  const pausen = pauseMinuten(s);

  const VerlaufBox = h("div", { class: "verlauf", hidden: true });
  const verlaufKnopf = h("button", {
    class: "btn-weise btn-klein",
    type: "button",
    "aria-label": tr("Show history of the shift from {0}", formatDateTime(s.start)),
    onclick: async () => {
      if (!VerlaufBox.hidden) { VerlaufBox.hidden = true; return; }
      VerlaufBox.hidden = false;
      try {
        const eintraege = await api(`/api/v1/history/shift/${encodeURIComponent(s.id)}`);
        leerUndFuell(VerlaufBox,
          eintraege.length === 0
            ? [h("div", {}, tr("No changes yet."))]
            : eintraege.map((e) => h("div", {},
                `${formatDateTime(e.receivedAt)} · ${e.deleted ? tr("deleted") : tr("changed")}` +
                (e.device ? " · " + tr("Device {0}", e.device) : "") +
                (e.data && e.data.start != null
                  ? ` · ${formatDateTime(e.data.start)} – ${e.data.end != null ? formatDateTime(e.data.end) : tr("running")}`
                  : ""))));
      } catch (e) {
        leerUndFuell(VerlaufBox, tr("History could not be loaded: {0}", e.message));
      }
    },
  }, tr("History"));

  return h("div", { class: "liste_zeile" },
    h("div", {},
      h("div", { class: "zeile_haupt" },
        `${formatZeit(s.start)} – ${s.end != null ? formatZeit(s.end) : tr("running")} · ${hm(arbitMinuten(s))} h`,
        erfassungChip),
      h("div", { class: "zeile_neben" },
        pausen > 0 ? tr("Break {0}", pausenText(s)) + (s.note ? " · " : "") : tr("without break") + (s.note ? " · " : ""),
        s.note || "",
        s.editedAt != null ? (s.note || pausen > 0 ? " · " : "") + tr("changed on {0}", formatDateTime(s.editedAt)) : ""),
      VerlaufBox),
    h("div", { class: "aktionen" },
      verlaufKnopf,
      h("button", {
        class: "btn-weise btn-klein",
        type: "button",
        "aria-label": tr("Edit shift from {0}", formatDatum(s.start)),
        onclick: () => openShiftDialog(s, null),
      }, tr("Edit")),
      h("button", {
        class: "btn-gefahr btn-klein",
        type: "button",
        "aria-label": tr("Delete shift from {0}", formatDatum(s.start)),
        onclick: async () => {
          if (!confirm(tr("Really delete the shift from {0} ({1} – {2})?", formatDatum(s.start), formatZeit(s.start), s.end != null ? formatZeit(s.end) : tr("running")))) return;
          try {
            await changeSichern("shift", s.id, null, true);
            zeigeRoute();
          } catch (e) {
            alert(e.message);
          }
        },
      }, tr("Delete"))));
}

/**
 * Dialog zum Anlegen und Bearbeiten einer Schicht:
 * Datum, Beginn, Ende, Pausen mit Uhrzeit (von–bis), Notiz.
 * Vor dem Speichern wird clientseitig geprüft (Ende > Beginn, keine
 * Überlappung mit anderen Schichten).
 */
function openShiftDialog(schicht, defaultDateIso) {
  const istNeu = schicht == null;
  const fehlerBox = h("div", { class: "fehler_box", role: "alert", hidden: true });

  const feldDatum = h("input", { type: "date", required: true, value: istNeu ? defaultDateIso : isoVonMillis(schicht.start) });
  const feldBeginn = h("input", { type: "time", required: true, value: istNeu ? "06:00" : formatZeit(schicht.start) });
  const feldEnde = h("input", { type: "time", required: true, value: istNeu ? "14:00" : (schicht.end != null ? formatZeit(schicht.end) : "") });
  // Pausen mit Uhrzeit, damit sie nachweisbar sind. Ältere Einträge können
  // eine Pausenlänge ohne Uhrzeit haben; die bleibt als eigenes Feld erhalten.
  const pausenListe = h("div", { class: "pausen_liste" });
  const pausenZeilen = [];
  function pauseZeile(von, bis) {
    const feldVon = h("input", { type: "time", value: von || "", "aria-label": tr("Break from") });
    const feldBis = h("input", { type: "time", value: bis || "", "aria-label": tr("Break to") });
    const eintrag = { feldVon, feldBis };
    const zeile = h("div", { class: "pause_zeile" },
      feldVon, h("span", { class: "pause_strich" }, tr("to")), feldBis,
      h("button", {
        class: "btn-weise btn-klein", type: "button", "aria-label": tr("Remove break"),
        onclick: () => { zeile.remove(); pausenZeilen.splice(pausenZeilen.indexOf(eintrag), 1); },
      }, tr("Remove")));
    pausenZeilen.push(eintrag);
    pausenListe.appendChild(zeile);
  }
  if (!istNeu) {
    (schicht.breaks || []).filter((b) => b.start != null)
      .forEach((b) => pauseZeile(formatZeit(b.start), b.end != null ? formatZeit(b.end) : ""));
  }
  const pauseOhneZeitAlt = istNeu ? 0 : (schicht.breaks || []).reduce((n, b) => n + (b.minutes || 0), 0);
  const feldOhneZeit = h("input", { type: "number", min: "0", step: "5", value: pauseOhneZeitAlt > 0 ? String(pauseOhneZeitAlt) : "" });
  const feldNotiz = h("textarea", { rows: "2" }, schicht ? schicht.note || "" : "");

  const dialog = h("dialog", { "aria-label": istNeu ? tr("Add shift") : tr("Edit shift") },
    h("h2", {}, istNeu ? tr("Add shift") : tr("Edit shift")),
    fehlerBox,
    // Der Formumschluss macht den „Speichern”-Knopf wirksam; das submit-Event
    // bubbelt bis zum Dialog, wo der Handler unten hängt.
    h("form", {},
      h("div", { class: "feld-reihe" },
        feld(tr("Date"), feldDatum),
        feld(tr("Start"), feldBeginn),
        feld(tr("End"), feldEnde)),
      h("div", { class: "feld" },
        h("label", {}, tr("Breaks")),
        pausenListe,
        h("button", { class: "btn-weise btn-klein", type: "button", onclick: () => pauseZeile("", "") }, tr("+ Add break")),
        h("span", { class: "hinweis" }, tr("Use clock times so the break is verifiable in the monthly report.") +
          (istNeu && (zustand.dataset.einstellungen.autoBreakMinutes || 0) > 0
            ? " " + tr("Without a break, {0} min are deducted automatically.", zustand.dataset.einstellungen.autoBreakMinutes) : ""))),
      pauseOhneZeitAlt > 0
        ? feld(tr("Break without time (minutes)"), feldOhneZeit, tr("From an older entry. Clear it if you enter the break above with start and end."))
        : "",
      feld(tr("Note"), feldNotiz, tr("Optional, e.g. “shopping” or “covering for someone”.")),
      h("div", { class: "dialog_knoepfe" },
        h("button", { class: "btn-weise", type: "button", onclick: () => dialog.close() }, tr("Cancel")),
        h("button", { class: "btn", type: "submit" }, istNeu ? tr("Save shift") : tr("Save changes")))));

  dialog.addEventListener("submit", async (event) => {
    event.preventDefault();
    const start = epochVonFeldern(feldDatum.value, feldBeginn.value);
    let ende = epochVonFeldern(feldDatum.value, feldEnde.value);
    if (start == null || ende == null) {
      leerUndFuell(fehlerBox, tr("Please enter date, start, and end."));
      fehlerBox.hidden = false;
      return;
    }
    // Ende vor Beginn heißt: Schicht geht über Mitternacht.
    if (ende <= start) ende += 24 * 60 * 60 * 1000;
    // Uhrzeit vor Schichtbeginn gehört zum Folgetag.
    const zeitPunkt = (hhmm) => {
      const t = epochVonFeldern(feldDatum.value, hhmm);
      return t == null ? null : (t < start ? t + 24 * 60 * 60 * 1000 : t);
    };
    const breaks = [];
    for (const [i, z] of pausenZeilen.entries()) {
      if (!z.feldVon.value && !z.feldBis.value) continue;
      const von = zeitPunkt(z.feldVon.value);
      const bis = zeitPunkt(z.feldBis.value);
      if (von == null || bis == null) {
        leerUndFuell(fehlerBox, tr("Break {0}: please enter start and end.", i + 1));
        fehlerBox.hidden = false;
        return;
      }
      breaks.push({ start: von, end: bis });
    }
    const ohneZeit = Number(feldOhneZeit.value || 0);
    if (!Number.isInteger(ohneZeit) || ohneZeit < 0) {
      leerUndFuell(fehlerBox, tr("Please enter the break without clock times as a whole number of minutes."));
      fehlerBox.hidden = false;
      return;
    }
    if (ohneZeit > 0) {
      // Die automatische Pause bleibt als solche erkennbar, solange sie nicht geändert wird.
      const alteAuto = !istNeu && (schicht.breaks || []).some((b) => b.auto) && ohneZeit === pauseOhneZeitAlt;
      breaks.push(alteAuto ? { minutes: ohneZeit, auto: true } : { minutes: ohneZeit });
    }

    let kandidatin = {
      id: schicht ? schicht.id : uuid(),
      start,
      end: ende,
      breaks,
      note: feldNotiz.value.trim(),
      origin: schicht ? schicht.origin : "MANUAL",
      editedAt: schicht ? schicht.editedAt : null,
    };
    // Neu nachgetragen und ohne Pause: automatische Pause laut Einstellung.
    if (istNeu) kandidatin = mitAutoPause(kandidatin);

    // „Geändert” gilt eine Schicht, sobald Beginn, Ende oder Pausen sich ändern
    // (eine reine Notizänderung zählt nicht – siehe Design).
    if (schicht && (kandidatin.start !== schicht.start || kandidatin.end !== schicht.end ||
        JSON.stringify(kandidatin.breaks) !== JSON.stringify(schicht.breaks || []))) {
      kandidatin.editedAt = Date.now();
    }

    const fehler = pruefSchicht(kandidatin, zustand.dataset.schichten, Date.now());
    if (fehler) {
      leerUndFuell(fehlerBox, fehler);
      fehlerBox.hidden = false;
      return;
    }

    try {
      await changeSichern("shift", kandidatin.id, kandidatin);
      dialog.close();
      zeigeRoute(); // Ansicht neu laden
    } catch (e) {
      leerUndFuell(fehlerBox, e.message);
      fehlerBox.hidden = false;
    }
  });

  document.body.appendChild(dialog);
  dialog.showModal();
  dialog.addEventListener("close", () => dialog.remove());
}

/** Auszahlbar grün, Konto gelb, der Rest fehlt noch bis zur Grenze. */
function stundenBalken(s) {
  const ganz = Math.max(s.totalMinutes, s.capMinutes ?? 0, 1);
  return h("div", { class: "geteilt", role: "img", "aria-label": tr("{0} h payable, {1} h to overtime", hm(s.payableMinutes), hm(s.toAccountMinutes)) },
    h("div", { class: "gruen", style: `width:${(Math.min(s.totalMinutes, s.payableMinutes) / ganz) * 100}%` }),
    h("div", { class: "gelb", style: `width:${(Math.max(0, s.toAccountMinutes) / ganz) * 100}%` }));
}

/** Stunden des Monats, Balken bis zur Grenze und was noch fehlt oder darüber ist. */
function monatsFortschritt(s) {
  const grenze = s.capMinutes || null;
  const offen = grenze - s.totalMinutes;
  const [text, klasse] = !grenze ? [s.wageType ? "" : tr("no wage rule yet"), "gedaempft"]
    : s.toAccountMinutes > 0 ? [tr("Target reached · {0} h overtime", signedHm(s.toAccountMinutes)), "konto_text"]
    : offen <= 0 ? [tr("Target reached"), "ok"]
    : s.toAccountMinutes < 0 ? [tr("Minus hours: {0} h", hm(-s.toAccountMinutes)), "warn"]
    : s.closed ? [tr("{0} h short", hm(offen)), "warn"]
    : [tr("{0} h to go", hm(offen)), "gedaempft"];
  return [
    h("p", { class: "zahl_gross tnum" }, hm(s.totalMinutes), h("small", {}, ` h ${grenze ? tr("of {0} h", hm(grenze)) : ""}`)),
    grenze ? stundenBalken(s) : null,
    h("p", { class: klasse }, text),
  ];
}

/** Fortschritt eines Monats wie in der App; die Pfeile blättern nur in dieser Karte. */
function monatsKarte() {
  const karte = h("section", { class: "karte zahlkarte monat_karte", "aria-label": tr("This month") });
  const zeige = async (ym) => {
    let s;
    try { s = (await api(`/api/v1/month/${ym}`)).summary; } catch (e) { zeigeFehler(karte, e); return; }
    leerUndFuell(karte,
      umnavigator(monthName(ym), () => zeige(ymVerschiebe(ym, -1)), ym < heuteYm() ? () => zeige(ymVerschiebe(ym, 1)) : null),
      monatsFortschritt(s));
  };
  zeige(heuteYm());
  return karte;
}

/* ==================== Seite: Monate ==================== */

async function zeigeMonate(main, parameter) {
  const ymParam = parameter.get("ym");
  if (istYm(ymParam)) zustand.anfrageYm = ymParam;
  const ym = zustand.anfrageYm;

  let daten;
  try {
    daten = await api(`/api/v1/month/${ym}`);
  } catch (e) {
    zeigeFehler(main, e);
    return;
  }
  const s = daten.summary;
  const schichten = daten.shifts || [];
  const changed = daten.changed || {};

  // Zusammenfassung: gearbeitet, geteilter Balken, erwarteter Betrag, Differenz.
  const gesamt = s.totalMinutes ?? s.workedMinutes;
  const abwesenheiten = daten.absences || [];

  let differenzZeile;
  if (s.differenceCents != null) {
    differenzZeile = s.differenceCents < 0
      ? h("div", { class: "zeile warn" }, h("span", {}, tr("Difference")),
          h("b", { class: "tnum" }, euro(s.differenceCents) + (s.missingMinutes != null ? " · " + tr("{0} h short", hm(s.missingMinutes)) : "")))
      : h("div", { class: "zeile ok" }, h("span", {}, tr("Difference")), h("b", { class: "tnum" }, `${euro(s.differenceCents)} ✓`));
  } else if (!s.closed) {
    differenzZeile = h("div", { class: "zeile gedaempft" }, h("span", {}, tr("Difference")), h("b", {}, tr("still running")));
  } else {
    differenzZeile = h("div", { class: "zeile gedaempft" }, h("span", {}, tr("Difference")), h("b", {}, s.receivedCents != null ? "–" : tr("not entered yet")));
  }

  const zusammenfassung = h("div", { class: "karte karte-gruen" },
    h("div", { class: "zeile" }, h("span", {}, tr("Worked")), h("b", { class: "tnum" }, `${hm(s.workedMinutes)} h`)),
    s.absenceMinutes > 0
      ? h("div", { class: "zeile" },
          h("span", {}, [s.sickDays ? tr("Sick days: {0}", s.sickDays) : null,
            s.vacationDays ? tr("Vacation days: {0}", s.vacationDays) : null,
            s.holidayDays ? tr("Holidays: {0}", s.holidayDays) : null].filter(Boolean).join(", ")),
          h("b", { class: "tnum" }, `${hm(s.absenceMinutes)} h`))
      : null,
    s.absenceMinutes > 0 ? h("div", { class: "zeile" }, h("span", {}, tr("Total")), h("b", { class: "tnum" }, `${hm(gesamt)} h`)) : null,
    stundenBalken(s),
    h("div", { class: "legende" },
      h("span", {}, h("i", { style: "background:var(--green)" }), tr("{0} h payable", hm(s.payableMinutes))),
      s.toAccountMinutes > 0 ? h("span", {}, h("i", { style: "background:#E9B949" }), tr("+{0} h to overtime", hm(s.toAccountMinutes))) : null,
      s.toAccountMinutes < 0 ? h("span", {}, tr("Minus hours: {0} h", hm(-s.toAccountMinutes))) : null,
      s.capMinutes != null ? h("span", {}, tr("Limit {0} h", hm(s.capMinutes))) : null),
    h("div", { class: "zeile" }, h("span", {}, tr("Expected")),
      h("b", { class: "tnum" }, s.expectedCents != null ? euro(s.expectedCents) : tr("no wage rule"))),
    differenzZeile);

  // Formular „Ausgezahlt”: Betrag in €, Datum, Notiz → Sync-Record "payment".
  const fehlerBox = h("div", { class: "fehler_box", role: "alert", hidden: true });
  const feldBetrag = h("input", { type: "text", inputmode: "decimal", placeholder: euroEingabe(49700), required: true,
    value: s.receivedCents != null ? euroEingabe(s.receivedCents) : "" });
  const feldDatum = h("input", { type: "date", value: s.receivedDate || heuteIso() });
  const feldNotiz = h("input", { type: "text", value: s.paymentNote || "", placeholder: tr("e.g. payslip 12") });
  const hatZahlung = s.receivedCents != null;

  const auszahlung = h("div", { class: "karte" },
    h("h2", {}, tr("Paid out")),
    hatZahlung
      ? h("p", { class: "unter" }, (s.receivedDate ? tr("According to payslip: {0} on {1}", euro(s.receivedCents), isoDatum(s.receivedDate)) : tr("According to payslip: {0}", euro(s.receivedCents))) + (s.paymentNote ? " · " + s.paymentNote : ""))
      : null,
    fehlerBox,
    h("form", { onsubmit: async (event) => {
      event.preventDefault();
      const cents = parseEuro(feldBetrag.value);
      if (cents == null) {
        leerUndFuell(fehlerBox, tr("Please enter a valid amount, e.g. “497.00”."));
        fehlerBox.hidden = false;
        return;
      }
      try {
        await changeSichern("payment", ym, {
          id: ym,
          yearMonth: ym,
          receivedCents: cents,
          receivedDate: feldDatum.value || heuteIso(),
          note: feldNotiz.value.trim(),
        });
        zeigeRoute();
      } catch (e) {
        leerUndFuell(fehlerBox, e.message);
        fehlerBox.hidden = false;
      }
    } },
      h("div", { class: "feld-reihe" },
        feld(tr("Amount ({0})", waehrungszeichen()), feldBetrag),
        feld(tr("Date"), feldDatum),
        feld(tr("Note"), feldNotiz)),
      h("button", { class: "btn", type: "submit" }, hatZahlung ? tr("Update payment") : tr("Add payment"))));

  // Die Schichten des Monats als Liste.
  const schichtListe = h("div", { class: "karte" },
    h("h2", {}, tr("Shifts ({0})", schichten.length)),
    schichten.length === 0
      ? h("p", { class: "gedaempft" }, tr("There are no shifts in this month yet."))
      : h("div", { class: "liste" }, schichten.map((sch) => {
          const d = new Date(sch.start);
          const pausen = pauseMinuten(sch);
          const anzahlAenderungen = changed[sch.id] || 0;
          return h("div", { class: "liste_zeile" },
            h("div", {},
              h("div", { class: "zeile_haupt" },
                `${wochentagKurz(d)} ${d.getDate()}`,
                sch.origin === "MANUAL" ? h("span", { class: "chip gelb" }, tr("added later")) : h("span", { class: "chip" }, tr("clocked live"))),
              h("div", { class: "zeile_neben" },
                sch.note || "",
                sch.editedAt != null ? (sch.note ? " · " : "") + tr("changed on {0}", formatDateTime(sch.editedAt)) : "",
                // Live gestempelte Schichten haben schon durch Pause/Ausstempeln mehrere Fassungen;
                // als „geändert“ zählt nur editedAt (siehe oben). Der Verlauf ist über die Schicht abrufbar.
                "")),
            h("div", { class: "zeile_neben tnum", style: "text-align:right" },
              h("div", { class: "zeile_haupt" }, `${formatZeit(sch.start)} – ${sch.end != null ? formatZeit(sch.end) : tr("running")} · ${hm(arbitMinuten(sch))} h`),
              pausen > 0 ? tr("Break {0}", pausenText(sch)) : tr("without break")));
        })));

  leerUndFuell(main,
    seitenkopf(tr("Months"), umnavigator(monthName(ym),
      () => { location.hash = `#monate?ym=${ymVerschiebe(ym, -1)}`; },
      () => { location.hash = `#monate?ym=${ymVerschiebe(ym, 1)}`; })),
    zusammenfassung,
    auszahlung,
    schichtListe);
}

/* ==================== Seite: Überstundenkonto ==================== */

async function zeigeKonto(main, parameter) {
  const aktuellesJahr = new Date().getFullYear();

  let uebersicht;
  try {
    uebersicht = await api(`/api/v1/overview?year=${aktuellesJahr}`);
  } catch (e) {
    zeigeFehler(main, e);
    return;
  }

  // Konto-Bewegungen selbst berechnen: Monatsbeiträge (abgeschlossene Monate,
  // Beitrag ≠ 0) plus manuelle Buchungen, chronologisch mit Saldo danach.
  const jahre = new Set(zustand.dataset.schichten.map((s) => new Date(s.start).getFullYear()));
  for (const z of zustand.dataset.zahlungen) {
    const j = Number(String(z.yearMonth || "").slice(0, 4));
    if (j) jahre.add(j);
  }
  jahre.add(aktuellesJahr);
  const zusammenfassungen = new Map();
  try {
    for (const j of [...jahre].sort()) {
      const o = await api(`/api/v1/overview?year=${j}`);
      for (const m of o.months) zusammenfassungen.set(m.yearMonth, m);
    }
  } catch (e) {
    zeigeFehler(main, e);
    return;
  }

  const bewegungen = [];
  for (const [ym, m] of zusammenfassungen) {
    if (m.closed && m.toAccountMinutes !== 0) {
      const [j, mo] = ym.split("-").map(Number);
      bewegungen.push({
        date: `${ym}-${pad2(new Date(j, mo, 0).getDate())}`,
        minutes: m.toAccountMinutes,
        label: monthName(ym),
        adjustmentId: null,
      });
    }
  }
  for (const b of zustand.dataset.buchungen) {
    bewegungen.push({ date: b.date, minutes: b.minutes, label: b.note || tr("Entry"), adjustmentId: b.id });
  }
  bewegungen.sort((a, b) => a.date.localeCompare(b.date));

  let saldo = 0;
  const zeilen = bewegungen.map((b) => {
    saldo += b.minutes;
    return h("div", { class: "liste_zeile" },
      h("div", {},
        h("div", { class: "zeile_haupt" },
          b.label,
          b.adjustmentId ? h("span", { class: "chip" }, tr("Entry")) : null),
        h("div", { class: "zeile_neben tnum" }, isoDatum(b.date))),
      h("div", { style: "text-align:right" },
        h("div", { class: `zeile_haupt tnum ${b.minutes > 0 ? "ok" : b.minutes < 0 ? "warn" : ""}` }, signedHm(b.minutes)),
        h("div", { class: "zeile_neben tnum" }, tr("Balance {0}", signedHm(saldo)))));
  });

  // Formular „Buchung”: Datum, Stunden mit +/−, Notiz → Typ "adjustment".
  const fehlerBox = h("div", { class: "fehler_box", role: "alert", hidden: true });
  const feldDatum = h("input", { type: "date", value: heuteIso(), required: true });
  const feldStunden = h("input", { type: "text", inputmode: "decimal", placeholder: tr("e.g. “7:30” or “−2.5”"), required: true });
  const feldNotiz = h("input", { type: "text", placeholder: tr("e.g. “−7 h extra paid out”"), value: "" });

  const buchungsFormular = h("div", { class: "karte" },
    h("h2", {}, tr("Entry")),
    h("p", { class: "unter" }, tr("Positive hours are added to the account, negative hours are taken off.")),
    fehlerBox,
    h("form", { onsubmit: async (event) => {
      event.preventDefault();
      const minuten = parseStunden(feldStunden.value);
      if (minuten == null || minuten === 0) {
        leerUndFuell(fehlerBox, tr("Please enter hours, e.g. “7:30”, “2.5” or “−2.5”."));
        fehlerBox.hidden = false;
        return;
      }
      try {
        const buchungId = uuid();
        await changeSichern("adjustment", buchungId, {
          id: buchungId,
          date: feldDatum.value || heuteIso(),
          minutes: minuten,
          note: feldNotiz.value.trim(),
        });
        zeigeRoute();
      } catch (e) {
        leerUndFuell(fehlerBox, e.message);
        fehlerBox.hidden = false;
      }
    } },
      h("div", { class: "feld-reihe" },
        feld(tr("Date"), feldDatum),
        feld(tr("Hours (+/−)"), feldStunden),
        feld(tr("Note"), feldNotiz)),
      h("button", { class: "btn", type: "submit" }, tr("Save entry"))));

  leerUndFuell(main,
    seitenkopf(tr("Overtime account")),
    h("div", { class: "karte karte-gelb" },
      h("h2", {}, tr("Overtime account")),
      h("b", { class: "tnum gross" }, signedHm(uebersicht.overtimeBalanceMinutes)),
      h("p", { class: "unter" }, tr("Preview including the current month: {0}", signedHm(uebersicht.overtimePreviewMinutes)))),
    h("div", { class: "karte" },
      h("h2", {}, tr("Account activity")),
      zeilen.length === 0
        ? h("p", { class: "gedaempft" }, tr("No activity yet. Hours above the monthly limit go to the overtime account automatically."))
        : h("div", { class: "liste" }, zeilen)),
    buchungsFormular);
}

/* ==================== Seite: Lohn & Regeln ==================== */

async function zeigeRegeln(main, parameter) {
  const loehn = zustand.dataset.loehn;
  const heute = heuteIso();

  // Die Regel, die heute gilt: die mit dem spätesten Gültigkeitsdatum ≤ heute.
  const giltJetzt = loehn.reduce((beste, r) =>
    String(r.validFrom) <= heute && (beste == null || String(r.validFrom) > String(beste.validFrom)) ? r : beste, null);

  const zeilen = [...loehn].sort((a, b) => String(b.validFrom).localeCompare(String(a.validFrom))).map((r) => {
    const typText = r.type === "SALARY" ? tr("Monthly salary") : tr("Hourly wage");
    const betragText = r.type === "SALARY"
      ? tr("{0} per month", euro(r.amountCents))
      : tr("{0} per hour", euro(r.amountCents));
    return h("div", { class: "liste_zeile" },
      h("div", {},
        h("div", { class: "zeile_haupt" },
          tr("valid from {0}", isoDatum(r.validFrom)),
          h("span", { class: "chip" }, typText),
          giltJetzt && r.id === giltJetzt.id ? h("span", { class: "chip gelb" }, tr("applies now")) : null),
        h("div", { class: "zeile_neben" }, `${betragText} · ${r.payout === "ALL" ? tr("All worked hours")
          : r.payout === "FIXED" ? tr("always {0} h", hm(r.capMinutes)) : tr("Limit {0} h", hm(r.capMinutes))}`)),
      h("div", { class: "aktionen" },
        h("button", { class: "btn-weise btn-klein", type: "button", onclick: () => {
          bearbeitet = r.id;
          feldGueltig.value = r.validFrom;
          feldTyp.value = r.type;
          feldBetrag.value = euroEingabe(r.amountCents);
          feldGrenze.value = String(r.capMinutes / 60);
          feldAuszahlung.value = r.payout || "LIMIT";
          zeigeAuszahlung();
          neuesRegelFormular.scrollIntoView({ behavior: "smooth" });
        } }, tr("Change")),
        h("button", {
          class: "btn-gefahr btn-klein",
          type: "button",
          "aria-label": tr("Delete rule valid from {0}", r.validFrom),
          onclick: async () => {
            if (!confirm(tr("Really delete the wage rule valid from {0}?", isoDatum(r.validFrom)))) return;
            try {
              await changeSichern("wage", r.id, null, true);
              zeigeRoute();
            } catch (e) {
              alert(e.message);
            }
          },
        }, tr("Delete"))));
  });

  // Formular „Neue Regel” → Sync-Record Typ "wage".
  const fehlerBox = h("div", { class: "fehler_box", role: "alert", hidden: true });
  const feldGueltig = h("input", { type: "date", value: `${heuteYm()}-01`, required: true });
  const feldTyp = h("select", {},
    h("option", { value: "HOURLY" }, tr("Hourly wage")),
    h("option", { value: "SALARY" }, tr("Monthly salary")));
  const feldBetrag = h("input", { type: "text", inputmode: "decimal", placeholder: euroEingabe(1420), required: true });
  const feldGrenze = h("input", { type: "text", inputmode: "decimal", value: giltJetzt ? String(giltJetzt.capMinutes / 60) : "160", required: true });
  const AUSZAHLUNG = {
    LIMIT: [tr("Worked hours up to a limit"), tr("You are paid the hours you worked, up to the limit. More hours go to the overtime account, fewer hours mean less pay.")],
    FIXED: [tr("Always the same hours"), tr("You are paid the same hours every month. More hours go to the overtime account, missing hours become minus hours.")],
    ALL: [tr("All worked hours"), tr("Every hour you worked is paid. Nothing goes to the overtime account.")],
  };
  const feldAuszahlung = h("select", {}, Object.entries(AUSZAHLUNG).map(([wert, [name]]) => h("option", { value: wert }, name)));
  feldAuszahlung.value = (giltJetzt && giltJetzt.payout) || "LIMIT";
  const auszahlungHinweis = h("p", { class: "unter" });
  const grenzeBox = feld(tr("Paid hours per month"), feldGrenze);
  const zeigeAuszahlung = () => {
    leerUndFuell(auszahlungHinweis, AUSZAHLUNG[feldAuszahlung.value][1]);
    grenzeBox.hidden = feldAuszahlung.value === "ALL";
  };
  feldAuszahlung.addEventListener("change", zeigeAuszahlung);
  zeigeAuszahlung();
  let bearbeitet = null; // Id der Regel, die gerade geändert wird

  const neuesRegelFormular = h("div", { class: "karte" },
    h("h2", {}, tr("Enter wage")),
    h("p", { class: "unter" }, tr("A rule applies from its date until the next one begins. Older months stay correct.")),
    fehlerBox,
    h("form", { onsubmit: async (event) => {
      event.preventDefault();
      const cents = parseEuro(feldBetrag.value);
      const capMinuten = parseStunden(feldGrenze.value);
      if (cents == null || cents <= 0) {
        leerUndFuell(fehlerBox, tr("Please enter a valid amount, e.g. “14.20”."));
        fehlerBox.hidden = false;
        return;
      }
      if (capMinuten == null || capMinuten <= 0) {
        leerUndFuell(fehlerBox, tr("Please enter a valid limit in hours, e.g. “35” or “37:30”."));
        fehlerBox.hidden = false;
        return;
      }
      try {
        // Pro Tag kann nur eine Regel beginnen.
        const regelId = bearbeitet || loehn.find((r) => r.validFrom === feldGueltig.value)?.id || uuid();
        await changeSichern("wage", regelId, {
          id: regelId,
          validFrom: feldGueltig.value,
          type: feldTyp.value,
          amountCents: cents,
          capMinutes: capMinuten,
          payout: feldAuszahlung.value,
        });
        zeigeRoute();
      } catch (e) {
        leerUndFuell(fehlerBox, e.message);
        fehlerBox.hidden = false;
      }
    } },
      h("div", { class: "feld-reihe" },
        feld(tr("Valid from"), feldGueltig),
        feld(tr("Type"), feldTyp),
        feld(tr("Amount ({0})", waehrungszeichen()), feldBetrag, tr("For hourly wage, the amount per hour; for monthly salary, the amount per month."))),
      h("div", { class: "feld-reihe" }, feld(tr("What is paid out?"), feldAuszahlung), grenzeBox),
      auszahlungHinweis,
      h("div", { class: "knopf_reihe" }, h("button", { class: "btn", type: "submit" }, tr("Save")))));

  leerUndFuell(main,
    seitenkopf(tr("Wage & rules")),
    h("div", { class: "karte" },
      h("h2", {}, tr("Rules ({0})", loehn.length)),
      loehn.length === 0
        ? h("p", { class: "gedaempft" }, tr("No wage rule saved yet. Without a rule there is no limit and no expected amount."))
        : h("div", { class: "liste" }, zeilen)),
    neuesRegelFormular);
}

/* ==================== Seite: Export ==================== */

async function zeigeExport(main, parameter) {
  const feldMonat = h("input", { type: "month", value: heuteYm(), "aria-label": tr("Month to export") });
  const linkPdf = h("a", { class: "btn", href: "#", download: true, "aria-label": tr("Download monthly report as PDF") }, "PDF");
  const linkCsv = h("a", { class: "btn btn-weise", href: "#", download: true, "aria-label": tr("Download monthly data as CSV") }, "CSV");

  function aktualisiereMonatsLinks() {
    const ym = feldMonat.value && /^\d{4}-\d{2}$/.test(feldMonat.value) ? feldMonat.value : heuteYm();
    linkPdf.href = `/api/v1/export/${ym}/pdf`;
    linkPdf.setAttribute("aria-label", tr("Download {0} as PDF", monthName(ym)));
    linkCsv.href = `/api/v1/export/${ym}/csv`;
    linkCsv.setAttribute("aria-label", tr("Download {0} as CSV", monthName(ym)));
  }
  feldMonat.addEventListener("change", aktualisiereMonatsLinks);
  aktualisiereMonatsLinks();

  const feldVon = h("input", { type: "date", "aria-label": tr("Period from") });
  const feldBis = h("input", { type: "date", "aria-label": tr("Period to") });
  const linkZeitraum = h("a", { class: "btn btn-weise", href: "#", download: true, "aria-label": tr("Download CSV for the period") }, tr("CSV for period"));

  function aktualisiereZeitraumLink() {
    if (feldVon.value && feldBis.value) {
      linkZeitraum.href = `/api/v1/export/csv?from=${feldVon.value}&to=${feldBis.value}`;
      linkZeitraum.removeAttribute("aria-disabled");
      linkZeitraum.style.opacity = "1";
      linkZeitraum.style.pointerEvents = "auto";
    } else {
      linkZeitraum.href = "#";
      linkZeitraum.setAttribute("aria-disabled", "true");
      linkZeitraum.style.opacity = "0.5";
      linkZeitraum.style.pointerEvents = "none";
    }
  }
  feldVon.addEventListener("change", aktualisiereZeitraumLink);
  feldBis.addEventListener("change", aktualisiereZeitraumLink);
  aktualisiereZeitraumLink();

  leerUndFuell(main,
    seitenkopf(tr("Export")),
    h("div", { class: "karte" },
      h("h2", {}, tr("Export month")),
      feld(tr("Month"), feldMonat),
      h("div", { style: "display:flex;gap:8px;flex-wrap:wrap" }, linkPdf, linkCsv),
      h("p", { class: "unter" },
        tr("The PDF contains all shifts with breaks and notes, the monthly statement, and a note about entries changed later (with the change date). The CSV contains the same raw data for further calculations."))),
    h("div", { class: "karte" },
      h("h2", {}, tr("Export period")),
      h("div", { class: "feld-reihe" }, feld(tr("From"), feldVon), feld(tr("To"), feldBis)),
      linkZeitraum,
      h("p", { class: "unter" }, tr("Downloads a CSV file with all shifts in the selected period."))));
}

/* ==================== Seite: Backups ==================== */

async function zeigeBackups(main, parameter) {
  const hinweisBox = h("div", { class: "ok_box", role: "status", hidden: true });
  const fehlerBox = h("div", { class: "fehler_box", role: "alert", hidden: true });
  const listenBox = h("div", {});
  const erstellenKnopf = h("button", {
    class: "btn",
    type: "button",
    "aria-label": tr("Create backup now"),
    onclick: async () => {
      erstellenKnopf.disabled = true;
      try {
        const info = await api("/api/v1/backups", { methode: "POST" });
        leerUndFuell(hinweisBox, tr("Backup “{0}” created.", info.name));
        hinweisBox.hidden = false;
        await zeigeBackupsInhalt(listenBox);
      } catch (e) {
        leerUndFuell(fehlerBox, e.message);
        fehlerBox.hidden = false;
      } finally {
        erstellenKnopf.disabled = false;
      }
    },
  }, tr("Create backup now"));

  /** Fragt nach, stellt wieder her und zeigt das Ergebnis. */
  async function stelleWiederHer(name, anfrage) {
    if (!confirm(tr("Restore the state of “{0}”? The current state is saved as a new backup first.", name))) return;
    fehlerBox.hidden = true;
    hinweisBox.hidden = true;
    try {
      const antwort = await anfrage();
      await neuLaden();
      leerUndFuell(hinweisBox, tr("Restored. Changed entries: {0}", antwort.changes));
      hinweisBox.hidden = false;
      await zeigeBackupsInhalt(listenBox);
    } catch (e) {
      leerUndFuell(fehlerBox, e.message);
      fehlerBox.hidden = false;
    }
  }

  const fetchSchreibend = (pfad, datei = null) => api(pfad, { methode: "POST", datei });
  const feldDatei = h("input", { type: "file", accept: ".db", hidden: true, "aria-label": tr("Backup file"), onchange: () => {
    const datei = feldDatei.files[0];
    feldDatei.value = "";
    if (datei) stelleWiederHer(datei.name, () => fetchSchreibend("/api/v1/backups/restore", datei));
  } });
  const dateiKnopf = h("button", { class: "btn-weise", type: "button", onclick: () => feldDatei.click() }, tr("Restore from file"));

  async function zeigeBackupsInhalt(box) {
    const liste = await api("/api/v1/backups");
    if (!liste || liste.length === 0) {
      leerUndFuell(box, h("p", { class: "gedaempft" }, tr("No backups yet.")));
      return;
    }
    leerUndFuell(box, h("div", { class: "liste" }, liste.map((b) =>
      h("div", { class: "liste_zeile" },
        h("div", {},
          h("div", { class: "zeile_haupt" }, b.name),
          h("div", { class: "zeile_neben" }, `${formatBytes(b.size)} · ${formatDateTime(b.created)}`)),
        h("div", { class: "aktionen" },
          h("a", {
            class: "btn-weise btn-klein",
            href: `/api/v1/backups/${encodeURIComponent(b.name)}`,
            download: true,
            "aria-label": tr("Download backup {0}", b.name),
          }, tr("Download")),
          h("button", {
            class: "btn-weise btn-klein",
            type: "button",
            "aria-label": tr("Restore backup {0}", b.name),
            onclick: () => stelleWiederHer(formatDateTime(b.created), () => fetchSchreibend(`/api/v1/backups/${encodeURIComponent(b.name)}/restore`)),
          }, tr("Restore")))))));
  }

  try {
    await zeigeBackupsInhalt(listenBox);
  } catch (e) {
    leerUndFuell(listenBox, h("p", { class: "gedaempft" }, e.message));
  }

  leerUndFuell(main,
    seitenkopf(tr("Backups"), erstellenKnopf),
    hinweisBox,
    fehlerBox,
    h("div", { class: "karte" },
      h("h2", {}, tr("Existing backups")),
      listenBox),
    h("div", { class: "karte" },
      h("h2", {}, tr("Restore")),
      h("p", { class: "unter" },
        tr("Backups are created automatically every day. Restoring changes your entries, but not your password or signed-in devices. Your phone gets the restored state with the next sync.")),
      h("p", { class: "unter" }, tr("Moving to a new server? Choose a backup file you downloaded before.")),
      h("div", { class: "knopf_reihe" }, feldDatei, dateiKnopf)));
}

/* ==================== Seite: Einstellungen ==================== */

async function zeigeEinstellungen(main, parameter) {
  /* ----- Passwort ändern ----- */
  const pwFehler = h("div", { class: "fehler_box", role: "alert", hidden: true });
  const pwOk = h("div", { class: "ok_box", role: "status", hidden: true });
  const feldAktuell = h("input", { type: "password", autocomplete: "current-password", required: true });
  const feldNeu = h("input", { type: "password", autocomplete: "new-password", required: true });

  const passwordKarte = h("div", { class: "karte" },
    h("h2", {}, tr("Change password")),
    pwFehler,
    pwOk,
    h("form", { onsubmit: async (event) => {
      event.preventDefault();
      pwFehler.hidden = true;
      pwOk.hidden = true;
      try {
        await api("/api/v1/password", { methode: "POST", body: { current: feldAktuell.value, next: feldNeu.value } });
        feldAktuell.value = "";
        feldNeu.value = "";
        leerUndFuell(pwOk, tr("Password changed."));
        pwOk.hidden = false;
      } catch (e) {
        leerUndFuell(pwFehler, e.message);
        pwFehler.hidden = false;
      }
    } },
      feld(tr("Current password"), mitAuge(feldAktuell)),
      feld(tr("New password"), mitAuge(feldNeu), tr("At least 10 characters.")),
      h("button", { class: "btn", type: "submit" }, tr("Change password"))));

  /* ----- Angemeldete Geräte ----- */
  const geraeteBox = h("div", {});

  function geraeteTyp(kind) {
    if (/web/i.test(String(kind))) return tr("Browser");
    if (/android|app/i.test(String(kind))) return "App";
    return String(kind || tr("Device"));
  }

  async function ladeGeraete() {
    const geraete = await api("/api/v1/devices");
    leerUndFuell(geraeteBox,
      !geraete || geraete.length === 0
        ? h("p", { class: "gedaempft" }, tr("No devices found."))
        : h("div", { class: "liste" }, geraete.map((g) =>
            h("div", { class: "liste_zeile" },
              h("div", {},
                h("div", { class: "zeile_haupt" }, g.name || tr("Unnamed"), h("span", { class: "chip" }, geraeteTyp(g.kind))),
                h("div", { class: "zeile_neben" },
                  tr("Created {0} · last used {1}", formatDatum(g.created), g.lastUsed ? formatDateTime(g.lastUsed) : tr("unknown")))),
              h("div", { class: "aktionen" },
                h("button", {
                  class: "btn-gefahr btn-klein",
                  type: "button",
                  "aria-label": tr("Sign out device {0}", g.name || g.deviceId),
                  onclick: async () => {
                    if (!confirm(tr("Really sign out device “{0}”? It will have to sign in again.", g.name || g.deviceId))) return;
                    try {
                      await api(`/api/v1/devices/${encodeURIComponent(g.deviceId)}`, { methode: "DELETE" });
                      // Prüft, ob die eigene Sitzung noch gilt (falls nicht, leitet die API zur Anmeldung).
                      try { await api("/api/v1/session"); } catch { return; }
                      await ladeGeraete();
                    } catch (e) {
                      alert(e.message);
                    }
                  },
                }, tr("Sign out")))))));
  }

  try {
    await ladeGeraete();
  } catch (e) {
    leerUndFuell(geraeteBox, h("p", { class: "gedaempft" }, e.message));
  }

  const geraeteKarte = h("div", { class: "karte" },
    h("h2", {}, tr("Signed-in devices")),
    h("p", { class: "unter" }, tr("Web session and Android app connected to the server. Signed-out devices must sign in again.")),
    geraeteBox);

  /* ----- Arbeitgebername und Erinnerungsdauer ----- */
  const einstellungen = zustand.dataset.einstellungen;
  const feldArbeitgeber = h("input", { type: "text", value: einstellungen.employerName || "" });
  const feldErinnerung = h("input", { type: "number", min: "1", max: "48", step: "1", value: String(einstellungen.reminderHours ?? 9) });
  const settingsFehler = h("div", { class: "fehler_box", role: "alert", hidden: true });

  const settingsKarte = h("div", { class: "karte" },
    h("h2", {}, tr("General")),
    settingsFehler,
    h("form", { onsubmit: async (event) => {
      event.preventDefault();
      settingsFehler.hidden = true;
      const stunden = Number(feldErinnerung.value);
      if (!Number.isInteger(stunden) || stunden < 1) {
        leerUndFuell(settingsFehler, tr("Please enter the reminder duration as a whole number of hours."));
        settingsFehler.hidden = false;
        return;
      }
      try {
        await changeSichern("settings", "global", {
          ...zustand.dataset.einstellungen,
          id: "global",
          employerName: feldArbeitgeber.value.trim(),
          reminderHours: stunden,
        });
        zeigeRoute();
      } catch (e) {
        leerUndFuell(settingsFehler, e.message);
        settingsFehler.hidden = false;
      }
    } },
      h("div", { class: "feld-reihe" },
        feld(tr("Employer name"), feldArbeitgeber, tr("Shown in the PDF monthly report.")),
        feld(tr("Reminder duration (hours)"), feldErinnerung, tr("Reminder in the app when a shift runs longer. Default: 9."))),
      h("button", { class: "btn", type: "submit" }, tr("Save"))));

  const designKarte = h("div", { class: "karte" },
    h("h2", {}, tr("Appearance")),
    h("div", { class: "wahl", role: "group", "aria-label": tr("Appearance") },
      Object.entries(THEMEN).map(([wert, text]) => h("button", {
        type: "button",
        "aria-pressed": String(aktuellesThema() === wert),
        onclick: (e) => {
          setzeThema(wert);
          e.currentTarget.parentElement.querySelectorAll("button").forEach((b) => {
            b.setAttribute("aria-pressed", String(b === e.currentTarget));
          });
        },
      }, tr(text)))),
    h("h3", { class: "unter_titel" }, tr("Color")),
    h("div", { class: "farben", role: "group", "aria-label": tr("Color") },
      Object.entries(FARBEN).map(([wert, f]) => h("button", {
        type: "button",
        class: "farbe",
        "aria-pressed": String(aktuelleFarbe() === wert),
        onclick: (e) => {
          setzeFarbe(wert);
          e.currentTarget.parentElement.querySelectorAll("button").forEach((b) => {
            b.setAttribute("aria-pressed", String(b === e.currentTarget));
          });
        },
      }, h("span", { class: "farbe_punkt", style: `background:${f.werte ? f.werte[0] : "#1E6B3B"}` }), tr(f.name)))),
    h("p", { class: "unter" }, tr("Applies to this browser. In the app, you set the appearance under More → Appearance.")));

  leerUndFuell(main,
    seitenkopf(tr("Settings")),
    regionKarte(tr("Save"), async () => { meldung(tr("Saved.")); zeigeShell(); }),
    planKarte(),
    designKarte,
    passwordKarte,
    geraeteKarte,
    settingsKarte);
}

/* ==================== Start ==================== */

/**
 * Startpunkt: erst prüfen, ob überhaupt schon ein Konto existiert
 * (GET /health → hasUser). Ohne Konto geht es direkt zur
 * Ersteinrichtung, sonst zur Anmeldung.
 */
async function starte() {
  let health;
  await setzeRegion({}, true);
  try {
    health = await api("/api/v1/health");
  } catch {
    leerUndFuell(appRoot,
      h("div", { class: "auth" },
        h("div", { class: "auth-karte" },
          h("div", { class: "auth-logo" }, h("img", { class: "marke", src: "logo.svg", alt: "" }), "Zeiterfassung"),
          h("h1", {}, tr("Server unreachable")),
          h("p", { class: "hint" }, tr("The server isn’t responding right now. Please try again later.")),
          h("button", { class: "btn", type: "button", onclick: () => starte() }, tr("Try again")))));
    return;
  }
  if (!health || health.hasUser === false) {
    zeigeAuth("setup");
  } else {
    await startApp();
  }
  if (health && health.apkAvailable) bieteAppAn();
}

/* ==================== App-Hinweis für Android-Handys ==================== */

const APP_HINWEIS_KEY = "ze_app_hinweis_bis";

/** Läuft die Seite vermutlich auf einem Android-Handy (und nicht schon in der App)? */
function istAndroidHandy() {
  return /Android/i.test(navigator.userAgent) && /Mobile/i.test(navigator.userAgent);
}

/**
 * Bietet auf Android-Handys einmalig an, die App herunterzuladen.
 * „Nicht jetzt“ blendet den Hinweis für 14 Tage aus.
 */
function bieteAppAn() {
  if (!istAndroidHandy()) return;
  try {
    const bis = Number(localStorage.getItem(APP_HINWEIS_KEY) || 0);
    if (Date.now() < bis) return;
  } catch { /* ohne localStorage einfach anzeigen */ }

  const spaeter = () => {
    try { localStorage.setItem(APP_HINWEIS_KEY, String(Date.now() + 14 * 24 * 3600 * 1000)); } catch { /* egal */ }
    dialog.close();
  };
  const schritte = h("ol", { class: "app_hinweis_schritte", hidden: true },
    h("li", {}, tr("Tap the downloaded file “zeiterfassung.apk”.")),
    h("li", {}, tr("Allow your browser to install apps once.")),
    h("li", {}, tr("Open the app and enter this server address:"), " ", h("b", {}, location.origin)));
  const laden = h("a", {
    class: "btn", href: "/download/zeiterfassung.apk", download: "zeiterfassung.apk",
    onclick: () => {
      schritte.hidden = false;
      laden.textContent = tr("Download again");
      try { localStorage.setItem(APP_HINWEIS_KEY, String(Date.now() + 365 * 24 * 3600 * 1000)); } catch { /* egal */ }
    },
  }, tr("Download the app"));
  const dialog = h("dialog", { class: "app_hinweis", "aria-label": tr("App for your phone") },
    h("div", { class: "app_hinweis_kopf" },
      h("img", { class: "marke", src: "logo.svg", alt: "" }),
      h("h2", {}, tr("Prefer the app?"))),
    h("p", { class: "hint" },
      tr("With the app you clock in with one tap, even offline, from the widget or the notification. It syncs with this server automatically.")),
    schritte,
    h("div", { class: "dialog_knoepfe" },
      h("button", { class: "btn-weise", type: "button", onclick: spaeter }, tr("Not now")),
      laden));
  document.body.appendChild(dialog);
  dialog.showModal();
  dialog.addEventListener("close", () => dialog.remove());
}

starte();

/* ==================== Seite: Heute (wie in der App) ==================== */

const MIN_SCHICHT_MS = 60 * 1000;

/** Hinweis unten am Rand, verschwindet nach ein paar Sekunden. */
function meldung(text) {
  document.querySelectorAll(".toast").forEach((t) => t.remove());
  const t = h("div", { class: "toast", role: "status" }, text);
  document.body.appendChild(t);
  setTimeout(() => t.remove(), 4000);
}

function laufendeSchicht() {
  return zustand.dataset.schichten.find((s) => s.end == null) || null;
}

function inPause(s) {
  return (s.breaks || []).some((b) => b.start != null && b.end == null);
}

/** Speichert eine Schicht nach Prüfung; gibt eine Fehlermeldung zurück oder null. */
async function schichtSpeichern(schicht, pruefen = true) {
  if (pruefen) {
    const fehler = pruefSchicht(schicht, zustand.dataset.schichten, Date.now());
    if (fehler) return fehler;
  }
  try {
    await changeSichern("shift", schicht.id, schicht);
    return null;
  } catch (e) {
    return e.message;
  }
}

async function schichtLoeschen(id) {
  try {
    await changeSichern("shift", id, null, true);
    return null;
  } catch (e) {
    return e.message;
  }
}

/**
 * Zerlegt eine Schicht in Abschnitte „von – bis“ (Arbeit und Pause im Wechsel).
 * Jede Grenze merkt sich, was sie ist: Beginn, Pausenbeginn/-ende (mit Index
 * in breaks) oder Ende. bis null heißt: läuft noch.
 */
function abschnitteVon(s) {
  const liste = [];
  let cursor = { art: "start", millis: s.start };
  const pausen = (s.breaks || [])
    .map((b, index) => ({ b, index }))
    .filter((x) => x.b.start != null)
    .sort((a, b) => a.b.start - b.b.start);
  for (const { b, index } of pausen) {
    if (!cursor) break;
    const pStart = { art: "pauseStart", index, millis: b.start };
    liste.push({ schicht: s, pause: false, von: cursor, bis: pStart });
    if (b.end != null) {
      const pEnde = { art: "pauseEnde", index, millis: b.end };
      liste.push({ schicht: s, pause: true, von: pStart, bis: pEnde });
      cursor = pEnde;
    } else {
      liste.push({ schicht: s, pause: true, von: pStart, bis: null });
      cursor = null;
    }
  }
  if (cursor) {
    liste.push({ schicht: s, pause: false, von: cursor, bis: s.end != null ? { art: "ende", millis: s.end } : null });
  }
  return liste;
}

/** Setzt eine Grenze einer Schicht auf einen neuen Zeitpunkt (Kopie). */
function grenzeSetzen(s, grenze, millis) {
  const neu = { ...s, breaks: (s.breaks || []).map((b) => ({ ...b })) };
  if (grenze.art === "start") neu.start = millis;
  else if (grenze.art === "ende") neu.end = millis;
  else if (grenze.art === "pauseStart") neu.breaks[grenze.index].start = millis;
  else neu.breaks[grenze.index].end = millis;
  return neu;
}

/** Uhrzeit "HH:MM" auf denselben Tag wie alterZeitpunkt legen. */
function selberTag(alterZeitpunkt, hhmm) {
  const [hh, mm] = hhmm.split(":").map(Number);
  const d = new Date(alterZeitpunkt);
  d.setHours(hh, mm, 0, 0);
  return d.getTime();
}

function uhrzeitWert(millis) {
  const d = new Date(millis);
  return `${pad2(d.getHours())}:${pad2(d.getMinutes())}`;
}

/** Löscht einen Arbeitsabschnitt wie in der App (deleteWorkSegment). */
async function arbeitsabschnittLoeschen(a) {
  const s = a.schicht;
  const von = a.von.art;
  const bis = a.bis ? a.bis.art : null;
  let neu;
  if (von === "start" && (bis === "ende" || bis == null)) return schichtLoeschen(s.id);
  if (von === "start" && bis === "pauseStart") {
    const b = s.breaks[a.bis.index];
    if (b.end == null) return tr("The break is still running. Either continue working or delete the break.");
    neu = { ...s, start: b.end, breaks: s.breaks.filter((_, j) => j !== a.bis.index) };
  } else if (von === "pauseEnde" && (bis === "ende" || bis == null)) {
    neu = { ...s, end: s.breaks[a.von.index].start, breaks: s.breaks.filter((_, j) => j !== a.von.index) };
  } else if (von === "pauseEnde" && bis === "pauseStart") {
    const i = a.von.index;
    const k = a.bis.index;
    neu = {
      ...s,
      breaks: s.breaks
        .map((b, j) => (j === i ? { ...b, end: s.breaks[k].end } : b))
        .filter((_, j) => j !== k),
    };
  } else {
    return tr("This segment cannot be deleted.");
  }
  if (neu.end != null && neu.end - neu.start < MIN_SCHICHT_MS) return schichtLoeschen(s.id);
  neu.editedAt = Date.now();
  return schichtSpeichern(neu);
}

function abschnittDialog(a) {
  const fehlerBox = h("div", { class: "fehler_box", role: "alert", hidden: true });
  const feldVon = h("input", { type: "time", value: uhrzeitWert(a.von.millis), required: true });
  const feldBis = a.bis ? h("input", { type: "time", value: uhrzeitWert(a.bis.millis), required: true }) : null;
  const zeige = (text) => { leerUndFuell(fehlerBox, text); fehlerBox.hidden = false; };

  const dialog = h("dialog", { "aria-label": a.pause ? tr("Edit break") : tr("Edit working time") },
    h("h2", {}, a.pause ? tr("Edit break") : tr("Edit working time")),
    fehlerBox,
    h("form", { onsubmit: async (event) => {
      event.preventDefault();
      let neu = { ...a.schicht, breaks: (a.schicht.breaks || []).map((b) => ({ ...b })) };
      let geaendert = false;
      const vonNeu = selberTag(a.von.millis, feldVon.value);
      if (vonNeu !== a.von.millis) { neu = grenzeSetzen(neu, a.von, vonNeu); geaendert = true; }
      if (a.bis && feldBis) {
        const bisNeu = selberTag(a.bis.millis, feldBis.value);
        if (bisNeu !== a.bis.millis) { neu = grenzeSetzen(neu, a.bis, bisNeu); geaendert = true; }
      }
      if (!geaendert) { dialog.close(); return; }
      neu.editedAt = Date.now();
      const fehler = await schichtSpeichern(neu);
      if (fehler) { zeige(fehler); return; }
      dialog.close();
      meldung(tr("Time changed."));
      zeigeRoute();
    } },
      h("div", { class: "zeit_paar" },
        feld(tr("from"), feldVon),
        feldBis ? feld(tr("to"), feldBis) : h("p", { class: "gedaempft" }, tr("Still running. The end is set the next time you clock."))),
      h("p", { class: "gedaempft" }, tr("The change is logged and shown as “changed on …” with the shift.")),
      h("button", {
        type: "button",
        class: "link_gefahr",
        onclick: async () => {
          const frage = a.pause
            ? tr("Delete the break? The time will then count as work.")
            : tr("Delete working time {0} – {1}? It won’t count afterwards.", formatZeit(a.von.millis), a.bis ? formatZeit(a.bis.millis) : "jetzt");
          if (!confirm(frage)) return;
          let fehler;
          if (a.pause) {
            const neu = { ...a.schicht, breaks: a.schicht.breaks.filter((_, j) => j !== a.von.index), editedAt: Date.now() };
            fehler = await schichtSpeichern(neu, false);
          } else {
            fehler = await arbeitsabschnittLoeschen(a);
          }
          if (fehler) { zeige(fehler); return; }
          dialog.close();
          meldung(a.pause ? tr("Break deleted.") : tr("Segment deleted."));
          zeigeRoute();
        },
      }, a.pause ? "🗑 " + tr("Delete this break") : "🗑 " + tr("Delete this working time")),
      h("div", { class: "dialog_knoepfe" },
        h("button", { type: "button", class: "btn btn-weise", onclick: () => dialog.close() }, tr("Cancel")),
        h("button", { type: "submit", class: "btn" }, tr("Save")))));

  document.body.appendChild(dialog);
  dialog.showModal();
  dialog.addEventListener("close", () => dialog.remove());
}

async function zeigeHeute(main) {
  try { await neuLaden(); } catch { /* zeigt den letzten Stand */ }
  const jetzt = Date.now();
  const laufend = laufendeSchicht();
  const heute = heuteIso();

  /* ----- Stempelkarte ----- */
  let karte;
  if (!laufend) {
    karte = h("section", { class: "stempel", "aria-label": tr("Time clock") },
      h("p", { class: "stempel_datum" }, new Date().toLocaleDateString(gebiet(), { weekday: "long", day: "numeric", month: "long" })),
      h("p", { class: "stempel_frage" }, tr("Ready for the shift?")),
      h("button", { type: "button", class: "btn", onclick: async () => {
        const neu = { id: uuid(), start: Date.now(), end: null, breaks: [], note: "", origin: "LIVE", editedAt: null };
        const fehler = await schichtSpeichern(neu);
        if (fehler) meldung(fehler);
        zeigeRoute();
      } }, "▶ " + tr("Clock in")));
  } else {
    const pause = inPause(laufend);
    const uhr = h("p", { class: "uhr_gross" });
    const stelle = () => {
      const ms = arbitMillis(laufend, Date.now());
      leerUndFuell(uhr, `${Math.floor(ms / 3600000)}:${pad2(Math.floor(ms / 60000) % 60)}`,
        h("small", {}, `:${pad2(Math.floor(ms / 1000) % 60)}`));
    };
    stelle();
    zustand.ticker = setInterval(stelle, 1000);
    const pt = pausenText(laufend);
    karte = h("section", { class: `stempel${pause ? " pause" : ""}`, "aria-label": tr("Running shift") },
      h("div", { class: "stempel_kopf" },
        h("span", { class: "pille" }, pause ? tr("Break running") : tr("Shift running")),
        h("button", { type: "button", class: "icon_knopf", title: tr("Discard running shift"), "aria-label": tr("Discard running shift"),
          onclick: async () => {
            if (!confirm(tr("Discard the running shift since {0}? It will not count.", formatZeit(laufend.start)))) return;
            const fehler = await schichtLoeschen(laufend.id);
            meldung(fehler || tr("Shift discarded."));
            zeigeRoute();
          } }, "🗑")),
      uhr,
      h("p", { class: "stempel_seit" }, tr("since {0}", formatZeit(laufend.start)) + (pt ? " · " + tr("Break {0}", pt) : "")),
      h("div", { class: "stempel_knoepfe" },
        h("button", { type: "button", class: "btn btn-weise", onclick: async () => {
          const jetztMs = Date.now();
          const breaks = (laufend.breaks || []).map((b) => ({ ...b }));
          const offen = breaks.find((b) => b.start != null && b.end == null);
          if (offen) offen.end = jetztMs; else breaks.push({ start: jetztMs });
          const fehler = await schichtSpeichern({ ...laufend, breaks }, false);
          if (fehler) meldung(fehler);
          zeigeRoute();
        } }, pause ? "▶ " + tr("Continue") : "⏸ " + tr("Break")),
        h("button", { type: "button", class: "btn", onclick: async () => {
          const jetztMs = Date.now();
          if (jetztMs - laufend.start < MIN_SCHICHT_MS) {
            meldung(tr("A shift must last at least 1 minute. To discard it, use the trash can at the top right."));
            return;
          }
          const breaks = (laufend.breaks || []).map((b) => (b.start != null && b.end == null ? { ...b, end: jetztMs } : b));
          const fehler = await schichtSpeichern(mitAutoPause({ ...laufend, end: jetztMs, breaks }), false);
          if (fehler) meldung(fehler);
          zeigeRoute();
        } }, "■ " + tr("Clock out"))));
  }

  /* ----- Abschnitte von heute ----- */
  const schichten = zustand.dataset.schichten
    .filter((s) => s.end == null || isoVonMillis(s.start) === heute || isoVonMillis(s.end) === heute)
    .sort((a, b) => a.start - b.start);
  const abschnitte = schichten.flatMap(abschnitteVon);
  const gearbeitet = schichten.reduce((sum, s) => sum + arbitMinuten(s, jetzt), 0);
  const ohneUhrzeit = schichten.reduce((sum, s) => sum + (s.breaks || []).reduce((x, b) => x + (b.minutes || 0), 0), 0);
  const automatisch = schichten.length > 0 && schichten.every((s) => (s.breaks || []).every((b) => b.minutes == null || b.auto));
  const abwesenheitenHeute = zustand.dataset.abwesenheiten.filter((a) => a.date === heute);
  const einst = zustand.dataset.einstellungen;
  const kommtAutomatisch = laufend && (laufend.breaks || []).length === 0 && (einst.autoBreakMinutes || 0) > 0;

  const liste = h("section", { class: "karte", "aria-label": tr("Today") },
    h("div", { class: "karte_kopf" },
      h("h2", {}, tr("Today")),
      abschnitte.length ? h("span", { class: "gedaempft tnum" }, tr("{0} h worked", hm(gearbeitet))) : null),
    abwesenheitenHeute.length ? h("div", { class: "liste" }, abwesenheitenHeute.map((a) => abwesenheitZeile(a))) : null,
    abschnitte.length === 0 && abwesenheitenHeute.length === 0
      ? h("p", { class: "gedaempft" }, tr("Nothing recorded yet. Every segment appears here with its start and end."))
      : h("div", { class: "abschnitte" }, abschnitte.map((a) => {
          const dauer = Math.max(0, ((a.bis ? a.bis.millis : jetzt) - a.von.millis)) / 60000;
          return h("button", { type: "button", class: `abschnitt${a.pause ? " pause" : ""}`, onclick: () => abschnittDialog(a) },
            h("span", { class: "strich", "aria-hidden": "true" }),
            h("span", { class: "zeiten" },
              h("b", {}, `${formatZeit(a.von.millis)} – ${a.bis ? formatZeit(a.bis.millis) : tr("running")}`),
              h("span", {}, a.pause ? tr("Break") : tr("Work"))),
            h("span", { class: "dauer" }, `${hm(Math.floor(dauer))} h`));
        })),
    ohneUhrzeit > 0 ? h("p", { class: "gedaempft" }, automatisch
      ? tr("Plus {0} min break, deducted automatically", ohneUhrzeit)
      : tr("Plus {0} min break without a time", ohneUhrzeit)) : null,
    kommtAutomatisch ? h("p", { class: "gedaempft" },
      (einst.autoBreakAfterMinutes || 0) > 0
        ? tr("Without a clocked break, {0} min are deducted when you clock out (for shifts of {1} h or more).", einst.autoBreakMinutes, hm(einst.autoBreakAfterMinutes))
        : tr("Without a clocked break, {0} min are deducted when you clock out.", einst.autoBreakMinutes)) : null,
    h("p", { class: "unter" }, tr("Tap a segment to change its times or delete it.")));

  const plan = !laufend ? vergesseneSchicht(jetzt) : null;
  const vergessen = plan && localStorage.getItem("ze-vergessen-weg") !== heute ? vergessenKarte(plan) : null;
  leerUndFuell(main, seitenkopf(tr("Today")),
    h("div", { class: "spalten" }, h("div", {}, vergessen, karte, liste), monatsKarte()));
}

/* ==================== Arbeitsplan, automatische Pause, Krank/Urlaub ==================== */


/** "08:00" → [8, 0] oder null. */
function hhmm(t) {
  const m = /^(\d{1,2}):(\d{2})$/.exec(String(t || "").trim());
  if (!m) return null;
  const [hh, mm] = [Number(m[1]), Number(m[2])];
  return hh <= 23 && mm <= 59 ? [hh, mm] : null;
}

/** Plan für ein ISO-Datum: { tag, start, end, von, bis } (Millis) oder null. */
function planFuer(einst, iso) {
  const [j, mo, t] = iso.split("-").map(Number);
  const wochentag = ((new Date(j, mo - 1, t).getDay() + 6) % 7) + 1; // 1 = Montag
  const wd = (einst.schedule || []).find((d) => d.day === wochentag && hhmm(d.start) && hhmm(d.end));
  if (!wd) return null;
  const von = epochVonFeldern(iso, wd.start);
  let bis = epochVonFeldern(iso, wd.end);
  if (bis <= von) bis += 24 * 60 * 60 * 1000;
  return { ...wd, von, bis };
}

/** Länge der automatischen Pause für eine Schicht mit bruttoMin Minuten (wie Calculator.autoBreakFor). */
function autoPause(einst, bruttoMin) {
  const b = einst.autoBreakMinutes || 0;
  if (b <= 0) return 0;
  return bruttoMin >= Math.max(einst.autoBreakAfterMinutes || 0, b + 1) ? b : 0;
}

/** Hängt die automatische Pause an eine beendete Schicht ohne gestempelte Pause. */
function mitAutoPause(s) {
  if (s.end == null || (s.breaks || []).length > 0) return s;
  const min = autoPause(zustand.dataset.einstellungen, Math.floor((s.end - s.start) / 60000));
  return min > 0 ? { ...s, breaks: [{ minutes: min, auto: true }] } : s;
}

function planMinuten(einst, iso) {
  const p = planFuer(einst, iso);
  if (!p) return 0;
  const brutto = Math.floor((p.bis - p.von) / 60000);
  return brutto - autoPause(einst, brutto);
}

/** Plan von heute, wenn er seit 15 Minuten läuft und weder Schicht noch Krank/Urlaub erfasst ist. */
function vergesseneSchicht(jetzt) {
  const heute = heuteIso();
  const plan = planFuer(zustand.dataset.einstellungen, heute);
  if (!plan || jetzt < plan.von + 15 * 60000) return null;
  const hatSchicht = zustand.dataset.schichten.some((s) =>
    isoVonMillis(s.start) === heute || ((s.end ?? jetzt) > plan.von && s.start < jetzt));
  if (hatSchicht) return null;
  if (zustand.dataset.abwesenheiten.some((a) => a.date === heute) || region.feiertage.has(heute)) return null;
  return plan;
}

function vergessenKarte(plan) {
  return h("section", { class: "karte karte-gelb vergessen", "aria-label": tr("Forgot to clock in") },
    h("h2", {}, tr("Forgot to clock in?")),
    h("p", {}, tr("According to your schedule you work {0}–{1} today, but nothing has been recorded yet.", uhrzeit(plan.start), uhrzeit(plan.end))),
    h("div", { class: "knopf_reihe" },
      h("button", { type: "button", class: "btn", onclick: async () => {
        const jetzt = Date.now();
        if (laufendeSchicht()) { meldung(tr("A shift is already running.")); return; }
        const s = mitAutoPause({
          id: uuid(), start: plan.von, end: jetzt >= plan.bis ? plan.bis : null, breaks: [],
          note: tr("Usual hours from the work schedule"), origin: "MANUAL", editedAt: null,
        });
        const fehler = await schichtSpeichern(s);
        meldung(fehler || tr("Usual hours recorded."));
        zeigeRoute();
      } }, tr("Record usual hours {0}–{1}", uhrzeit(plan.start), uhrzeit(plan.end))),
      h("button", { type: "button", class: "btn btn-weise", onclick: () => abwesenheitDialog(heuteIso(), "SICK") }, tr("Sick")),
      h("button", { type: "button", class: "btn btn-weise", onclick: () => abwesenheitDialog(heuteIso(), "VACATION") }, tr("Vacation")),
      h("button", { type: "button", class: "btn-weise btn-klein", onclick: () => {
        localStorage.setItem("ze-vergessen-weg", heuteIso());
        zeigeRoute();
      } }, tr("I did not work today"))));
}

/** Name einer Abwesenheit. */
function abwesenheitName(art) {
  return art === "SICK" ? tr("Sick") : art === "HOLIDAY" ? tr("Public holiday") : tr("Vacation");
}

function abwesenheitZeile(a) {
  return h("div", { class: "liste_zeile" },
    h("div", {},
      h("div", { class: "zeile_haupt" }, `${abwesenheitName(a.kind)} · ${hm(a.minutes)} h`,
        h("span", { class: "chip gelb" }, tr("paid"))),
      a.note ? h("div", { class: "zeile_neben" }, a.note) : null),
    h("div", { class: "aktionen" },
      h("button", {
        class: "btn-gefahr btn-klein", type: "button",
        "aria-label": tr("Delete {0} on {1}", abwesenheitName(a.kind), isoDatum(a.date)),
        onclick: async () => {
          if (!confirm(tr("Delete {0} on {1}?", abwesenheitName(a.kind), isoDatum(a.date)))) return;
          try {
            await changeSichern("absence", a.id, null, true);
            zeigeRoute();
          } catch (e) { alert(e.message); }
        },
      }, tr("Delete"))));
}

/**
 * Krank, Urlaub oder Feiertag für einen Tag oder Zeitraum. Ein einzelner Tag gilt immer,
 * bei mehreren Tagen nur Arbeitstage laut Plan (ohne Plan: Montag bis Samstag).
 * Stunden leer = laut Arbeitsplan. Wie AppController.addAbsences in der App.
 */
function abwesenheitDialog(startIso, startArt) {
  const fehlerBox = h("div", { class: "fehler_box", role: "alert", hidden: true });
  const einst = zustand.dataset.einstellungen;
  const hatPlan = (einst.schedule || []).length > 0;
  const art = h("select", {},
    h("option", { value: "SICK", selected: startArt === "SICK" }, tr("Sick")),
    h("option", { value: "VACATION", selected: startArt !== "SICK" }, tr("Vacation")),
    h("option", { value: "HOLIDAY" }, tr("Public holiday")));
  const feldVon = h("input", { type: "date", required: true, value: startIso });
  const feldBis = h("input", { type: "date", required: true, value: startIso });
  feldVon.addEventListener("change", () => { if (feldBis.value < feldVon.value) feldBis.value = feldVon.value; });
  const feldStunden = h("input", { type: "text", inputmode: "decimal", placeholder: hatPlan ? tr("empty = per work schedule") : tr("e.g. 6 or 6:30") });
  const feldNotiz = h("input", { type: "text", placeholder: "optional" });

  const dialog = h("dialog", { "aria-label": tr("Sick, vacation or holiday") },
    h("h2", {}, tr("Sick, vacation or holiday")),
    fehlerBox,
    h("form", {},
      h("div", { class: "feld-reihe" }, feld(tr("Type"), art), feld(tr("From"), feldVon), feld(tr("To"), feldBis)),
      h("div", { class: "feld-reihe" },
        feld(tr("Hours per day"), feldStunden, tr("Counts as worked time, since illness, vacation and public holidays are paid.")),
        feld(tr("Note"), feldNotiz)),
      h("div", { class: "dialog_knoepfe" },
        h("button", { class: "btn-weise", type: "button", onclick: () => dialog.close() }, tr("Cancel")),
        h("button", { class: "btn", type: "submit" }, tr("Add")))));

  const zeigeFehler_ = (t) => { leerUndFuell(fehlerBox, t); fehlerBox.hidden = false; };
  dialog.addEventListener("submit", async (event) => {
    event.preventDefault();
    const von = feldVon.value;
    const bis = feldBis.value || von;
    if (!von) return zeigeFehler_(tr("Please specify a date."));
    if (bis < von) return zeigeFehler_(tr("The end is before the start."));
    let proTag = null;
    if (feldStunden.value.trim()) {
      proTag = parseStunden(feldStunden.value);
      if (proTag == null || proTag < 0) return zeigeFehler_(tr("Please enter hours per day in the format 6 or 6:30."));
    }
    const tage = [];
    for (let d = new Date(von + "T12:00"); isoVonMillis(d.getTime()) <= bis; d.setDate(d.getDate() + 1)) {
      tage.push(isoVonMillis(d.getTime()));
      if (tage.length > 367) return zeigeFehler_(tr("At most one year at a time."));
    }
    const gewaehlt = tage.length === 1 ? tage : tage.filter((iso) => hatPlan
      ? planFuer(einst, iso) != null
      : new Date(iso + "T12:00").getDay() !== 0);
    if (gewaehlt.length === 0) return zeigeFehler_(tr("According to the work schedule, there is no working day in this period."));
    try {
      for (const iso of gewaehlt) {
        const minuten = proTag ?? (planMinuten(einst, iso) || null);
        if (minuten == null) return zeigeFehler_(tr("There is no work schedule for {0}. Please enter hours per day.", isoDatum(iso)));
        for (const alt of zustand.dataset.abwesenheiten.filter((a) => a.date === iso)) {
          await changeSichern("absence", alt.id, null, true);
        }
        const id = uuid();
        await changeSichern("absence", id, { id, date: iso, kind: art.value, minutes: minuten, note: feldNotiz.value.trim() });
      }
      dialog.close();
      meldung(art.value === "SICK" ? tr("Sick day recorded.") : art.value === "HOLIDAY" ? tr("Public holiday recorded.") : tr("Vacation recorded."));
      zeigeRoute();
    } catch (e) {
      zeigeFehler_(e.message);
    }
  });

  document.body.appendChild(dialog);
  dialog.showModal();
  dialog.addEventListener("close", () => dialog.remove());
}

/** Einstellungen: normale Arbeitszeiten je Wochentag und automatische Pause. */
function planKarte(danach = zeigeRoute) {
  const einst = zustand.dataset.einstellungen;
  const fehlerBox = h("div", { class: "fehler_box", role: "alert", hidden: true });
  const zeilen = wochenfolge().map((tag, i) => {
    const name = wochentagName(tag);
    const wd = (einst.schedule || []).find((d) => d.day === tag);
    const aktiv = h("input", { type: "checkbox", checked: !!wd, "aria-label": name });
    const von = h("input", { type: "time", value: wd ? wd.start : "", "aria-label": `${name}: ${tr("from")}` });
    const bis = h("input", { type: "time", value: wd ? wd.end : "", "aria-label": `${name}: ${tr("to")}` });
    const zeiten = h("span", { class: "plan_zeiten" }, von, h("span", { class: "pause_strich" }, tr("to")), bis);
    const sichtbar = () => { zeiten.hidden = !aktiv.checked; };
    aktiv.addEventListener("change", () => {
      if (aktiv.checked && !von.value) {
        const vorlage = zeilenDaten.slice(0, i).reverse().find((z) => z.aktiv.checked && z.von.value);
        von.value = vorlage ? vorlage.von.value : "08:00";
        bis.value = vorlage ? vorlage.bis.value : "16:30";
      }
      sichtbar();
    });
    sichtbar();
    const z = { tag, aktiv, von, bis };
    z.el = h("div", { class: "plan_zeile" }, h("label", { class: "plan_tag" }, aktiv, name), zeiten);
    return z;
  });
  const zeilenDaten = zeilen;
  const feldPause = h("input", { type: "number", min: "0", max: "240", step: "5", placeholder: tr("empty = off"),
    value: einst.autoBreakMinutes ? String(einst.autoBreakMinutes) : "" });
  const feldAb = h("input", { type: "text", inputmode: "decimal", placeholder: tr("empty = always"),
    value: einst.autoBreakAfterMinutes ? hm(einst.autoBreakAfterMinutes) : "" });
  const feldNachfragen = h("input", { type: "checkbox", checked: einst.missedShiftReminder !== false });

  return h("div", { class: "karte" },
    h("h2", {}, tr("Working times & break")),
    h("p", { class: "unter" }, tr("When you usually work. If you have not clocked in 15 minutes after the start, the app and the web interface ask.")),
    fehlerBox,
    h("form", { onsubmit: async (event) => {
      event.preventDefault();
      fehlerBox.hidden = true;
      const fehler = (t) => { leerUndFuell(fehlerBox, t); fehlerBox.hidden = false; };
      const schedule = [];
      for (const z of zeilen) {
        if (!z.aktiv.checked) continue;
        if (!hhmm(z.von.value) || !hhmm(z.bis.value)) return fehler(tr("{0}: please specify start and end.", wochentagName(z.tag)));
        if (z.von.value === z.bis.value) return fehler(tr("{0}: start and end are the same.", wochentagName(z.tag)));
        schedule.push({ day: z.tag, start: z.von.value, end: z.bis.value });
      }
      const pause = feldPause.value.trim() ? Number(feldPause.value) : 0;
      if (!Number.isInteger(pause) || pause < 0 || pause > 240) return fehler(tr("The automatic break must be between 0 and 240 minutes."));
      const ab = feldAb.value.trim() ? parseStunden(feldAb.value) : 0;
      if (ab == null || ab < 0 || ab > 24 * 60) return fehler(tr("Please enter “From shift length” in hours, e.g. 6."));
      try {
        await changeSichern("settings", "global", {
          ...zustand.dataset.einstellungen,
          id: "global",
          schedule,
          autoBreakMinutes: pause,
          autoBreakAfterMinutes: ab,
          missedShiftReminder: feldNachfragen.checked,
        });
        meldung(tr("Work schedule saved."));
        danach();
      } catch (e) {
        fehler(e.message);
      }
    } },
      h("div", { class: "plan" }, zeilen.map((z) => z.el)),
      h("div", { class: "feld-reihe" },
        feld(tr("Automatic break (minutes)"), feldPause, tr("Deducted if no break was clocked.")),
        feld(tr("Only from shift length (hours)"), feldAb, pausenRegelText())),
      h("div", {}, h("label", { class: "plan_tag" }, feldNachfragen, tr("Ask if I have not clocked in on a scheduled day"))),
      h("div", { class: "knopf_reihe" }, h("button", { class: "btn", type: "submit" }, tr("Save")))));
}
