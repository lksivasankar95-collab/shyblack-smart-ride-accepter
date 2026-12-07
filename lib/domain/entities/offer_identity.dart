class OfferIdentity {
  const OfferIdentity._();

  static const String _separator = '\u001F';
  static const String _none = '-';

  static String create({
    required String platform,
    required int? farePaise,
    String? category,
    String? paymentType,
    String? pickupAddress,
    String? dropAddress,
    String? earningPerKm,
    String? actionLabel,
    String? premiumAmount,
  }) {
    if (farePaise == null || farePaise <= 0) return '';
    final categoryValue = _normalize(category);
    final payment = _normalize(paymentType);
    final pickup = _normalize(pickupAddress);
    final drop = _normalize(dropAddress);
    final rate = _normalize(earningPerKm);
    final action = _normalize(actionLabel);
    final premium = _normalize(premiumAmount);

    final hasStableDiscriminator = [
      categoryValue,
      payment,
      pickup,
      drop,
      rate,
      action,
      premium,
    ].any((value) => value != _none);
    if (!hasStableDiscriminator) return '';

    return [
      platform.toLowerCase(),
      '$farePaise',
      categoryValue,
      payment,
      pickup,
      drop,
      rate,
      action,
      premium,
    ].join(_separator);
  }

  static String _normalize(String? value) {
    if (value == null || value.trim().isEmpty) return _none;
    final normalized = value
        .toLowerCase()
        .replaceAll(RegExp(r'\b(?:rs|inr|rupees?)\b'), ' ')
        .replaceAll(RegExp(r'[^a-z0-9]+'), ' ')
        .replaceAll(RegExp(r'\s+'), ' ')
        .trim();
    return normalized.isEmpty ? _none : normalized;
  }
}
