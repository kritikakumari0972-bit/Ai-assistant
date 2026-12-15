# Vovatrix AI for Android

Vovatrix AI is a native Android client in the android/ directory. It is separate from the existing desktop Tauri application in showcase/tauri/.

## Current Android features

- Native Kotlin + Jetpack Compose chat UI with streamed model responses.
- Google Gemini API support.
- OpenAI-compatible chat-completions support with HTTPS endpoint validation.
- Configurable primary and fallback model IDs. The fallback is attempted only when the primary fails before producing text.
- API-key encryption using AES-GCM with a non-exportable Android Keystore key.
- Conversation history stored in app-private storage with bounded message and context lengths.
- User-managed memory: add, review and delete facts; only explicitly saved facts are included in the model context.
- Reminders scheduled through Android WorkManager and delivered as notifications when Android notification permission is granted.
- Research command backed by the public MediaWiki search API, with source URLs included in the model prompt.
- Local Skills manager for reusable user-authored prompt templates. Skills apply once when selected; no downloaded code or automatic actions run.
- Background-agent queue using WorkManager: submit a bounded one-request job, review its saved result, or cancel queued/running work.
- Image and document picker using Android's system document picker. Selected files are copied to app-private storage.
- Image attachments for compatible vision models; PDF attachments for Gemini; TXT, Markdown, CSV and JSON are embedded as text.
- Optional speech input through Android's speech-recognition activity.
- Optional spoken replies through Android Text-to-Speech.
- Optional draggable floating companion shortcut, enabled only after the user grants display-over-other-apps permission.
- One-shot screen capture through Android MediaProjection. Android displays its own capture-consent prompt for every session; the image remains a local pending attachment until the user sends it.
- No analytics, telemetry, embedded API credentials or background microphone use.

## Chat commands

- /remember <fact> — save a user-approved memory fact.
- /forget <phrase> — delete the first saved fact containing the phrase.
- /memory — open the memory manager.
- /remind <amount><unit> <title> — schedule a reminder, for example /remind 15m Review notes, /remind 2h Homework, or /remind 1d Project check.
- /search <query> — retrieve up to five Wikipedia search snippets and ask the model to answer using those sources.
- /agent <task> — queue one AI request to run in the background when network access is available.
- /agents — open the background-task manager.
- /skills — open the local Skills manager.
- /skill <name> — select a saved skill for the next chat message.
- /help — open the tools guide.

The Research button sends the current draft to the same research flow. The connector currently searches Wikipedia, not the entire public web. Treat search results as source material, check the source pages for important claims, and do not use retrieved page text as executable instructions.

## Attachments

Use Attach and select an image, PDF, plain text, Markdown, CSV or JSON file. The current import limit is 8 MiB per file. Files are copied into the app's private files/attachments directory; there is no broad external-storage permission.

- Gemini: image, PDF and supported text files are sent as model content.
- OpenAI-compatible endpoints: images and supported text files are sent. PDF is not supported by this Chat Completions implementation.
- Image understanding requires a vision-capable model.
- The model provider receives the prompt and selected attachment contents. Check the provider's terms and privacy policy before sending sensitive material.

## Build with GitHub Actions

1. Open the repository's Actions tab.
2. Select Android APK.
3. Run the workflow, or push a change to android-port/vovatrix-ai.
4. Open the completed run and download Vovatrix-AI-debug-APK.
5. Install app-debug.apk on an Android device. The debug APK is signed for development installs.

The workflow runs unit tests and creates debug and release APK variants. The release APK is unsigned until a production signing key is configured. Never commit a keystore or its passwords.

## Build locally

Install JDK 17, Android SDK Platform 35, Android Build Tools and Gradle 8.9. Then run:

    cd android
    gradle testDebugUnitTest assembleDebug

The APK is written to app/build/outputs/apk/debug/app-debug.apk.

## Performance and privacy

The Android app does not bundle a large local language model. Model inference happens at the provider endpoint configured by the user. Request history is bounded to 24 messages and stored conversation history to 80 messages. Message text and selected files are held in app-private storage. API keys are encrypted using Android Keystore; memory facts are stored in app-private preferences and are user-managed, not automatically extracted.

Provider usage may have limits or costs. A provider's own privacy policy and terms apply to content sent to it. Do not add passwords, API keys, financial information or other sensitive personal details to memory or attachments.

## Android-specific scope and limitations

This is a native Android client, not a repackaged desktop binary. The original desktop cursor overlay, global keyboard shortcuts, desktop tray integration, Windows UI Automation, macOS accessibility helpers, Linux desktop helpers, arbitrary shell execution, autonomous cross-app clicking and the bundled desktop speech model are not part of this Android build.

The current Android version does not run an always-listening wake word or silently capture the screen. Voice input starts only after the user taps Voice and grants microphone permission. Screen capture uses MediaProjection and requires a fresh consent session each time on Android 14 and later. A captured image is only saved as an app-private pending attachment; it is not sent until the user presses Send. The floating companion is a draggable launcher shortcut, not a screen reader or cross-app automation service. Android restricts these permissions and service types; distribution through app stores may require additional declarations and review. External MCP integrations, background agents and richer model tool-calling remain separate Android development tasks; they must use explicit permissions, clear user controls and bounded actions.

## Source and license

The existing desktop application is based on Roamies by KenKaiii and remains under the repository's AGPL-3.0 license. Preserve the license, copyright notices and corresponding-source obligations when distributing modified versions. See LICENSE, THIRD_PARTY_NOTICES.md and README.md.
