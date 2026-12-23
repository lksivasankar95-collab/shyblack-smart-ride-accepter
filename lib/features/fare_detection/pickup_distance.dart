enum PickupDistanceStatus {
  knownDistance('KNOWN_DISTANCE'),
  distanceNotVisible('DISTANCE_NOT_VISIBLE'),
  extractionFailed('EXTRACTION_FAILED'),
  invalidDistance('INVALID_DISTANCE');

  const PickupDistanceStatus(this.wireName);

  final String wireName;
}

class PickupDistanceResult {
  const PickupDistanceResult({
    required this.distanceKm,
    required this.status,
    required this.source,
  });

  final double? distanceKm;
  final PickupDistanceStatus status;
  final String source;

  bool get hasKnownDistance =>
      status == PickupDistanceStatus.knownDistance && distanceKm != null;
}

class PickupDistance {
  const PickupDistance._();

  // Latin and Tamil ("கி.மீ" / "கிலோமீட்டர்") kilometre units.
  static const String _unit =
      r'(?:kms?|kilometres?|kilometers?|கி\.?\s*மீ\.?|கிலோ\s*மீட்டர்)';
  static const String _amount = r'([0-9]+(?:[.,][0-9]+)?)';

  static final RegExp _valuePattern =
      RegExp('$_amount\\s*$_unit', caseSensitive: false);
  static final RegExp _tokenPattern =
      RegExp('[0-9]+(?:[.,][0-9]+)?\\s*$_unit', caseSensitive: false);
  static final RegExp _pickupPattern = RegExp(
    r'(?:pickup|pick\s*up|pick-up)[^\n]{0,60}?'
    '$_amount\\s*$_unit',
    caseSensitive: false,
  );
  static final RegExp _pickupLabelPattern =
      RegExp(r'(?:pickup|pick\s*up|pick-up)', caseSensitive: false);
  static final RegExp _rateSuffixPattern =
      RegExp(r'^\s*(?:/|per\b)', caseSensitive: false);

  static double? parseKm(String? value) {
    if (value == null || value.trim().isEmpty) return null;
    for (final match in _valuePattern.allMatches(value)) {
      if (_isPerKmRate(value, match.end)) continue;
      final parsed = _toPositiveKm(match.group(1));
      if (parsed != null) return parsed;
    }
    return null;
  }

  static double? fromText(String text) =>
      resolveResult(text, null).distanceKm;

  static double? resolve(String text, String? extracted) =>
      resolveResult(text, extracted).distanceKm;

  static PickupDistanceResult resolveResult(String text, String? extracted) {
    final cleaned = extracted?.trim();
    if (cleaned != null && cleaned.isNotEmpty) {
      final parsed = parseKm(cleaned);
      if (parsed != null) {
        return PickupDistanceResult(
          distanceKm: parsed,
          status: PickupDistanceStatus.knownDistance,
          source: 'extracted',
        );
      }
      return PickupDistanceResult(
        distanceKm: null,
        status: _tokenPattern.hasMatch(cleaned)
            ? PickupDistanceStatus.invalidDistance
            : PickupDistanceStatus.extractionFailed,
        source: 'extracted',
      );
    }

    final match = _findLabeledPickup(text);
    if (match == null) {
      return PickupDistanceResult(
        distanceKm: null,
        status: _pickupLabelPattern.hasMatch(text)
            ? PickupDistanceStatus.extractionFailed
            : PickupDistanceStatus.distanceNotVisible,
        source: 'none',
      );
    }
    final parsed = _toPositiveKm(match.group(1));
    return PickupDistanceResult(
      distanceKm: parsed,
      status: parsed != null
          ? PickupDistanceStatus.knownDistance
          : PickupDistanceStatus.invalidDistance,
      source: 'text',
    );
  }

  static bool exceedsLimit(double? distanceKm, double? maxKm) {
    if (distanceKm == null || maxKm == null) return false;
    // 0 km is a real limit (1.0.51), not "no limit".
    if (!distanceKm.isFinite || !maxKm.isFinite || maxKm < 0) return false;
    return distanceKm > maxKm;
  }

  static RegExpMatch? _findLabeledPickup(String text) {
    for (final match in _pickupPattern.allMatches(text)) {
      if (!_isPerKmRate(text, match.end)) return match;
    }
    return null;
  }

  static bool _isPerKmRate(String text, int fromIndex) {
    final end = (fromIndex + 8) > text.length ? text.length : fromIndex + 8;
    return _rateSuffixPattern.hasMatch(text.substring(fromIndex, end));
  }

  static double? _toPositiveKm(String? raw) {
    if (raw == null || raw.isEmpty) return null;
    final parsed = double.tryParse(raw.replaceAll(',', '.'));
    if (parsed == null || !parsed.isFinite || parsed <= 0) return null;
    return parsed;
  }
}
