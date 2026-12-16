# Manga Translator

Free, open source app that translates manga, manhwa and manhua pages into
**Arabic** or **English**, right on your device. Runs on **Android** and **Windows**.

Open a page → the app finds the text, translates it, wipes the original text
out of each bubble and writes the translation in. Arabic is drawn right to left
with proper letter joining. You can fix any line by hand and save the page as PNG.

## How it works

| Step | Android | Windows |
|------|---------|---------|
| Read text (OCR) | Google ML Kit, on-device | Windows built-in OCR (`Windows.Media.Ocr`) |
| Translate | ML Kit on-device (offline after a one-time ~30 MB model download per language), LibreTranslate, or MyMemory | LibreTranslate or MyMemory |
| Typeset | Flutter text engine: RTL + Arabic shaping, auto-fit font size | same |

Tall webtoon strips are split into overlapping slices before OCR so small text is still readable.

### Source languages

Japanese, Korean, Chinese, English, Spanish, French, German, Portuguese,
Italian, Indonesian, Vietnamese, Hindi.

### Translation engines

- **On-device (Android)**: free, private, works offline once models are downloaded.
- **LibreTranslate**: open source. Run your own server for free offline use on Windows:
  `pip install libretranslate && libretranslate` then set `http://localhost:5000` in Settings.
- **MyMemory**: online, free, no key, about 5,000 characters a day.

## Windows setup

Windows OCR needs the source language installed: **Settings → Time & language →
Language & region → Add a language** (e.g. Japanese, Korean, Chinese). The OCR
component comes with it.

## Build

Requires [Flutter](https://docs.flutter.dev/get-started/install) (stable).

```sh
flutter pub get
flutter test
flutter run                      # on a connected Android device
flutter build apk --release      # Android
flutter build windows --release  # Windows (run on Windows)
```

GitHub Actions builds an APK and a Windows folder on every push (see `.github/workflows/build.yml`).

## Code map

- `lib/core/ocr.dart`: OCR engines (ML Kit, Windows OCR via PowerShell)
- `lib/core/grouping.dart`: merges OCR lines into bubbles, tiles tall pages
- `lib/core/translate.dart`: translation engines
- `lib/core/typeset.dart`: covers old text, fits and draws the translation
- `lib/core/pipeline.dart`: glues the steps together
- `lib/main.dart`: the app screen

## Known limits (v0.1)

- Bubbles are found by grouping nearby OCR lines, not by a bubble detector, so
  text over busy artwork or sound effects may be grouped oddly.
- Text is covered with the bubble's main color, not inpainted, so text drawn over
  artwork leaves a flat patch.
- Japanese vertical text and stylised fonts are read less reliably than with
  manga-specific OCR (e.g. manga-ocr).

## Roadmap ideas

- Bubble/text detection model (comic-text-detector, ONNX) shared by both platforms
- Manga-specific OCR (manga-ocr) and offline NLLB / Opus-MT translation on Windows
- Batch translate a whole chapter folder or CBZ
- Inpainting (LaMa) for text over artwork

## License

MIT
