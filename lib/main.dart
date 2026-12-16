import 'dart:typed_data';

import 'package:file_picker/file_picker.dart';
import 'package:material_ui/material_ui.dart';

import 'core/models.dart';
import 'core/ocr.dart';
import 'core/pipeline.dart';
import 'core/translate.dart';

void main() => runApp(const MangaTranslatorApp());

class MangaTranslatorApp extends StatelessWidget {
  const MangaTranslatorApp({super.key});

  @override
  Widget build(BuildContext context) => MaterialApp(
        title: 'Manga Translator',
        theme: ThemeData(colorSchemeSeed: Colors.indigo, useMaterial3: true),
        darkTheme: ThemeData(colorSchemeSeed: Colors.indigo, brightness: Brightness.dark, useMaterial3: true),
        home: const HomePage(),
      );
}

class HomePage extends StatefulWidget {
  const HomePage({super.key});
  @override
  State<HomePage> createState() => _HomePageState();
}

class _HomePageState extends State<HomePage> {
  final _ocr = OcrEngine.forPlatform();
  SourceLang _from = SourceLang.japanese;
  TargetLang _to = TargetLang.arabic;
  TranslatorKind _kind = TranslatorKind.values.firstWhere((k) => k.available);
  final _libreUrl = TextEditingController(text: 'http://localhost:5000');
  final _libreKey = TextEditingController();

  String _name = 'page';
  Uint8List? _original;
  Uint8List? _result;
  List<Bubble> _bubbles = [];
  bool _showOriginal = false;
  String? _status;
  bool _busy = false;

  Future<void> _open() async {
    final files = await FilePicker.pickFiles(type: FileType.image);
    if (files.isEmpty) return;
    final bytes = await files.first.readAsBytes();
    setState(() {
      _name = files.first.name.replaceAll(RegExp(r'\.\w+$'), '');
      _original = bytes;
      _result = null;
      _bubbles = [];
      _status = null;
    });
  }

  Future<void> _run(Future<void> Function() job) async {
    setState(() => _busy = true);
    try {
      await job();
    } catch (e) {
      setState(() => _status = 'Error: $e');
    } finally {
      setState(() => _busy = false);
    }
  }

  Future<void> _translate() => _run(() async {
        final img = _original!;
        setState(() => _status = 'Reading text…');
        final bubbles = await detectBubbles(img, _ocr, _from);
        if (bubbles.isEmpty) {
          setState(() => _status = 'No text found. Check the source language.');
          return;
        }
        final tr = Translator.create(_kind, libreUrl: _libreUrl.text, libreKey: _libreKey.text);
        await translateBubbles(bubbles, tr, _from, _to,
            onProgress: (d, t) => setState(() => _status = 'Translating $d / $t…'));
        final out = await typeset(img, bubbles, _to);
        setState(() {
          _bubbles = bubbles;
          _result = out;
          _showOriginal = false;
          _status = '${bubbles.length} bubbles translated. Tap the list to fix any line.';
        });
      });

  Future<void> _rerender() => _run(() async {
        final out = await typeset(_original!, _bubbles, _to);
        setState(() => _result = out);
      });

  Future<void> _save() async {
    final uri = await FilePicker.saveFile(fileName: '${_name}_${_to.code}.png', bytes: _result!, mimeType: 'image/png');
    if (uri != null && mounted) setState(() => _status = 'Saved');
  }

  @override
  Widget build(BuildContext context) {
    final shown = _showOriginal ? _original : (_result ?? _original);
    return Scaffold(
      appBar: AppBar(title: const Text('Manga Translator'), actions: [
        IconButton(tooltip: 'Settings', icon: const Icon(Icons.settings), onPressed: _settings),
      ]),
      body: Column(children: [
        Padding(
          padding: const EdgeInsets.all(8),
          child: Wrap(spacing: 12, runSpacing: 8, crossAxisAlignment: WrapCrossAlignment.center, children: [
            DropdownButton<SourceLang>(
              value: _from,
              items: [for (final l in SourceLang.values) DropdownMenuItem(value: l, child: Text('From: ${l.label}'))],
              onChanged: (v) => setState(() => _from = v!),
            ),
            SegmentedButton<TargetLang>(
              segments: [for (final l in TargetLang.values) ButtonSegment(value: l, label: Text(l.label))],
              selected: {_to},
              onSelectionChanged: (s) => setState(() => _to = s.first),
            ),
            FilledButton.tonalIcon(onPressed: _busy ? null : _open, icon: const Icon(Icons.image), label: const Text('Open')),
            FilledButton.icon(
                onPressed: _busy || _original == null ? null : _translate,
                icon: const Icon(Icons.translate),
                label: const Text('Translate')),
            if (_result != null) ...[
              IconButton(
                  tooltip: 'Show original',
                  isSelected: _showOriginal,
                  icon: const Icon(Icons.compare),
                  onPressed: () => setState(() => _showOriginal = !_showOriginal)),
              IconButton(tooltip: 'Save PNG', icon: const Icon(Icons.save_alt), onPressed: _busy ? null : _save),
            ],
          ]),
        ),
        if (_busy) const LinearProgressIndicator(),
        if (_status != null) Padding(padding: const EdgeInsets.all(4), child: Text(_status!)),
        Expanded(
          child: shown == null
              ? const Center(child: Text('Open a manga / manhwa page to start'))
              : InteractiveViewer(maxScale: 6, child: Center(child: Image.memory(shown, gaplessPlayback: true))),
        ),
        if (_bubbles.isNotEmpty)
          ExpansionTile(
            title: Text('Edit translations (${_bubbles.length})'),
            children: [
              SizedBox(
                height: 240,
                child: ListView.builder(
                  itemCount: _bubbles.length,
                  itemBuilder: (_, i) => ListTile(
                    title: Text(_bubbles[i].text, maxLines: 2, overflow: TextOverflow.ellipsis),
                    subtitle: TextFormField(
                      initialValue: _bubbles[i].translation,
                      textDirection: _to.rtl ? TextDirection.rtl : TextDirection.ltr,
                      onChanged: (v) => _bubbles[i].translation = v,
                      onFieldSubmitted: (_) => _rerender(),
                    ),
                  ),
                ),
              ),
              TextButton(onPressed: _busy ? null : _rerender, child: const Text('Apply edits')),
            ],
          ),
      ]),
    );
  }

  void _settings() => showDialog<void>(
        context: context,
        builder: (ctx) => StatefulBuilder(
          builder: (ctx, setLocal) => AlertDialog(
            title: const Text('Translation engine'),
            content: Column(mainAxisSize: MainAxisSize.min, children: [
              RadioGroup<TranslatorKind>(
                groupValue: _kind,
                onChanged: (v) {
                  setState(() => _kind = v!);
                  setLocal(() {});
                },
                child: Column(children: [
                  for (final k in TranslatorKind.values)
                    RadioListTile<TranslatorKind>(value: k, title: Text(k.label), enabled: k.available),
                ]),
              ),
              TextField(controller: _libreUrl, decoration: const InputDecoration(labelText: 'LibreTranslate URL')),
              TextField(controller: _libreKey, decoration: const InputDecoration(labelText: 'LibreTranslate API key (optional)')),
            ]),
            actions: [TextButton(onPressed: () => Navigator.pop(ctx), child: const Text('Done'))],
          ),
        ),
      );
}
