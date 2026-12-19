/// Compliance state and user-facing disclosures shared by every screen.
///
/// Build-level switch for automatic acceptance, mirrored by the native
/// `ComplianceGate` (Kotlin); the two values must stay in sync (guarded by
/// test/compliance_gate_test.dart). Enabled 2026-12-11; disabled 2026-12-12;
/// RE-ENABLED 2026-12-13 by explicit owner instruction: with the Settings
/// "Automatic acceptance" switch ON, eligible offers on every platform are
/// tapped. No ride platform has provided written authorization.
const bool kPlatformAcceptanceAuthorized = true;

abstract final class Disclosures {
  static const autoAcceptDisabled =
      'Automatic acceptance unavailable — platform authorization required. '
      'ShyBlack never taps Accept, Confirm or Match. Each eligible offer gets '
      'a notification with an "Open <app> to accept" button; you accept it '
      'yourself.';

  static const dataHandling =
      'Ride-app text is read on your phone. When an app does not expose its '
      'text, a temporary screenshot of the offer area is read by on-device '
      'OCR and discarded immediately. Nothing is uploaded.';

  /// Owner-supplied text (2026-12-19). Full document:
  /// docs/legal/THIRD_PARTY_PLATFORM_DISCLAIMER.md (Policy.disclaimer).
  static const thirdPartyDisclaimer =
      'ShyBlack is an independent ride-offer assistance application and is not '
      'affiliated with, endorsed by, or officially connected to Uber, Ola, '
      'Rapido, or any other third-party ride platform. ShyBlack does not '
      'guarantee ride acceptance, booking confirmation, or ride allocation. '
      'Only the respective third-party platform can confirm whether a ride has '
      'been successfully accepted.';

  static const localStorage =
      'Offer history and diagnostics are stored in SQLite on this device only. '
      'Screenshots are never saved. No uploads, no analytics.';

  static const diagnosticsLocal =
      'Diagnostics are stored locally. Screenshots used for OCR are discarded '
      'immediately and offer text is never uploaded.';

  static const manualAcceptance = kPlatformAcceptanceAuthorized
      ? 'Eligible offers trigger a local alert. With Automatic acceptance ON, '
            'ShyBlack taps Accept/Match/Confirm for you; with it OFF, the accept '
            'button is highlighted and you tap it yourself.'
      : 'Eligible offers trigger a local alert and a green highlight on the '
            'accept button. You accept every offer yourself on Rapido, Uber and Ola.';

  static const capturePipeline =
      'The accessibility service reads on-screen labels. If a ride app hides '
      'them, a temporary on-device screenshot of the offer area is read with '
      'OCR and discarded.';

  static const notifications =
      'Alerts you when an eligible offer is detected, whether or not automatic '
      'acceptance is on.';

  static const accessibilityDetail =
      'The accessibility service inspects windows of the ride apps you enable '
      'and reads visible labels to find fare text. When a ride app does not '
      'expose text, ShyBlack takes a temporary screenshot of the offer area and '
      'reads it with on-device OCR; the image is discarded immediately and '
      'never stored. Protected payment apps are never read. No screen content '
      'is sent to a server.';

  static const platformPolicy = kPlatformAcceptanceAuthorized
      ? 'ShyBlack reads offer text through Android Accessibility (and on-device '
            'OCR when needed). With Automatic acceptance ON in Settings it taps '
            'Accept/Match/Confirm on eligible offers. Ride platforms may not '
            'permit automated acceptance.'
      : 'ShyBlack reads offer text through Android Accessibility (and on-device '
            'OCR when needed). It never taps Accept/Match/Confirm: automated '
            'acceptance is disabled because no platform has authorized it.';

  static const ocrBullet =
      'Text is read on-device; OCR screenshots are temporary and never stored.';

  static const historyConfirmation =
      'The confirmation below is a status you record yourself. Automatic '
      'acceptance results are shown in the acceptance state above.';

  static const about = kPlatformAcceptanceAuthorized
      ? 'ShyBlack filters ride offers using the fare floor and pickup limit you '
            'configure, alerts you to matching offers and, with Automatic '
            'acceptance ON, accepts them for you.'
      : 'ShyBlack filters ride offers using the fare floor and pickup limit you '
            'configure and alerts you to matching offers. You accept offers yourself; '
            'automated acceptance is disabled in this build.';
}
