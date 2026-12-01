import '../../core/money.dart';

class FareExtraction {
  const FareExtraction({
    required this.fare,
    required this.confidence,
    required this.reason,
    this.farePaise,
    this.ambiguous = false,
  });

  final double? fare;
  final int? farePaise;
  final double confidence;
  final String reason;
  final bool ambiguous;
}

class _FareCandidate {
  _FareCandidate({
    required this.farePaise,
    required this.start,
    required this.end,
    required this.score,
  });

  final int farePaise;
  final int start;
  final int end;
  int score;

  double get fare => paiseToRupees(farePaise);
}

class FareParser {
  const FareParser._();

  static const List<String> primaryFareKeywords = [
    'total fare',
    'trip fare',
    'ride fare',
    'மொத்த கட்டணம்',
    'பயணக் கட்டணம்',
  ];

  static const List<String> defaultFareKeywords = [
    ...primaryFareKeywords,
    'you earn',
    'your earnings',
    'fare',
    'earn',
    'payout',
    'கட்டணம்',
    'நீங்கள் சம்பாதிப்பது',
    'வருமானம்',
  ];

  static const List<String> defaultNegativeKeywords = [
    'off',
    'cashback',
    'wallet',
    'balance',
    'bonus',
    'referral',
    'discount',
    'coupon',
    'promo',
    'saved',
    'per km',
    '/km',
    'rate card',
    'coins',
    'pickup charge',
    'surge charge',
    'toll',
    'tax',
    'தள்ளுபடி',
    'கேஷ்பேக்',
    'வாலட்',
    'போனஸ்',
    'ஒரு கி.மீ',
    '/கி.மீ',
  ];

  static const List<String> _offerControlKeywords = [
    'accept',
    'decline',
    'skip',
    'reject',
    'ஏற்றுக்கொள்',
    'வேண்டாம்',
    'தவிர்',
  ];

  static const List<String> _expiredKeywords = [
    'offer expired',
    'request expired',
    'ride expired',
    'no longer available',
    'சவாரி காலாவதியானது',
    'கோரிக்கை காலாவதியானது',
  ];

  static final RegExp _currencyBefore = RegExp(
    r'(?:₹|ரூபாய்|ரூ\.?|rs\.?|inr|rupees?)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)',
    caseSensitive: false,
  );

  static final RegExp _currencyAfter = RegExp(
    r'([0-9][0-9,]*(?:\.[0-9]{1,2})?)\s*(?:₹|ரூபாய்|ரூ\.?|rs\.?|inr|rupees?)',
    caseSensitive: false,
  );

  static final RegExp _currencyMarker = RegExp(
    r'(?:₹|ரூபாய்|ரூ\.?|rs\.?|inr|rupees?)',
    caseSensitive: false,
  );

  static bool hasCurrencyMarker(String text) => _currencyMarker.hasMatch(text);

  static bool hasExpiredSignal(String text) {
    final lower = text.toLowerCase();
    return _expiredKeywords.any((keyword) => _containsPhrase(lower, keyword));
  }

