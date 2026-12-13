import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'auth_repository.dart';

/// Overridden in `main()` with a [FirebaseAuthRepository] once
/// `Firebase.initializeApp` succeeds. The default never touches Firebase,
/// so widget tests that pump screens without Firebase keep working.
final authRepositoryProvider = Provider<AuthRepository>(
  (ref) => const UnavailableAuthRepository(),
);

final authStateProvider = StreamProvider<AuthUser?>(
  (ref) => ref.watch(authRepositoryProvider).authStateChanges(),
);
