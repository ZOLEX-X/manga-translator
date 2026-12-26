<div align="center">

<img src="rawi/art/rawi-logo.png" width="128" alt="Rawi logo" />

# Rawi · راوي

**Read manga, manhwa and manhua in your own language.**
Rawi is a free, open source comic reader for **Android** and **Windows** that translates every page
while you read, from any language into Arabic, English and many more.

[**Download**](https://github.com/ZOLEX-X/manga-translator/releases/latest) ·
[What it does](#what-it-does) ·
[Screenshots](#screenshots) ·
[Build it yourself](#build-it-yourself)

</div>

## See it translate

<table>
  <tr>
    <th>The original page</th>
    <th>The same page in Rawi, translated into Arabic</th>
  </tr>
  <tr>
    <td><img src="docs/screenshots/reader-original.jpg" alt="An English manhwa page" /></td>
    <td><img src="docs/screenshots/reader-arabic.jpg" alt="The same page with the text translated into Arabic" /></td>
  </tr>
</table>

Rawi finds the text on the page, translates it, and writes the translation back over the original, so
the art stays as it is. The reader shows how much of the chapter is done and about how long is left.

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

## 18+ and mixed sources

> [!WARNING]
> Some sources show sexual, violent or other adult content. They are made by other people, not by
> Rawi, and Rawi doesn't check what they show. They are off until you turn them on in
> **Settings > About > Advanced**, and only for people 18 or older.
>
> **You alone are responsible for what you open, read or watch with them, and for following the law
> where you live. Rawi and its developer take no responsibility for it.**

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
- **Phone and PC together:** pair once with a code, then your library syncs over your home Wi-Fi with one tap or by itself when Rawi opens.
- **Themes:** 12 color themes, light, dark and pure black.

## Screenshots

<table>
  <tr>
    <td width="50%"><img src="docs/screenshots/library.jpg" alt="Library" /><br /><b>Library:</b> continue reading, popular series and your own lists, with unread counts.</td>
    <td width="50%"><img src="docs/screenshots/browse.jpg" alt="Browsing a source" /><br /><b>Browse:</b> any installed source, with search, filters and adjustable cover size.</td>
  </tr>
  <tr>
    <td width="50%"><img src="docs/screenshots/series.jpg" alt="A series page" /><br /><b>Series page:</b> chapters, downloads, sync, and names and terms kept the same in every translation.</td>
    <td width="50%"><img src="docs/screenshots/settings.jpg" alt="Settings" /><br /><b>Settings:</b> grouped into clear sections, from appearance to read aloud and sync.</td>
  </tr>
</table>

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
