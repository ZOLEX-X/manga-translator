import 'dart:math';
import 'dart:typed_data';
import 'dart:ui' as ui;

import 'package:flutter/painting.dart';

import 'models.dart';

/// Draws [page] with each bubble's original text covered and its
/// translation written in, then returns PNG bytes.
Future<Uint8List> renderPage(ui.Image page, List<Bubble> bubbles, {required bool rtl, String? fontFamily}) async {
  final pixels = (await page.toByteData(format: ui.ImageByteFormat.rawRgba))!;
  final recorder = ui.PictureRecorder();
  final canvas = Canvas(recorder);
  canvas.drawImage(page, Offset.zero, Paint());

  for (final b in bubbles) {
    if (b.translation.trim().isEmpty) continue;
    final bg = sampleBackground(pixels, page.width, page.height, b.box);
    final cover = b.box.inflate(4);
    canvas.drawRRect(RRect.fromRectAndRadius(cover, const Radius.circular(6)), Paint()..color = bg);

    final area = textArea(b);
    final ink = bg.computeLuminance() > 0.45 ? const Color(0xFF000000) : const Color(0xFFFFFFFF);
    final painter = fitText(b.translation, area.size, rtl: rtl, color: ink, fontFamily: fontFamily);
    painter.paint(canvas, Offset(area.left + (area.width - painter.width) / 2, area.top + (area.height - painter.height) / 2));
  }

  final out = await recorder.endRecording().toImage(page.width, page.height);
  return (await out.toByteData(format: ui.ImageByteFormat.png))!.buffer.asUint8List();
}

/// Where the translation goes. A vertical Japanese column is too narrow
/// for horizontal Arabic/English, so it is widened around its center.
/// shortcut: may spill past the real bubble edge; bubble-mask detection would fix it.
Rect textArea(Bubble b) {
  if (!b.vertical) return b.box;
  final w = max(b.box.width, b.box.height * 0.7);
  return Rect.fromCenter(center: b.box.center, width: w, height: b.box.height);
}

/// Largest font size (binary search) at which [text] wraps inside [size].
TextPainter fitText(String text, Size size, {required bool rtl, required Color color, String? fontFamily, double minSize = 8, double maxSize = 48}) {
  TextPainter layout(double fs) => TextPainter(
        text: TextSpan(text: text, style: TextStyle(fontFamily: fontFamily, fontSize: fs, color: color, height: 1.15, fontWeight: FontWeight.w600)),
        textAlign: TextAlign.center,
        textDirection: rtl ? TextDirection.rtl : TextDirection.ltr,
      )..layout(maxWidth: size.width);

  bool fits(TextPainter p) => p.height <= size.height && p.width <= size.width + 0.5;

  var lo = minSize, hi = min(maxSize, max(minSize, size.height));
  var best = layout(lo);
  for (var i = 0; i < 12 && hi - lo > 0.5; i++) {
    final mid = (lo + hi) / 2;
    final p = layout(mid);
    if (fits(p)) {
      best = p;
      lo = mid;
    } else {
      hi = mid;
    }
  }
  return best;
}

/// Most common color on the ring just outside [box]: usually the bubble fill.
Color sampleBackground(ByteData rgba, int width, int height, Rect box) {
  final counts = <int, int>{};
  final r = box.inflate(3);
  void add(int x, int y) {
    if (x < 0 || y < 0 || x >= width || y >= height) return;
    final i = (y * width + x) * 4;
    // Quantize to 32 levels per channel so near-identical colors count together.
    final key = (rgba.getUint8(i) >> 3) << 10 | (rgba.getUint8(i + 1) >> 3) << 5 | (rgba.getUint8(i + 2) >> 3);
    counts[key] = (counts[key] ?? 0) + 1;
  }
  final step = max(1, (r.width + r.height) ~/ 200);
  for (var x = r.left.floor(); x <= r.right.ceil(); x += step) {
    add(x, r.top.floor());
    add(x, r.bottom.ceil());
  }
  for (var y = r.top.floor(); y <= r.bottom.ceil(); y += step) {
    add(r.left.floor(), y);
    add(r.right.ceil(), y);
  }
  if (counts.isEmpty) return const Color(0xFFFFFFFF);
  final key = counts.entries.reduce((a, b) => a.value >= b.value ? a : b).key;
  int ch(int v) => (v << 3) | (v >> 2); // 31 -> 255, so white stays pure white
  return Color.fromARGB(255, ch(key >> 10 & 31), ch(key >> 5 & 31), ch(key & 31));
}
