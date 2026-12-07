class PickupDistance {
  const PickupDistance._();

  static final RegExp _valuePattern = RegExp(
    r'(\d+(?:[.,]\d+)?)\s*(?:kms?|kilometres?|kilometers?)\b',
    caseSensitive: false,
  );

  static final RegExp _pickupPattern = RegExp(
    r'(?:pickup|pick\s*up|pick-up)[^\n]{0,60}?'
    r'(\d+(?:[.,]\d+)?)\s*(?:kms?|kilometres?|kilometers?)\b',
    caseSensitive: false,
  );

  static double? parseKm(String? value) {
    if (value == null) return null;
    final match = _valuePattern.firstMatch(value);
    if (match == null) return null;
    return _toPositiveKm(match.group(1));
  }

  static double? fromText(String text) {
    final match = _pickupPattern.firstMatch(text);
    if (match == null) return null;
    return _toPositiveKm(match.group(1));
  }

  static bool exceedsLimit(double? distanceKm, double? maxKm) {
    if (distanceKm == null || maxKm == null) return false;
    if (!distanceKm.isFinite || !maxKm.isFinite || maxKm <= 0) return false;
    return distanceKm > maxKm;
  }

  static double? _toPositiveKm(String? raw) {
    if (raw == null) return null;
    final parsed = double.tryParse(raw.replaceAll(',', '.'));
    if (parsed == null || !parsed.isFinite || parsed <= 0) return null;
    return parsed;
  }
}
