# ✨ Mu Cephei

A serene, local-first diary and research notebook for Android, built entirely with Jetpack Compose and Material 3. Inspired by Herschel's Garnet Star, **Mu Cephei** pairs a calm, intimate notebook with on-device AI, optional remote AI providers, a built-in browser, encrypted backups, and phone-to-phone sync, all under a frosted-glass theme engine with animated scenery. The app is organised as a three-page pager: **Capsule** (your notes), **Haven** (your AI companion), and **Oasis** (your browser).

<img width="2400" height="1500" alt="mockup-overview" src="https://github.com/user-attachments/assets/51e85970-a6c9-452a-a74d-3b64603700c0" />


---

## 🌸 Key Features

<img width="1080" height="1920" alt="mockup-capsule" src="https://github.com/user-attachments/assets/a608f73e-5b4c-4ea2-b809-9fbddde7a5a0" />


### 📖 Capsule: Notes & Journaling
- **Feed layouts**: switch between grid and list views, with draft/done tracking and status filters.
- **Organisation**: tags, folders, optional location, and a record of the source app a note came from.
- **Checklists**: dedicated checklist views and utilities.
- **Search & reactions**: filter by keyword or by reaction (emotion and sticker categories).
- **Favorites, multi-select, and drag-and-drop** for managing entries in batch.
- **Share to Mu Cephei**: an inbox that receives text and files shared from other apps.
- **Markdown**: rendering and editing helpers, plus inline images inside notes.

### 🎙️ Attachments & Creativity
- **Voice memos** with a waveform recorder and inline micro-player.
- **Voice transcription**: on-device or via a cloud provider.
- **Photos & video**: camera capture, a glass photo viewer, a photo strip, and an in-app video player.
- **Sketch pad** with live sync, plus a collaborative canvas and sticker overlay.
- **Files**: embedded PDFs and documents that open with the system intent.

<img width="1080" height="1920" alt="Mockup 3" src="https://github.com/user-attachments/assets/6a854b36-3351-48f1-a9f6-09c8e4ac086b" />


<img width="1080" height="1920" alt="mockup-haven" src="https://github.com/user-attachments/assets/4cc58dff-8fa6-481e-b204-9fbf849c6c05" />


### 🤖 Haven: AI Companion
- **On-device inference** with full privacy, using **MediaPipe** (`.bin`, `.task`, `.litertlm`), and **Llama.cpp** (`.gguf`). ExecuTorch (`.pte`) is not wired in yet.
- **Remote AI (optional)**: connect your own API key for Anthropic, Google Gemini, Mistral, xAI (Grok), DeepSeek, Groq, OpenRouter, Perplexity, or any OpenAI-compatible custom endpoint. Keys are encrypted with a hardware-backed Android Keystore (AES-GCM).
- **Ask AI**: a chat sheet with saved history and optional web search.
- **Note AI actions**: summarize, explain, define, and analyze directly from a note, plus a brainstorm dialog.
- **Smart context**: a retriever picks only the relevant passages of a note or web page, so small on-device models stay within their context window.
- **Web search for AI**: DuckDuckGo Lite, a self-hosted Searx instance, or Bing/Google news feeds, with article text extraction.
- **Image generation**: text-to-image through your configured remote provider (where it supports drawing).
- **Personalization**: tune how the assistant responds to you.
- **Model manager**: scan, import, and switch models from `Downloads/Mu Cephei/Models` or internal storage.

> Models from OpenAI (including Whisper) are intentionally not supported.

<img width="1080" height="1920" alt="Mockup 2" src="https://github.com/user-attachments/assets/1890a28e-999e-4241-a09c-9b16c76a9e3b" />



<img width="1080" height="1920" alt="mockup-oasis" src="https://github.com/user-attachments/assets/abff397e-a526-4ef4-b76b-4045b30ac922" />


### 🌐 Oasis: Browser & Model Hub
- **Multi-tab browsing** with a tab strip, floating panels, and persistent state.
- **Academic speed dial** for quick access to scholarly search engines and repositories.
- **Find-in-page**, desktop-site mode, pull-to-refresh, and edge-swipe back/forward navigation.
- **Ask AI button** to query a page without leaving it.
- **Smart link handling** with external-app intents and fallbacks, and friendly error pages.
- **Direct model downloads** (`.gguf`, `.task`, `.bin`, `.litertlm`, `.pte`) into your model folder.
- **Privacy controls** for history, cookies, cache, saved logins, and download logs.
- **Adult-site blocking** in the browser and the AI web fetcher, using a built-in list, a weekly-refreshed public list, and your own custom domains.


<img width="1080" height="1920" alt="mockup-themes" src="https://github.com/user-attachments/assets/ea6ce7f2-8d17-4815-98df-8e2c1632dfb8" />


