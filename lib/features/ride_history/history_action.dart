import '../../domain/entities/ride_offer.dart';

/// What ShyBlack itself did with an offer (owner request 2026-12-16): History
/// shows these by default; plain detections are under "All detected".
enum HistoryAction { autoAccepted, autoRejected, multiClicker, none }

extension HistoryActionX on HistoryAction {
  String get label => switch (this) {
    HistoryAction.autoAccepted => 'Auto accepted',
    HistoryAction.autoRejected => 'Auto rejected',
    HistoryAction.multiClicker => 'Accepted with Multi-clicker (tap sent)',
    HistoryAction.none => '',
  };
}

/// Native `actionMethod` codes (ShyBlackAccessibilityService).
const autoRejectMethod = 'auto_reject';
const multiClickerMethod = 'multiclicker';

HistoryAction historyActionOf(RideOffer offer) {
  final method = offer.evidence.actionMethod;
  if (method == autoRejectMethod) return HistoryAction.autoRejected;
  if (method == multiClickerMethod) return HistoryAction.multiClicker;
  // ShyBlack's own accept tap reached the ride app (node click or gesture).
  final tapped = switch (offer.acceptanceState) {
    AcceptanceState.actionAttempted ||
    AcceptanceState.actionExecuted ||
    AcceptanceState.acceptanceUnverified ||
    AcceptanceState.acceptedConfirmed => true,
    // 2026-12-19: driver-confirmed rows count as ShyBlack's tap only when a
    // ShyBlack tap was recorded first (after-ignored-tap watch).
    AcceptanceState.driverAcceptedConfirmed => method != null,
    _ => false,
  };
  return tapped ? HistoryAction.autoAccepted : HistoryAction.none;
}
