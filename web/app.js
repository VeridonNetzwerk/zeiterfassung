"use strict";

/* =====================================================================
   Zeiterfassung – Webinterface (Vanilla-SPA, ohne Build-Step)
   Nutzt dieselbe REST-API wie die Android-App: Sitzungs-Cookie
   (credentials: "same-origin") plus X-CSRF-Token bei ändernden Anfragen.
   ===================================================================== */

const appRoot = document.getElementById("app");

/* ==================== Design: hell, dunkel oder wie das System ==================== */

const THEMEN = { system: "Wie System", light: "Hell", dark: "Dunkel" };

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
  gruen: { name: "Grün", werte: null },
  petrol: { name: "Petrol", werte: ["#00686D", "#C3EBEC", "#7FD3D6", "#0B4F53"] },
  blau: { name: "Blau", werte: ["#1F5CA6", "#D5E3F8", "#9EC3F3", "#1C4372"] },
  lila: { name: "Lila", werte: ["#6747A6", "#E5DBF8", "#CBB7F5", "#47317C"] },
  beere: { name: "Beere", werte: ["#A42F57", "#F8D8E2", "#F3A8C0", "#762342"] },
  orange: { name: "Orange", werte: ["#9C4E0B", "#FBDFC6", "#F4B37C", "#6B380C"] },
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

/* ==================== Deutsche Formatierung (1:1 nach shared/Format.kt) ==================== */

const MONATE_DE = ["Januar", "Februar", "März", "April", "Mai", "Juni",
  "Juli", "August", "September", "Oktober", "November", "Dezember"];
const MONATE_KURZ = ["Jan", "Feb", "Mär", "Apr", "Mai", "Jun",
  "Jul", "Aug", "Sep", "Okt", "Nov", "Dez"];
const WOCHENTAGE = ["Mo", "Di", "Mi", "Do", "Fr", "Sa", "So"];
// Index nach Date.getDay(): 0 = Sonntag
const WOCHENTAGE_TAG = ["So", "Mo", "Di", "Mi", "Do", "Fr", "Sa"];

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

/** 49700 → "497,00 €"; Tausender mit Punkt wie Locale.GERMANY (Format.euro). */
function euro(cents) {
  const a = Math.abs(cents);
  const ganze = String(Math.floor(a / 100)).replace(/\B(?=(\d{3})+(?!\d))/g, ".");
  return (cents < 0 ? "−" : "") + ganze + "," + pad2(a % 100) + " €";
}

/** Betrag ohne Tausender für Eingabefelder: 123456 → "1234,56". */
function euroEingabe(cents) {
  const a = Math.abs(cents);
  return (cents < 0 ? "−" : "") + String(Math.floor(a / 100)) + "," + pad2(a % 100);
}

/** "14,20" / "14.20" / "14 €" → 1420; null bei ungültiger Eingabe (Format.parseEuro). */
function parseEuro(eingabe) {
  let t = String(eingabe).trim().replace(/€/g, "").replace(/ /g, "").replace(/\./g, ",");
  if (!t) return null;
  const teile = t.split(",");
  if (teile.length > 2) return null;
  const whole = teile[0] === "" ? "0" : teile[0];
  const ganze = Number(whole);
  if (!Number.isFinite(ganze) || !Number.isInteger(ganze)) return null;
  let frac = 0;
  if (teile.length === 2) {
    const f = (teile[1] + "00").slice(0, 2);
    if (!/^\d{2}$/.test(f)) return null;
    frac = Number(f);
  }
  return ganze * 100 + frac;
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
  const d = new Date(millis);
  return `${pad2(d.getDate())}.${pad2(d.getMonth() + 1)}.${d.getFullYear()}`;
}

function formatZeit(millis) {
  const d = new Date(millis);
  return `${pad2(d.getHours())}:${pad2(d.getMinutes())}`;
}

function formatDateTime(millis) {
  return `${formatDatum(millis)} ${formatZeit(millis)}`;
}

/** Bytes lesbar machen, deutsch, z. B. „1,2 MB”. */
function formatBytes(bytes) {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1).replace(".", ",")} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(1).replace(".", ",")} MB`;
}

/** "2026-11" → "November 2026". */
function monthName(ym) {
  const [j, m] = ym.split("-");
  return `${MONATE_DE[Number(m) - 1]} ${j}`;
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
    einstellungen: hole("settings")[0] || { id: "global", employerName: "Arbeitgeber", reminderHours: 9 },
    abwesenheiten: hole("absence").sort((a, b) => String(a.date).localeCompare(String(b.date))),
  };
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
async function api(pfad, { methode = "GET", body = null } = {}) {
  const init = { method: methode, credentials: "same-origin" };
  if (methode !== "GET") {
    // Jede ändernde Anfrage bekommt den CSRF-Header, auch ohne Body.
    init.headers = {};
    if (zustand.session) init.headers["X-CSRF-Token"] = zustand.session.csrf;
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
    throw new ApiError(0, "Server ist nicht erreichbar.");
  }
  setOnline(true);
  // Sitzung abgelaufen oder Gerät widerrufen → zurück zur Anmeldung.
  if (res.status === 401 && zustand.session) {
    zustand.session = null;
    zeigeAuth("login");
    throw new ApiError(401, "Sitzung abgelaufen. Bitte neu anmelden.");
  }
  if (res.status === 204) return null;
  const text = await res.text();
  let daten = null;
  if (text) {
    try { daten = JSON.parse(text); } catch { daten = null; }
  }
  if (!res.ok) {
    const meldung = daten && typeof daten.error === "string" ? daten.error : `Anfrage fehlgeschlagen (${res.status}).`;
    throw new ApiError(res.status, meldung);
  }
  return daten;
}

/* ==================== Sync ==================== */

/** Holt alle Datensätze (einfach und korrekt: immer von vorn). */
async function neuLaden() {
  const antwort = await api("/api/v1/sync?since=0");
  datasetAusRecords(antwort.changes || []);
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
    if (b.minutes != null) return `${b.minutes} min${b.auto ? " (automatisch)" : ""}`;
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
  if (schicht.end != null && schicht.end <= schicht.start) return "Das Ende liegt vor dem Beginn.";
  if (schicht.end != null && schicht.end - schicht.start > 24 * 60 * 60 * 1000) {
    return "Eine Schicht kann höchstens 24 Stunden dauern.";
  }
  if (schicht.end != null && schicht.end - schicht.start < 60000) return "Eine Schicht muss mindestens 1 Minute dauern.";
  if (schicht.start > jetzt + 60000) return "Die Schicht beginnt in der Zukunft.";
  const gesamt = (schicht.end ?? jetzt) - schicht.start;
  if (pauseMillis(schicht, jetzt) > gesamt) return "Die Pausen sind länger als die Schicht.";
  const mitZeit = (schicht.breaks || []).filter((b) => b.start != null).sort((a, b) => a.start - b.start);
  for (const b of mitZeit) {
    if (b.end != null && b.end <= b.start) return `Eine Pause endet vor ihrem Beginn (${formatZeit(b.start)}).`;
    if (b.start < schicht.start || (b.end ?? b.start) > (schicht.end ?? jetzt)) {
      return `Die Pause um ${formatZeit(b.start)} liegt nicht innerhalb der Schicht.`;
    }
  }
  for (let i = 1; i < mitZeit.length; i++) {
    if ((mitZeit[i - 1].end ?? jetzt) > mitZeit[i].start) return `Pausen überschneiden sich (${formatZeit(mitZeit[i].start)}).`;
  }
  const rest = andere.filter((o) => o.id !== schicht.id);
  if (schicht.end == null && rest.some((o) => o.end == null)) return "Es läuft schon eine Schicht.";
  const sEnde = schicht.end ?? jetzt;
  const kollision = rest.find((o) => schicht.start < (o.end ?? jetzt) && o.start < sEnde);
  if (kollision) return `Überschneidet sich mit der Schicht am ${formatDateTime(kollision.start)}.`;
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
    h("button", { class: "pfeil", type: "button", "aria-label": "Zurück", onclick: onZurueck }, "‹"),
    h("span", { class: "titel" }, titel),
    h("button", { class: "pfeil", type: "button", "aria-label": "Weiter", onclick: onWeiter }, "›"));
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
  const knopf = h("button", { class: "btn", type: "submit" }, istSetup ? "Konto einrichten" : "Anmelden");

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
      if (e.status === 401 && !istSetup) leerUndFuell(fehlerBox, "Benutzername oder Passwort ist falsch.");
      else leerUndFuell(fehlerBox, e.message || "Anmeldung fehlgeschlagen.");
      fehlerBox.hidden = false;
      knopf.disabled = false;
    }
  } },
    feld("Benutzername", feldBenutzer),
    feld("Passwort", feldPasswort, istSetup ? "Mindestens 10 Zeichen." : null),
    fehlerBox,
    knopf);

  leerUndFuell(appRoot,
    h("div", { class: "auth" },
      h("div", { class: "auth-karte" },
        h("div", { class: "auth-logo" }, h("img", { class: "marke", src: "logo.svg", alt: "" }), "Zeiterfassung"),
        h("h1", {}, istSetup ? "Ersteinrichtung" : "Anmelden"),
        h("p", { class: "hint" }, istSetup
          ? "Lege das einzige Konto dieser Instanz an. Benutzername und Passwort, das Passwort mindestens 10 Zeichen."
          : "Melde dich mit deinem Konto an."),
        formular)));
}

/* ==================== App-Gerüst ==================== */

const NAVIGATION = [
  { seite: "heute", titel: "Heute" },
  { seite: "uebersicht", titel: "Übersicht" },
  { seite: "kalender", titel: "Kalender" },
  { seite: "monate", titel: "Monate" },
  { seite: "konto", titel: "Überstundenkonto" },
  { seite: "regeln", titel: "Lohn & Regeln" },
  { seite: "export", titel: "Export" },
  { seite: "backups", titel: "Backups" },
  { seite: "einstellungen", titel: "Einstellungen" },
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
    leerUndFuell(el, h("span", { class: "punkt", "aria-hidden": "true" }), "Alle Daten auf dem Server");
  }
}

function setOnline(ok) {
  zustand.online = ok;
  if (!ok) aktualisiereStatus("Server antwortet nicht – Änderungen warten.");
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
  zeigeShell();
}

/** Das Gerüst: links das Menü, rechts der Inhalt, oben der Statushinweis. */
function zeigeShell() {
  const nav = h("nav", { "aria-label": "Hauptnavigation" },
    NAVIGATION.map((eintrag) => h("a", {
      href: `#${eintrag.seite}`,
      dataset: { seite: eintrag.seite },
    }, eintrag.titel)));

  const abmelden = h("button", {
    class: "btn-weise btn-klein",
    type: "button",
    "aria-label": "Abmelden",
    onclick: async () => {
      try { await api("/api/v1/logout", { methode: "POST" }); } catch { /* egal: lokal abmelden */ }
      zustand.session = null;
      zeigeAuth("login");
    },
  }, "Abmelden");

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
    seitenkopf("Übersicht", umnavigator(String(zustand.anfrageJahr),
      () => { location.hash = `#uebersicht?jahr=${zustand.anfrageJahr - 1}`; },
      () => { location.hash = `#uebersicht?jahr=${zustand.anfrageJahr + 1}`; })),
    h("p", { class: "gedaempft" }, "Lade Übersicht …"));

  let uebersicht;
  try {
    uebersicht = await api(`/api/v1/overview?year=${zustand.anfrageJahr}`);
  } catch (e) {
    zeigeFehler(main, e);
    return;
  }

  const kinder = [
    seitenkopf("Übersicht", umnavigator(String(uebersicht.year),
      () => { location.hash = `#uebersicht?jahr=${uebersicht.year - 1}`; },
      () => { location.hash = `#uebersicht?jahr=${uebersicht.year + 1}`; })),
  ];

  // Warnung, wenn sich Schichten überschneiden (Konflikt aus dem Sync).
  if (uebersicht.overlaps && uebersicht.overlaps.length) {
    kinder.push(h("div", { class: "warn_box", role: "alert" },
      `${uebersicht.overlaps.length} Schichtpaar(e) überschneiden sich. `,
      h("a", { href: "#kalender" }, "Im Kalender korrigieren")));
  }

  // Kacheln: aktueller Monat, offen vom Arbeitgeber, Überstundenkonto.
  const cm = uebersicht.currentMonth;
  const kacheln = h("div", { class: "kacheln" },
    h("div", { class: "kachel" },
      h("small", {}, `${monthName(cm.yearMonth)} bisher`),
      h("b", { class: "tnum" }, `${hm(cm.totalMinutes ?? cm.workedMinutes)} h`),
      h("span", { class: "zusatz" }, cm.capMinutes != null
        ? `von ${hm(cm.capMinutes)} h auszahlbar`
        : "noch keine Lohnregel")),
    h("div", { class: "kachel" },
      h("small", {}, "Offen vom Arbeitgeber"),
      h("b", { class: `tnum ${uebersicht.openCents > 0 ? "warn" : "ok"}` }, euro(uebersicht.openCents)),
      h("span", { class: "zusatz" }, uebersicht.openCents > 0 ? "zu wenig ausgezahlt" : "nichts offen")),
    h("div", { class: "kachel gelb" },
      h("small", {}, "Überstundenkonto"),
      h("b", { class: "tnum" }, signedHm(uebersicht.overtimePreviewMinutes)),
      h("span", { class: "zusatz" }, `Stand ${signedHm(uebersicht.overtimeBalanceMinutes)} · inkl. laufendem Monat`)));
  kinder.push(kacheln);

  kinder.push(balkenChart(uebersicht));
  kinder.push(monatsTabelle(uebersicht));
  leerUndFuell(main, kinder);
}

