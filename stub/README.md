# Scrapps launcher stub

A template APK with one invisible activity. Scrapps turns it into a "remote app" that shows up
in the app drawer like an installed app: per remote app it rewrites the strings in the compiled
`AndroidManifest.xml` (package name, label, and the meta-data naming the Scrapps package, saved
device, remote app and shortcut nonce), swaps the two icon PNGs, signs the result with a key in
the Android Keystore and installs it (Shizuku, ADB to the phone itself, or the package installer).

Launching the stub starts Scrapps' `AppShortcutActivity`, which checks the nonce and opens the
remote app in a virtual display.

The placeholders below must stay in sync with `StubApk.kt`:

- package `dev.pschmitt.scrapps.stubtemplate`
- label `SCRAPPS_LABEL_PLACEHOLDER`
- meta-data values `SCRAPPS_TARGET_PLACEHOLDER`, `SCRAPPS_DEVICE_PLACEHOLDER`,
  `SCRAPPS_APP_PLACEHOLDER`, `SCRAPPS_NONCE_PLACEHOLDER`
- icon layers: the 4×4 PNG is the foreground, the 2×2 PNG the background
