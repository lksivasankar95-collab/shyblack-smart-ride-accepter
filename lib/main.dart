import 'package:firebase_core/firebase_core.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'app.dart';
import 'features/auth/auth_providers.dart';
import 'features/auth/auth_repository.dart';
import 'features/subscription/subscription_api.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();

  // On Android, initializeApp() with no options reads the values generated
  // by the google-services Gradle plugin from android/app/google-services.json.
  AuthRepository authRepository;
  SubscriptionApi subscriptionApi = const UnavailableSubscriptionApi();
  try {
    await Firebase.initializeApp();
    authRepository = FirebaseAuthRepository();
    subscriptionApi = FirebaseSubscriptionApi();
  } catch (e) {
    // Do not crash the app (and the native detection controls behind it)
    // if Firebase cannot start; the login screen reports the failure.
    debugPrint('ShyBlackAuth: Firebase.initializeApp failed: ${e.runtimeType}');
    authRepository = UnavailableAuthRepository(e.runtimeType.toString());
  }

  runApp(
    ProviderScope(
      overrides: [
        authRepositoryProvider.overrideWithValue(authRepository),
        subscriptionApiProvider.overrideWithValue(subscriptionApi),
      ],
      child: const ShyBlackApp(),
    ),
  );
}