/**
 * Balkendiagramm pro Monat (reines CSS/HTML, keine Chart-Lib):
 * grün = auszahlbar, gelb = aufs Konto, gestrichelte Linie bei der Grenze.
 */
function balkenChart(uebersicht) {
  const monate = [...uebersicht.months].sort((a, b) => a.yearMonth.localeCompare(b.yearMonth));
  // Den laufenden Monat ergänzen, falls noch keine Daten in ihm liegen.
  const istAktuellesJahr = uebersicht.year === new Date().getFullYear();
  if (istAktuellesJahr && !monate.some((m) => m.yearMonth === uebersicht.currentMonth.yearMonth)) {
    monate.push(uebersicht.currentMonth);
  }

  const grenze = uebersicht.currentMonth.capMinutes;
  const plotHoehe = 110; // px für die Balken, darunter bleiben die Beschriftungen
  const labelHoehe = 24;
  const maxMinuten = Math.max(60,
    grenze != null ? grenze : 0,
    ...monate.map((m) => m.totalMinutes ?? m.workedMinutes));

  const Balken = [];
  for (const m of monate) {
    const hoeheGruen = Math.round((m.payableMinutes / maxMinuten) * plotHoehe);
    const hoeheGelb = Math.round((m.toAccountMinutes / maxMinuten) * plotHoehe);
    const laeuft = !m.closed;
    Balken.push(h("div", { class: `balken_saeule${laeuft ? " läuft" : ""}` },
      h("div", { class: `balken_stapel${hoeheGelb === 0 ? " einzig" : ""}` },
        hoeheGelb > 0 ? h("div", { class: "konto", style: `height:${hoeheGelb}px`, title: `${hm(m.toAccountMinutes)} h aufs Konto` }) : null,
        h("div", { class: "ausgezahlt", style: `height:${hoeheGruen}px`, title: `${hm(m.payableMinutes)} h auszahlbar` }),
      ),
      h("em", { class: "balken_label" }, MONATE_KURZ[Number(m.yearMonth.split("-")[1]) - 1])));
  }

  const grenzlinie = grenze != null
    ? h("div", { class: "grenzlinie", style: `bottom:${labelHoehe + Math.round((grenze / maxMinuten) * plotHoehe)}px` },
        h("span", {}, `${hm(grenze)} h`))
    : null;

  return h("div", { class: "karte" },
    h("h2", {}, "Stunden pro Monat"),
    h("p", { class: "unter" }, "Grün = auszahlbar, Gelb = aufs Überstundenkonto. Der laufende Monat ist halbtransparent."),
    h("div", { class: "balken_chart", role: "img", "aria-label": `Balkendiagramm der Stunden pro Monat ${uebersicht.year}` },
      grenzlinie, Balken),
    h("div", { class: "legende" },
      h("span", {}, h("i", { style: "background:var(--green)" }), "auszahlbar"),
      h("span", {}, h("i", { style: "background:#E9B949" }), "aufs Konto"),
      grenze != null ? h("span", {}, "Grenze pro Monat") : null));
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
        euro(differenz), m.missingMinutes != null ? ` · ${hm(m.missingMinutes)} h fehlen` : "");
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
      erhaltenZelle = h("td", { class: "zahl gedaempft" }, "läuft noch");
    } else {
      erhaltenZelle = h("td", { class: "zahl gedaempft" }, "nicht eingetragen");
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
        h("th", {}, "Monat"),
        h("th", { class: "zahl" }, "Gearbeitet"),
        h("th", { class: "zahl" }, "Auszahlbar"),
        h("th", { class: "zahl" }, "Konto"),
        h("th", { class: "zahl" }, "Erwartet"),
        h("th", { class: "zahl" }, "Erhalten"),
        h("th", { class: "zahl" }, "Differenz"))),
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

  const nachTag = schichtenNachTag(zustand.dataset.schichten);

  // Monatsraster (7 Spalten, Wochenbeginn Montag).
  const [jahr, monat] = ym.split("-").map(Number);
  const ersterWochentag = (new Date(jahr, monat - 1, 1).getDay() + 6) % 7; // 0 = Montag
  const tageImMonat = new Date(jahr, monat, 0).getDate();
  const heute = heuteIso();

  const zellen = WOCHENTAGE.map((t) => h("div", { class: "wochentag" }, t));
  for (let i = 0; i < ersterWochentag; i++) zellen.push(h("div", { class: "tagzelle leer", "aria-hidden": "true" }));
  for (let day = 1; day <= tageImMonat; day++) {
    const iso = `${ym}-${pad2(day)}`;
    const schichtenDesTages = nachTag.get(iso) || [];
    const laeuftEine = schichtenDesTages.some((s) => s.end == null);
    const abwesend = zustand.dataset.abwesenheiten.find((a) => a.date === iso);
    const klassen = ["tagzelle"];
    if (abwesend && schichtenDesTages.length === 0) klassen.push("abwesend");
    if (iso === heute) klassen.push("heute");
    if (iso === tag) klassen.push("ausgewaehlt");
    zellen.push(h("button", {
      type: "button",
      class: klassen.join(" "),
      "aria-label": `${formatDatum(new Date(jahr, monat - 1, day).getTime())}, ${schichtenDesTages.length} Schicht(en)`,
      "aria-pressed": iso === tag ? "true" : "false",
      onclick: () => { location.hash = `#kalender?ym=${ym}&tag=${iso}`; },
    },
      String(day),
      schichtenDesTages.length > 0 ? h("span", { class: `schicht_balken${laeuftEine ? " läuft" : ""}`, "aria-hidden": "true" }) : null));
  }

  // Detailbereich des gewählten Tages.
  const schichtenDesTages = (nachTag.get(tag) || []).slice();
  const gesamtMinuten = schichtenDesTages.reduce((sum, s) => sum + arbitMinuten(s), 0);
  const [dj, dm, dt_] = tag.split("-").map(Number);
  const dow = new Date(dj, dm - 1, dt_).getDay();

  const abwesenheitenDesTages = zustand.dataset.abwesenheiten.filter((a) => a.date === tag);
  const detail = h("div", { class: "karte" },
    h("h2", {}, `${WOCHENTAGE_TAG[dow]}, ${pad2(dt_)}.${pad2(dm)}.${dj}`),
    gesamtMinuten > 0 ? h("p", { class: "unter" }, `Gearbeitet: ${hm(gesamtMinuten)} h`) : null,
    schichtenDesTages.length === 0 && abwesenheitenDesTages.length === 0
      ? h("p", { class: "gedaempft" }, "Keine Schichten an diesem Tag.")
      : h("div", { class: "liste" },
          abwesenheitenDesTages.map((a) => abwesenheitZeile(a)),
          schichtenDesTages.map((s) => schichtZeile(s))),
    h("div", { class: "knopf_reihe" },
      h("button", {
        class: "btn",
        type: "button",
        "aria-label": "Schicht nachtragen",
        onclick: () => openShiftDialog(null, tag),
      }, "Schicht nachtragen"),
      h("button", {
        class: "btn btn-weise",
        type: "button",
        onclick: () => abwesenheitDialog(tag, "VACATION"),
      }, "Krank oder Urlaub")));

  leerUndFuell(main,
    seitenkopf("Kalender", umnavigator(monthName(ym),
      () => { location.hash = `#kalender?ym=${ymVerschiebe(ym, -1)}&tag=${heuteIso()}`; },
      () => { location.hash = `#kalender?ym=${ymVerschiebe(ym, 1)}&tag=${heuteIso()}`; })),
    h("div", { class: "karte" }, h("div", { class: "kalender_raster" }, zellen)),
    detail);
}

