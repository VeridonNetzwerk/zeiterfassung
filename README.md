<picture>
  <source media="(prefers-color-scheme: dark)" srcset=".github/assets/banner-dark.webp">
  <img alt="Zeiterfassung: know what you worked, and what you should be paid" src=".github/assets/banner-light.webp">
</picture>

<p align="center">
  Track your working hours on your phone, keep the data on your own server.<br>
  Open source, works offline, no cloud, no ads, no tracking.
</p>

<p align="center">
  <a href="LICENSE"><img alt="License" src="https://img.shields.io/github/license/VeridonNetzwerk/zeiterfassung?style=flat-square&color=1d5ca8"></a>
  <a href="https://github.com/VeridonNetzwerk/zeiterfassung/releases"><img alt="Latest release" src="https://img.shields.io/github/v/release/VeridonNetzwerk/zeiterfassung?style=flat-square&color=26b3b8"></a>
  <a href="https://github.com/VeridonNetzwerk/zeiterfassung/stargazers"><img alt="Stars" src="https://img.shields.io/github/stars/VeridonNetzwerk/zeiterfassung?style=flat-square&color=0b3d86"></a>
  <a href="https://github.com/VeridonNetzwerk/zeiterfassung/issues"><img alt="Open issues" src="https://img.shields.io/github/issues/VeridonNetzwerk/zeiterfassung?style=flat-square&color=5d6b78"></a>
  <a href="https://github.com/VeridonNetzwerk/zeiterfassung/actions/workflows/ci.yml"><img alt="CI" src="https://img.shields.io/github/actions/workflow/status/VeridonNetzwerk/zeiterfassung/ci.yml?branch=main&style=flat-square&label=tests"></a>
  <img alt="Android and Docker" src="https://img.shields.io/badge/runs%20on-Android%20%2B%20Docker-10233f?style=flat-square">
</p>

<p align="center">
  <a href="#features">Features</a> &nbsp;·&nbsp;
  <a href="#requirements">Requirements</a> &nbsp;·&nbsp;
  <a href="#quick-start">Quick start</a> &nbsp;·&nbsp;
  <a href="#configuration">Configuration</a> &nbsp;·&nbsp;
  <a href="#build-it-yourself">Build it yourself</a> &nbsp;·&nbsp;
  <a href="#contributing">Contributing</a>
</p>

*Zeiterfassung* is German for "time tracking". It is made for employees who want their own
record of their hours, independent of what the employer writes down.

> **Upgrading from 1.x?** The app has a new, permanent signature. Sync it once, uninstall
> the old app, install the new one and sign in again. Your data comes back from the server.

## Features

<picture>
  <source media="(prefers-color-scheme: dark)" srcset=".github/assets/overview-dark.webp">
  <img alt="Overview with hours per month, overtime account and what the employer still owes" src=".github/assets/overview-light.webp">
</picture>

**Expected and received pay.** Enter your hourly wage or monthly salary, and the app works
out what each month should pay. Add what you really received, and you see at once whether
something is missing, in money and in hours.

**Overtime account.** Choose how you are paid: the hours you worked up to a limit, the same
hours every month, or everything you worked. Extra hours go to your overtime account. With the
same hours every month, missing hours become minus hours. You can add manual entries at any time.

<table>
<tr>
<td width="25%" valign="top">
<img alt="Today page with a running shift" src=".github/assets/phone-today.webp"><br>
<b>One tap to clock in.</b> In the app, from the widget or the notification. Every stretch of
work and every break gets its own line. Tap it to correct the times.
</td>
<td width="25%" valign="top">
<img alt="Calendar with shifts, a sick day and a public holiday" src=".github/assets/phone-cal.webp"><br>
<b>Calendar.</b> Shifts, sick days, vacation and the public holidays of your country and
region. If you like, paid holidays count like worked days.
</td>
<td width="25%" valign="top">
<img alt="Month with worked hours, limit and expected pay" src=".github/assets/phone-months.webp"><br>
<b>Months.</b> Worked, payable, overtime, expected pay and what was paid out, for each month.
</td>
<td width="25%" valign="top">
<img alt="Language and country settings" src=".github/assets/phone-lang.webp"><br>
<b>Your language and country.</b> They set currency, date and time format, first day of the
week and holidays.
</td>
</tr>
</table>

**Reminders.** Enter your usual hours. If nothing is clocked 15 minutes after a planned
start, the app asks whether you forgot, with buttons for the usual hours, a sick day or
vacation. It stays quiet on public holidays. It also reminds you to clock out after 9 hours,
or whatever you set.

**Proof.** Every change is logged with a timestamp and nothing is overwritten. The PDF shows
for each shift whether it was clocked live or added later. There is a CSV for your own
calculations.

**14 languages.** English, German, Spanish, French, Italian, Japanese, Korean, Dutch, Polish,
Brazilian Portuguese, Russian, Turkish, Simplified and Traditional Chinese, in the app, the
web interface, the notifications and the PDF.

Also: automatic breaks, light and dark mode, several accent colors, landscape layout, daily
backups and restoring them with one click.

**Not included:** taxes, surcharges and several users. One server belongs to one person.

## Requirements

