import 'dart:ui' as ui;

import 'package:flutter_test/flutter_test.dart';
import 'package:manga_translator/core/grouping.dart';
import 'package:manga_translator/core/models.dart';
import 'package:manga_translator/core/pipeline.dart';
import 'package:manga_translator/core/typeset.dart';

void main() {
  group('groupLines', () {
    test('merges close lines into one bubble, keeps far ones apart', () {
      final b = groupLines([
        OcrLine('second line', const ui.Rect.fromLTWH(100, 130, 200, 25)),
        OcrLine('first line', const ui.Rect.fromLTWH(100, 100, 200, 25)),
        OcrLine('far away', const ui.Rect.fromLTWH(100, 600, 200, 25)),
      ]);
      expect(b.length, 2);
      expect(b[0].text, 'first line second line');
      expect(b[0].box, const ui.Rect.fromLTRB(100, 100, 300, 155));
      expect(b[1].text, 'far away');
    });

    test('vertical Japanese columns read right to left, no spaces', () {
      final b = groupLines([
        OcrLine('こんにちは', const ui.Rect.fromLTWH(100, 100, 30, 150)),
        OcrLine('元気', const ui.Rect.fromLTWH(140, 100, 30, 80)),
      ]);
      expect(b.single.vertical, isTrue);
      expect(b.single.text, '元気こんにちは');
    });
  });

  test('joinText drops spaces only between CJK characters', () {
    expect(joinText(['今日 は', 'いい天気']), '今日はいい天気');
    expect(joinText(['hello', 'world ']), 'hello world');
  });

  test('tiles cover a tall strip and dedupe lines in overlaps', () {
    final tiles = makeTiles(4000, maxHeight: 1600, overlap: 200);
    expect(tiles.map((t) => t.top), [0, 1400, 2800]);
    expect(tiles.last.top + tiles.last.height, 4000);
    expect(makeTiles(900).single.height, 900);

    // Same line seen by tile 0 and tile 1 (center y = 1450): kept once.
    final line = OcrLine('x', const ui.Rect.fromLTWH(0, 1440, 50, 20));
    final kept = dedupeTileLines([[line], [line], []], tiles, 200);
    expect(kept.length, 1);
  });

  test('fitText shrinks long text to fit the box', () {
    final short = fitText('Hi', const ui.Size(200, 100), rtl: false, color: const ui.Color(0xFF000000));
    final long = fitText('مرحبا بك في عالم المانجا، هذه جملة طويلة جدا', const ui.Size(200, 100),
        rtl: true, color: const ui.Color(0xFF000000));
    expect(long.height, lessThanOrEqualTo(100));
    expect(long.text!.style!.fontSize!, lessThan(short.text!.style!.fontSize!));
  });

  testWidgets('renderPage covers the bubble with its background color', (tester) async {
    await tester.runAsync(() async {
      // Gray page, white bubble with "black text" inside.
      final rec = ui.PictureRecorder();
      final c = ui.Canvas(rec);
      c.drawRect(const ui.Rect.fromLTWH(0, 0, 300, 300), ui.Paint()..color = const ui.Color(0xFF808080));
      c.drawRect(const ui.Rect.fromLTWH(50, 50, 200, 100), ui.Paint()..color = const ui.Color(0xFFFFFFFF));
      c.drawRect(const ui.Rect.fromLTWH(90, 90, 120, 20), ui.Paint()..color = const ui.Color(0xFF000000));
      final page = await rec.endRecording().toImage(300, 300);

      final png = await renderPage(page, [
        Bubble(text: 'x', box: const ui.Rect.fromLTWH(85, 85, 130, 30), vertical: false, translation: ''),
      ], rtl: true);
      final out = await decode(png);
      expect(out.width, 300);

      // Empty translation: page untouched.
      final px = (await out.toByteData(format: ui.ImageByteFormat.rawRgba))!;
      expect(px.getUint8((100 * 300 + 150) * 4), 0);

      final png2 = await renderPage(page, [
        Bubble(text: 'x', box: const ui.Rect.fromLTWH(85, 85, 130, 30), vertical: false, translation: 'ok'),
      ], rtl: true);
      final px2 = (await (await decode(png2)).toByteData(format: ui.ImageByteFormat.rawRgba))!;
      // Corner of the old text, outside the new glyphs: now white like the bubble.
      expect(px2.getUint8((86 * 300 + 86) * 4), greaterThan(240));
    });
  });
}
