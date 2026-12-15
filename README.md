# Vovatrix AI

**Your AI workspace for Android.** A native, lightweight assistant built around provider choice, private local storage and a clean chat experience.

Vovatrix AI is the Android-focused application in this repository. It is written in Kotlin with Jetpack Compose and is designed to work on everyday Android phones without bundling a large local language model.

## Android app

- Native Android chat UI with streaming responses.
- Google Gemini and OpenAI-compatible API connections.
- Bring your own provider key and choose your model.
- API keys encrypted with Android Keystore (AES-GCM).
- Conversation history stored locally in private app storage.
- Optional tap-to-speak voice input and Android text-to-speech replies.
- Bounded history and request context to keep memory use predictable.
- No developer-hosted backend, analytics, telemetry or embedded API keys.

**Build:** Open the repository's Actions tab and run **Android APK**. Download the **Vovatrix-AI-debug-APK** artifact from the completed workflow. It contains an installable debug-signed APK.

See [ANDROID.md](ANDROID.md) for setup, provider configuration, build instructions and Android-specific limitations.

## Repository layout

- android/ — native Vovatrix AI Android application and Gradle build.
- showcase/tauri/ — original desktop Tauri application and its Node sidecar.
- showcase/roamies/ — desktop UI source.
- .github/workflows/android-apk.yml — Android CI and APK artifact build.
- LICENSE and THIRD_PARTY_NOTICES.md — license and dependency notices.

## Desktop project lineage and license

The existing desktop code was originally developed as [Roamies by KenKaiii](https://github.com/KenKaiii/Roamies). This repository retains that desktop code and its license notices; the Android app is a separate native client created for this repository. The repository is licensed under AGPL-3.0. Preserve the license, copyright notices and corresponding-source obligations when redistributing modified versions. See [LICENSE](LICENSE), [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) and [ANDROID.md](ANDROID.md).

## Privacy

Messages are saved only in the Android app's private storage. API keys are encrypted using Android Keystore. When you send a message, the conversation context is sent to the AI provider configured in Settings. Provider privacy policies, usage limits and billing terms apply. The app includes no analytics or telemetry.
