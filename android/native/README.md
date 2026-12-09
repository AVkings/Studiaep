# StudiKitEZ — native Android app (Kotlin + Compose)

New app, built from scratch against the existing backend. The Flutter project in
`../android/` is untouched and still builds on its own.

- Application id: `studikitesz.avkings.app`
- Version: `versionCode 27`, `versionName "v27"`
- minSdk 24, targetSdk 35, compileSdk 35
- Gradle: 8.14 · AGP 8.11.1 · Kotlin 2.2.20 · Compose BOM 2024.09.03

A different application id and a different signing key make this a **separate
app**. The old APK keeps its own data. Nothing is overwritten.

## Build

```bash
cd android/native
JAVA_HOME="C:/Program Files/Android/Android Studio/jbr" ./gradlew :app:assembleDebug
JAVA_HOME="C:/Program Files/Android/Android Studio/jbr" ./gradlew :app:assembleRelease
```

Output: `app/build/outputs/apk/debug/app-debug.apk` and
`app/build/outputs/apk/release/app-release.apk`.

Release is signed with the local debug keystore for now. Replace
`signingConfig = signingConfigs.getByName("debug")` with a real keystore before
publishing an update path you must keep permanent.

## Backend contract (as found in the repo)

| Need | Route / rule |
|---|---|
| Gate proof | `x-sk-app-key` (server env `APP_API_KEYS`) **or** `x-sk-site` from `GET /api/site/boot` |
| Google sign-in | open `${SITE}/app-auth?app=studikitesz&redirect=studikitesz://auth&state=…`, then `POST /api/auth/app-login {action:"exchange",code}` |
| Phone OTP | `POST /api/auth/send-otp`, `POST /api/auth/verify-otp` |
| Session | `x-sk-session` header, 30 days |
| Profile | `GET /api/auth/app-me` |
| Onboarding | `POST /api/auth/app-onboarding` (name, email, 10-digit mobile, batches) |
| Catalogue | `GET /api/courses/batches`, `GET /api/courses/content?content=&folder=` |
| Playback | `GET /api/media/play` (key + device_id, returns `file_url`, `file_type` 1=PDF 2=video) |
| Realtime chat / feed / calls | Firestore (project `studiki`), open rules for `threads`, `posts`, `calls` |
| Devices | `POST /api/devices/register` |
| Security | `POST /api/security/event` (`screenshot`, `usb_debug`, …) |
| Premium design | `GET /api/app/design`, `POST /api/auth/customize` |

The app key is empty by default. Put it in `local.properties` as
`APP_API_KEY=…` and it is compiled into `BuildConfig`. Without it the app uses
the short-lived site token (refreshed on a 403).

Firebase starts from code with the `studiki` public config, because
`google-services.json` only registers the old package id. Add the new package in
the Firebase console later if you want the plugin back.

## What works now

Splash, auth (Google via Custom Tab, phone OTP), onboarding, dashboard
(greeting, progress ring, streak, week strip, batches, announcements), explore +
folder browser, video (ExoPlayer: speeds, ±10s, resume, secure flag) and PDF
(PdfRenderer) viewers, threads + chat over Firestore, community feed with likes
and posting, profile with 13 monochrome themes, FCM service with channels and
full-screen intents, periodic USB-debugging sweep, call screen shell.

## Known gaps

- WebRTC media is not wired. `CallActivity` is a shell; signalling uses Firestore
  `calls/{id}` per the rules, but the peer connection is not implemented.
- Downloads (encrypted, resume, manager) are not built.
- Thread fields `participants[]`, `type`, `unreadCount` are not added to the
  backend yet. The app reads `id`, `lastText`, `lastAt`, `kind` so the website
  keeps working.
- Screenshot attempts on secured screens cannot be detected by Android. Only
  content capture is blocked (`FLAG_SECURE`); USB debugging is reported.
- Playback keys are minted locally. If the media vendor checks the `smexgod`
  `valid_keys` document, playback will fail and the key must be written there.
- Premium art packs (3D, anime, manga, Pixar, Avengers) show as locked labels.
  No art assets exist yet.
