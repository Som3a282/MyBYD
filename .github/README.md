# MyBYD (English + Arabic)

A modified version of [BYDMate](https://github.com/AndyShaman/BYDMate) by AndyShaman for BYD head units (DiLink), with an English and Arabic interface, right-to-left layout and offline Arabic voice commands. No Telegram, no donation windows.

**Unofficial.** Not made by, connected to or approved by BYD. BYD is a trademark of its owner.

- **Download:** [Releases](https://github.com/Som3a282/MyBYD/releases/latest)
- **Guide:** [README.en.md](../README.en.md)
- **Test list for the car:** [docs/CAR_TEST_CHECKLIST.md](../docs/CAR_TEST_CHECKLIST.md)

The app checks this page for a newer release and offers to install it. The original BYDMate is signed with another key, so it has to be removed before the first install.

## Publishing an update

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts` and add the changes to `CHANGELOG.en.md`.
2. Push a tag with the same number, for example `v1.0.1`. GitHub Actions builds the signed APK and publishes the release, once the signing secrets are set up as described in `.github/workflows/apk.yml`. Without them, build it with `./gradlew :app:assembleRelease` and attach the APK to the release by hand.

## Licence

GPL-3.0-or-later, see [LICENSE](../LICENSE). Copyright (C) 2026 AndyShaman and contributors; changes in this version are under the same licence.
