# Daily Helper (Android)

Personal Android app with switchable features. Android 8.0+ (minSdk 26), Kotlin.

## Features
1. **Silent at prayer times**: master switch plus one switch per prayer (Fajr, Dhuhr, Asr, Maghrib, Isha).
   Times are calculated on the phone with the official Umm Al-Qura University method (Adhan library,
   `CalculationMethod.UMM_AL_QURA`: Fajr 18.5°, Isha 90 min after Maghrib, 120 min in Ramadan).
   City picker (25 Saudi cities, default Jeddah) or automatic phone location. Silent duration (default 20 min),
   optional start delay after adhan, silent or vibrate. The previous ringer mode is restored afterwards.
2. **Call recording**: records incoming and outgoing calls to `Android/data/app.dailyhelper/files/Music/CallRecordings`.
   On Android 10+ it needs the "Daily Helper call recording" accessibility helper switched on. It records through the
   microphone, so the other person is quieter unless the speaker is on. On Samsung phones the built-in
   Phone app recorder (Settings > Record calls > Auto record calls) records both sides and is recommended.

## Version 2.0 additions
- Separate silent minutes per prayer, Friday Jumu'ah mode (own minutes, optional early start).
- Ramadan: Taraweeh extra silence after Isha, suhoor and iftar reminders (active only in Ramadan, Umm Al-Qura Hijri calendar).
- Home screen widget: today's times and a countdown to the next prayer.
- Silent at saved mosques (Google Play geofencing, needs "Allow all the time" location).
- Qibla compass.
- Recordings: auto-delete after N days, copy to Music/Daily Helper Calls (survives uninstall), send to Google Drive, contact names.
- App lock (fingerprint, face or phone PIN) and language picker: English, Arabic, Urdu (right-to-left supported).

## Adding a feature
Implement `core/Feature` and add it to `core/FeatureRegistry`. The home screen shows a card with a switch for it.

## Build
`./gradlew assembleDebug` produces `app/build/outputs/apk/debug/app-debug.apk`.
