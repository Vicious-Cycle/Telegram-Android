# Pyxelor (Final Release Candidate)

64-bit (`arm64-v8a`) Android GitHub client built with **Kotlin**, **Jetpack Compose**, **C++ / JNI (CMake + miniz)**, and **R8**.

## Highlights
- **Zero-CLI Zip-to-Repo**: Native C++ extraction (`miniz`) with Zip Slip, Zip Bomb, & Symlink protection, root-folder alignment, `.gitignore` junk filter, and Pre-push Secret Guard.
- **Security Hardened**: Android Keystore (`EncryptedSharedPreferences`) token vault, `allowBackup=false`, `usesCleartextTraffic=false`, BiometricPrompt gate, and no plaintext tokens in WorkManager DB.
- **Offline Queue & Background Sync**: `WorkManager` with network constraints and progress/completion notifications.
- **Automated 64-bit CI/CD**: GitHub Actions builds and signs with R8 on `v*` tags.
