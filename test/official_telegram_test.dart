import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/core/services/native_bridge.dart';

/// Owner request 2026-12-17 (UNIT): the official update channel link. The
/// native side opens only https://t.me/ links.
void main() {
  test('official Telegram link is the owner-given t.me invite', () {
    expect(NativeBridge.officialTelegramUrl, 'https://t.me/+4P_CvYDkLJAwNDg9');
    expect(
      NativeBridge.officialTelegramUrl.startsWith('https://t.me/'),
      isTrue,
    );
  });
}
