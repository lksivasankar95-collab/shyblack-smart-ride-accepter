import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/fare_decision.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/outcome_evidence.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_offer.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_platform.dart';
import 'package:shyblack_smart_ride_accepter/features/ride_history/offers_controller.dart';
import 'package:shyblack_smart_ride_accepter/features/ride_history/ride_history_page.dart';

/// WIDGET: History cards show the pickup → drop route (synthetic addresses).
class _FixedOffers extends OffersController {
  _FixedOffers(this.offers);
  final List<RideOffer> offers;

  @override
  Future<List<RideOffer>> build() async => offers;
}

void main() {
  final now = DateTime.now();
  final withRoute = RideOffer(
    id: 'a',
    platform: RidePlatform.rapido,
    detectedAt: now,
    eligibility: Eligibility.eligible,
    fare: 120,
    farePaise: 12000,
    pickupAddress: 'Area One - Main Rd',
    dropAddress: 'Area Two - Cross St',
    evidence: const OutcomeEvidence(pickupDistanceKm: 1.4),
  );
  final noRoute = RideOffer(
    id: 'b',
    platform: RidePlatform.uber,
    detectedAt: now.subtract(const Duration(minutes: 1)),
    eligibility: Eligibility.ignored,
    fare: 40,
    farePaise: 4000,
  );

  Future<void> pump(WidgetTester tester, List<RideOffer> offers) async {
    tester.view.physicalSize = const Size(1080, 4000);
    tester.view.devicePixelRatio = 2;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(
      ProviderScope(
        overrides: [offersProvider.overrideWith(() => _FixedOffers(offers))],
        child: const MaterialApp(home: RideHistoryPage()),
      ),
    );
    await tester.pumpAndSettle();
  }

  testWidgets('card shows pickup and drop with the pickup distance', (
    tester,
  ) async {
    await pump(tester, [withRoute]);
    expect(find.byKey(const Key('history-route')), findsOneWidget);
    expect(find.text('Area One - Main Rd'), findsOneWidget);
    expect(find.text('Area Two - Cross St'), findsOneWidget);
    expect(find.text('Pickup · 1.4 km away'), findsOneWidget);
    expect(find.text('Drop'), findsOneWidget);
  });

  testWidgets('card without addresses keeps the compact layout', (
    tester,
  ) async {
    await pump(tester, [noRoute]);
    expect(find.byKey(const Key('history-route')), findsNothing);
  });
}
