# Vovatrix AI

**Your AI workspace for Android.** A native, lightweight assistant built around provider choice, local memory, reminders, research and file understanding.

## Android app

- Native Kotlin + Jetpack Compose chat with streaming responses.
- Google Gemini and OpenAI-compatible API connections.
- Configurable primary and fallback model IDs.
- API keys encrypted with Android Keystore (AES-GCM).
- Conversation history stored in app-private storage.
- User-managed memory and deletion controls.
- WorkManager reminders and Android notifications.
- Locally authored reusable Skills (one-use prompt templates).
- Wikipedia-powered research flow with source links.
- WorkManager background-agent queue for longer single-request jobs.
- Optional floating shortcut and user-approved screen capture.
- Image and supported document attachments.
- Optional tap-to-speak voice input and Android Text-to-Speech replies.
- User-enabled floating launcher companion and one-shot, user-approved screen capture.
- Bounded history and attachment sizes for predictable resource use.
- No analytics, telemetry, developer-hosted AI proxy or embedded API keys.

**Build:** Open the repository's Actions tab and run Android APK. Download the Vovatrix-AI-debug-APK artifact from a completed run. See ANDROID.md for setup and limitations.

## Repository layout

- android/ — native Vovatrix AI Android application and Gradle build.
- showcase/tauri/ — original desktop Tauri application and its Node sidecar.
- showcase/roamies/ — desktop UI source.
- .github/workflows/android-apk.yml — Android CI and APK artifact build.
- LICENSE and THIRD_PARTY_NOTICES.md — license and dependency notices.

## Desktop project lineage and license

The existing desktop code was originally developed as Roamies by KenKaiii. This repository retains that desktop code and its license notices; the Android app is a separate native client created for this repository. The repository is licensed under AGPL-3.0. Preserve license, copyright notices and corresponding-source obligations when redistributing modifications. See LICENSE, THIRD_PARTY_NOTICES.md and ANDROID.md.

## Privacy

Messages and imported attachments are stored in the Android app's private storage. API keys are encrypted using Android Keystore. When you chat, attach a file or request research, relevant content is sent to the configured AI provider or the Wikipedia API. The app includes no analytics or telemetry. Provider privacy policies and terms apply.
