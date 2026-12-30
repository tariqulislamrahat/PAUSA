# PAUSA — Release Signing Instructions

Never commit signing keystores, passwords, or `key.properties` to source control.

## 1. Generate a Release Keystore

```powershell
keytool -genkeypair -v `
  -keystore "$HOME\keystores\pausa-release.jks" `
  -alias pausa-release `
  -keyalg RSA -keysize 2048 -validity 10000
```

Back up the `.jks` file and passwords in a secure password manager.

## 2. Configure Local Signing Credentials

Create an untracked `key.properties` file at the repository root (ensure `key.properties` is listed in `.gitignore`):

```properties
storeFile=C:/Users/<YOU>/keystores/pausa-release.jks
storePassword=<STORE_PASSWORD>
keyAlias=pausa-release
keyPassword=<KEY_PASSWORD>
```

## 3. Wire Signing Config in `app/build.gradle.kts`

Load `key.properties` only when present and assign it to `buildTypes.release.signingConfig`.

## 4. Build & Verify Release APK

```powershell
.\gradlew.bat assembleRelease
apksigner verify --verbose app\build\outputs\apk\release\app-release.apk
```
