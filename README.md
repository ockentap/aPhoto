# aPhoto

**Show someone a photo without handing them your gallery.**

aPhoto shows the photos you pick, and only those. Everything else on the phone stays out of reach:
there is no grid of the album, no "next folder", no way to scroll into anything you did not choose.

- Pick up to 20 photos at a time, swipe between them, pinch to zoom
- **Fingerprint or screen lock before the gallery opens** — and only for that
- **No storage, media or internet permission** — nothing in the app talks to anything
- ~7.5 MB, Android 8.0+ (API 26)

## How it works

1. **Choose photos** → your fingerprint → the system photo picker opens (multi-select)
2. The chosen photos are copied into the app's private storage and shown full screen
3. Swipe left/right through them; a `2 / 5` counter sits with the controls, which fade away after a
   few seconds and come back when you tap the photo
4. **Change photos** opens a selection screen with what is already in the app: tap a photo to keep or
   drop it, **Add photos** pulls more from the gallery (fingerprint again), **Done** applies it
5. The trash icon forgets the set entirely — your gallery copies are untouched

The photos are **copied**, not referenced: the app never keeps a handle to your album, it still works
if you delete an original, and it needs no storage permission at all.

## What it deliberately is not

- **Not locked.** A photo inside aPhoto is meant to be shown, including to whoever is holding the
  phone, so the app never asks for a fingerprint to display what it already has, and never re-locks
  when you leave it. The gate is on reaching the gallery, which is the only thing that exposes
  everything else.
- **No screenshots blocked, no hidden recents preview** — `FLAG_SECURE` is off on purpose.
- **No analytics, no ads, no network code.** There is no INTERNET permission in the manifest, so it
  could not phone home even if it wanted to.

## The selection screen, and why it is not the system picker

Android's photo picker cannot open with items already ticked — the contract takes a maximum count and
returns URIs, nothing else. So "Change photos" is an in-app screen over the **photos already stored in
aPhoto** (nothing new is exposed), and only **Add photos** in that screen reaches the gallery, through
the fingerprint as always.

## Permissions, verifiable

```
$ aapt2 dump permissions app-release.apk
uses-permission: name='android.permission.USE_BIOMETRIC'
uses-permission: name='android.permission.USE_FINGERPRINT'      # Android 8/9 only
uses-permission: name='com.example.aphoto.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'
```

No `READ_MEDIA_IMAGES`, no `READ_EXTERNAL_STORAGE`, no `INTERNET`.

## Build

```bash
./gradlew :app:assembleRelease
```

Needs a JDK 17 and an Android SDK (`sdk.dir` in `local.properties`, or `ANDROID_HOME`). Every push to
`main` builds an APK artifact in Actions, and any `v*` tag publishes a Release with it. CI signs with
the runner's own throwaway debug key, so a CI-built APK will not update a locally-built install over
the top — uninstall first if you switch between them.

Minification is off in release for now: the app ships a crash reporter (a copyable trace on the next
launch) rather than trusting an untested shrinker, and the APK is ~7.5 MB as a result.

## Layout

```
app/src/main/java/com/example/aphoto/
  MainActivity.kt   the three states: pick screen, viewer, selection screen + crash screen
  PhotoStore.kt     the stored set: staging, commit (keep/add), ordering, mime -> extension
  Auth.kt           the biometric prompt, and which authenticators this phone supports
  Viewer.kt         one photo: zoom, pan, and who owns a drag (photo or pager)
  Gate.kt           the two rules: which screen, and where a pick attempt goes
  CrashLog.kt       crash capture: shows a copyable trace instead of crashing twice
docs/               icon sources, the candidate sheet, and the generator behind them
```

## License

MIT — see [LICENSE](LICENSE).