- **Android 8 or newer** for the app. It also works without a server.
- **Docker** for the server, on a normal PC, a NAS, ZimaOS, CasaOS or a Raspberry Pi with a
  64-bit system (images for `amd64` and `arm64`).
- **A way to reach your server on the go**, if you want to sync outside your home network.
  [Tailscale](https://tailscale.com) works well and needs no open ports.

## Quick start

### 1. Start the server

1. Put [docker-compose.yml](docker-compose.yml) into an empty folder.
2. Run `docker compose up -d` there. On ZimaOS or CasaOS, import the file as a custom app
   instead.
3. Open `http://<server-ip>:15648` and create your account.
4. Choose your language and country. Working hours can be entered now or later.

### 2. Install the app

1. Open the web interface on your phone. It offers the app for download. You can also get
   `zeiterfassung.apk` from the
   [releases](https://github.com/VeridonNetzwerk/zeiterfassung/releases).
2. Allow the installation from this source when Android asks.
3. On the first start, tap **I already use Zeiterfassung on a server**, enter the address and
   sign in.

From now on you can clock in anywhere. Without a connection, the app stores everything on
the phone and syncs later.

## Configuration

Everything has a sensible default. To change something, set it under `environment` in
`docker-compose.yml`.

<details>
<summary><b>Environment variables</b></summary>

| Variable | Default | Meaning |
|---|---|---|
| `ZE_PORT` | `15648` | HTTP port of the server |
| `PUID` / `PGID` | `1000` | User and group the server runs as |
| `ZE_TIMEZONE` | `Europe/Berlin` | Time zone until you choose one in the web interface |
| `ZE_BACKUP_KEEP` | `30` | Number of daily backups to keep |
| `ZE_BACKUP_HOUR` | `3` | Hour of the daily backup (0–23) |
| `ZE_DATA_DIR` | `./data` | Data folder (in the container: `/data`) |
| `ZE_SECURE_COOKIES` | `auto` | `auto` = secure cookies only over HTTPS |
| `ZE_TRUST_PROXY` | – | `true` behind a reverse proxy |
| `ZE_ADMIN_USER` / `ZE_ADMIN_PASSWORD` | – | Create the account at the first start |
</details>

<details>
<summary><b>Backups, restoring and moving to a new server</b></summary>

The server backs up its database every day to `data/backups/`. Under **Backups** in the web
interface you can download a backup or restore it.

To move, download a backup, set up the new server and choose **Restore from file** there.
In the app, open **More → Server & sign-in → Change server** and sign in at the new address.
Entries that only exist on the phone are transferred too.

Before restoring, the current state is saved as another backup. Your password and signed-in
devices stay as they are, and your phone gets the restored state with the next sync.

A backup on the same disk does not help when the disk fails. Copy `data/` somewhere else too.
</details>

<details>
<summary><b>Security</b></summary>

- Passwords are hashed with bcrypt, and failed sign-ins are limited per address and user.
- The web interface loads nothing from other servers and has a strict content security policy.
- The app stores its token encrypted in the Android Keystore, and it warns about addresses
  that are neither HTTPS nor a private network.
- Do not open the port to the internet without HTTPS. Use Tailscale or a reverse proxy.
</details>

<details>
<summary><b>Where the country data comes from</b></summary>

Public holidays come from the Python package
[holidays](https://github.com/vacanza/holidays) and are bundled for 2025 to 2035, so nothing
is looked up online. For a few countries the settings also show the legal minimum break, with
the law as the source in [countries.json](shared/src/main/resources/countries.json).

Laws and contracts differ. Treat all of this as a help, not as legal advice.
</details>

## Build it yourself

You need Java 21, and the Android SDK for the app.

```bash
git clone https://github.com/VeridonNetzwerk/zeiterfassung.git
cd zeiterfassung
./gradlew :shared:test :server:test   # tests
./gradlew :server:run                 # server on http://localhost:15648
./gradlew :android:assembleDebug      # app
docker build -t zeiterfassung .       # Docker image
```

| Folder | What |
|---|---|
| `shared/` | Data model, calculation, languages, countries and holidays |
| `server/` | Server with sync, PDF, CSV and backups (Ktor, SQLite) |
| `android/` | App (Kotlin, Jetpack Compose) |
| `web/` | Web interface (plain JavaScript, no build step) |

## Contributing

Bugs, questions and ideas are welcome as
[issues](https://github.com/VeridonNetzwerk/zeiterfassung/issues). A clumsy translation or a
wrong holiday in your country is worth reporting too. [CONTRIBUTING.md](CONTRIBUTING.md)
explains how to fix one yourself.

If you like Zeiterfassung, a star helps others find it.

## Built with

[Kotlin](https://kotlinlang.org) ·
[Ktor](https://ktor.io) ·
[Jetpack Compose](https://developer.android.com/compose) ·
[SQLite](https://sqlite.org) ·
[OpenPDF](https://github.com/LibrePDF/OpenPDF) ·
[holidays](https://github.com/vacanza/holidays)

## A note on AI

Large parts of this project, meaning code, texts and graphics, were made with the help of AI
(Claude by Anthropic, and a local Qwen model for the translations). The translations were
checked automatically and in samples, not by native speakers. If something reads wrong,
please report it.

## License

© 2026 VeridonNetzwerk. [MIT](LICENSE)