/** Eine Schicht als Listenzeile mit Bearbeiten, Löschen und Verlauf. */
function schichtZeile(s) {
  const erfassungChip = s.origin === "MANUAL"
    ? h("span", { class: "chip gelb" }, "nachgetragen")
    : h("span", { class: "chip" }, "gestempelt");
  const pausen = pauseMinuten(s);

  const VerlaufBox = h("div", { class: "verlauf", hidden: true });
  const verlaufKnopf = h("button", {
    class: "btn-weise btn-klein",
    type: "button",
    "aria-label": `Verlauf der Schicht vom ${formatDateTime(s.start)} zeigen`,
    onclick: async () => {
      if (!VerlaufBox.hidden) { VerlaufBox.hidden = true; return; }
      VerlaufBox.hidden = false;
      try {
        const eintraege = await api(`/api/v1/history/shift/${encodeURIComponent(s.id)}`);
        leerUndFuell(VerlaufBox,
          eintraege.length === 0
            ? [h("div", {}, "Noch keine Änderungen.")]
            : eintraege.map((e) => h("div", {},
                `${formatDateTime(e.receivedAt)} · ${e.deleted ? "gelöscht" : "geändert"}` +
                (e.device ? ` · Gerät ${e.device}` : "") +
                (e.data && e.data.start != null
                  ? ` · ${formatDateTime(e.data.start)} – ${e.data.end != null ? formatDateTime(e.data.end) : "läuft"}`
                  : ""))));
      } catch (e) {
        leerUndFuell(VerlaufBox, `Verlauf konnte nicht geladen werden: ${e.message}`);
      }
    },
  }, "Verlauf");

  return h("div", { class: "liste_zeile" },
    h("div", {},
      h("div", { class: "zeile_haupt" },
        `${formatZeit(s.start)} – ${s.end != null ? formatZeit(s.end) : "läuft"} · ${hm(arbitMinuten(s))} h`,
        erfassungChip),
      h("div", { class: "zeile_neben" },
        pausen > 0 ? `Pause ${pausenText(s)}` + (s.note ? " · " : "") : "ohne Pause" + (s.note ? " · " : ""),
        s.note || "",
        s.editedAt != null ? (s.note || pausen > 0 ? " · " : "") + `geändert am ${formatDateTime(s.editedAt)}` : ""),
      VerlaufBox),
    h("div", { class: "aktionen" },
      verlaufKnopf,
      h("button", {
        class: "btn-weise btn-klein",
        type: "button",
        "aria-label": `Schicht vom ${formatDatum(s.start)} bearbeiten`,
        onclick: () => openShiftDialog(s, null),
      }, "Bearbeiten"),
      h("button", {
        class: "btn-gefahr btn-klein",
        type: "button",
        "aria-label": `Schicht vom ${formatDatum(s.start)} löschen`,
        onclick: async () => {
          if (!confirm(`Schicht vom ${formatDatum(s.start)} (${formatZeit(s.start)} – ${s.end != null ? formatZeit(s.end) : "läuft"}) wirklich löschen?`)) return;
          try {
            await changeSichern("shift", s.id, null, true);
            zeigeRoute();
          } catch (e) {
            alert(e.message);
          }
        },
      }, "Löschen")));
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
    const feldVon = h("input", { type: "time", value: von || "", "aria-label": "Pause von" });
    const feldBis = h("input", { type: "time", value: bis || "", "aria-label": "Pause bis" });
    const eintrag = { feldVon, feldBis };
    const zeile = h("div", { class: "pause_zeile" },
      feldVon, h("span", { class: "pause_strich" }, "bis"), feldBis,
      h("button", {
        class: "btn-weise btn-klein", type: "button", "aria-label": "Pause entfernen",
        onclick: () => { zeile.remove(); pausenZeilen.splice(pausenZeilen.indexOf(eintrag), 1); },
      }, "Entfernen"));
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

  const dialog = h("dialog", { "aria-label": istNeu ? "Schicht nachtragen" : "Schicht bearbeiten" },
    h("h2", {}, istNeu ? "Schicht nachtragen" : "Schicht bearbeiten"),
    fehlerBox,
    // Der Formumschluss macht den „Speichern”-Knopf wirksam; das submit-Event
    // bubbelt bis zum Dialog, wo der Handler unten hängt.
    h("form", {},
      h("div", { class: "feld-reihe" },
        feld("Datum", feldDatum),
        feld("Beginn", feldBeginn),
        feld("Ende", feldEnde)),
      h("div", { class: "feld" },
        h("label", {}, "Pausen"),
        pausenListe,
        h("button", { class: "btn-weise btn-klein", type: "button", onclick: () => pauseZeile("", "") }, "+ Pause hinzufügen"),
        h("span", { class: "hinweis" }, "Mit Uhrzeit, damit die Pause im Monatsbericht nachweisbar ist." +
          (istNeu && (zustand.dataset.einstellungen.autoBreakMinutes || 0) > 0
            ? ` Ohne Pause werden automatisch ${zustand.dataset.einstellungen.autoBreakMinutes} min abgezogen.` : ""))),
      pauseOhneZeitAlt > 0
        ? feld("Pause ohne Uhrzeit (Minuten)", feldOhneZeit, "Von einem älteren Eintrag. Leeren, wenn du die Pause oben mit Uhrzeit einträgst.")
        : "",
      feld("Notiz", feldNotiz, "Optional, z. B. „Einkauf“ oder „Vertretung“."),
      h("div", { class: "dialog_knoepfe" },
        h("button", { class: "btn-weise", type: "button", onclick: () => dialog.close() }, "Abbrechen"),
        h("button", { class: "btn", type: "submit" }, istNeu ? "Schicht speichern" : "Änderungen speichern"))));

  dialog.addEventListener("submit", async (event) => {
    event.preventDefault();
    const start = epochVonFeldern(feldDatum.value, feldBeginn.value);
    let ende = epochVonFeldern(feldDatum.value, feldEnde.value);
    if (start == null || ende == null) {
      leerUndFuell(fehlerBox, "Bitte Datum, Beginn und Ende angeben.");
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
        leerUndFuell(fehlerBox, `Pause ${i + 1}: bitte Anfang und Ende angeben.`);
        fehlerBox.hidden = false;
        return;
      }
      breaks.push({ start: von, end: bis });
    }
    const ohneZeit = Number(feldOhneZeit.value || 0);
    if (!Number.isInteger(ohneZeit) || ohneZeit < 0) {
      leerUndFuell(fehlerBox, "Bitte die Pause ohne Uhrzeit als ganze Zahl von Minuten angeben.");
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
  const gruenAnteil = gesamt > 0 ? (s.payableMinutes / gesamt) * 100 : 0;
  const grenzeSetzbar = s.capMinutes != null && gesamt > 0 && s.capMinutes < gesamt;

  let differenzZeile;
  if (s.differenceCents != null) {
    differenzZeile = s.differenceCents < 0
      ? h("div", { class: "zeile warn" }, h("span", {}, "Differenz"),
          h("b", { class: "tnum" }, euro(s.differenceCents) + (s.missingMinutes != null ? ` · ${hm(s.missingMinutes)} h fehlen` : "")))
      : h("div", { class: "zeile ok" }, h("span", {}, "Differenz"), h("b", { class: "tnum" }, `${euro(s.differenceCents)} ✓`));
  } else if (!s.closed) {
    differenzZeile = h("div", { class: "zeile gedaempft" }, h("span", {}, "Differenz"), h("b", {}, "läuft noch"));
  } else {
    differenzZeile = h("div", { class: "zeile gedaempft" }, h("span", {}, "Differenz"), h("b", {}, s.receivedCents != null ? "–" : "noch nicht eingetragen"));
  }

  const zusammenfassung = h("div", { class: "karte karte-gruen" },
    h("div", { class: "zeile" }, h("span", {}, "Gearbeitet"), h("b", { class: "tnum" }, `${hm(s.workedMinutes)} h`)),
    s.absenceMinutes > 0
      ? h("div", { class: "zeile" },
          h("span", {}, [s.sickDays ? `${s.sickDays} ${s.sickDays === 1 ? "Tag" : "Tage"} krank` : null,
            s.vacationDays ? `${s.vacationDays} ${s.vacationDays === 1 ? "Tag" : "Tage"} Urlaub` : null].filter(Boolean).join(", ")),
          h("b", { class: "tnum" }, `${hm(s.absenceMinutes)} h`))
      : null,
    s.absenceMinutes > 0 ? h("div", { class: "zeile" }, h("span", {}, "Zusammen"), h("b", { class: "tnum" }, `${hm(gesamt)} h`)) : null,
    h("div", { class: "geteilt", role: "img", "aria-label": `${hm(s.payableMinutes)} h auszahlbar, ${hm(s.toAccountMinutes)} h aufs Konto` },
      h("div", { class: "gruen", style: `width:${gesamt > 0 ? gruenAnteil : 0}%` }),
      h("div", { class: "gelb", style: gesamt > 0 ? "" : "display:none" }),
      grenzeSetzbar ? h("div", { class: "grenze", style: `left:${(s.capMinutes / gesamt) * 100}%` }) : null),
    h("div", { class: "legende" },
      h("span", {}, h("i", { style: "background:var(--green)" }), `${hm(s.payableMinutes)} h auszahlbar`),
      s.toAccountMinutes > 0 ? h("span", {}, h("i", { style: "background:#E9B949" }), `+${hm(s.toAccountMinutes)} h aufs Konto`) : null,
      s.capMinutes != null ? h("span", {}, `Grenze ${hm(s.capMinutes)} h`) : null),
    h("div", { class: "zeile" }, h("span", {}, "Zu erwarten"),
      h("b", { class: "tnum" }, s.expectedCents != null ? euro(s.expectedCents) : "keine Lohnregel")),
    differenzZeile);

  // Formular „Ausgezahlt”: Betrag in €, Datum, Notiz → Sync-Record "payment".
  const fehlerBox = h("div", { class: "fehler_box", role: "alert", hidden: true });
  const feldBetrag = h("input", { type: "text", inputmode: "decimal", placeholder: "497,00", required: true,
    value: s.receivedCents != null ? euroEingabe(s.receivedCents) : "" });
  const feldDatum = h("input", { type: "date", value: s.receivedDate || heuteIso() });
  const feldNotiz = h("input", { type: "text", value: s.paymentNote || "", placeholder: "z. B. Abrechnung 12." });
  const hatZahlung = s.receivedCents != null;

  const auszahlung = h("div", { class: "karte" },
    h("h2", {}, "Ausgezahlt"),
    hatZahlung
      ? h("p", { class: "unter" }, `Laut Abrechnung: ${euro(s.receivedCents)}${s.receivedDate ? ` am ${s.receivedDate.split("-").reverse().join(".")}` : ""}${s.paymentNote ? ` · ${s.paymentNote}` : ""}`)
      : null,
    fehlerBox,
    h("form", { onsubmit: async (event) => {
      event.preventDefault();
      const cents = parseEuro(feldBetrag.value);
      if (cents == null) {
        leerUndFuell(fehlerBox, "Bitte einen gültigen Betrag eingeben, z. B. „497,00“.");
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
        feld("Betrag (€)", feldBetrag),
        feld("Datum", feldDatum),
        feld("Notiz", feldNotiz)),
      h("button", { class: "btn", type: "submit" }, hatZahlung ? "Auszahlung aktualisieren" : "Auszahlung eintragen")));

  // Die Schichten des Monats als Liste.
  const schichtListe = h("div", { class: "karte" },
    h("h2", {}, `Schichten (${schichten.length})`),
    schichten.length === 0
      ? h("p", { class: "gedaempft" }, "In diesem Monat gibt es noch keine Schichten.")
      : h("div", { class: "liste" }, schichten.map((sch) => {
          const d = new Date(sch.start);
          const pausen = pauseMinuten(sch);
          const anzahlAenderungen = changed[sch.id] || 0;
          return h("div", { class: "liste_zeile" },
            h("div", {},
              h("div", { class: "zeile_haupt" },
                `${WOCHENTAGE_TAG[d.getDay()]} ${pad2(d.getDate())}.`,
                sch.origin === "MANUAL" ? h("span", { class: "chip gelb" }, "nachgetragen") : h("span", { class: "chip" }, "gestempelt")),
              h("div", { class: "zeile_neben" },
                sch.note || "",
                sch.editedAt != null ? `${sch.note ? " · " : ""}geändert am ${formatDateTime(sch.editedAt)}` : "",
                // Live gestempelte Schichten haben schon durch Pause/Ausstempeln mehrere Fassungen;
                // als „geändert“ zählt nur editedAt (siehe oben). Der Verlauf ist über die Schicht abrufbar.
                "")),
            h("div", { class: "zeile_neben tnum", style: "text-align:right" },
              h("div", { class: "zeile_haupt" }, `${formatZeit(sch.start)} – ${sch.end != null ? formatZeit(sch.end) : "läuft"} · ${hm(arbitMinuten(sch))} h`),
              pausen > 0 ? `Pause ${pausenText(sch)}` : "ohne Pause"));
        })));

  leerUndFuell(main,
    seitenkopf("Monate", umnavigator(monthName(ym),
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
        label: `Monat ${monthName(ym)}`,
        adjustmentId: null,
      });
    }
  }
  for (const b of zustand.dataset.buchungen) {
    bewegungen.push({ date: b.date, minutes: b.minutes, label: b.note || "Buchung", adjustmentId: b.id });
  }
  bewegungen.sort((a, b) => a.date.localeCompare(b.date));

  let saldo = 0;
  const zeilen = bewegungen.map((b) => {
    saldo += b.minutes;
    return h("div", { class: "liste_zeile" },
      h("div", {},
        h("div", { class: "zeile_haupt" },
          b.label,
          b.adjustmentId ? h("span", { class: "chip" }, "Buchung") : null),
        h("div", { class: "zeile_neben tnum" }, b.date.split("-").reverse().join("."))),
      h("div", { style: "text-align:right" },
        h("div", { class: `zeile_haupt tnum ${b.minutes > 0 ? "ok" : b.minutes < 0 ? "warn" : ""}` }, signedHm(b.minutes)),
        h("div", { class: "zeile_neben tnum" }, `Saldo ${signedHm(saldo)}`)));
  });

  // Formular „Buchung”: Datum, Stunden mit +/−, Notiz → Typ "adjustment".
  const fehlerBox = h("div", { class: "fehler_box", role: "alert", hidden: true });
  const feldDatum = h("input", { type: "date", value: heuteIso(), required: true });
  const feldStunden = h("input", { type: "text", inputmode: "decimal", placeholder: 'z. B. "7:30" oder "−2,5"', required: true });
  const feldNotiz = h("input", { type: "text", placeholder: 'z. B. "−7 h extra ausgezahlt"', value: "" });

  const buchungsFormular = h("div", { class: "karte" },
    h("h2", {}, "Buchung"),
    h("p", { class: "unter" }, "Positive Stunden kommen aufs Konto, negative gehen davon ab."),
    fehlerBox,
    h("form", { onsubmit: async (event) => {
      event.preventDefault();
      const minuten = parseStunden(feldStunden.value);
      if (minuten == null || minuten === 0) {
        leerUndFuell(fehlerBox, "Bitte Stunden angeben, z. B. „7:30“, „2,5“ oder „−2,5“.");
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
        feld("Datum", feldDatum),
        feld("Stunden (+/−)", feldStunden),
        feld("Notiz", feldNotiz)),
      h("button", { class: "btn", type: "submit" }, "Buchung speichern")));

  leerUndFuell(main,
    seitenkopf("Überstundenkonto"),
    h("div", { class: "karte karte-gelb" },
      h("h2", {}, "Überstundenkonto"),
      h("b", { class: "tnum gross" }, signedHm(uebersicht.overtimeBalanceMinutes)),
      h("p", { class: "unter" }, `Vorschau inkl. laufendem Monat: ${signedHm(uebersicht.overtimePreviewMinutes)}`)),
    h("div", { class: "karte" },
      h("h2", {}, "Bewegungen"),
      zeilen.length === 0
        ? h("p", { class: "gedaempft" }, "Noch keine Bewegungen. Stunden über der Monatsgrenze wandern automatisch aufs Konto.")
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
    const typText = r.type === "SALARY" ? "Monatsgehalt" : "Stundenlohn";
    const betragText = r.type === "SALARY"
      ? `${euro(r.amountCents)} pro Monat`
      : `${euro(r.amountCents)} pro Stunde`;
    return h("div", { class: "liste_zeile" },
      h("div", {},
        h("div", { class: "zeile_haupt" },
          `gültig ab ${String(r.validFrom).split("-").reverse().join(".")}`,
          h("span", { class: "chip" }, typText),
          giltJetzt && r.id === giltJetzt.id ? h("span", { class: "chip gelb" }, "gilt jetzt") : null),
        h("div", { class: "zeile_neben" }, `${betragText} · Grenze ${hm(r.capMinutes)} h`)),
      h("div", { class: "aktionen" },
        h("button", {
          class: "btn-gefahr btn-klein",
          type: "button",
          "aria-label": `Regel gültig ab ${r.validFrom} löschen`,
          onclick: async () => {
            if (!confirm(`Lohnregel gültig ab ${String(r.validFrom).split("-").reverse().join(".")} wirklich löschen?`)) return;
            try {
              await changeSichern("wage", r.id, null, true);
              zeigeRoute();
            } catch (e) {
              alert(e.message);
            }
          },
        }, "Löschen")));
  });

  // Formular „Neue Regel” → Sync-Record Typ "wage".
  const fehlerBox = h("div", { class: "fehler_box", role: "alert", hidden: true });
  const feldGueltig = h("input", { type: "date", value: `${heuteYm()}-01`, required: true });
  const feldTyp = h("select", {},
    h("option", { value: "HOURLY" }, "Stundenlohn (€/h)"),
    h("option", { value: "SALARY" }, "Monatsgehalt (€/Monat)"));
  const feldBetrag = h("input", { type: "text", inputmode: "decimal", placeholder: "14,20", required: true });
  const feldGrenze = h("input", { type: "text", inputmode: "decimal", value: "35", required: true });

  const neuesRegelFormular = h("div", { class: "karte" },
    h("h2", {}, "Neue Regel"),
    h("p", { class: "unter" }, "Eine Regel gilt ab ihrem Datum, bis die nächste beginnt. Ältere Monate bleiben dadurch richtig."),
    fehlerBox,
    h("form", { onsubmit: async (event) => {
      event.preventDefault();
      const cents = parseEuro(feldBetrag.value);
      const capMinuten = parseStunden(feldGrenze.value);
      if (cents == null || cents <= 0) {
        leerUndFuell(fehlerBox, "Bitte einen gültigen Betrag eingeben, z. B. „14,20“.");
        fehlerBox.hidden = false;
        return;
      }
      if (capMinuten == null || capMinuten <= 0) {
        leerUndFuell(fehlerBox, "Bitte eine gültige Grenze in Stunden angeben, z. B. „35“ oder „37:30“.");
        fehlerBox.hidden = false;
        return;
      }
      try {
        const regelId = uuid();
        await changeSichern("wage", regelId, {
          id: regelId,
          validFrom: feldGueltig.value,
          type: feldTyp.value,
          amountCents: cents,
          capMinutes: capMinuten,
        });
        zeigeRoute();
      } catch (e) {
        leerUndFuell(fehlerBox, e.message);
        fehlerBox.hidden = false;
      }
    } },
      h("div", { class: "feld-reihe" },
        feld("Gültig ab", feldGueltig),
        feld("Typ", feldTyp),
        feld("Betrag (€)", feldBetrag, "Bei Stundenlohn der Betrag pro Stunde, bei Monatsgehalt der Betrag pro Monat."),
        feld("Grenze (h/Monat)", feldGrenze, "Stunden, bis zu denen monatlich ausgezahlt wird.")),
      h("button", { class: "btn", type: "submit" }, "Regel anlegen")));

  leerUndFuell(main,
    seitenkopf("Lohn & Regeln"),
    h("div", { class: "karte" },
      h("h2", {}, `Regeln (${loehn.length})`),
      loehn.length === 0
        ? h("p", { class: "gedaempft" }, "Noch keine Lohnregel hinterlegt. Ohne Regel gibt es keine Grenze und keinen erwarteten Betrag.")
        : h("div", { class: "liste" }, zeilen)),
    neuesRegelFormular);
}

/* ==================== Seite: Export ==================== */

async function zeigeExport(main, parameter) {
  const feldMonat = h("input", { type: "month", value: heuteYm(), "aria-label": "Monat für den Export" });
  const linkPdf = h("a", { class: "btn", href: "#", download: true, "aria-label": "Monatsreport als PDF herunterladen" }, "PDF");
  const linkCsv = h("a", { class: "btn btn-weise", href: "#", download: true, "aria-label": "Monatsdaten als CSV herunterladen" }, "CSV");

  function aktualisiereMonatsLinks() {
    const ym = feldMonat.value && /^\d{4}-\d{2}$/.test(feldMonat.value) ? feldMonat.value : heuteYm();
    linkPdf.href = `/api/v1/export/${ym}/pdf`;
    linkPdf.setAttribute("aria-label", `${monthName(ym)} als PDF herunterladen`);
    linkCsv.href = `/api/v1/export/${ym}/csv`;
    linkCsv.setAttribute("aria-label", `${monthName(ym)} als CSV herunterladen`);
  }
  feldMonat.addEventListener("change", aktualisiereMonatsLinks);
  aktualisiereMonatsLinks();

  const feldVon = h("input", { type: "date", "aria-label": "Zeitraum von" });
  const feldBis = h("input", { type: "date", "aria-label": "Zeitraum bis" });
  const linkZeitraum = h("a", { class: "btn btn-weise", href: "#", download: true, "aria-label": "CSV für den Zeitraum herunterladen" }, "CSV für Zeitraum");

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
    seitenkopf("Export"),
    h("div", { class: "karte" },
      h("h2", {}, "Monat exportieren"),
      feld("Monat", feldMonat),
      h("div", { style: "display:flex;gap:8px;flex-wrap:wrap" }, linkPdf, linkCsv),
      h("p", { class: "unter" },
        "Das PDF enthält alle Schichten mit Pausen und Notizen, die Monatsrechnung und einen Hinweis auf nachträglich geänderte Einträge (mit Änderungsdatum). Das CSV enthält dieselben Rohdaten zum Weiterrechnen.")),
    h("div", { class: "karte" },
      h("h2", {}, "Zeitraum exportieren"),
      h("div", { class: "feld-reihe" }, feld("Von", feldVon), feld("Bis", feldBis)),
      linkZeitraum,
      h("p", { class: "unter" }, "Lädt eine CSV-Datei mit allen Schichten im gewählten Zeitraum.")));
}

/* ==================== Seite: Backups ==================== */

async function zeigeBackups(main, parameter) {
  const hinweisBox = h("div", { class: "ok_box", role: "status", hidden: true });
  const fehlerBox = h("div", { class: "fehler_box", role: "alert", hidden: true });
  const listenBox = h("div", {});
  const erstellenKnopf = h("button", {
    class: "btn",
    type: "button",
    "aria-label": "Jetzt Backup erstellen",
    onclick: async () => {
      erstellenKnopf.disabled = true;
      try {
        const info = await api("/api/v1/backups", { methode: "POST" });
        leerUndFuell(hinweisBox, `Backup „${info.name}“ erstellt.`);
        hinweisBox.hidden = false;
        await zeigeBackupsInhalt(listenBox);
      } catch (e) {
        leerUndFuell(fehlerBox, e.message);
        fehlerBox.hidden = false;
      } finally {
        erstellenKnopf.disabled = false;
      }
    },
  }, "Jetzt Backup erstellen");

  async function zeigeBackupsInhalt(box) {
    const liste = await api("/api/v1/backups");
    if (!liste || liste.length === 0) {
      leerUndFuell(box, h("p", { class: "gedaempft" }, "Noch keine Backups vorhanden."));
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
            "aria-label": `Backup ${b.name} herunterladen`,
          }, "Download"))))));
  }

  try {
    await zeigeBackupsInhalt(listenBox);
  } catch (e) {
    leerUndFuell(listenBox, h("p", { class: "gedaempft" }, e.message));
  }

  leerUndFuell(main,
    seitenkopf("Backups", erstellenKnopf),
    hinweisBox,
    fehlerBox,
    h("div", { class: "karte" },
      h("h2", {}, "Vorhandene Backups"),
      listenBox),
    h("div", { class: "karte" },
      h("h2", {}, "Wiederherstellen"),
      h("p", { class: "unter" },
        "Backups werden täglich automatisch erstellt; die letzten 30 werden behalten (einstellbar). Zum Wiederherstellen die Backup-Datei zurückkopieren (z. B. an den gespeicherten Ort /data) und den Container neu starten.")));
}

