import 'dart:io';

import 'package:flutter/services.dart';
import 'package:google_mlkit_text_recognition/google_mlkit_text_recognition.dart';
import 'package:path/path.dart' as path;
import 'package:path_provider/path_provider.dart';

class OcrResult {
  const OcrResult({required this.text, required this.imagePath});

  final String text;
  final String imagePath;
}

class OcrService {
  OcrService({TextRecognizer? recognizer})
      : _recognizer =
            recognizer ?? TextRecognizer(script: TextRecognitionScript.latin);

  final TextRecognizer _recognizer;

  Future<OcrResult> recognizeAsset(String assetPath) async {
    final data = await rootBundle.load(assetPath);
    final directory = await getTemporaryDirectory();
    final file = File(
      path.join(
        directory.path,
        'ocr_${DateTime.now().microsecondsSinceEpoch}_${path.basename(assetPath)}',
      ),
    );
    await file.writeAsBytes(data.buffer.asUint8List(), flush: true);
    try {
      final input = InputImage.fromFilePath(file.path);
      final recognized = await _recognizer.processImage(input);
      return OcrResult(text: recognized.text, imagePath: file.path);
    } finally {
      if (await file.exists()) {
        await file.delete();
      }
    }
  }

  Future<void> dispose() => _recognizer.close();
}
