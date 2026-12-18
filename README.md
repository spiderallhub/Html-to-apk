# Spider Translate

A native Android translation app built with Kotlin, Jetpack Compose and Google ML Kit on-device translation.

## Features
- English, Hindi and other supported languages
- Source/target language selection and swap
- Automatic language-model download when Translate is tapped
- On-device translation after the model is downloaded
- Copy translated text and clear input
- Dark modern interface

## Build
1. Open this folder in Android Studio (recent version).
2. Allow Gradle sync and install Android SDK 35 if prompted.
3. Connect an Android phone with USB debugging enabled, or use an emulator.
4. Select **Build > Build Bundle(s) / APK(s) > Build APK(s)**.
5. APK is normally created at `app/build/outputs/apk/debug/app-debug.apk`.

Requires JDK 17. First build needs internet to download Gradle dependencies. The first translation for a language pair also needs internet to download the ML Kit language model. After the model is downloaded, translation runs on-device.

## Notes
- This is a starter project, not a signed Play Store release.
- For Play Store distribution, create a signed release AAB in Android Studio.
- Translation quality and available language pairs depend on ML Kit support.
