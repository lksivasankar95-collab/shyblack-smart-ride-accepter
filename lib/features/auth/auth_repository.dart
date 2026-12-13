import 'dart:async';

import 'package:firebase_auth/firebase_auth.dart';
import 'package:flutter/foundation.dart';
import 'package:google_sign_in/google_sign_in.dart';

/// The signed-in ShyBlack account, reduced to what the UI needs.
@immutable
class AuthUser {
  const AuthUser({
    required this.uid,
    this.email,
    this.displayName,
    this.photoUrl,
  });

  final String uid;
  final String? email;
  final String? displayName;
  final String? photoUrl;
}

/// A sign-in failure with a message that is safe to show to the driver.
class AuthFailure implements Exception {
  const AuthFailure(this.message, {this.code});

  final String message;
  final String? code;

  @override
  String toString() => 'AuthFailure(${code ?? 'unknown'}): $message';
}

abstract class AuthRepository {
  /// Emits the current user immediately, then on every sign-in/sign-out.
  /// Firebase persists the session on device, so a restart emits the
  /// previously signed-in user without any interaction.
  Stream<AuthUser?> authStateChanges();

  /// Returns the signed-in user, or `null` if the driver cancelled the
  /// Google account picker. Throws [AuthFailure] on any other error.
  Future<AuthUser?> signInWithGoogle();

  Future<void> signOut();
}

/// Used when Firebase is not initialised (widget tests, or a failed
/// `Firebase.initializeApp`). Never reports a user; sign-in fails closed.
class UnavailableAuthRepository implements AuthRepository {
  const UnavailableAuthRepository([this.reason]);

  final String? reason;

  @override
  Stream<AuthUser?> authStateChanges() => Stream<AuthUser?>.value(null);

  @override
  Future<AuthUser?> signInWithGoogle() async {
    throw AuthFailure(
      'Sign-in is unavailable: Firebase could not start'
      '${reason == null ? '' : ' ($reason)'}.',
      code: 'firebase-unavailable',
    );
  }

  @override
  Future<void> signOut() async {}
}

class FirebaseAuthRepository implements AuthRepository {
  FirebaseAuthRepository({FirebaseAuth? auth, GoogleSignIn? googleSignIn})
    : _auth = auth ?? FirebaseAuth.instance,
      _google = googleSignIn ?? GoogleSignIn.instance;

  final FirebaseAuth _auth;
  final GoogleSignIn _google;
  Future<void>? _googleInit;

  /// On Android the serverClientId comes from the `default_web_client_id`
  /// resource that the google-services Gradle plugin generates from the
  /// web OAuth client in google-services.json, so nothing is hard-coded.
  Future<void> _ensureGoogleInitialized() =>
      _googleInit ??= _google.initialize().catchError((Object error) {
        _googleInit = null; // allow a retry after a transient failure
        throw error;
      });

  @override
  Stream<AuthUser?> authStateChanges() =>
      _auth.authStateChanges().map(_toAuthUser);

  @override
  Future<AuthUser?> signInWithGoogle() async {
    try {
      await _ensureGoogleInitialized();
      if (!_google.supportsAuthenticate()) {
        throw const AuthFailure(
          'Google Sign-In is not supported on this device.',
          code: 'unsupported',
        );
      }
      final account = await _google.authenticate();
      final idToken = account.authentication.idToken;
      if (idToken == null || idToken.isEmpty) {
        throw const AuthFailure(
          'Google did not return an ID token. Check the web OAuth client '
          'in the Firebase project.',
          code: 'missing-id-token',
        );
      }
      final result = await _auth.signInWithCredential(
        GoogleAuthProvider.credential(idToken: idToken),
      );
      return _toAuthUser(result.user);
    } on GoogleSignInException catch (e) {
      // Log the code only: never the account or token.
      debugPrint('ShyBlackAuth: GoogleSignInException ${e.code.name}');
      if (e.code == GoogleSignInExceptionCode.canceled) return null;
      throw AuthFailure(_googleMessage(e.code), code: e.code.name);
    } on FirebaseAuthException catch (e) {
      debugPrint('ShyBlackAuth: FirebaseAuthException ${e.code}');
      throw AuthFailure(_firebaseMessage(e.code), code: e.code);
    } on AuthFailure {
      rethrow;
    } catch (e) {
      debugPrint('ShyBlackAuth: unexpected ${e.runtimeType}');
      throw const AuthFailure(
        'Sign-in failed unexpectedly. Please try again.',
        code: 'unexpected',
      );
    }
  }

  @override
  Future<void> signOut() async {
    await _auth.signOut();
    // Also clear the Google credential state so the next sign-in shows the
    // account picker instead of silently reusing the previous account.
    try {
      await _ensureGoogleInitialized();
      await _google.signOut();
    } catch (e) {
      debugPrint('ShyBlackAuth: Google signOut ${e.runtimeType}');
    }
  }

  static AuthUser? _toAuthUser(User? user) {
    if (user == null) return null;
    return AuthUser(
      uid: user.uid,
      email: user.email,
      displayName: user.displayName,
      photoUrl: user.photoURL,
    );
  }

  static String _googleMessage(GoogleSignInExceptionCode code) {
    switch (code) {
      case GoogleSignInExceptionCode.clientConfigurationError:
      case GoogleSignInExceptionCode.providerConfigurationError:
        return 'Google Sign-In is not configured for this app build. '
            "The signing certificate's SHA-1 must be registered in Firebase.";
      case GoogleSignInExceptionCode.uiUnavailable:
        return 'The Google account picker could not be shown. '
            'Open ShyBlack in the foreground and try again.';
      case GoogleSignInExceptionCode.interrupted:
        return 'Sign-in was interrupted. Please try again.';
      case GoogleSignInExceptionCode.userMismatch:
        return 'A different Google account is already signed in. '
            'Log out and try again.';
      default:
        return 'Google Sign-In failed. Check your connection and try again.';
    }
  }

  static String _firebaseMessage(String code) {
    switch (code) {
      case 'network-request-failed':
        return 'No internet connection. Connect and try again.';
      case 'user-disabled':
        return 'This account has been disabled.';
      case 'operation-not-allowed':
        return 'Google sign-in is not enabled for this Firebase project.';
      case 'account-exists-with-different-credential':
        return 'This email is already linked to a different sign-in method.';
      case 'invalid-credential':
        return 'Google returned an invalid credential. Please try again.';
      case 'too-many-requests':
        return 'Too many attempts. Wait a moment and try again.';
      default:
        return 'Authentication failed ($code). Please try again.';
    }
  }
}