  static FareExtraction extract(
    String rawText, {
    List<String> fareKeywords = defaultFareKeywords,
    List<String> negativeKeywords = defaultNegativeKeywords,
  }) {
    final text = rawText.replaceAll('\u00A0', ' ');
    if (text.trim().isEmpty) {
      return const FareExtraction(
        fare: null,
        confidence: 0,
        reason: 'Empty screen text',
      );
    }

    final lower = text.toLowerCase();
    final candidates = <_FareCandidate>[];
    final occupied = <int>{};

    for (final match in _currencyBefore.allMatches(text)) {
      final farePaise = _parseAmountPaise(match.group(1));
      if (farePaise == null) continue;
      if (occupied.contains(match.start)) continue;
      occupied.add(match.start);
      candidates.add(
        _FareCandidate(
          farePaise: farePaise,
          start: match.start,
          end: match.end,
          score: 0,
        ),
      );
    }

    for (final match in _currencyAfter.allMatches(text)) {
      final farePaise = _parseAmountPaise(match.group(1));
      if (farePaise == null) continue;
      if (occupied.contains(match.start)) continue;
      occupied.add(match.start);
      candidates.add(
        _FareCandidate(
          farePaise: farePaise,
          start: match.start,
          end: match.end,
          score: 0,
        ),
      );
    }

    if (candidates.isEmpty) {
      return const FareExtraction(
        fare: null,
        confidence: 0,
        reason: 'No currency-denominated fare found',
      );
    }

    for (final candidate in candidates) {
      final beforeStart = candidate.start - 24 < 0 ? 0 : candidate.start - 24;
      final beforeContext = lower.substring(beforeStart, candidate.start);
      final afterEnd = candidate.end + 24 > lower.length
          ? lower.length
          : candidate.end + 24;
      final afterContext = lower.substring(candidate.end, afterEnd);
      final farStart = candidate.start - 80 < 0 ? 0 : candidate.start - 80;
      final farEnd = candidate.end + 80 > lower.length
          ? lower.length
          : candidate.end + 80;
      final farContext = lower.substring(farStart, farEnd);
      final negativeStart = candidate.start - 14 < 0 ? 0 : candidate.start - 14;
      final negativeEnd = candidate.end + 14 > lower.length
          ? lower.length
          : candidate.end + 14;
      final negativeContext = lower.substring(negativeStart, negativeEnd);

      final hasFareBefore = fareKeywords.any(
        (keyword) => _containsPhrase(beforeContext, keyword),
      );
      final hasFareAfter = fareKeywords.any(
        (keyword) => _containsPhrase(afterContext, keyword),
      );
      final hasFareFar = fareKeywords.any(
        (keyword) => _containsPhrase(farContext, keyword),
      );
      final hasPrimaryBefore = primaryFareKeywords.any(
        (keyword) => _containsPhrase(beforeContext, keyword),
      );
      final hasPrimaryAfter = primaryFareKeywords.any(
        (keyword) => _containsPhrase(afterContext, keyword),
      );
      final hasPrimaryFar = primaryFareKeywords.any(
        (keyword) => _containsPhrase(farContext, keyword),
      );

      var score = 1;
      if (hasFareBefore) {
        score += 4;
      } else if (hasFareAfter) {
        score += 2;
      } else if (hasFareFar) {
        score += 1;
      }
      if (hasPrimaryBefore) {
        score += 6;
      } else if (hasPrimaryAfter) {
        score += 4;
      } else if (hasPrimaryFar) {
        score += 1;
      }
      if (!hasFareBefore &&
          (_containsPhrase(beforeContext, 'total') ||
              _containsPhrase(beforeContext, 'amount') ||
              _containsPhrase(beforeContext, 'pay'))) {
        score += 1;
      }
      if (negativeKeywords.any(
        (keyword) => _containsNegative(negativeContext, keyword),
      )) {
        score -= 6;
      }
      if (candidate.fare > 200000) {
        score -= 2;
      }
      candidate.score = score;
    }

    final usable = candidates.where((candidate) => candidate.score > 0).toList()
      ..sort((a, b) {
        final byScore = b.score.compareTo(a.score);
        if (byScore != 0) return byScore;
        return a.fare.compareTo(b.fare);
      });

    if (usable.isEmpty) {
      return const FareExtraction(
        fare: null,
        confidence: 0.15,
        reason: 'Fare-like amounts were promotional or out of range',
      );
    }

    final best = usable.first;
    final competing = usable.where(
      (candidate) =>
          candidate.score == best.score &&
          (candidate.fare - best.fare).abs() >= 0.01,
    );

    if (competing.isNotEmpty) {
      return FareExtraction(
        fare: null,
        confidence: 0.32,
        reason: 'Multiple conflicting fare amounts; manual review required',
        ambiguous: true,
      );
    }

    final sameValue = usable
        .where((candidate) => (candidate.fare - best.fare).abs() < 0.01)
        .length;
    var confidence = best.score >= 5
        ? 0.93
        : best.score >= 2
        ? 0.82
        : 0.7;
    if (sameValue > 1) {
      confidence += 0.03;
    }
    confidence = confidence.clamp(0, 1).toDouble();

    return FareExtraction(
      fare: best.fare,
      farePaise: best.farePaise,
      confidence: confidence,
      reason: best.score >= 5
          ? 'Fare found near a fare keyword'
          : 'Single currency amount found',
    );
  }

  static int? _parseAmountPaise(String? value) {
    if (value == null) return null;
    final cleaned = value.replaceAll(',', '').trim();
    final match = RegExp(r'^(\d+)(?:\.(\d{1,2}))?$').firstMatch(cleaned);
    if (match == null) return null;
    final rupees = int.tryParse(match.group(1)!);
    if (rupees == null) return null;
    final fractionText = match.group(2) ?? '';
    final paise = int.tryParse(fractionText.padRight(2, '0')) ?? 0;
    final total = rupees * 100 + paise;
    return total > 0 ? total : null;
  }

  static final Map<String, RegExp> _phrasePatterns = <String, RegExp>{};

  static RegExp _phrasePattern(String phrase) {
    final normalized = phrase.toLowerCase();
    return _phrasePatterns.putIfAbsent(normalized, () {
      final escaped = RegExp.escape(normalized);
      return RegExp('(^|[^a-z0-9])$escaped([^a-z0-9]|\\s|\$)');
    });
  }

  static bool _containsPhrase(String context, String phrase) {
    return _phrasePattern(phrase).hasMatch(context);
  }

  static bool _containsNegative(String context, String keyword) {
    final normalized = keyword.toLowerCase();
    if (normalized.contains('/')) {
      return context.contains(normalized);
    }
    return _containsPhrase(context, normalized);
  }

  static bool looksLikeRideOffer(
    String text, {
    List<String> offerKeywords = const [],
    List<String> strongOfferKeywords = const [],
  }) {
    if (hasExpiredSignal(text)) return false;

    final lower = text.toLowerCase();
    final strongSignal =
        (strongOfferKeywords.isEmpty ? offerKeywords : strongOfferKeywords).any(
          (keyword) => _containsPhrase(lower, keyword),
        );
    final indicatorCount = offerKeywords
        .where((keyword) => _containsPhrase(lower, keyword))
        .length;
    final hasControl = _offerControlKeywords.any(
      (keyword) => _containsPhrase(lower, keyword),
    );
    final currencySignal = hasCurrencyMarker(text);
    final hasMoneySignal =
        currencySignal ||
        lower.contains('fare') ||
        lower.contains('earn') ||
        lower.contains('கட்டணம்') ||
        lower.contains('வருமானம்');
    return hasMoneySignal &&
        (strongSignal ||
            (hasControl && (indicatorCount >= 2 || currencySignal)));
  }
}
