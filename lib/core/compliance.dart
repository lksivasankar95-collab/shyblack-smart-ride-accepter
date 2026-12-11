/// Compliance state and user-facing disclosures shared by every screen.
///
/// Build-level switch for automatic acceptance, mirrored by the native
/// `ComplianceGate` (Kotlin); the two values must stay in sync. Enabled
/// 2026-12-11 at the driver/owner's explicit request. Production auto accept
/// still defaults to OFF and needs the confirmed Settings dialog.
const bool kPlatformAcceptanceAuthorized = true;

abstract final class Disclosures {
  static const autoAcceptDisabled =
      'When on, ShyBlack taps Accept or Confirm on eligible Rapido and Ola '
      'offers (fare at or above your minimum and a readable pickup within your '
      'limit). Uber is always manual: ShyBlack highlights Match and you tap '
      'it. Ride platforms may not permit automated acceptance.';

  static const dataHandling =
      'Ride-app text is read on your phone. When an app does not expose its '
      'text, a temporary screenshot of the offer area is read by on-device '
      'OCR and discarded immediately. Nothing is uploaded.';

  static const localStorage =
      'Offer history and diagnostics are stored in SQLite on this device only. '
      'Screenshots are never saved. No uploads, no analytics.';

  static const diagnosticsLocal =
      'Diagnostics are stored locally. Screenshots used for OCR are discarded '
      'immediately and offer text is never uploaded.';

  static const manualAcceptance =
      'Eligible offers trigger a local alert and a green highlight on the '
      'accept button. With automatic acceptance on, ShyBlack also taps it on '
      'Rapido and Ola; Uber and everything else you accept yourself.';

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

  static const platformPolicy =
      'ShyBlack reads offer text through Android Accessibility (and on-device '
      'OCR when needed). Automatic Accept/Match/Confirm runs only if you turn '
      'it on in Settings.';

  static const ocrBullet =
      'Text is read on-device; OCR screenshots are temporary and never stored.';

  static const historyConfirmation =
      'The confirmation below is a status you record yourself. Automatic '
      'acceptance results are shown in the acceptance state above.';

  static const about =
      'ShyBlack filters ride offers using the fare floor and pickup limit you '
      'configure and alerts you to matching offers. If you enable automatic '
      'acceptance, it also taps the accept control of eligible offers.';
}
