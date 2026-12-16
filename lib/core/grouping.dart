import 'dart:math';
import 'dart:ui';

import 'models.dart';

/// Merges OCR lines that sit close together into bubbles.
///
/// Two lines join when their boxes, grown by [gapFactor] times the
/// line thickness, overlap. shortcut: distance heuristic only, no bubble
/// shape detection; a text-detector model would do better on dense pages.
List<Bubble> groupLines(List<OcrLine> lines, {double gapFactor = 0.6}) {
  final n = lines.length;
  final parent = List<int>.generate(n, (i) => i);
  int find(int i) => parent[i] == i ? i : parent[i] = find(parent[i]);

  Rect grow(OcrLine l) {
    final thick = l.isVertical ? l.box.width : l.box.height;
    return l.box.inflate(thick * gapFactor);
  }

  for (var i = 0; i < n; i++) {
    for (var j = i + 1; j < n; j++) {
      if (lines[i].isVertical != lines[j].isVertical) continue;
      if (grow(lines[i]).overlaps(grow(lines[j]))) parent[find(i)] = find(j);
    }
  }

  final groups = <int, List<OcrLine>>{};
  for (var i = 0; i < n; i++) {
    groups.putIfAbsent(find(i), () => []).add(lines[i]);
  }

  final bubbles = groups.values.map((g) {
    final vertical = g.first.isVertical;
    // Reading order: vertical columns right to left, horizontal lines top to bottom.
    g.sort((a, b) => vertical
        ? b.box.center.dx.compareTo(a.box.center.dx)
        : a.box.top.compareTo(b.box.top));
    final box = g.map((l) => l.box).reduce((a, b) => a.expandToInclude(b));
    return Bubble(text: joinText(g.map((l) => l.text)), box: box, vertical: vertical);
  }).toList();

  // Page reading order: top to bottom.
  bubbles.sort((a, b) => a.box.top.compareTo(b.box.top));
  return bubbles;
}

final _cjk = RegExp(r'[぀-ヿ㐀-鿿＀-￯]');

/// Joins lines with spaces, but drops spaces between CJK characters
/// (Japanese/Chinese have no word spaces; OCR often inserts them).
String joinText(Iterable<String> parts) {
  final joined = parts.map((s) => s.trim()).where((s) => s.isNotEmpty).join(' ');
  final buf = StringBuffer();
  for (var i = 0; i < joined.length; i++) {
    final c = joined[i];
    if (c == ' ' && i > 0 && i < joined.length - 1 &&
        _cjk.hasMatch(joined[i - 1]) && _cjk.hasMatch(joined[i + 1])) {
      continue;
    }
    buf.write(c);
  }
  return buf.toString();
}

/// A horizontal slice of a tall page (webtoon strips), so OCR sees text
/// at a readable size.
class Tile {
  const Tile(this.top, this.height);
  final int top;
  final int height;
}

List<Tile> makeTiles(int pageHeight, {int maxHeight = 1600, int overlap = 200}) {
  if (pageHeight <= maxHeight) return [Tile(0, pageHeight)];
  final tiles = <Tile>[];
  var top = 0;
  while (true) {
    final h = min(maxHeight, pageHeight - top);
    tiles.add(Tile(top, h));
    if (top + h >= pageHeight) break;
    top += maxHeight - overlap;
  }
  return tiles;
}

/// Keeps a line only in the tile that owns its center, so lines inside
/// an overlap are not counted twice. Lines must already be in page coordinates.
List<OcrLine> dedupeTileLines(List<List<OcrLine>> perTile, List<Tile> tiles, int overlap) {
  final out = <OcrLine>[];
  for (var i = 0; i < tiles.length; i++) {
    final t = tiles[i];
    final lo = i == 0 ? double.negativeInfinity : t.top + overlap / 2;
    final hi = i == tiles.length - 1 ? double.infinity : t.top + t.height - overlap / 2;
    out.addAll(perTile[i].where((l) => l.box.center.dy >= lo && l.box.center.dy < hi));
  }
  return out;
}
