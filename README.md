<p align="center">
  <img src="web/logo.svg" width="96" alt="Zeiterfassung logo">
</p>

# Zeiterfassung

Self-hosted time tracking for one person: an **Android app**, a **Docker server**
and a **web interface**. Offline first: you can clock in without a connection,
and the app syncs with the server later. No cloud, no trackers, no ads.

The app and the web interface are in German.

## Features

- **Clock in and out** on the home screen, with a home screen widget, or from the
  ongoing notification (pause, resume and clock out right from the notification).
  A shift started by mistake is discarded with the trash icon in the top right.
- **Your day as "from – to" segments**: below the clock card, work and breaks
  alternate. Tap a segment to change both times (with a clock picker) or to
  delete it. A shift lasts at least one minute.
- **Breaks with times**, so they can be proven, whether clocked live or entered
  later (any number per shift).
- **Reminder** if you are still clocked in after 9 hours (configurable).
- **Work schedule**: enter your usual hours per weekday. If nothing is clocked
  15 minutes after a planned start, the app sends a notification ("Forgot to
  clock in?") with buttons to enter the standard times or mark the day as sick
  or vacation. Or just dismiss it.
- **Sick days and vacation**: enter single days or a date range. A range only
  counts your scheduled work days. These days count like worked hours.
- **Automatic break**: if you never clock breaks, a fixed break (for example
  30 minutes) is deducted at clock-out, optionally only from a certain shift
  length. It is marked as "automatic" in the record.
- **Light, dark or follow the system**, with several accent colors, in the app
  and in the web interface.
- **Offline first**: every change is stored locally on the phone first (Room
  database), and a background sync exchanges it with the server.
- **Pay calculation** without surcharges: an hourly wage with a start date, or a
  monthly salary. The paid hours per month are capped (for example 35 h).
  Anything above the cap goes to the **overtime account**.
- **The overtime account only grows**: it is never drawn down when you work less.
  Manual entries (also negative) are possible.
- **Complete history**: every change is logged with a timestamp. The PDF export
  shows for each row whether it was clocked live or entered later, and when it
  was last changed (append-only, nothing is overwritten).
- **Export** as PDF and CSV per month.
- **Daily backups** on the server (default: 3 a.m., the last 30 are kept).
- **Web interface** as a simple single-page app (no build step, no external CDNs)
  with the same features as the app: today (clock in, segments), overview,
  calendar, months, overtime account, wages and rules, export, backups and
  settings. On Android phones it offers the app as a direct download.

## Quick start

### 1. Start the server (for example on ZimaOS)

1. GitHub Actions builds the image for every tag
   (`git tag v1.0.0 && git push origin v1.0.0`) and publishes it as
   `ghcr.io/<github-name>/zeiterfassung`. If you fork the project, put your own
   GitHub name into `docker-compose.yml` (or uncomment `build: .` and build the
   image on the server).
2. Import it: ZimaOS → Compose → new project → paste `docker-compose.yml`.
3. Start it. The server is then reachable at `http://<server-ip>:15648`.

On the first visit, the web interface asks you to **set up** a username and a
password. There is exactly **one** user.

### 2. Install the Android app

1. Get the APK: the easiest way is to open the web interface on your phone, which
   offers the app directly. Otherwise, download it from **Releases** (built for
   every tag) or as an artifact of the CI run. Without keystore secrets it is a
   debug APK, which is fine for personal use.
2. Install it on the phone (allow installing from unknown sources).
3. In the app, open **"Mehr" → "Server & Anmeldung"**, enter the server address
   (for example `http://192.168.1.50:15648` or the Tailscale address) and sign in.
   The device token is stored encrypted in the Android Keystore.
4. Under "Mehr", add a wage rule (hourly wage or monthly salary) and the monthly cap.

### Recommended: access through Tailscale

Instead of opening ports to the internet, install Tailscale on the server (ZimaOS
app) and on the phone. The server is then reachable at a stable Tailscale address,
also on the go, and the app accepts the address without a warning (private
network). HTTPS is still recommended, but not required inside your own network.

## Configuration

All settings come from environment variables; nothing is hard-coded. Set them in
`docker-compose.yml` under `environment`:

| Variable            | Default         | Meaning                                       |
|---------------------|-----------------|-----------------------------------------------|
| `ZE_PORT`           | `15648`         | HTTP port of the server                       |
| `PUID` / `PGID`     | `1000`          | User and group the server runs as (Docker)    |
| `ZE_TIMEZONE`       | `Europe/Berlin` | Time zone for day and month boundaries        |
| `ZE_BACKUP_KEEP`    | `30`            | Number of daily backups to keep               |
| `ZE_BACKUP_HOUR`    | `3`             | Hour of the daily backup (0–23)               |
| `ZE_DATA_DIR`       | `./data`        | Data folder (in the container: `/data`)       |
| `ZE_SECURE_COOKIES` | `auto`          | Secure cookie: `auto` = only over HTTPS       |
| `ZE_TRUST_PROXY`    | –               | `true` if a reverse proxy runs in front of it |
| `ZE_ADMIN_USER`     | –               | Optional bootstrap user (first setup)         |
| `ZE_ADMIN_PASSWORD` | –               | Password for the bootstrap user               |

## Backups and restore

- The server **automatically backs up** the whole database **every day** to
  `data/backups/` (one entry per day, older ones are removed).
- To restore, copy the backup you want into `data/` and restart the container.
- Also recommended: back up `data/` with ZimaOS backup or rsync.

## Development

Requirements: Java 21 (the Gradle wrapper handles the rest) and the Android SDK
for the app.

```bash
# All tests (server and shared calculation logic):
./gradlew :shared:test :server:test

# Build the Android app (needs the Android SDK):
./gradlew :android:assembleDebug

# Run the server locally:
./gradlew :server:run
```

On Windows, if the project lives on a network drive (UNC path), run Gradle from a
mapped drive letter.

Layout:

```
shared/    shared data model and calculation logic (used by app, server and tests)
server/    Ktor server: API, sync, login, PDF/CSV, backups, serves the web interface
android/   Android app (Kotlin, Jetpack Compose, Room, WorkManager, Glance widget)
web/       web interface (vanilla JS single-page app, served by the server)
```

## Security

- Passwords are hashed with bcrypt. Failed logins are limited per IP and user.
- Session cookies are HttpOnly; `Secure` is set automatically over HTTPS.
- Strict Content Security Policy, no external content, no CDNs.
- App tokens are stored encrypted in the Android Keystore (AES/GCM).
- The app warns about server addresses that are neither HTTPS nor a private network.

## License

[MIT](LICENSE)
