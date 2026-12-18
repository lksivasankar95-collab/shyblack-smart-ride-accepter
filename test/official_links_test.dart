import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/core/providers.dart';
import 'package:shyblack_smart_ride_accepter/core/services/native_bridge.dart';
import 'package:shyblack_smart_ride_accepter/features/settings/official_links_card.dart';

/// Settings → About official links (WIDGET, 2026-12-18): each tile opens the
/// deployed website page in the external browser through the native bridge.
class _FakeNative extends NativeBridge {
  _FakeNative({this.opens = true});
  final bool opens;
  final opened = <String>[];
  final shared = <String>[];

  @override
  Future<bool> openOfficialLink(String url) async {
    opened.add(url);
    return opens;
  }

  @override
  Future<bool> shareText({required String text, String subject = ''}) async {
    shared.add(text);
    return true;
  }

  @override
  Future<String?> getAppVersion() async => '1.0.37 (39)';
}

Future<_FakeNative> _pump(WidgetTester tester, {bool opens = true}) async {
  final native = _FakeNative(opens: opens);
  await tester.pumpWidget(
    ProviderScope(
      overrides: [nativeBridgeProvider.overrideWithValue(native)],
      child: const MaterialApp(
        home: Scaffold(body: SingleChildScrollView(child: OfficialLinksCard())),
      ),
    ),
  );
  await tester.pumpAndSettle();
  return native;
}

void main() {
  test('official URLs are the deployed ShyBlack website pages', () {
    expect(
      NativeBridge.websiteUrl,
      'https://shyblack-trading-intelli-3ce5b.web.app/',
    );
    expect(
      NativeBridge.downloadPageUrl,
      'https://shyblack-trading-intelli-3ce5b.web.app/download',
    );
    expect(
      NativeBridge.privacyPolicyUrl,
      'https://shyblack-trading-intelli-3ce5b.web.app/privacy',
    );
    expect(
      NativeBridge.supportUrl,
      'https://shyblack-trading-intelli-3ce5b.web.app/contact',
    );
  });

  testWidgets('each link tile opens its page', (tester) async {
    final native = await _pump(tester);
    for (final key in [
      'link-website',
      'link-download',
      'link-privacy',
      'link-support',
    ]) {
      await tester.tap(find.byKey(Key(key)));
      await tester.pumpAndSettle();
    }
    expect(native.opened, [
      NativeBridge.websiteUrl,
      NativeBridge.downloadPageUrl,
      NativeBridge.privacyPolicyUrl,
      NativeBridge.supportUrl,
    ]);
  });

  testWidgets('share sends the official download link', (tester) async {
    final native = await _pump(tester);
    await tester.tap(find.byKey(const Key('link-share')));
    await tester.pumpAndSettle();
    expect(native.shared, [shareAppText]);
    expect(shareAppText, contains(NativeBridge.downloadPageUrl));
    expect(native.opened, isEmpty);
  });

  testWidgets('shows the installed version', (tester) async {
    await _pump(tester);
    expect(find.text('v1.0.37 (39)'), findsOneWidget);
    expect(find.textContaining('Installed: v1.0.37 (39)'), findsOneWidget);
  });

  testWidgets('a link that cannot open shows the URL', (tester) async {
    await _pump(tester, opens: false);
    await tester.tap(find.byKey(const Key('link-privacy')));
    await tester.pump();
    expect(
      find.text('Could not open ${NativeBridge.privacyPolicyUrl}'),
      findsOneWidget,
    );
  });
}
