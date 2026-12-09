# HomeVoice — Offline Wake-Word Android Voice Client for HomeServer

[![Android Build](https://github.com/Jduroncortiz/HomeVoice/actions/workflows/ci.yml/badge.svg)](https://github.com/Jduroncortiz/HomeVoice/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)
[![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF.svg)](app/src/main/java/com/homeserver/homevoice/)
[![Android SDK 26+](https://img.shields.io/badge/Android-API%2026%2B%20(Oreo%2B)-3DDC84.svg)](app/build.gradle.kts)
[![Offline STT: Vosk](https://img.shields.io/badge/Wake%20Word-Offline%20Vosk-0ea5e9.svg)](https://alphacephei.com/vosk/)

**HomeVoice** is an always-ready Android companion voice assistant engineered for **[HomeServer (`homeserver-platform`)](https://github.com/Jduroncortiz/homeserver-platform)**. Built with **Kotlin**, **Jetpack Compose (Material 3)**, and an Android **Foreground Microphone Service**, it performs **100% offline wake-word and smart-home grammar recognition** on-device via **Vosk**—dispatching domestic control intents over your local LAN while supporting Bluetooth SCO room speakerphones, automatic night-mode microphone scheduling, and optional grounded Q&A fallback.

![HomeVoice Jetpack Compose UI Overview](docs/images/homevoice-ui-overview.svg)

---

## System Architecture

```mermaid
stateDiagram-v2
    [*] --> Idle_NightCheck: Foreground Service Started
    Idle_NightCheck --> Paused_NightMode: Auto Mode & within Night Window
    Paused_NightMode --> Idle_NightCheck: Poll /homestatus-config.json (awake)
    Idle_NightCheck --> WakeListening: Offline Vosk Grammar Active

    WakeListening --> PromptAck: Wake Phrase Detected ("oye casa" / "oye home voice")
    PromptAck --> CommandCapture: Route Audio (Phone Mic or Bluetooth SCO Warmup)

    CommandCapture --> HomeServerDispatch: Smart-Home Intent Recognized
    CommandCapture --> GeminiFallback: Open-Ended Question Triggered
    CommandCapture --> WakeListening: Cancel / End Phrase ("nada más", "eso es todo")

    HomeServerDispatch --> FollowUpWindow: POST /api/v1/voice/intent -> TTS Spoken Reply
    GeminiFallback --> FollowUpWindow: Grounded Spanish Answer -> TTS Spoken Reply
    FollowUpWindow --> CommandCapture: Multi-Turn Follow-Up Utterance
    FollowUpWindow --> WakeListening: Window Timeout or End Phrase
```

### Core Capabilities

- **100% Offline Wake-Word & Constrained Command Grammar (`HomeVoiceService.kt`)**:
  - Embeds `vosk-android` (`0.3.75`) so continuous wake-word listening never streams ambient home audio to the cloud.
  - Customizable wake phrases, domain-specific Spanish smart-home command phrases (lighting, HVAC/airco, fans, switches), and natural conversation-closing phrases.
- **Bluetooth SCO Speakerphone & Audio Routing (`BluetoothAudioRouter.kt`, `HomeVoiceSpeaker.kt`)**:
  - Fine-grained millisecond sliders for Bluetooth SCO channel warmup, TTS prompt-to-capture delay, end-of-speech silence detection, and retry backoff so external Bluetooth room speakerphones never clip prompts or initial syllables.
- **Night-Mode Microphone Scheduling (`NightModeClient.kt`)**:
  - In **Auto** mode, periodically polls HomeServer's `/homestatus-config.json` schedule and suspends the microphone automatically during quiet hours.
- **Untracked Local Endpoint & Credential Hygiene (`HomeVoiceConfig.kt`)**:
  - Zero hardcoded LAN IPs, server URLs, Bearer tokens, or API keys in source control.
  - Supports compile-time local defaults via git-ignored `homevoice.properties` (see [`homevoice.properties.example`](homevoice.properties.example)) and runtime configuration in `SharedPreferences` (explicitly excluded from Android cloud backup and device transfer via [`backup_rules.xml`](app/src/main/res/xml/backup_rules.xml) and [`data_extraction_rules.xml`](app/src/main/res/xml/data_extraction_rules.xml)).

---

## Configuration & Build

### 1. Optional Untracked Compile-Time Defaults (`homevoice.properties`)

To pre-populate your local LAN `HomeServer` endpoint on fresh installs without committing network addresses:

```bash
cp homevoice.properties.example homevoice.properties
```

Edit `homevoice.properties` (ignored by Git):

```properties
HOMEVOICE_DEFAULT_SERVER_URL=http://homeserver.local
HOMEVOICE_DEFAULT_NIGHT_CONFIG_URL=http://homeserver.local/homestatus-config.json
HOMEVOICE_DEFAULT_DEVICE_NAME=LivingRoomNode
HOMEVOICE_DEFAULT_HOME_LOCATION=
```

### 2. Build & Install via Gradle / Android Studio

```bash
./gradlew assembleDebug
```

Open the **Conexiones** tab in the app to enter your `HomeServer` URL, `Bearer` token, and (optionally) a Gemini API key for general-knowledge voice Q&A.

---

## Project Layout

```text
HomeVoice/
├── app/
│   ├── build.gradle.kts                          # Compose + Vosk + untracked homevoice.properties loader
│   └── src/main/
│       ├── AndroidManifest.xml                   # Foreground microphone, boot & Bluetooth permissions
│       ├── assets/model-es/                      # Embedded offline Spanish Vosk acoustic model
│       ├── java/com/homeserver/homevoice/
│       │   ├── MainActivity.kt                   # 5-tab Material 3 Jetpack Compose UI
│       │   ├── HomeVoiceService.kt               # State machine: wake word -> capture -> dispatch -> follow-up
│       │   ├── HomeVoiceApiClient.kt             # HomeServer /api/v1/voice/intent REST client
│       │   ├── HomeVoiceGeminiClient.kt          # Optional grounded Spanish Q&A client
│       │   ├── NightModeClient.kt                # HomeServer quiet-hours schedule poller
│       │   ├── BluetoothAudioRouter.kt           # Bluetooth SCO / headset routing controller
│       │   ├── HomeVoiceSpeaker.kt               # Android TTS voice-style synthesis wrapper
│       │   └── HomeVoiceConfig.kt                # SharedPreferences persistence & defaults
│       └── res/xml/                              # Cloud-backup & device-transfer credential exclusions
├── docs/images/homevoice-ui-overview.svg         # UI screen overview diagram
└── homevoice.properties.example                  # Template for untracked local endpoint defaults
```

---

## Third-Party Attributions & License

- Application source code is licensed under the [MIT License](LICENSE).
- Offline speech recognition uses **[Vosk Android](https://github.com/alphacephei/vosk-android)** and the bundled Spanish acoustic model (`vosk-model-small-es-0.42` in `app/src/main/assets/model-es/`), distributed by **Alpha Cephei / AC Technologies LLC** under the **Apache License 2.0**.
