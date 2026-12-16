import 'dart:convert';
import 'dart:io';
import 'dart:ui';

import 'package:google_mlkit_text_recognition/google_mlkit_text_recognition.dart';

import 'models.dart';

/// Finds lines of text in an image file. Coordinates are in the file's pixels.
abstract class OcrEngine {
  Future<List<OcrLine>> recognize(String imagePath, SourceLang lang);

  /// Android: Google ML Kit (on-device, offline). Windows: built-in Windows OCR.
  static OcrEngine forPlatform() =>
      Platform.isWindows ? WindowsOcr() : MlKitOcr();
}

class MlKitOcr implements OcrEngine {
  final _recognizers = <OcrScript, TextRecognizer>{};

  @override
  Future<List<OcrLine>> recognize(String imagePath, SourceLang lang) async {
    final r = _recognizers.putIfAbsent(lang.script, () => TextRecognizer(script: switch (lang.script) {
          OcrScript.latin => TextRecognitionScript.latin,
          OcrScript.japanese => TextRecognitionScript.japanese,
          OcrScript.korean => TextRecognitionScript.korean,
          OcrScript.chinese => TextRecognitionScript.chinese,
          OcrScript.devanagari => TextRecognitionScript.devanagiri,
        }));
    final result = await r.processImage(InputImage.fromFilePath(imagePath));
    return [
      for (final block in result.blocks)
        for (final line in block.lines) OcrLine(line.text, line.boundingBox),
    ];
  }
}

/// Uses Windows.Media.Ocr through PowerShell, so no native code needs compiling.
/// The language's OCR pack must be installed (Settings > Time & language >
/// Language > add e.g. Japanese, which includes OCR).
class WindowsOcr implements OcrEngine {
  @override
  Future<List<OcrLine>> recognize(String imagePath, SourceLang lang) async {
    final dir = await Directory.systemTemp.createTemp('mt_ocr');
    try {
      final script = File('${dir.path}\\ocr.ps1')..writeAsStringSync(_script);
      final out = '${dir.path}\\out.json';
      final res = await Process.run('powershell', [
        '-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', script.path,
        '-ImagePath', imagePath, '-Lang', lang.code, '-Out', out,
      ]);
      if (res.exitCode != 0) {
        throw Exception('Windows OCR failed: ${res.stderr}'.trim());
      }
      final data = jsonDecode(await File(out).readAsString()) as List;
      return [
        for (final l in data.cast<Map>())
          OcrLine(l['t'] as String, Rect.fromLTWH(
              (l['x'] as num).toDouble(), (l['y'] as num).toDouble(),
              (l['w'] as num).toDouble(), (l['h'] as num).toDouble())),
      ];
    } finally {
      dir.deleteSync(recursive: true);
    }
  }

  static const _script = r'''
param([string]$ImagePath, [string]$Lang, [string]$Out)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Runtime.WindowsRuntime
$asTask = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object {
  $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and
  $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' })[0]
function Await($op, [Type]$type) {
  $task = $asTask.MakeGenericMethod($type).Invoke($null, @($op))
  $task.Wait(-1) | Out-Null
  $task.Result
}
[Windows.Storage.StorageFile, Windows.Storage, ContentType = WindowsRuntime] | Out-Null
[Windows.Media.Ocr.OcrEngine, Windows.Foundation, ContentType = WindowsRuntime] | Out-Null
[Windows.Graphics.Imaging.BitmapDecoder, Windows.Graphics, ContentType = WindowsRuntime] | Out-Null
[Windows.Globalization.Language, Windows.Globalization, ContentType = WindowsRuntime] | Out-Null
$engine = [Windows.Media.Ocr.OcrEngine]::TryCreateFromLanguage([Windows.Globalization.Language]::new($Lang))
if ($null -eq $engine) {
  [Console]::Error.WriteLine("OCR for language '$Lang' is not installed. Add the language in Windows Settings > Time & language > Language.")
  exit 2
}
$file = Await ([Windows.Storage.StorageFile]::GetFileFromPathAsync($ImagePath)) ([Windows.Storage.StorageFile])
$stream = Await ($file.OpenAsync([Windows.Storage.FileAccessMode]::Read)) ([Windows.Storage.Streams.IRandomAccessStream])
$decoder = Await ([Windows.Graphics.Imaging.BitmapDecoder]::CreateAsync($stream)) ([Windows.Graphics.Imaging.BitmapDecoder])
$bitmap = Await ($decoder.GetSoftwareBitmapAsync()) ([Windows.Graphics.Imaging.SoftwareBitmap])
$result = Await ($engine.RecognizeAsync($bitmap)) ([Windows.Media.Ocr.OcrResult])
$lines = @()
foreach ($line in $result.Lines) {
  $x1 = [double]::MaxValue; $y1 = [double]::MaxValue; $x2 = 0; $y2 = 0
  foreach ($w in $line.Words) {
    $r = $w.BoundingRect
    $x1 = [Math]::Min($x1, $r.X); $y1 = [Math]::Min($y1, $r.Y)
    $x2 = [Math]::Max($x2, $r.X + $r.Width); $y2 = [Math]::Max($y2, $r.Y + $r.Height)
  }
  $lines += @{ t = $line.Text; x = $x1; y = $y1; w = $x2 - $x1; h = $y2 - $y1 }
}
$stream.Dispose()
[IO.File]::WriteAllText($Out, (ConvertTo-Json -Compress -Depth 3 @($lines)), [Text.Encoding]::UTF8)
''';
}
