# Jarvis for Android

Hands-free AI voice assistant supporting **English, Hindi, and Hinglish** commands, phone automation, numbered screen overlays, safety guardrails, floating conversational orb, and Gemini AI via Firebase AI Logic.

## Download APK from GitHub

Every push to `main` (or manual run in **Actions → Build Jarvis Android APK → Run workflow**) automatically compiles and publishes the APK:

1. **Direct Phone Download (Recommended):** Open the **Releases** section of your GitHub repository and tap **`Jarvis-Android.apk`** to download and install directly.
2. **From Actions:** Open the **Actions** tab → click the latest **Build Jarvis Android APK** run → download the **`Jarvis-Android-APK`** artifact.

### Optional Signed Release APK
To also generate a signed `Jarvis-Android-release.apk` automatically in GitHub Actions, add these Repository Secrets under **Settings → Secrets and variables → Actions**:
- `KEYSTORE_BASE64`: Base64-encoded `.jks` upload keystore (alias `upload`)
- `STORE_PASSWORD`: Keystore password
- `KEY_PASSWORD`: Key password
