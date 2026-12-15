# REX AI — Reverse Engineer Anything AI

## Architecture Overview
- **Android Client (`app/`)**: Native Kotlin + Jetpack Compose + Material 3 application featuring on-device binary AXML/DEX/APK parsing, GitHub repository & ZIP analysis, website HTML/CSS/JS inspection, multi-screen Photo Picker screenshot analysis, LCS diff viewer, and Android Studio `.zip` export.
- **AI Routing**: Uses **Firebase AI Logic** (`gemini-4-hydrogen`, `gemini-4-neon`, `gemini-4-carbon`, and `gemini-3.5-flash-lite` failover) out-of-the-box, plus an optional **Custom OpenAI/vLLM/FastAPI Endpoint** configurable in Settings.
- **Cloud Persistence & Auth**: Google Sign-In via Jetpack Credential Manager + Cloud Firestore (`ai-studio-android-rexai-6c526b24-baf3-43bd-bd02-ea71bc67f292`) protected by zero-trust `firestore.rules`.
- **Optional Self-Hosted Backend (`backend/`, `deployment/`)**: FastAPI server with Androguard APK inspection, isolated Gradle APK build runner, PostgreSQL, Redis, and an optional GPU vLLM profile.

## Running the Optional FastAPI + Docker Stack
1. Navigate to `deployment/`.
2. Start core backend services:
   ```bash
   docker compose up --build -d fastapi postgres redis
   ```
3. To enable self-hosted GPU inference with vLLM:
   ```bash
   docker compose --profile gpu up -d
   ```
4. Open REX AI Settings -> Custom Endpoint, enable **Use Custom AI Endpoint**, and point it to `http://<your-host>:8000/v1` (or `/v1/chat/completions`).

## Firebase & Firestore Rules Validation
- Run security rules unit tests against the local emulator:
  ```bash
  FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js
  ```
- Deploy security rules to Firebase:
  `firestore.rules` is configured for the project's named Firestore database.

## Android Build & GitHub APK Releases
Local build:
```bash
./gradlew :app:assembleDebug
```

Automated GitHub Releases (`.github/workflows/release-apk.yml`):
1. Push this repository to GitHub (or use **Push to GitHub** in AI Studio).
2. Either push a version tag (`git tag v1.0.0 && git push origin v1.0.0`) or run the **Build and Release Android APK** workflow manually from the GitHub **Actions** tab.
3. GitHub Actions compiles the `.apk` and attaches it to a new entry under **GitHub Releases**.

