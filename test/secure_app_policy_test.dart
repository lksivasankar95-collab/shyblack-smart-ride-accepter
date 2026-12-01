import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/app_settings.dart';

void main() {
  group('Secure app package rules', () {
    test('normalizes valid package names', () {
      expect(
        AppSettings.normalizeSecurePackage(' com.Example.Bank '),
        'com.example.bank',
      );
      expect(
        AppSettings.normalizeSecurePackage('net.one97.paytm'),
        'net.one97.paytm',
      );
    });

    test('rejects malformed package names', () {
      expect(AppSettings.normalizeSecurePackage(''), isNull);
      expect(AppSettings.normalizeSecurePackage('not a package'), isNull);
      expect(AppSettings.normalizeSecurePackage('com..broken'), isNull);
      expect(AppSettings.normalizeSecurePackage('.leading.dot'), isNull);
    });

    test('deduplicates normalized packages', () {
      final packages = AppSettings.normalizeSecurePackages([
        'com.example.bank',
        ' COM.EXAMPLE.BANK ',
        'invalid value',
        'net.one97.paytm',
      ]);
      expect(packages, {'com.example.bank', 'net.one97.paytm'});
    });

    test('known payment apps are protected by default', () {
      expect(
        AppSettings.defaultSecurePackages,
        containsAll(<String>[
          'com.google.android.apps.nbu.paisa.user',
          'com.phonepe.app',
          'net.one97.paytm',
        ]),
      );
      const settings = AppSettings();
      expect(settings.upiProtectionEnabled, isTrue);
      expect(settings.securePackageCount, 3);
    });
  });
}
