# برق (Barq)

A native Android reel player. Paste a Facebook or Instagram reel link and it plays. No account,
no follow step, no web view in the middle.

## What it does

- One GET of the link exactly as pasted, following redirects, with Facebook's own in-app browser
  user agent and Arabic locale. That is what makes the page answer with its player addresses
  instead of a wall.
- The page is unescaped (`\uXXXX`, `\/`, `\"`) and scanned for the literal keys that carry the
  media address, including the dash manifest's own `BaseURL`. A blunt pass over every `http`
  string that ends in a media extension is the last resort.
- The zero-rated host is tried first: `video…` becomes `z-m-video…`, the same object and signature
  on the host Moroccan carriers zero-rate. The normal host is the fallback.
- Fails fast: 6 s connect, 9 s read, 11 s call, at most three attempts 600 ms apart.
- Plays the standard address first so the first frame arrives with the first bytes, then switches
  to the high address once playback is steady.
- Resolves on paste, not on tap: a recognised link starts resolving in the background, and the
  tap uses the ready address. Changing the link cancels the work.
- Keeps the resolved address in memory, keyed by the reel id, for five minutes; drops it on a
  refusal or a failed playback.
- One shared `OkHttpClient` pool for the whole run. No disk cache of media.
- OTA from this repository's own releases; no store in the middle.

## Build

```
./gradlew assembleRelease
```

CI (`Build Release APK`) runs the unit tests and lint as a gate, builds a signed release APK and
publishes it as `v<versionName>` on every push to `main`. Signing material comes from the
`RELEASE_KEYSTORE_BASE64`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS` and `RELEASE_KEY_PASSWORD`
repository secrets and is never committed.

## Status

The interface in this build is a placeholder: it exists so the engine can be exercised on a phone
while the design is being supplied. It is not the app's final look.

## Navigation: none, on purpose

برق is one screen and one player: `MainActivity` holds the field, the status and the list, and
`PlayerActivity` is opened with an explicit intent. There is no navigation graph, and no
`NavHost`/`navigation-compose` anywhere in the build.

If navigation is ever needed here, it goes on **androidx.navigation3 (1.2.2, stable)** from the
start, not NavHost: the app owns the back stack as a list of keys, `NavDisplay` renders it,
navigation is `backStack.add(key)` / `removeLastOrNull()`, and the stack survives process death.
Per-screen transitions belong in each `NavEntry`'s metadata map. Do not add NavHost out of habit:
the old navigation library is in maintenance mode, critical fixes only.
