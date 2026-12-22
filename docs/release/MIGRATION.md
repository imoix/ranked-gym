# Moving from the test-signed Ranked-gym to the public release

1. Open the current working app and create a manual RGYM archive. Choose a folder outside the application directory. Keep a second backup copy; preserve the password privately if encrypted.
2. Check the archive's format and contents using the app's preview; use a separate Android profile/device for a real restore test. Ensure your data is available after that test, including the diary, profile, and settings. Stop if verification fails.
3. The existing and public APKs have different certificates. Do not attempt to bypass Android signature checks. Android will normally refuse in-place installation; do not remove anything until you have a verified backup, and choose explicitly to migrate.
4. Once ready, install the official signed APK on a clean test device/profile, import the verified archive and check records and settings, then decide whether to migrate the primary installation.
5. Keep the old APK and archive until the public version works for you. Local PIN and biometric settings may need setting up again. Downgrade and backward archive compatibility are not guaranteed.

The maintainer will publish the exact APK hash and verified test results. No physical-device restore is claimed based on emulator tests alone.

