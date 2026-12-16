import 'dart:io';
import 'dart:typed_data';
import 'dart:ui' as ui;

import 'grouping.dart';
import 'models.dart';
import 'ocr.dart';
import 'translate.dart';
import 'typeset.dart';

const _tileMax = 1600, _tileOverlap = 200;

/// Page image → OCR (tiled for tall webtoon strips) → bubbles.
Future<List<Bubble>> detectBubbles(Uint8List imageBytes, OcrEngine ocr, SourceLang lang) async {
  final page = await decode(imageBytes);
  final tiles = makeTiles(page.height, maxHeight: _tileMax, overlap: _tileOverlap);
  final dir = await Directory.systemTemp.createTemp('mt_page');
  try {
    final perTile = <List<OcrLine>>[];
    for (final t in tiles) {
      final path = '${dir.path}${Platform.pathSeparator}tile_${t.top}.png';
      await File(path).writeAsBytes(tiles.length == 1 ? imageBytes : await _crop(page, t));
      final lines = await ocr.recognize(path, lang);
      perTile.add(lines.map((l) => l.shift(t.top.toDouble())).toList());
    }
    return groupLines(dedupeTileLines(perTile, tiles, _tileOverlap));
  } finally {
    page.dispose();
    dir.deleteSync(recursive: true);
  }
}

Future<void> translateBubbles(List<Bubble> bubbles, Translator tr, SourceLang from, TargetLang to,
    {void Function(int done, int total)? onProgress}) async {
  for (var i = 0; i < bubbles.length; i++) {
    bubbles[i].translation = await tr.translate(bubbles[i].text, from.code, to.code);
    onProgress?.call(i + 1, bubbles.length);
  }
}

Future<Uint8List> typeset(Uint8List imageBytes, List<Bubble> bubbles, TargetLang to) async {
  final page = await decode(imageBytes);
  try {
    return await renderPage(page, bubbles, rtl: to.rtl);
  } finally {
    page.dispose();
  }
}

Future<ui.Image> decode(Uint8List bytes) async {
  final codec = await ui.instantiateImageCodec(bytes);
  return (await codec.getNextFrame()).image;
}

Future<Uint8List> _crop(ui.Image page, Tile t) async {
  final rec = ui.PictureRecorder();
  ui.Canvas(rec).drawImage(page, ui.Offset(0, -t.top.toDouble()), ui.Paint());
  final img = await rec.endRecording().toImage(page.width, t.height);
  final png = (await img.toByteData(format: ui.ImageByteFormat.png))!.buffer.asUint8List();
  img.dispose();
  return png;
}
