# StudiKitEZ Android

This is the fresh Flutter app project. Its Android application ID is
`studikitesz.avkings.app`; it installs separately from the previous app.
The UI is new; the existing site and app-auth flow remain the source for
sign-in and batch data.

## Run and test

From this directory:

```powershell
flutter pub get
flutter analyze
flutter test
flutter run
```

Google sign-in opens the existing `studikitesz.pages.dev/app-auth` flow and
returns through `studikitesz://auth`. Phone OTP and batch requests use the existing StudiKitEZ API.

## Firebase setup

The supplied Firebase configuration does not contain a client for
`studikitesz.avkings.app`. Register this Android package in Firebase and add its
new `google-services.json` under `android/android/app/` before enabling
Firebase messaging. The local configuration file is intentionally ignored by
Git.
