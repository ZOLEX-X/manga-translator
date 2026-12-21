# Rawi (راوي)

<img src="rawi/art/rawi-logo.png" width="96" align="right" alt="Rawi logo" />

A free, open source reader for manga, manhwa and manhua that **translates the pages while you read**.
It runs on **Android** and **Windows**, and translates from any language into Arabic, English and
many others.

## Download

Get the newest version from the [Releases page](https://github.com/ZOLEX-X/manga-translator/releases/latest).

- **Android:** `Rawi-…-arm64-v8a.apk` fits almost every phone from the last ten years
  (`armeabi-v7a` is for older phones, `x86_64` for emulators and Chromebooks). Open the file on your
  phone and allow installing from your browser or file manager when Android asks.
- **Windows:** download `Rawi-Windows-….zip`, extract it, and run `Rawi.exe`. Nothing else to
  install. Windows may say "Windows protected your PC" because the app isn't signed: right-click the
  zip, choose Properties, tick **Unblock**, press OK, then extract it. Or press More info > Run anyway.

Rawi comes with no comics. Like other Tachiyomi-style readers, you add an extension repository in
Rawi and install the sources you want from it.

## What it does

- **Works with Tachiyomi / Mihon extensions** (extension API 1.6), on Android and on Windows.
- **Translates each page as you read:** finds the text in the bubbles, translates it with Google
  Translate (free, the default) or an AI service with your own key (Gemini, ChatGPT, Claude,
  DeepSeek, OpenRouter, Groq, Mistral, Ollama or any OpenAI-compatible server), and writes the
  translation back into the bubble. Arabic, Persian and Urdu are drawn right to left.
- **Shows its progress:** how many pages are translated, the percentage, and about how long is left.
- **Fix any line by hand.** Rawi remembers your fixes and the names and terms you set for each series.
- **Reading:** webtoon scroll or pages (left to right, or right to left for manga), panel by panel,
  page size per series, auto-scroll, original and translation side by side, reading aloud, and
  sharpening for low-quality pages.
- **Library:** lists, history, reading stats, new-chapter alerts, downloads (translated too) for
  reading offline, search across all your sources, AniList and MyAnimeList sync (with your own client ID for now), backups, app lock.
- **Phone and PC together:** sync your library over your home Wi-Fi.
- **Themes:** 12 color themes, light, dark and pure black.

## Build it yourself

The app lives in [`rawi/`](rawi). You need JDK 21 and the Android SDK.

```
cd rawi
./gradlew :app:assembleDebug        # Android, debug build
./gradlew :desktop:run              # Windows/Linux desktop app
./gradlew :app:testDebugUnitTest :desktop:test
```

Release APKs are signed only when `RAWI_KEYSTORE` names a properties file with `storeFile`,
`storePassword`, `keyAlias` and `keyPassword`. The Windows zip is made by
`rawi/desktop/windows/package.sh`.

The Flutter folders at the top of the repository (`lib/`, `android/`, `windows/`) are the first
prototype, Manga Translator 0.1, kept for reference.

## License

[Apache License 2.0](LICENSE). `rawi/extension-api/` comes from [Mihon](https://github.com/mihonapp/mihon)
(Apache-2.0, see its [NOTICE](rawi/extension-api/NOTICE)). The bundled bubble fonts are under the
SIL Open Font License (`rawi/app/src/main/assets/fonts/OFL.txt`).