/* ==================== Seite: Einstellungen ==================== */

async function zeigeEinstellungen(main, parameter) {
  /* ----- Passwort ändern ----- */
  const pwFehler = h("div", { class: "fehler_box", role: "alert", hidden: true });
  const pwOk = h("div", { class: "ok_box", role: "status", hidden: true });
  const feldAktuell = h("input", { type: "password", autocomplete: "current-password", required: true });
  const feldNeu = h("input", { type: "password", autocomplete: "new-password", required: true });

  const passwordKarte = h("div", { class: "karte" },
    h("h2", {}, "Passwort ändern"),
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
        leerUndFuell(pwOk, "Passwort geändert.");
        pwOk.hidden = false;
      } catch (e) {
        leerUndFuell(pwFehler, e.message);
        pwFehler.hidden = false;
      }
    } },
      feld("Aktuelles Passwort", feldAktuell),
      feld("Neues Passwort", feldNeu, "Mindestens 10 Zeichen."),
      h("button", { class: "btn", type: "submit" }, "Passwort ändern")));

  /* ----- Angemeldete Geräte ----- */
  const geraeteBox = h("div", {});

  function geraeteTyp(kind) {
    if (/web/i.test(String(kind))) return "Web";
    if (/android|app/i.test(String(kind))) return "App";
    return String(kind || "Gerät");
  }

  async function ladeGeraete() {
    const geraete = await api("/api/v1/devices");
    leerUndFuell(geraeteBox,
      !geraete || geraete.length === 0
        ? h("p", { class: "gedaempft" }, "Keine Geräte gefunden.")
        : h("div", { class: "liste" }, geraete.map((g) =>
            h("div", { class: "liste_zeile" },
              h("div", {},
                h("div", { class: "zeile_haupt" }, g.name || "Unbenannt", h("span", { class: "chip" }, geraeteTyp(g.kind))),
                h("div", { class: "zeile_neben" },
                  `Angelegt ${formatDatum(g.created)} · zuletzt ${g.lastUsed ? formatDateTime(g.lastUsed) : "unbekannt"}`)),
              h("div", { class: "aktionen" },
                h("button", {
                  class: "btn-gefahr btn-klein",
                  type: "button",
                  "aria-label": `Gerät ${g.name || g.deviceId} abmelden`,
                  onclick: async () => {
                    if (!confirm(`Gerät „${g.name || g.deviceId}“ wirklich abmelden? Es muss sich dann neu anmelden.`)) return;
                    try {
                      await api(`/api/v1/devices/${encodeURIComponent(g.deviceId)}`, { methode: "DELETE" });
                      // Prüft, ob die eigene Sitzung noch gilt (falls nicht, leitet die API zur Anmeldung).
                      try { await api("/api/v1/session"); } catch { return; }
                      await ladeGeraete();
                    } catch (e) {
                      alert(e.message);
                    }
                  },
                }, "Abmelden"))))));
  }

  try {
    await ladeGeraete();
  } catch (e) {
    leerUndFuell(geraeteBox, h("p", { class: "gedaempft" }, e.message));
  }

  const geraeteKarte = h("div", { class: "karte" },
    h("h2", {}, "Angemeldete Geräte"),
    h("p", { class: "unter" }, "Web-Sitzung und Android-App mit dem Server verbunden. Abgemeldete Geräte müssen sich neu anmelden."),
    geraeteBox);

  /* ----- Arbeitgebername und Erinnerungsdauer ----- */
  const einstellungen = zustand.dataset.einstellungen;
  const feldArbeitgeber = h("input", { type: "text", value: einstellungen.employerName || "Arbeitgeber" });
  const feldErinnerung = h("input", { type: "number", min: "1", max: "48", step: "1", value: String(einstellungen.reminderHours ?? 9) });
  const settingsFehler = h("div", { class: "fehler_box", role: "alert", hidden: true });

  const settingsKarte = h("div", { class: "karte" },
    h("h2", {}, "Allgemein"),
    settingsFehler,
    h("form", { onsubmit: async (event) => {
      event.preventDefault();
      settingsFehler.hidden = true;
      const stunden = Number(feldErinnerung.value);
      if (!Number.isInteger(stunden) || stunden < 1) {
        leerUndFuell(settingsFehler, "Bitte die Erinnerungsdauer als ganze Zahl in Stunden angeben.");
        settingsFehler.hidden = false;
        return;
      }
      try {
        await changeSichern("settings", "global", {
          ...zustand.dataset.einstellungen,
          id: "global",
          employerName: feldArbeitgeber.value.trim() || "Arbeitgeber",
          reminderHours: stunden,
        });
        zeigeRoute();
      } catch (e) {
        leerUndFuell(settingsFehler, e.message);
        settingsFehler.hidden = false;
      }
    } },
      h("div", { class: "feld-reihe" },
        feld("Arbeitgebername", feldArbeitgeber, "Wird z. B. bei „Offen vom Arbeitgeber“ angezeigt."),
        feld("Erinnerungsdauer (Stunden)", feldErinnerung, "Erinnerung in der App, wenn eine Schicht länger läuft. Standard: 9.")),
      h("button", { class: "btn", type: "submit" }, "Speichern")));

  const designKarte = h("div", { class: "karte" },
    h("h2", {}, "Design"),
    h("div", { class: "wahl", role: "group", "aria-label": "Design" },
      Object.entries(THEMEN).map(([wert, text]) => h("button", {
        type: "button",
        "aria-pressed": String(aktuellesThema() === wert),
        onclick: (e) => {
          setzeThema(wert);
          e.currentTarget.parentElement.querySelectorAll("button").forEach((b) => {
            b.setAttribute("aria-pressed", String(b === e.currentTarget));
          });
        },
      }, text))),
    h("h3", { class: "unter_titel" }, "Farbe"),
    h("div", { class: "farben", role: "group", "aria-label": "Farbe" },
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
      }, h("span", { class: "farbe_punkt", style: `background:${f.werte ? f.werte[0] : "#1E6B3B"}` }), f.name))),
    h("p", { class: "unter" }, "Gilt für diesen Browser. In der App stellst du das Design unter Mehr → Design ein."));

  leerUndFuell(main,
    seitenkopf("Einstellungen"),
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
  try {
    health = await api("/api/v1/health");
  } catch {
    leerUndFuell(appRoot,
      h("div", { class: "auth" },
        h("div", { class: "auth-karte" },
          h("div", { class: "auth-logo" }, h("img", { class: "marke", src: "logo.svg", alt: "" }), "Zeiterfassung"),
          h("h1", {}, "Server nicht erreichbar"),
          h("p", { class: "hint" }, "Der Server antwortet gerade nicht. Bitte später noch einmal versuchen."),
          h("button", { class: "btn", type: "button", onclick: () => starte() }, "Erneut versuchen"))));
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
    h("li", {}, "Tippe auf die heruntergeladene Datei „zeiterfassung.apk“."),
    h("li", {}, "Erlaube deinem Browser einmal, Apps zu installieren."),
    h("li", {}, "Öffne die App und gib diese Server-Adresse ein: ", h("b", {}, location.origin)));
  const laden = h("a", {
    class: "btn", href: "/download/zeiterfassung.apk", download: "zeiterfassung.apk",
    onclick: () => {
      schritte.hidden = false;
      laden.textContent = "Erneut herunterladen";
      try { localStorage.setItem(APP_HINWEIS_KEY, String(Date.now() + 365 * 24 * 3600 * 1000)); } catch { /* egal */ }
    },
  }, "App herunterladen");
  const dialog = h("dialog", { class: "app_hinweis", "aria-label": "App fürs Handy" },
    h("div", { class: "app_hinweis_kopf" },
      h("img", { class: "marke", src: "logo.svg", alt: "" }),
      h("h2", {}, "Lieber die App?")),
    h("p", { class: "hint" },
      "Mit der App stempelst du mit einem Tipp, auch ohne Netz, per Widget und über die Benachrichtigung. Sie gleicht sich automatisch mit diesem Server ab."),
    schritte,
    h("div", { class: "dialog_knoepfe" },
      h("button", { class: "btn-weise", type: "button", onclick: spaeter }, "Nicht jetzt"),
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
    if (b.end == null) return "Die Pause läuft noch. Erst weiterarbeiten oder die Pause löschen.";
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
    return "Dieser Abschnitt lässt sich nicht löschen.";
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

  const dialog = h("dialog", { "aria-label": a.pause ? "Pause ändern" : "Arbeitszeit ändern" },
    h("h2", {}, a.pause ? "Pause ändern" : "Arbeitszeit ändern"),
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
      meldung("Zeit geändert.");
      zeigeRoute();
    } },
      h("div", { class: "zeit_paar" },
        feld("von", feldVon),
        feldBis ? feld("bis", feldBis) : h("p", { class: "gedaempft" }, "Läuft noch. Das Ende entsteht beim nächsten Stempeln.")),
      h("p", { class: "gedaempft" }, "Die Änderung wird festgehalten und steht als „geändert am …“ bei der Schicht."),
      h("button", {
        type: "button",
        class: "link_gefahr",
        onclick: async () => {
          const frage = a.pause
            ? "Pause löschen? Die Zeit zählt dann als Arbeit."
            : `Arbeitszeit ${formatZeit(a.von.millis)} – ${a.bis ? formatZeit(a.bis.millis) : "jetzt"} löschen? Sie zählt danach nicht mehr.`;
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
          meldung(a.pause ? "Pause gelöscht." : "Abschnitt gelöscht.");
          zeigeRoute();
        },
      }, a.pause ? "🗑 Diese Pause löschen" : "🗑 Diese Arbeitszeit löschen"),
      h("div", { class: "dialog_knoepfe" },
        h("button", { type: "button", class: "btn btn-weise", onclick: () => dialog.close() }, "Abbrechen"),
        h("button", { type: "submit", class: "btn" }, "Speichern"))));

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
    karte = h("section", { class: "stempel", "aria-label": "Stempeln" },
      h("p", { class: "stempel_datum" }, new Date().toLocaleDateString("de-DE", { weekday: "long", day: "numeric", month: "long" })),
      h("p", { class: "stempel_frage" }, "Bereit für die Schicht?"),
      h("button", { type: "button", class: "btn", onclick: async () => {
        const neu = { id: uuid(), start: Date.now(), end: null, breaks: [], note: "", origin: "LIVE", editedAt: null };
        const fehler = await schichtSpeichern(neu);
        if (fehler) meldung(fehler);
        zeigeRoute();
      } }, "▶ Einstempeln"));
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
    karte = h("section", { class: `stempel${pause ? " pause" : ""}`, "aria-label": "Laufende Schicht" },
      h("div", { class: "stempel_kopf" },
        h("span", { class: "pille" }, pause ? "Pause läuft" : "Schicht läuft"),
        h("button", { type: "button", class: "icon_knopf", title: "Laufende Schicht verwerfen", "aria-label": "Laufende Schicht verwerfen",
          onclick: async () => {
            if (!confirm(`Die laufende Schicht seit ${formatZeit(laufend.start)} Uhr verwerfen? Sie zählt dann nicht.`)) return;
            const fehler = await schichtLoeschen(laufend.id);
            meldung(fehler || "Schicht verworfen.");
            zeigeRoute();
          } }, "🗑")),
      uhr,
      h("p", { class: "stempel_seit" }, `seit ${formatZeit(laufend.start)} Uhr${pt ? ` · Pause ${pt}` : ""}`),
      h("div", { class: "stempel_knoepfe" },
        h("button", { type: "button", class: "btn btn-weise", onclick: async () => {
          const jetztMs = Date.now();
          const breaks = (laufend.breaks || []).map((b) => ({ ...b }));
          const offen = breaks.find((b) => b.start != null && b.end == null);
          if (offen) offen.end = jetztMs; else breaks.push({ start: jetztMs });
          const fehler = await schichtSpeichern({ ...laufend, breaks }, false);
          if (fehler) meldung(fehler);
          zeigeRoute();
        } }, pause ? "▶ Weiter" : "⏸ Pause"),
        h("button", { type: "button", class: "btn", onclick: async () => {
          const jetztMs = Date.now();
          if (jetztMs - laufend.start < MIN_SCHICHT_MS) {
            meldung("Eine Schicht muss mindestens 1 Minute dauern. Zum Verwerfen den Mülleimer oben rechts benutzen.");
            return;
          }
          const breaks = (laufend.breaks || []).map((b) => (b.start != null && b.end == null ? { ...b, end: jetztMs } : b));
          const fehler = await schichtSpeichern(mitAutoPause({ ...laufend, end: jetztMs, breaks }), false);
          if (fehler) meldung(fehler);
          zeigeRoute();
        } }, "■ Ausstempeln")));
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

  const liste = h("section", { class: "karte", "aria-label": "Heute" },
    h("div", { class: "karte_kopf" },
      h("h2", {}, "Heute"),
      abschnitte.length ? h("span", { class: "gedaempft tnum" }, `${hm(gearbeitet)} h gearbeitet`) : null),
    abwesenheitenHeute.length ? h("div", { class: "liste" }, abwesenheitenHeute.map((a) => abwesenheitZeile(a))) : null,
    abschnitte.length === 0 && abwesenheitenHeute.length === 0
      ? h("p", { class: "gedaempft" }, "Noch nichts gestempelt. Jeder Abschnitt erscheint hier mit von und bis.")
      : h("div", { class: "abschnitte" }, abschnitte.map((a) => {
          const dauer = Math.max(0, ((a.bis ? a.bis.millis : jetzt) - a.von.millis)) / 60000;
          return h("button", { type: "button", class: `abschnitt${a.pause ? " pause" : ""}`, onclick: () => abschnittDialog(a) },
            h("span", { class: "strich", "aria-hidden": "true" }),
            h("span", { class: "zeiten" },
              h("b", {}, `${formatZeit(a.von.millis)} – ${a.bis ? formatZeit(a.bis.millis) : "läuft"}`),
              h("span", {}, a.pause ? "Pause" : "Arbeit")),
            h("span", { class: "dauer" }, `${hm(Math.floor(dauer))} h`));
        })),
    ohneUhrzeit > 0 ? h("p", { class: "gedaempft" }, automatisch
      ? `Dazu ${ohneUhrzeit} min Pause, automatisch abgezogen`
      : `Dazu ${ohneUhrzeit} min Pause ohne Uhrzeit`) : null,
    kommtAutomatisch ? h("p", { class: "gedaempft" },
      `Ohne gestempelte Pause werden beim Ausstempeln ${einst.autoBreakMinutes} min abgezogen` +
      ((einst.autoBreakAfterMinutes || 0) > 0 ? ` (ab ${hm(einst.autoBreakAfterMinutes)} h Schicht).` : ".")) : null,
    h("p", { class: "unter" }, "Antippen ändert von und bis oder löscht den Abschnitt."));

  const plan = !laufend ? vergesseneSchicht(jetzt) : null;
  const vergessen = plan && localStorage.getItem("ze-vergessen-weg") !== heute ? vergessenKarte(plan) : null;
  leerUndFuell(main, seitenkopf("Heute"), vergessen, karte, liste);
}

