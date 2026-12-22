# Signing and release

Developer builds use the SDK debug certificate. Public releases never fall back to that certificate. The release build can be assembled unsigned; installable public APKs must use the maintainer's dedicated signing certificate.

Provide these four environment variables through your local secure credential store:
- RANKEDGYM_RELEASE_STORE (absolute path to a local PKCS12 keystore outside the repository)
- RANKEDGYM_RELEASE_ALIAS
- RANKEDGYM_RELEASE_STORE_PASSWORD
- RANKEDGYM_RELEASE_KEY_PASSWORD

Do not commit their values. Restrict local access. After building with the secret store, verify the APK with Android build-tools apksigner and verify the SHA-256 of the copied APK.

```sh
./gradlew --no-daemon :domain:test :app:testReleaseUnitTest :app:assembleRelease :app:lintRelease
```

Keep a protected backup of the key and its password separately. Do not use a different signing identity for routine updates. If the signing identity is lost, existing installations generally cannot receive updates signed by a new key.

