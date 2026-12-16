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
    evidence: const OutcomeEvidence(pickupDistanceKm: 1.4, dropDistanceKm: 0.8),
  );
  final noRoute = RideOffer(
    id: 'b',
    platform: RidePlatform.uber,
    detectedAt: now.subtract(const Duration(minutes: 1)),
    eligibility: Eligibility.ignored,
    fare: 40,
    farePaise: 4000,
  );

  Future<void> pump(
    WidgetTester tester,
    List<RideOffer> offers, {
    bool allDetected = true,
  }) async {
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
    if (allDetected) {
      await tester.tap(find.byKey(const Key('history-all-detected')));
      await tester.pumpAndSettle();
    }
  }

  testWidgets('card shows pickup and drop with the pickup distance', (
    tester,
  ) async {
    await pump(tester, [withRoute]);
    expect(find.byKey(const Key('history-route')), findsOneWidget);
    expect(find.text('Area One - Main Rd'), findsOneWidget);
    expect(find.text('Area Two - Cross St'), findsOneWidget);
    expect(find.text('Pickup · 1.4 km away'), findsOneWidget);
    expect(find.text('Drop · 0.8 km trip'), findsOneWidget);
  });

  testWidgets('distances alone still show the route (addresses not read)', (
    tester,
  ) async {
    final distancesOnly = RideOffer(
      id: 'c',
      platform: RidePlatform.ola,
      detectedAt: now,
      eligibility: Eligibility.ignored,
      fare: 60,
      farePaise: 6000,
      evidence: const OutcomeEvidence(
        pickupDistanceKm: 0.5,
        dropDistanceKm: 4.8,
      ),
    );
    await pump(tester, [distancesOnly]);
    expect(find.byKey(const Key('history-route')), findsOneWidget);
    expect(find.text('Pickup · 0.5 km away'), findsOneWidget);
    expect(find.text('Drop · 4.8 km trip'), findsOneWidget);
    expect(find.text('Not read'), findsNWidgets(2));
  });

  testWidgets('card without addresses keeps the compact layout', (
    tester,
  ) async {
    await pump(tester, [noRoute]);
    expect(find.byKey(const Key('history-route')), findsNothing);
  });

  group('ShyBlack actions view (default)', () {
    RideOffer offer(
      String id, {
      AcceptanceState state = AcceptanceState.ineligible,
      String? method,
    }) => RideOffer(
      id: id,
      platform: RidePlatform.rapido,
      detectedAt: now,
      eligibility: Eligibility.ignored,
      fare: 40,
      farePaise: 4000,
      acceptanceState: state,
      evidence: OutcomeEvidence(actionMethod: method),
    );

    testWidgets('shows only auto accepted, auto rejected and Multi-clicker', (
      tester,
    ) async {
      await pump(tester, [
        offer('plain'),
        offer(
          'rej',
          state: AcceptanceState.actionExecuted,
          method: 'auto_reject',
        ),
        offer(
          'clk',
          state: AcceptanceState.actionExecuted,
          method: 'multiclicker',
        ),
        offer('acc', state: AcceptanceState.actionExecuted, method: 'node'),
      ], allDetected: false);
      expect(find.text('3 offers'), findsOneWidget);
      expect(find.text('Auto rejected'), findsOneWidget);
      expect(find.text('Auto accepted'), findsOneWidget);
      expect(
        find.text('Accepted with Multi-clicker (tap sent)'),
        findsOneWidget,
      );

      await tester.tap(find.byKey(const Key('history-all-detected')));
      await tester.pumpAndSettle();
      expect(find.text('4 offers'), findsOneWidget);
    });

    testWidgets('empty actions view explains where the rest went', (
      tester,
    ) async {
      await pump(tester, [offer('plain')], allDetected: false);
      expect(find.text('No accepted or rejected offers yet'), findsOneWidget);
    });
  });
}