/* ==================== Arbeitsplan, automatische Pause, Krank/Urlaub ==================== */

const WOCHENTAGE_LANG = ["Montag", "Dienstag", "Mittwoch", "Donnerstag", "Freitag", "Samstag", "Sonntag"];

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
  if (zustand.dataset.abwesenheiten.some((a) => a.date === heute)) return null;
  return plan;
}

function vergessenKarte(plan) {
  return h("section", { class: "karte karte-gelb vergessen", "aria-label": "Einstempeln vergessen" },
    h("h2", {}, "Einstempeln vergessen?"),
    h("p", {}, `Laut Plan arbeitest du heute ${plan.start}–${plan.end}, aber es ist noch nichts erfasst.`),
    h("div", { class: "knopf_reihe" },
      h("button", { type: "button", class: "btn", onclick: async () => {
        const jetzt = Date.now();
        if (laufendeSchicht()) { meldung("Es läuft schon eine Schicht."); return; }
        const s = mitAutoPause({
          id: uuid(), start: plan.von, end: jetzt >= plan.bis ? plan.bis : null, breaks: [],
          note: "Standardzeit laut Arbeitsplan", origin: "MANUAL", editedAt: null,
        });
        const fehler = await schichtSpeichern(s);
        meldung(fehler || "Standardzeit eingetragen.");
        zeigeRoute();
      } }, `Standardzeit ${plan.start}–${plan.end} eintragen`),
      h("button", { type: "button", class: "btn btn-weise", onclick: () => abwesenheitDialog(heuteIso(), "SICK") }, "Krank"),
      h("button", { type: "button", class: "btn btn-weise", onclick: () => abwesenheitDialog(heuteIso(), "VACATION") }, "Urlaub"),
      h("button", { type: "button", class: "btn-weise btn-klein", onclick: () => {
        localStorage.setItem("ze-vergessen-weg", heuteIso());
        zeigeRoute();
      } }, "Heute nicht gearbeitet")));
}

