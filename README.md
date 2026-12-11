# All in One

Android app with simple tools for students.

- **Calculator**: basic + scientific, history, memory, Indian/international digit grouping, auto-fit long numbers
- **Image to PDF**: camera or gallery, reorder/rotate, page size, margins, quality or "keep under X KB", scan look, history
- **PDF to Image**: page grid with selection, page ranges, JPG/PNG, resolution, save to gallery or ZIP, history

## Builds and updates

Every push to `main` builds a test APK with GitHub Actions and publishes it as a GitHub Release (`build-N`).
Test builds are signed with a fixed test key (`app/allinone-test.keystore`), so each new APK installs as an upgrade over the old one.
The test app has an **Update** button on the home screen that finds the newest release.

The shared test key is for test builds only. Use a separate, secret key for the Play Store.
