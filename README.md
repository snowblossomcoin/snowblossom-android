# SnowBlossom Android v2

Android wallet client for [SnowBlossom](https://snowblossom.org), modeled on the desktop IceLeaf client (minus embedded full-node mode), built with Kotlin + Jetpack Compose + Material 3.

## Features

- **Wallets**: Multiple wallets per network, balances (confirmed / unconfirmed / spendable), random wallet name generator (`NonsenseWordList` + `SeedWordList`), wallet details with biometric/PIN-gated seed reveal and non-seed key warnings, and per-wallet storage mode selection:
  - **Device-Locked Vault**: Stored in `noBackupFilesDir/device_wallets/`, encrypted per `.wallet` file with a non-exportable Android Keystore AES-256-GCM key (StrongBox with TEE fallback), excluded from all backups and device transfers.
  - **Google Account Backup**: Stored in `filesDir/synced_wallets/`, explicitly whitelisted for Android's E2E-encrypted Auto Backup (`backup_rules.xml` & `data_extraction_rules.xml`) so wallets restore automatically on a new device.
  - Switch storage modes safely per wallet (writes and verifies destination before removing source).
- **Biometric / Device PIN Gate**: Protects broadcasting transactions and revealing recovery seeds (toggleable under Node → Security & Key Storage).
- **Create / Import Wallet**:
  - HD Seed (12-word BIP39 secp256k1)
  - PQC Lite (`Falcon-512`)
  - PQC1 (`secp256k1` + `DSTU4145` + `SPHINCS+ haraka_128s` + `Dilithium5`)
  - QHard (`secp256k1` + `RSA-8192` + `DSTU4145`)
  - Old Standard (`secp256k1`)
  - Import BIP39 Seed
  - Import `xpub` (watch-only)
- **Receive**: Unused address display, QR code generation, copy & Android share sheet, manual fresh address generation.
- **Send**: Destination address with camera QR scanner (pure open-source ZXing, no Google Play Services required), exact `BigDecimal` SNOW-to-flakes parsing, "All" send-all toggle, public extra data (with `base64:` support), full transaction preview + IceLeaf's 6-second review countdown before broadcast.
- **Activity**: Wallet transaction history and full address list with used/unused status and per-address balances.
- **Node & Settings**: Mainnet / Testnet switcher, parallel node racing across Seed (`grpc+tls://` via OkHttp + `SnowTrustManagerFactorySpi` OID `2.5.29.134` key pinning), Seed Fallback (`grpc://`), and Custom URI list, plus an on-device ECDSA + PQC self-test.

## Building & Testing

1. **Sync SnowBlossom core JARs from `~/git/snowblossom.git`** (runs Bazel and atomically copies JARs into `app/libs/`):
   ```bash
   ./scripts/sync-snowblossom-core.sh
   ```

2. **Build Debug & Release APKs**:
   ```bash
   ./gradlew assembleDebug assembleRelease
   ```
   - Debug APK: `app/build/outputs/apk/debug/app-debug.apk`
   - Release APK (R8-minified, ~6.8 MB): `app/build/outputs/apk/release/app-release.apk`

3. **Run JVM unit tests**:
   ```bash
   ./gradlew testDebugUnitTest
   ```

4. **Run Android instrumented tests** (requires connected device or `snowblossom_api35` emulator):
   ```bash
   ./gradlew connectedDebugAndroidTest
   ```

5. **Install onto a USB-connected Android phone**:
   ```bash
   ~/Android/Sdk/platform-tools/adb install -r app/build/outputs/apk/release/app-release.apk
   ```