const ABWESENHEIT_NAME = { SICK: "Krank", VACATION: "Urlaub" };

function abwesenheitZeile(a) {
  return h("div", { class: "liste_zeile" },
    h("div", {},
      h("div", { class: "zeile_haupt" }, `${ABWESENHEIT_NAME[a.kind] || a.kind} · ${hm(a.minutes)} h`,
        h("span", { class: "chip gelb" }, "bezahlt")),
      a.note ? h("div", { class: "zeile_neben" }, a.note) : null),
    h("div", { class: "aktionen" },
      h("button", {
        class: "btn-gefahr btn-klein", type: "button",
        "aria-label": `${ABWESENHEIT_NAME[a.kind]} am ${a.date} löschen`,
        onclick: async () => {
          if (!confirm(`${ABWESENHEIT_NAME[a.kind]} am ${a.date.split("-").reverse().join(".")} löschen?`)) return;
          try {
            await changeSichern("absence", a.id, null, true);
            zeigeRoute();
          } catch (e) { alert(e.message); }
        },
      }, "Löschen")));
}

/**
 * Krank oder Urlaub für einen Tag oder Zeitraum. Ein einzelner Tag gilt immer,
 * bei mehreren Tagen nur Arbeitstage laut Plan (ohne Plan: Montag bis Samstag).
 * Stunden leer = laut Arbeitsplan. Wie AppController.addAbsences in der App.
 */
