# Android releases

GitHub Actions builds and signs release APKs for both Android apps, then attaches them to a GitHub Release. A release starts when a version tag such as `v1.2.0` is pushed, or when **Actions → Android release → Run workflow** is used with a version tag.

The release assets are named:

- `ROVYN-Car-v1.2.0.apk`
- `ROVYN-Owner-v1.2.0.apk`

Both APKs are signed with the same release key. Keep that key backed up securely: Android only accepts an in-place update when it is signed with the same key. Do not commit the keystore or its passwords.

## One-time GitHub setup

Create a long-lived release key in a secure location. For example, with a Java `keytool` installation:

```sh
keytool -genkeypair -v \
  -keystore rovyn-release.jks \
  -alias rovyn-release \
  -keyalg RSA -keysize 4096 -validity 10000
```

Back up `rovyn-release.jks` securely. Then add these repository secrets under **Settings → Secrets and variables → Actions → New repository secret**:

| Secret | Value |
|---|---|
| `ROVYN_RELEASE_KEYSTORE_BASE64` | Base64 encoding of the keystore file, with no line breaks |
| `ROVYN_RELEASE_KEY_ALIAS` | `rovyn-release` (or the alias selected above) |
| `ROVYN_RELEASE_STORE_PASSWORD` | Keystore password |
| `ROVYN_RELEASE_KEY_PASSWORD` | Key password |

On Linux or macOS, create the base64 value with `base64 -w 0 rovyn-release.jks` (on macOS, use `base64 < rovyn-release.jks | tr -d '\n'`). In PowerShell, use:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("rovyn-release.jks"))
```

Treat the base64 output as a secret because it contains the full signing key. Never paste it into source files, issues, or logs. Remove the encoded copy from your clipboard after adding the repository secret.

## Publish a release

After all four secrets are set:

```sh
git tag v1.0.1
git push origin v1.0.1
```

Or run the workflow manually and enter `v1.0.1`. The workflow validates the tag, builds both `release` variants, signs and verifies both APKs, assigns the tag version as `versionName`, uses the workflow run number as `versionCode`, and publishes both assets to the GitHub Release.

The workflow cannot create signed releases until the repository signing secrets are configured. Protect the `main` branch and release tags according to the project's release policy.
