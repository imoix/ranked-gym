# A26.01: lock, device authentication, Recents

## Integration

1. Copy the four app AppLock*26.kt files and AppLockPolicy26Test.kt.
2. Add the android.permission.USE_BIOMETRIC manifest permission. There are no new library dependencies; APIs work with minSdk 34.
3. In MainActivity, add a lateinit AppLockHost26 field. Construct AppLockHost26(this) after super.onCreate, before setContent and before STARTED. Set content to AppLockGate26(appLock26) { App(vm, ...existing routes...) }. Preserve the existing intent parsing and Edge-to-Edge.
4. Forward start26 from onStart after super and resume26 from onResume after super. Forward pause26 from onPause before super and stop26 from onStop before super.
5. In Pages.kt call AppLockSettings26() before BackupPanel.
6. In BackupPanel, replace OpenDocument launcher with rememberProtectedOpenDocument26("backup") and CreateDocument with rememberProtectedCreateArchive26. Call the returned functions instead of .launch. The payload callbacks do not change.
7. In ImportScreen25, replace OpenDocument launcher with rememberProtectedOpenDocument26("exchange"), then call as a function. Preserve the route opening ExchangeHub25 and its import mode via rememberSaveable. Reset preview mode if the volatile preview vanished. Do not save JSON or secrets in Android SavedState.
8. In AutoBackupPanel26, replace OpenDocumentTree launcher with rememberProtectedArchiveFolder26, then call as a function. The callback resets both passwords; keep both as plain remember, not rememberSaveable.

## Behavior

- All three options default off. Recents masking may be enabled without a PIN.
- PIN protection locks on cold start and on STOP, with the window secured on PAUSE. Protected Compose UI/dialogs are absent while locked. Failed/cancelled authentication and Android Back do not disclose data. Back exits the task.
- Standard PBKDF2-HMAC-SHA256 and non-exportable Android Keystore MAC key protect the PIN verifier. Persistent retry state consumes the attempt before validating. The small atomic device-only settings/verifier file lives under noBackupFilesDir. It does not go in the app .rgym archive, Android backups, logs or Git. No PIN-recovery bypass and nothing deletes journal data.
- Optional strong platform biometrics uses an operation-bound Keystore key that is invalidated when enrollment changes. It does not accept the Android device PIN as fallback. Use the app PIN, then reconfigure biometrics in app settings, after enrollment changes.
- Widget/notification clicks queue existing routes; only unlocked composition receives them. Wallpaper/launcher widget values and notification text are separate Android surfaces, not hidden by this app-window preference, as explained in settings.
- Deferred SAF wrappers cover manual backup open/create, auto-backup folder choice and exchange import. Only a URI is held transiently. Outbound share/export screens retaining a private draft only in local Compose state may be closed by a background lock and need to be opened again. Do not put private drafts in SavedState to retain them.
- The app lock is a local UI gate, not a claim that the Room database is encrypted. Archive encryption is separate.

## Verification

A26 lock source compiled standalone against actual A25 app classes, Android 36 SDK and cached Kotlin/Compose APIs. Synthetic JVM source tests cover disabled default, lock after stop/restart, explicit disable, rejection of stale or duplicate proof, late enable, ASCII PIN validation, persistent retry time. No phone, emulator, ADB, real credentials, or real account used.

Android 16 matrix remains to run with a separate synthetic profile:
- Cold launch, resume from Recents, wrong/cancelled PIN/prompt and OS Back. No diary until successful local proof.
- Repeat from training/supplements notifications and launcher widget entry.
- Open backup/exchange files and choose auto-backup folder; picker result remains behind lock and arrives after successful proof. Cancel never restores or writes; chosen folder never prefills a secret.
- Check Recents screenshot hidden when enabled. Existing system notification and widget display outside the app are unchanged.
- Change biometric enrollment; old bound key must not authenticate. Use PIN, then explicitly re-enable biometrics.
- Verify device-only protection records absent in .rgym archive and Android data transfer. Run app lint for API contract.
