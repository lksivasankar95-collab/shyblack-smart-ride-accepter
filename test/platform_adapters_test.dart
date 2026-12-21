import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_platform.dart';
import 'package:shyblack_smart_ride_accepter/features/fare_detection/adapters/platform_adapters.dart';

void main() {
  group('PlatformRegistry', () {
    test('identifies known driver packages', () {
      expect(
        PlatformRegistry.fromPackageName('com.rapido.captain'),
        RidePlatform.rapido,
      );
      expect(
        PlatformRegistry.fromPackageName('com.rapido.rider'),
        RidePlatform.rapido,
      );
      expect(
        PlatformRegistry.fromPackageName('com.ubercab.driver'),
        RidePlatform.uber,
      );
      expect(
        PlatformRegistry.fromPackageName('com.olacabs.oladriver'),
        RidePlatform.ola,
      );
    });

    test('rejects passenger apps', () {
      expect(PlatformRegistry.fromPackageName('com.rapido.passenger'), isNull);
      expect(PlatformRegistry.fromPackageName('com.olacabs.customer'), isNull);
      expect(PlatformRegistry.fromPackageName('com.ubercab'), isNull);
      expect(PlatformRegistry.fromPackageName('com.android.systemui'), isNull);
    });

    test('ignores unknown packages', () {
      expect(PlatformRegistry.fromPackageName('com.example.app'), isNull);
      expect(PlatformRegistry.fromPackageName(null), isNull);
    });

    test('parses enabled platform CSV', () {
      expect(PlatformRegistry.fromCsv('rapido,ola'), {
        RidePlatform.rapido,
        RidePlatform.ola,
      });
      expect(PlatformRegistry.fromCsv(''), isEmpty);
    });
  });

  group('Platform adapters', () {
    test('Rapido adapter extracts total fare', () {
      const text = 'NEW RIDE REQUEST\n₹58\nTOTAL FARE\nACCEPT RIDE';
      final adapter = AdapterRegistry.forPlatform(RidePlatform.rapido);
      expect(adapter.looksLikeOffer(text), isTrue);
      expect(adapter.extract(text).fare, 58);
    });

    test('Uber adapter extracts decimal earnings', () {
      const text = 'TRIP OFFER\n₹75.50\nYOU EARN\nACCEPT TRIP';
      final adapter = AdapterRegistry.forPlatform(RidePlatform.uber);
      expect(adapter.looksLikeOffer(text), isTrue);
      expect(adapter.extract(text).fare, 75.5);
    });

    test('Ola adapter extracts fare', () {
      const text = 'RIDE REQUEST\nFare ₹42\nACCEPT';
      final adapter = AdapterRegistry.forPlatform(RidePlatform.ola);
      expect(adapter.looksLikeOffer(text), isTrue);
      expect(adapter.extract(text).fare, 42);
    });

    test('adapters extract Tamil offer text', () {
      const text = 'புதிய சவாரி\nமொத்த கட்டணம் ரூ.58\nஏற்றுக்கொள்';
      for (final platform in RidePlatform.values.where((p) => !p.isPrototype)) {
        final adapter = AdapterRegistry.forPlatform(platform);
        expect(adapter.looksLikeOffer(text), isTrue);
        expect(adapter.extract(text).fare, 58);
      }
    });

    test('Porter prototype reads a labelled offer (2026-12-20)', () {
      expect(RidePlatform.porter.captureOnly, isFalse);
      expect(RidePlatform.porter.isPrototype, isTrue);
      expect(
        PlatformRegistry.fromPackageName('com.theporter.android.driverapp'),
        RidePlatform.porter,
      );
      final porter = AdapterRegistry.forPlatform(RidePlatform.porter);
      expect(
        porter.looksLikeOffer('New order ₹450 Pickup 1.2 km Accept'),
        isTrue,
      );
      expect(porter.extract('New order ₹450 Pickup 1.2 km Accept').fare, 450);
    });

    test('adapters reject non-offer screens', () {
      final adapter = AdapterRegistry.forPlatform(RidePlatform.uber);
      expect(adapter.looksLikeOffer('Profile and settings'), isFalse);
      expect(
        adapter.looksLikeOffer('You are online. Today earnings ₹500. Profile'),
        isFalse,
      );
    });

    test('adapters reject expired offers', () {
      final adapter = AdapterRegistry.forPlatform(RidePlatform.rapido);
      expect(
        adapter.looksLikeOffer(
          'Ride request expired. No longer available. ₹58',
        ),
        isFalse,
      );
    });
  });
}
