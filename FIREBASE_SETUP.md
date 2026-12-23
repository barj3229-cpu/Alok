# VaultX – Firebase Setup, Security Checklist & APK Build Guide

## 1. Provisioned Firebase Backend
This project is wired to a live Firebase project via `app/google-services.json` and `app/src/main/res/values/firebase_applet_config.xml`:
- **Database**: Named Firestore Enterprise database (`R.string.firestore_database_id`) — never `(default)`.
- **Authentication**: Google Sign-In via Jetpack `CredentialManager` (`GetSignInWithGoogleOption` + `GetGoogleIdOption`).
- **Firestore Security Rules**: `firestore.rules` (deployed & tested with `firestore.test.js`).
- **Cloud Backup**: AES-256-GCM ciphertext chunks (`users/{uid}/vault_chunks/{chunkId}`) support end-to-end encrypted backup and restore for files up to **650 KB** right out of the box.

## 2. Enabling Optional Firebase Products in the Console
### A. Firebase Cloud Storage (for large videos & files > 650 KB)
1. Open the **Firebase Console** → select your project (`gen-lang-client-0170953021`).
2. Navigate to **Build → Storage → Get started** and choose your region.
3. Deploy the provided strict Storage rules:
   ```bash
   firebase deploy --only storage
   ```
   Rules are located at `/storage.rules` (blocks all unauthenticated/cross-user access and enforces `encrypted == 'AES-256-GCM'` metadata).
4. Add `implementation(libs.firebase.storage)` (via `firebase-storage` in the BoM) to `app/build.gradle.kts` and upload encrypted `.enc` files directly from `VaultCloudRepository.uploadEncryptedFile()`.

### B. Email/Password Authentication, Verification & Password Reset (optional)
1. Open **Firebase Console → Build → Authentication → Sign-in method**.
2. Enable **Email/Password**.
3. Wire `createUserWithEmailAndPassword`, `sendEmailVerification`, `signInWithEmailAndPassword`, and `sendPasswordResetEmail` in `AuthManager.kt` if deploying outside AI Studio.

### C. Firebase App Check (recommended for production)
1. Open **Firebase Console → Build → App Check → Apps**.
2. Register the Android app with **Play Integrity** for release builds.

## 3. Security Testing Checklist
- [x] AES-256-GCM chunked streaming encryption with per-file random 256-bit DEKs (`AesGcmChunkedCrypto.kt`)
- [x] Unique 12-byte GCM IV per chunk (`8-byte random prefix || 4-byte chunkIndex`)
- [x] AAD binds `fileId || chunkIndex || isFinalChunk` to prevent reordering/truncation/swapping
- [x] Android Keystore hardware-backed preferred wrapping keys (`KeystoreManager.kt`)
- [x] Separate Master Key, directory, and Room scope for Decoy Vault
- [x] PBKDF2-HMAC-SHA256 (120,000 iterations) salted PIN hashing with constant-time compare
- [x] Rate-limiting exponential cooldown after 5 failed PIN attempts
- [x] `FLAG_SECURE` dynamic screenshot / screen-recording / recents blocking
- [x] Zero broad storage permissions (`READ_MEDIA_*` / `READ_EXTERNAL_STORAGE` not requested)
- [x] Original gallery media never deleted automatically
- [x] In-memory streaming video decryption via `EncryptedMediaDataSource` (zero plaintext written to disk)
- [x] `android:allowBackup="false"` in `AndroidManifest.xml`
- [x] Zero-trust `firestore.rules` & `storage.rules` verified via `firestore.test.js`
- [ ] Run penetration review on target device OS versions prior to store release

### Known Limitations
- VaultX does **not** claim protection against rooted devices, compromised operating systems, or physical hardware key extraction.
- Decoy mode isolates content and keys inside the app, but cannot hide app installation or total storage usage on the device.
- If a user loses **both** their device Keystore keys and their 24-character Recovery Key, encrypted files cannot be decrypted.

## 4. Building APKs
### Debug APK
```bash
./gradlew :app:assembleDebug
```
Output: `app/build/outputs/apk/debug/app-debug.apk`

### Release APK
1. Provide signing environment variables (`KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD`) or use your CI/CD secret manager.
2. Build the release artifact:
```bash
./gradlew :app:assembleRelease
```
Output: `app/build/outputs/apk/release/app-release.apk`

### Running Unit & Rules Tests
```bash
# Local JVM encryption & PIN tests
./gradlew :app:testDebugUnitTest

# Firestore security rules tests (with emulator on port 8085)
FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js
```