### 🎨 Themes & Glass Engine
- **18 scene-based themes**, each a full scene (sky, light, silhouettes) under frosted glass: Desert Dawn, Winter, Twilight Gradient, Starry Night, Sunrise, Sunset, Dusk, Blue Hour, Daylight, Night, Oasis (default), Spring, Canyon, Aurora, Towering Sands, Fireflies, Farmhouse, and Ushiro.
- **Custom image themes**: extract a palette from your own wallpaper, with adjustable blur and overlay.
- **Animated scenery** and a Garnet Star animation and explorer.
- **Auto-night mode** and edge-to-edge system bars.
- **Dynamic launcher icon**.
- Older theme names from previous versions migrate automatically to the closest current theme.

### 🔒 Backup, Sync & Reliability
- **Backup format V2.9**: includes every database table, all preferences, attachments, drawings, voice notes, wallpapers, Ask AI history, and Oasis browser data. API keys can be included in a vault protected by a six-character password. Restores are verified, snapshot the current state first, and write the database in a single all-or-nothing transaction.
- **Encrypted backups**: AES-256-GCM with password-derived keys.
- **Local P2P sync**: direct device-to-device reconciliation over your network using a room code or QR pairing, with automatic discovery.
- **Internet sync**: phone-to-phone over a WebRTC data channel (hole punching with public STUN servers, DTLS-encrypted). Phones exchange small sealed invites via QR, photo, or text, so no server of ours is involved. The existing end-to-end AES-GCM sync engine runs on top. *Best effort: strict NATs (common on mobile data) can block direct connections, and there is no relay.*
- **OpenVPN integration**: import `.ovpn` profiles for private tunnels.
- **Crash recovery**: detects unclean exits and offers recovery, while ignoring normal swipe-aways.
- **In-app updates**: cached version checks, resumable downloads, an APK package/version check before install, and SHA-256 verification when the release's `version.json` carries a checksum (see Releasing). Supports snoozing and forced updates.

---

## 🛠️ Architecture & Tech Stack

| Component | Technology |
| :--- | :--- |
| **Language** | Kotlin |
| **UI** | Jetpack Compose, Material 3, 3-page pager (`Capsule`, `Haven`, `Oasis`), custom glass UI kit |
| **On-device AI** | MediaPipe Tasks GenAI, Llama.cpp (GGUF) |
| **Remote AI** | HTTPS streaming to provider APIs; keys stored via Android Keystore (AES-GCM) |
| **Web search & extraction** | DuckDuckGo Lite, Searx, Bing/Google RSS, jsoup |
| **Database** | Room (schema version 3) with Coroutine Flows |
| **Media** | Coil (with SVG support), Media3 ExoPlayer, Palette |
| **Browser** | Android WebView, `androidx.webkit`, SwipeRefreshLayout |
| **Sync** | Java sockets, WebRTC (`webrtc-sdk`), ZXing (QR), Gson, OpenVPN config parser |
| **Cryptography** | AES-256-GCM, PBKDF2, DTLS (WebRTC) |
| **Min SDK** | 26 (Android 8.0) |
| **Target SDK** | 36 |
| **Compile SDK** | 37 |
| **ABIs** | `arm64-v8a` by default; add `-PallAbis` for `armeabi-v7a` and `x86_64` |

**Source layout** (`com.mucephei.app`): `ai/` (engines, remote AI, web search, retrieval), `safety/` (host and prompt filters), `sync/` (P2P, internet link, backup, crash guard), `theme/` (glass engine, scenery, palettes), `ui/` (screens, components, intro, dialogs), `data/` (Room, models, repository), `update/`, `util/`.

---

## 🚀 Build & Setup

### Prerequisites
- **Android Studio**: latest stable
- **JDK**: 21 (the project compiles to Java 21)
- **Android SDK**: API 37 (compile) and the NDK/CMake components for native libraries

### Build

```bash
git clone https://github.com/mohammadsalih0/MuCephei.git
cd MuCephei

# Debug APK (arm64-v8a only)
./gradlew assembleDebug

# Include every ABI (emulators, 32-bit phones)
./gradlew assembleDebug -PallAbis

# Install on a connected device
./gradlew installDebug
```

Release builds are signed using `SIGNING_STORE_FILE`, `KEY_STORE_PASSWORD`, `ALIAS`, and `KEY_PASSWORD` (environment variables) or `signing.*` entries in `local.properties`. Releases are built and published by GitHub Actions when a version tag is pushed.

### Releasing
1. Bump `versionCode` and `versionName` in `app/build.gradle.kts` **and** `version.json`.
2. Write the changelog in the `changelog` field of `version.json`; CI uses it for the GitHub Release notes.
3. Build the release APK, then run `scripts/stamp-release.sh path/to/MuCephei-vX.Y.apk` to write its SHA-256 into `version.json`. An empty `sha256` means the updater cannot check the download's hash.
4. Push a tag, e.g. `git tag v3.0 && git push origin v3.0`.

---

## ⚠️ Notes & Limitations
- Internet sync is best effort and may not connect on some mobile networks.
- The adult-site filter and image-prompt guard are first lines of defence, not guarantees.
- Remote AI features send your prompts to the provider you choose; on-device models never leave your phone.

---

## 📜 License

Distributed under the **Apache License 2.0**. See `LICENSE` for details.
