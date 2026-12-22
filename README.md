# Ranked-gym

An offline-first Android fitness journal with a 3D muscle map, workout planning, gamified progression, nutrition tracking and local backups.

<img src="docs/screens/home-clean.png" width="300" alt="Ranked-gym home screen in a clean test profile">

## Features

- Record training sets, workout plans, rest periods, progress and body measurements.
- Explore a 3D anatomy model and track muscle group activity.
- Log food, water and recipes with local food data, barcode scanning and on-device label recognition.
- Local ranks, XP, achievements, statistics, widgets and reminders.
- Optional Health Connect integration and app PIN protection.
- Portable RGYM backup and restore; no account or application Internet permission.
- English and Russian UI. Android 14 or newer.

The app is intended for recording personal training, not diagnosis or professional medical or nutrition advice. Exercise animations and calculations are informational; external technique review is not complete.

## Download

The signed public APK and SHA-256 will be listed in GitHub Releases after release checks and publication. Do not install unofficial builds.

### Moving from the earlier local/test-signed version

The public release uses a different certificate. Android normally rejects installing it directly over the old test-signed package. **Do not uninstall your existing app until you have exported and verified an RGYM backup outside the app**, and know its password if encrypted. See [migration guide](docs/release/MIGRATION.md). No direct update across certificates is promised.

### Build from source

Use Android SDK 36, platform build tools and a compatible JDK (the project was built with the Android Studio JBR). From the project root:

```sh
./gradlew :domain:test :app:assembleDebug :app:lintDebug
```

On Windows use `gradlew.bat`. A debug APK is for development. Unlike public releases, each developer's debug signing identity is local. Release signing is configured with environment variables; never put a private key, password, local data or RGYM backup in Git. See [signing guide](docs/release/SIGNING.md).

## License

Original Ranked-gym source code: [MIT](LICENSE). Third-party datasets, anatomical models, fonts, OCR resources and libraries **retain their own licenses**; the MIT license does not relicense those assets or their adaptations. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) and the in-app Licenses and sources page.

## Русский

Ranked-gym — офлайн-дневник тренировок, питания и прогресса с интерактивной анатомией. Android 14+. Локальные записи хранятся на устройстве; архив RGYM позволяет перенести их. Перед переходом с тестовой версии обязательно сохрани отдельную проверенную копию. Приложение не заменяет врача или тренера.

