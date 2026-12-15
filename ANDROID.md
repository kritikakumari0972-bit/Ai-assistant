# Vovatrix AI for Android

The Android app is a native Kotlin + Jetpack Compose application in the android/ directory. It is separate from the existing desktop Tauri application in showcase/tauri.

## Current Android features

- Native conversation interface with incremental streaming responses.
- Google Gemini API support.
- OpenAI-compatible chat-completions support. Configure the HTTPS base URL and model ID for OpenAI, OpenRouter, Groq, DeepSeek or another compatible endpoint.
- API key encryption using AES-GCM with a non-exportable Android Keystore key.
- Local conversation persistence in the app's private storage.
- Optional speech input through Android's speech-recognition activity.
- Optional spoken replies through Android text-to-speech.
- Compact request history and bounded local conversation storage for lower-memory phones.
- No analytics, telemetry, embedded API credentials or background microphone use.

## Build with GitHub Actions

1. Open the repository's Actions tab.
2. Select Android APK.
3. Run the workflow, or push a commit to the Android port branch.
4. Open the completed workflow run and download the Vovatrix-AI-debug-APK artifact.
5. Install app-debug.apk on an Android device. The debug APK is signed automatically for development installs.

The workflow also produces an unsigned release APK. A production release should be signed with a private upload key stored in GitHub Actions secrets. Never commit the keystore or its passwords.

## Build locally

Install JDK 17, Android SDK Platform 35, Android Build Tools and Gradle 8.9. Then run:

    cd android
    gradle testDebugUnitTest assembleDebug

The APK is written to app/build/outputs/apk/debug/app-debug.apk.

## Connect an AI model

Open Settings in the app. Select Google Gemini or OpenAI-compatible API, enter a model ID, HTTPS base URL and your own API key, then save.

Gemini uses the Google Generative Language streaming endpoint. The OpenAI-compatible option appends /chat/completions to the configured base URL unless that path is already present. Model IDs and endpoint availability are controlled by the provider and may change.

The app does not include a free AI server or bundled API key. Provider usage may be subject to that provider's limits, age requirements, billing and terms. Keep API keys private.

## Android-specific scope and limitations

This is a native Android client, not a repackaged desktop binary. The desktop-only cursor overlay, global desktop hotkeys, cross-application mouse/keyboard automation, Windows UI Automation, macOS accessibility helpers, desktop tray integration and bundled desktop speech model are not part of this Android build.

Android voice input is started only after the user taps Voice and grants microphone permission. The current release does not run an always-listening wake word or silently read other apps. Android's system share sheet, explicit file selection and screen-capture consent can be added as separate features with platform-specific permission flows.

## Source and license

The existing desktop application in this repository is based on Roamies by KenKaiii and remains under the repository's AGPL-3.0 license. The Android module is a new native client in this repository. See LICENSE and THIRD_PARTY_NOTICES.md before redistributing modified builds.
