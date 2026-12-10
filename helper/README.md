# scrapps helper

Lists the launchable apps of a remote device with their labels and icons.

The app pushes this APK to `/data/local/tmp` and runs it with `app_process` on the
classpath of the bundled scrcpy server, so it borrows the server's `FakeContext` and
`Workarounds` to reach the device's `PackageManager` from the shell user:

```sh
CLASSPATH=/data/local/tmp/scrcpy-server-5.0.1.jar:/data/local/tmp/scrapps-helper.apk \
  app_process / dev.pschmitt.scrapps.helper.Apps 192
```

Output: one JSON object per app (`package`, `activity`, `label`, `adaptive`, `icon` as
base64 PNG). Adaptive icons are rendered with their full 108 dp layers, so a launcher can
apply its own mask.
