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
| `stub/` | Template of the launcher APKs that put remote apps in the app drawer (see [stub/README.md](stub/README.md)) |
| `app/src/scrapps/AndroidManifest.xml` | Install permissions, `<queries>` and the Shizuku provider, merged over upstream's manifest |
| `flake.nix` | Nix dev shell (Android SDK, JDK) |

Upstream files carry only small hooks, each marked with a `scrapps:` comment:

- `settings.gradle.kts`: `include(":helper")`, `include(":stub")`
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

## Remote apps in the app drawer

"Add to app drawer" builds a launcher APK for the remote app on the phone itself: the `:stub`
template with its manifest strings and icon replaced (`StubApk.kt`, `AxmlStrings.kt`), signed with
a key kept in the Android Keystore (`StubSigner.kt`). `StubInstaller.kt` installs it by the first
route that works:

1. Shizuku, when it runs: Scrapps asks for its permission once, then installs without a prompt.
2. ADB to the phone itself, when one of the saved devices is this phone (paired Wireless
   Debugging).
3. Android's package installer, which asks for confirmation every time.

Launching the stub opens the remote app through `AppShortcutActivity`, like a pinned shortcut. A
reinstall of Scrapps creates a new signing key; remove old stubs before adding them again.

## CI

`.github/workflows/release.yaml` builds, tests and publishes the fork (see the F-Droid metadata
in `fdroid/`). Upstream's `build.yml` checks upstream's own package name and version, so it is
disabled on GitHub (`gh workflow disable build`) rather than edited.

`.github/workflows/sync-upstream.yaml` checks upstream every Monday and keeps one PR open from
the `sync-upstream` branch when it has new commits. Merge it with a merge commit.
