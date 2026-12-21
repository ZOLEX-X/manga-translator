# Rawi (راوي)

<img src="art/rawi-logo.png" width="96" align="right" />

An open source reader for manga, manhwa and manhua, for Android and Windows, that translates pages while you read. See the [main README](../README.md) for downloads.

- **Works with Tachiyomi / Mihon extensions.** Add any extension repo (for example a link ending in
  `index.min.json` or `index.pb`), install sources inside Rawi, and browse them. Rawi implements the
  open extension API (lib 1.6) that those extensions are built against; extensions installed as apps
  by another reader are found too.
- **AI translation of every page.** Text is found on the phone with ML Kit, then translated by
  Google Translate (free, default), a cloud AI with your own key (Gemini, ChatGPT, Claude, DeepSeek,
  OpenRouter, Groq, Mistral, Ollama or any OpenAI-compatible server), or fully offline.
- **Progress you can see.** The reader shows how many pages of the chapter are translated, the
  percentage, and about how long is left.
- **Stays cool.** One page at a time, scaled down before reading, the heavy work done on a server by
  default, and automatic pauses when Android reports the phone is warm.
- **Themes.** 12 color themes plus wallpaper colors, light, dark and pure black.

## Build

```
./gradlew :app:assembleRelease
```

APKs land in `app/build/outputs/apk/release/` (one per CPU type; most phones use `arm64-v8a`).

## Layout

- `extension-api/` – the classes extensions link against (from Mihon, Apache-2.0; see its NOTICE).
- `app/` – Rawi itself: extension loader, library, browser, reader, translation, themes.

Plain Kotlin pieces (bubble grouping, AI prompts, repo parsing) carry no Android code, to make a
Windows version easier later.

## License

Apache-2.0.
