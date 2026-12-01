int rupeesToPaise(double rupees) {
  if (!rupees.isFinite) return 0;
  return (rupees * 100).round();
}

double paiseToRupees(int paise) => paise / 100;

String formatRupees(double rupees) {
  final paise = rupeesToPaise(rupees);
  return formatPaise(paise);
}

String formatPaise(int paise) {
  final sign = paise < 0 ? '-' : '';
  final absolute = paise.abs();
  final whole = absolute ~/ 100;
  final fraction = absolute % 100;
  if (fraction == 0) return '$sign₹$whole';
  return '$sign₹$whole.${fraction.toString().padLeft(2, '0')}';
}
