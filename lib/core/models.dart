import 'dart:ui';

/// One line of text found by OCR, in page pixel coordinates.
class OcrLine {
  OcrLine(this.text, this.box);
  final String text;
  final Rect box;

  OcrLine shift(double dy) => OcrLine(text, box.shift(Offset(0, dy)));

  /// Taller than wide: a vertical CJK column (common in Japanese manga).
  bool get isVertical => box.height > box.width * 1.5;
}

/// A speech bubble / caption: OCR lines merged into one block of text.
class Bubble {
  Bubble({required this.text, required this.box, required this.vertical, this.translation = ''});
  final String text;
  final Rect box;
  final bool vertical;
  String translation;
}

/// Languages the user can read from. [script] decides which OCR model runs.
enum SourceLang {
  japanese('ja', 'Japanese', OcrScript.japanese),
  korean('ko', 'Korean', OcrScript.korean),
  chinese('zh', 'Chinese', OcrScript.chinese),
  english('en', 'English', OcrScript.latin),
  spanish('es', 'Spanish', OcrScript.latin),
  french('fr', 'French', OcrScript.latin),
  german('de', 'German', OcrScript.latin),
  portuguese('pt', 'Portuguese', OcrScript.latin),
  italian('it', 'Italian', OcrScript.latin),
  indonesian('id', 'Indonesian', OcrScript.latin),
  vietnamese('vi', 'Vietnamese', OcrScript.latin),
  hindi('hi', 'Hindi', OcrScript.devanagari);

  const SourceLang(this.code, this.label, this.script);
  final String code;
  final String label;
  final OcrScript script;
}

enum OcrScript { latin, japanese, korean, chinese, devanagari }

enum TargetLang {
  arabic('ar', 'العربية', true),
  english('en', 'English', false);

  const TargetLang(this.code, this.label, this.rtl);
  final String code;
  final String label;
  final bool rtl;
}
