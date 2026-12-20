import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_offer.dart';

/// Phase 1 (UNIT): Dart's lifecycle guard is checked against the same table
/// as Kotlin's (`test/fixtures/lifecycle_transitions.json`, read by
/// ContractFixtureTest.kt). Required tests 1 and 2: every transition, valid
/// and invalid.
void main() {
  final fixture =
      jsonDecode(
            File('test/fixtures/lifecycle_transitions.json').readAsStringSync(),
          )
          as Map<String, dynamic>;
  final states = (fixture['states'] as List).cast<String>();
  final allowed = {
    for (final pair in (fixture['allowed'] as List).cast<List>())
      '${pair[0]}>${pair[1]}',
  };

  AcceptanceState parse(String name) =>
      AcceptanceState.values.firstWhere((state) => state.name == name);

  test('fixture covers exactly the ranked Dart lifecycle states', () {
    final ranked = AcceptanceState.values
        .where((state) => state.lifecycleRank != null)
        .map((state) => state.name)
        .toSet();
    expect(states.toSet(), ranked);
  });

  for (final from in states) {
    for (final to in states) {
      final expected = allowed.contains('$from>$to');
      test('${expected ? 'allows' : 'rejects'} $from -> $to', () {
        expect(parse(from).canAdvanceTo(parse(to)), expected);
      });
    }
  }

  test('acceptedConfirmed is reachable only after a delivered tap', () {
    final sources = allowed
        .where((pair) => pair.endsWith('>acceptedConfirmed'))
        .map((pair) => pair.split('>').first)
        .toSet();
    expect(sources, {'actionExecuted', 'acceptanceUnverified'});
  });

  test('terminal states are never left', () {
    for (final terminal in [
      'acceptanceFailed',
      'acceptedConfirmed',
      'driverAcceptedConfirmed',
    ]) {
      expect(allowed.where((pair) => pair.startsWith('$terminal>')), isEmpty);
    }
    // 2026-12-19 (intentional): blocked/simulated end ShyBlack's own action,
    // but the driver may still accept by hand afterwards. That is their only
    // exit.
    for (final terminal in ['actionBlocked', 'actionSimulated']) {
      expect(
        allowed.where((pair) => pair.startsWith('$terminal>')),
        {'$terminal>driverAcceptedConfirmed'},
      );
    }
  });
}
