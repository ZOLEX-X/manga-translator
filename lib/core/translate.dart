import 'dart:convert';
import 'dart:io';

import 'package:google_mlkit_language_id/google_mlkit_language_id.dart';
import 'package:google_mlkit_translation/google_mlkit_translation.dart';
import 'package:http/http.dart' as http;

enum TranslatorKind {
  onDevice('On-device (Android, offline)'),
  libreTranslate('LibreTranslate (self-host for offline)'),
  myMemory('MyMemory (online, free, no key)');

  const TranslatorKind(this.label);
  final String label;

  bool get available => this != onDevice || Platform.isAndroid;
}

abstract class Translator {
  Future<String> translate(String text, String from, String to);

  static Translator create(TranslatorKind kind, {String libreUrl = '', String libreKey = ''}) =>
      switch (kind) {
        TranslatorKind.onDevice => MlKitTranslator(),
        TranslatorKind.libreTranslate => LibreTranslator(libreUrl, libreKey),
        TranslatorKind.myMemory => MyMemoryTranslator(),
      };
}

/// Google ML Kit on-device translation. Downloads each language model
/// (~30 MB) once, then works offline.
class MlKitTranslator implements Translator {
  final _cache = <String, OnDeviceTranslator>{};
  final _models = OnDeviceTranslatorModelManager();

  @override
  Future<String> translate(String text, String from, String to) async {
    // ML Kit OCR text is sometimes in a different language than picked
    // (e.g. English SFX on a Korean page); trust the detector when confident.
    final detected = await LanguageIdentifier(confidenceThreshold: 0.6).identifyLanguage(text);
    if (detected != 'und' && _lang(detected) != null) from = detected;
    if (from == to) return text;

    final src = _lang(from);
    final dst = _lang(to);
    if (src == null || dst == null) throw Exception('On-device translation does not support $from → $to');
    for (final m in [src.bcpCode, dst.bcpCode]) {
      if (!await _models.isModelDownloaded(m)) await _models.downloadModel(m, isWifiRequired: false);
    }
    final t = _cache.putIfAbsent('$from>$to',
        () => OnDeviceTranslator(sourceLanguage: src, targetLanguage: dst));
    return t.translateText(text);
  }
}

TranslateLanguage? _lang(String code) =>
    TranslateLanguage.values.where((l) => l.bcpCode == code).firstOrNull;

/// LibreTranslate (open source, AGPL). Run your own server for free/offline
/// use: `pip install libretranslate && libretranslate`, URL http://localhost:5000
class LibreTranslator implements Translator {
  LibreTranslator(this.url, this.apiKey);
  final String url;
  final String apiKey;

  @override
  Future<String> translate(String text, String from, String to) async {
    if (url.isEmpty) throw Exception('Set the LibreTranslate server URL in settings');
    final res = await http.post(
      Uri.parse('${url.replaceAll(RegExp(r'/+$'), '')}/translate'),
      headers: {'Content-Type': 'application/json'},
      body: jsonEncode({'q': text, 'source': from, 'target': to, 'format': 'text', if (apiKey.isNotEmpty) 'api_key': apiKey}),
    );
    final body = jsonDecode(utf8.decode(res.bodyBytes)) as Map;
    if (res.statusCode != 200) throw Exception('LibreTranslate: ${body['error'] ?? res.statusCode}');
    return body['translatedText'] as String;
  }
}

/// MyMemory public API: free without a key, about 5000 chars/day per IP.
class MyMemoryTranslator implements Translator {
  @override
  Future<String> translate(String text, String from, String to) async {
    final res = await http.get(Uri.https('api.mymemory.translated.net', '/get', {'q': text, 'langpair': '$from|$to'}));
    final body = jsonDecode(utf8.decode(res.bodyBytes)) as Map;
    if (res.statusCode != 200 || '${body['responseStatus']}' != '200') {
      throw Exception('MyMemory: ${body['responseDetails'] ?? res.statusCode}');
    }
    return (body['responseData'] as Map)['translatedText'] as String;
  }
}
