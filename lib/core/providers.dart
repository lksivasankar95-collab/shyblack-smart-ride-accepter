import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../domain/entities/dashboard_stats.dart';
import '../domain/entities/ride_offer.dart';
import '../features/ride_history/offers_controller.dart';

export 'dependencies.dart';
export '../features/fare_settings/settings_controller.dart';
export '../features/monitoring/monitoring_controller.dart';
export '../features/permissions/permissions_controller.dart';
export '../features/ride_history/offers_controller.dart';

final dashboardStatsProvider = Provider<DashboardStats>((ref) {
  final offers = ref.watch(offersProvider).value ?? const <RideOffer>[];
  return DashboardStats.fromOffers(offers);
});
