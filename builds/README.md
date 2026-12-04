# Artify Builds

This repository builds Android packages only. The standard universal APK targets Android 10+; the Android 7 legacy APK targets Android 7.0+; Android TV and Wear OS are separate Android variants. There is no iOS or desktop application target in this repository.

- Standard Android: `Artify-v5.3.1-universal.apk`
- Android 7 legacy: `Artify-v5.3.1-android7.apk`
- Android TV: `Artify-tv-v5.3.1.apk`
- Wear OS: `Artify-wear-v5.3.1.apk`

Build locally with `./gradlew :app:assembleRelease`. A configured release signing key is required for a distributable signed APK.
