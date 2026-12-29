# RoboTutor

An interactive Android English speaking tutor featuring **Nova**, an expressive 3D humanoid robot with real-time human-like voice conversations, gentle grammar coaching, Hinglish explanations, and cloud-synced Phrasebook & Talk Logs.

## Building an Installable APK on GitHub

1. Push this repository to GitHub using the **GitHub** button in AI Studio (or `git push`).
2. Open the **Actions** tab in your GitHub repository and select **Build Android APK** (it runs automatically on every push to `main`/`master` or manually via **Run workflow**).
3. Once the workflow completes, download **`RoboTutor-debug-apk`** from the **Artifacts** section and install `app-debug.apk` on your Android phone.

> Note: `debug.keystore.base64` is included so the Debug APK built on GitHub preserves the exact signing SHA-1 required for Google Sign-In and Firebase services.

### Optional Signed Release APK
To also generate a release-signed APK in GitHub Actions, add these Repository Secrets in **Settings → Secrets and variables → Actions**:
- `UPLOAD_KEYSTORE_BASE64`: Base64-encoded `.jks` keystore (`base64 -w 0 my-upload-key.jks`)
- `STORE_PASSWORD`: Keystore password
- `KEY_PASSWORD`: Key password (alias `upload`)
