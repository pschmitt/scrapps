# Scrapps

Scrapps is a fork of [scrcpy-client-for-android](https://github.com/dhun2666/scrcpy-client-for-android)
(Apache-2.0) that adds **remote apps**: pick a saved device, see its launchable apps with
their real icons, and open one in its own virtual display or pin it to the home screen as if
it were installed on this phone.

It installs as `dev.pschmitt.scrapps`, beside the upstream app.

## What the fork adds

| Where | What |
| --- | --- |
| `app/src/scrapps/` | All fork code (`dev.pschmitt.scrapps`), resources and the app name override |
| `app/scrapps.gradle` | Application id, source sets, bundling of the helper APK |
| `helper/` | The on-device app lister, run with `app_process` (see [helper/README.md](helper/README.md)) |
| `flake.nix` | Nix dev shell (Android SDK, JDK) |

Upstream files carry only small hooks, each marked with a `scrapps:` comment:

- `settings.gradle.kts`: `include(":helper")`
- `app/build.gradle.kts`: `apply(from = "scrapps.gradle")`
- `AndroidManifest.xml`: the two fork activities
- `MainActivity.kt`: the *Remote apps* button in the top bar
- `MirrorActivity.kt`, `MirrorTarget.kt`: a session may carry a start app

Keep it that way: new features go into `app/src/scrapps/`, and a hook into upstream code stays a
line or two.

## Pulling in upstream

```sh
git fetch upstream
git merge upstream/main
```

Conflicts can only come from the hooks listed above. After merging, check that the bundled
scrcpy server version still exposes `com.genymobile.scrcpy.FakeContext` and `Workarounds`,
which the helper uses.

## How a remote app opens

1. A pinned icon starts `AppShortcutActivity`, which accepts it only with this install's
   shortcut nonce (upstream's `ShortcutTrust`) and a device the user has saved.
2. It opens `MirrorActivity` with the start app as an extra. That activity is not exported, so
   no other app can set one.
3. `ScrappsLaunch` turns that into session settings: `start_app` plus a `new_display` sized like
   this phone's screen (unless the device already has a virtual display configured).
