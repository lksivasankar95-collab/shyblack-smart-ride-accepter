import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/features/auth/account_card.dart';
import 'package:shyblack_smart_ride_accepter/features/auth/auth_gate.dart';
import 'package:shyblack_smart_ride_accepter/features/auth/auth_providers.dart';
import 'package:shyblack_smart_ride_accepter/features/auth/auth_repository.dart';
import 'package:shyblack_smart_ride_accepter/features/auth/login_page.dart';

/// UNIT: fake repository; no Firebase, no Google, no device.
class _FakeAuthRepository implements AuthRepository {
  _FakeAuthRepository({AuthUser? initial}) : _current = initial;

  final _controller = StreamController<AuthUser?>.broadcast();
  AuthUser? _current;
  Future<AuthUser?> Function()? onSignIn;
  int signOutCalls = 0;

  @override
  Stream<AuthUser?> authStateChanges() async* {
    yield _current;
    yield* _controller.stream;
  }

  @override
  Future<AuthUser?> signInWithGoogle() async {
    final user = await onSignIn!();
    if (user != null) _emit(user);
    return user;
  }

  @override
  Future<void> signOut() async {
    signOutCalls++;
    _emit(null);
  }

  void _emit(AuthUser? user) {
    _current = user;
    _controller.add(user);
  }
}

Widget _wrap(AuthRepository repo, Widget child) => ProviderScope(
  overrides: [authRepositoryProvider.overrideWithValue(repo)],
  child: MaterialApp(home: child),
);

const _user = AuthUser(
  uid: 'u1',
  email: 'driver@example.com',
  displayName: 'Test Driver',
);

void main() {
  // Stand-in for the native control channel (entitlement session calls on
  // sign-in/logout), as present on a phone. No platform action.
  setUp(() {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(
          const MethodChannel('com.shyblack.ride/control'),
          (call) async => call.method == 'getEntitlementStatus' ? null : true,
        );
  });
  tearDown(() {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(
          const MethodChannel('com.shyblack.ride/control'),
          null,
        );
  });

  testWidgets('signed-out user sees the login screen', (tester) async {
    await tester.pumpWidget(_wrap(_FakeAuthRepository(), const AuthGate()));
    await tester.pumpAndSettle();

    expect(find.byType(LoginPage), findsOneWidget);
    expect(find.text('Continue with Google'), findsOneWidget);
  });

  testWidgets('shows loading state, then the error message on failure', (
    tester,
  ) async {
    final repo = _FakeAuthRepository();
    final completer = Completer<AuthUser?>();
    repo.onSignIn = () => completer.future;

    await tester.pumpWidget(_wrap(repo, const LoginPage()));
    await tester.tap(find.byKey(const Key('continue_with_google')));
    await tester.pump();

    expect(find.text('Signing in…'), findsOneWidget);
    final button = tester.widget<FilledButton>(
      find.byKey(const Key('continue_with_google')),
    );
    expect(button.onPressed, isNull, reason: 'no double submit while loading');

    completer.completeError(
      const AuthFailure('No internet connection. Connect and try again.'),
    );
    await tester.pumpAndSettle();

    expect(find.text('Continue with Google'), findsOneWidget);
    expect(
      find.text('No internet connection. Connect and try again.'),
      findsOneWidget,
    );
  });

  testWidgets('cancelled picker shows a neutral notice, not an error', (
    tester,
  ) async {
    final repo = _FakeAuthRepository()..onSignIn = () async => null;

    await tester.pumpWidget(_wrap(repo, const LoginPage()));
    await tester.tap(find.byKey(const Key('continue_with_google')));
    await tester.pumpAndSettle();

    expect(find.text('Sign-in was cancelled.'), findsOneWidget);
  });

  testWidgets('unavailable Firebase fails closed with a message', (
    tester,
  ) async {
    await tester.pumpWidget(
      _wrap(const UnavailableAuthRepository('test'), const AuthGate()),
    );
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const Key('continue_with_google')));
    await tester.pumpAndSettle();

    expect(find.byType(LoginPage), findsOneWidget);
    expect(find.textContaining('Firebase could not start'), findsOneWidget);
  });

  testWidgets('account card hidden when signed out', (tester) async {
    await tester.pumpWidget(
      _wrap(_FakeAuthRepository(), const Scaffold(body: AccountCard())),
    );
    await tester.pumpAndSettle();

    expect(find.byKey(const Key('logout_button')), findsNothing);
  });

  testWidgets('logout asks for confirmation and signs out', (tester) async {
    final repo = _FakeAuthRepository(initial: _user);
    await tester.pumpWidget(_wrap(repo, const Scaffold(body: AccountCard())));
    await tester.pumpAndSettle();

    expect(find.text('Test Driver'), findsOneWidget);
    expect(find.text('driver@example.com'), findsOneWidget);

    await tester.tap(find.byKey(const Key('logout_button')));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Cancel'));
    await tester.pumpAndSettle();
    expect(repo.signOutCalls, 0);

    await tester.tap(find.byKey(const Key('logout_button')));
    await tester.pumpAndSettle();
    await tester.tap(find.widgetWithText(FilledButton, 'Log out'));
    await tester.pumpAndSettle();

    expect(repo.signOutCalls, 1);
    expect(find.byKey(const Key('logout_button')), findsNothing);
  });
}
