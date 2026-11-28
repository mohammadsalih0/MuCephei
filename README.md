# Mu Cephei

A serene, local-first nostalgic diary application and academic research suite for Android, crafted with 100% Jetpack Compose and Material 3. Inspired by Herschel's Garnet Star, **Mu Cephei** provides a calm and intimate notebook experience enriched with hybrid AI (on-device LLM and remote providers), a safety filter layer, encrypted V2.9 backups, WebRTC internet sync and P2P mesh synchronization, and an advanced academic web browser.

---

## Key Features

### Serene Journaling & Feed Layouts
- **Handwritten Aesthetic**: Notebook interface with standard typography and customizable text scaling.
- **List & Grid View Modes**: Toggle seamlessly between multi-column grid layouts and detailed single-column list feeds.
- **Enhanced Notes & Organization**: Organize entries with tags, folders, location metadata, source app chips, and checklists.
- **Instant Search & Reaction Filtering**: Filter entries by keyword search or sticker reaction categories.
- **Favorites & Multi-Select**: Pin cherished memories and manage entries in batch.
- **Drag-and-Drop & Sketch Pad**: Reorder entries easily and sketch ideas with built-in sync.

### Hybrid AI Companion & Web Search
- **Remote & On-Device AI**: Connect your own remote provider and API key (Gemini, xAI, custom servers) encrypted with hardware-backed Android Keystore (AES-GCM), alongside local model execution.
- **Ask AI Chat Sheet**: Interactive chat UI with persisted history, note-level AI actions, and a brainstorm dialog.
- **Web Search Integration**: AI web search via DuckDuckGo Lite, Searx, or Bing/Google RSS with article text extraction (jsoup) and smart context retrieval (`ContextRetriever`).
- **Image Generation & Personalization**: Text-to-image generation via configured remote providers and dedicated AI personalization settings.
- **Cloud Transcription**: Voice transcription alongside existing local audio features.

### Safety Layer
- **AdultHostFilter**: Blocks adult sites in the Oasis browser and AI web fetcher using built-in lists, weekly-refreshed StevenBlack hosts lists, and custom domains.
- **ImagePromptGuard**: On-device prompt filter for image generation that handles obfuscation like letter swaps and spacing, blocking explicit terms and minors.

### Oasis Browser & Research Hub
- **Advanced Browsing**: Tab strip, floating panels, floating action button (FAB), Ask-AI button, find bar, and desktop user-agent mode.
- **Academic Speed Dial**: Quick access to leading academic search engines and preprint repositories.
- **Robust Web Support**: External-app intents with fallbacks, error pages, and image-under-finger handling powered by `androidx.webkit` and `jsoup`.

### Theming & Glass Engine
- **Expanded Scene Themes**: ~17 scene-based themes including Desert Dawn, Winter, Twilight, Starry Night, Sunrise, Sunset, Dusk, Blue Hour, Daylight, Night, Oasis, Spring, Canyon, Aurora, Towering Sands, Fireflies, Farmhouse, and custom-image palettes.
- **Glassmorphism Engine**: Powered by `GlassTheme`, `GlassKit`, `SceneryMotion`, and `DayThemes` for frosted transparency across surfaces.
- **Garnet Star Explorer**: Animated living portrait and explorer of Mu Cephei.
- **Dynamic Launcher Icon**: Adapts to system and theme styles.

### Multimodal Memory Attachments
- **Voice Recording & Live Transcription**: Voice recorder widget and real-time speech-to-text transcription via Android SpeechRecognizer.
- **Media & Lightbox Viewer**: Camera capture, downsampled thumbnails, interactive video playback, and full-screen image lightbox with pinch-to-zoom.
- **Photo Strip & Inline Images**: Rich visual attachment layouts within notes.

### Rebuilt Sync, Backup & Crash Recovery
- **WebRTC Internet Sync**: Phone-to-phone sync over WebRTC hole punching (public STUN, DTLS, no central server) with QR and text invites.
- **P2P Mesh Discovery**: Local peer discovery with multicast permission support.
- **V2.9 Backup Engine**: Comprehensive encrypted backup covering all database tables, preferences, attachments, drawings, voice notes, and Oasis cookies/logins in a password-protected vault.
- **CrashGuard**: Detects unclean exits and offers recovery.

### Onboarding & Updates
- **First-Run Intro Walkthrough**: Animated story-style walkthrough with sounds, skip buttons, and swipe tutorials.
- **Advanced Updater**: ETag caching, resumable downloads, SHA-256 verification, forced updates, and snoozing.

---

## Architecture & Tech Stack

| Component | Technology |
| :--- | :--- |
| **Language** | Kotlin 2.x |
| **UI Framework** | Jetpack Compose, Material 3, 3-Page Horizontal Pager (`Capsule`, `Haven`, `Oasis`) |
| **AI & LLM Runtimes** | MediaPipe Tasks GenAI, Remote AI Providers (Gemini, xAI, Custom), Android Keystore |
| **Database** | Room Database v3 (SQLite with WAL mode & Coroutine Flows) |
| **Networking & Sync** | WebRTC, Sockets, OpenVPN, ZXing (QR), jsoup, `androidx.webkit` |
| **Cryptography** | AES-256-GCM, PBKDF2 Key Derivation, Hardware-backed Android Keystore |
| **Min SDK** | 26 (Android 8.0 Oreo) |
| **Target SDK** | 36 (Android 15+) |

---

## Build & Setup Instructions

### Prerequisites
- Android Studio Jellyfish / Ladybug or newer
- JDK 17+
- Android SDK API Level 36

### Building the Project

1. **Clone the repository**:
   ```bash
   git clone https://github.com/mohammadsalih0/MuCephei.git
   cd MuCephei
   ```

2. **Build Debug APK**:
   ```bash
   ./gradlew assembleDebug
   ```

3. **Install on connected device**:
   ```bash
   ./gradlew installDebug
   ```

4. **Run Unit Tests**:
   ```bash
   ./gradlew test
   ```

---

## License

Distributed under the **Apache License 2.0**. See `LICENSE` for details.