function abwesenheitDialog(startIso, startArt) {
  const fehlerBox = h("div", { class: "fehler_box", role: "alert", hidden: true });
  const einst = zustand.dataset.einstellungen;
  const hatPlan = (einst.schedule || []).length > 0;
  const art = h("select", {},
    h("option", { value: "SICK", selected: startArt === "SICK" }, "Krank"),
    h("option", { value: "VACATION", selected: startArt !== "SICK" }, "Urlaub"));
  const feldVon = h("input", { type: "date", required: true, value: startIso });
  const feldBis = h("input", { type: "date", required: true, value: startIso });
  feldVon.addEventListener("change", () => { if (feldBis.value < feldVon.value) feldBis.value = feldVon.value; });
  const feldStunden = h("input", { type: "text", inputmode: "decimal", placeholder: hatPlan ? "leer = laut Arbeitsplan" : "z. B. 6 oder 6:30" });
  const feldNotiz = h("input", { type: "text", placeholder: "optional" });

  const dialog = h("dialog", { "aria-label": "Krank oder Urlaub" },
    h("h2", {}, "Krank oder Urlaub"),
    fehlerBox,
    h("form", {},
      h("div", { class: "feld-reihe" }, feld("Art", art), feld("Von", feldVon), feld("Bis", feldBis)),
      h("div", { class: "feld-reihe" },
        feld("Stunden pro Tag", feldStunden, "Zählt wie gearbeitete Zeit, weil Krankheit und Urlaub bezahlt werden."),
        feld("Notiz", feldNotiz)),
      h("div", { class: "dialog_knoepfe" },
        h("button", { class: "btn-weise", type: "button", onclick: () => dialog.close() }, "Abbrechen"),
        h("button", { class: "btn", type: "submit" }, "Eintragen"))));

  const zeigeFehler_ = (t) => { leerUndFuell(fehlerBox, t); fehlerBox.hidden = false; };
  dialog.addEventListener("submit", async (event) => {
    event.preventDefault();
    const von = feldVon.value;
    const bis = feldBis.value || von;
    if (!von) return zeigeFehler_("Bitte ein Datum angeben.");
    if (bis < von) return zeigeFehler_("Das Ende liegt vor dem Beginn.");
    let proTag = null;
    if (feldStunden.value.trim()) {
      proTag = parseStunden(feldStunden.value);
      if (proTag == null || proTag < 0) return zeigeFehler_("Bitte Stunden pro Tag im Format 6 oder 6:30 eingeben.");
    }
    const tage = [];
    for (let d = new Date(von + "T12:00"); isoVonMillis(d.getTime()) <= bis; d.setDate(d.getDate() + 1)) {
      tage.push(isoVonMillis(d.getTime()));
      if (tage.length > 367) return zeigeFehler_("Höchstens ein Jahr auf einmal.");
    }
    const gewaehlt = tage.length === 1 ? tage : tage.filter((iso) => hatPlan
      ? planFuer(einst, iso) != null
      : new Date(iso + "T12:00").getDay() !== 0);
    if (gewaehlt.length === 0) return zeigeFehler_("In diesem Zeitraum ist laut Arbeitsplan kein Arbeitstag.");
    try {
      for (const iso of gewaehlt) {
        const minuten = proTag ?? (planMinuten(einst, iso) || null);
        if (minuten == null) return zeigeFehler_(`Für den ${iso.split("-").reverse().join(".")} gibt es keinen Arbeitsplan. Bitte Stunden pro Tag angeben.`);
        for (const alt of zustand.dataset.abwesenheiten.filter((a) => a.date === iso)) {
          await changeSichern("absence", alt.id, null, true);
        }
        const id = uuid();
        await changeSichern("absence", id, { id, date: iso, kind: art.value, minutes: minuten, note: feldNotiz.value.trim() });
      }
      dialog.close();
      meldung(art.value === "SICK" ? "Krank eingetragen." : "Urlaub eingetragen.");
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
function planKarte() {
  const einst = zustand.dataset.einstellungen;
  const fehlerBox = h("div", { class: "fehler_box", role: "alert", hidden: true });
  const zeilen = WOCHENTAGE_LANG.map((name, i) => {
    const tag = i + 1;
    const wd = (einst.schedule || []).find((d) => d.day === tag);
    const aktiv = h("input", { type: "checkbox", checked: !!wd, "aria-label": `${name} arbeiten` });
    const von = h("input", { type: "time", value: wd ? wd.start : "", "aria-label": `${name} von` });
    const bis = h("input", { type: "time", value: wd ? wd.end : "", "aria-label": `${name} bis` });
    const zeiten = h("span", { class: "plan_zeiten" }, von, h("span", { class: "pause_strich" }, "bis"), bis);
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
  const feldPause = h("input", { type: "number", min: "0", max: "240", step: "5", placeholder: "leer = aus",
    value: einst.autoBreakMinutes ? String(einst.autoBreakMinutes) : "" });
  const feldAb = h("input", { type: "text", inputmode: "decimal", placeholder: "leer = immer",
    value: einst.autoBreakAfterMinutes ? hm(einst.autoBreakAfterMinutes) : "" });
  const feldNachfragen = h("input", { type: "checkbox", checked: einst.missedShiftReminder !== false });

  return h("div", { class: "karte" },
    h("h2", {}, "Arbeitszeiten & Pause"),
    h("p", { class: "unter" }, "Wann du normalerweise arbeitest. Ist dann nach 15 Minuten nichts gestempelt, fragen App und Webinterface nach."),
    fehlerBox,
    h("form", { onsubmit: async (event) => {
      event.preventDefault();
      fehlerBox.hidden = true;
      const fehler = (t) => { leerUndFuell(fehlerBox, t); fehlerBox.hidden = false; };
      const schedule = [];
      for (const z of zeilen) {
        if (!z.aktiv.checked) continue;
        if (!hhmm(z.von.value) || !hhmm(z.bis.value)) return fehler(`${WOCHENTAGE_LANG[z.tag - 1]}: bitte Beginn und Ende angeben.`);
        if (z.von.value === z.bis.value) return fehler(`${WOCHENTAGE_LANG[z.tag - 1]}: Beginn und Ende sind gleich.`);
        schedule.push({ day: z.tag, start: z.von.value, end: z.bis.value });
      }
      const pause = feldPause.value.trim() ? Number(feldPause.value) : 0;
      if (!Number.isInteger(pause) || pause < 0 || pause > 240) return fehler("Die automatische Pause muss zwischen 0 und 240 Minuten liegen.");
      const ab = feldAb.value.trim() ? parseStunden(feldAb.value) : 0;
      if (ab == null || ab < 0 || ab > 24 * 60) return fehler("„Ab Schichtlänge“ bitte in Stunden angeben, z. B. 6.");
      try {
        await changeSichern("settings", "global", {
          ...zustand.dataset.einstellungen,
          id: "global",
          schedule,
          autoBreakMinutes: pause,
          autoBreakAfterMinutes: ab,
          missedShiftReminder: feldNachfragen.checked,
        });
        meldung("Arbeitsplan gespeichert.");
        zeigeRoute();
      } catch (e) {
        fehler(e.message);
      }
    } },
      h("div", { class: "plan" }, zeilen.map((z) => z.el)),
      h("p", { class: "unter" }, "Sonntags ist in Deutschland Arbeit nur in Ausnahmen erlaubt, z. B. in Gastronomie oder Pflege."),
      h("div", { class: "feld-reihe" },
        feld("Automatische Pause (Minuten)", feldPause, "Wird abgezogen, wenn keine Pause gestempelt ist."),
        feld("Erst ab Schichtlänge (Stunden)", feldAb, "Gesetzlich: ab 6 h mindestens 30 min, ab 9 h 45 min.")),
      h("div", {}, h("label", { class: "plan_tag" }, feldNachfragen, "Nachfragen, wenn laut Plan nichts gestempelt ist")),
      h("div", { class: "knopf_reihe" }, h("button", { class: "btn", type: "submit" }, "Speichern"))));
}
