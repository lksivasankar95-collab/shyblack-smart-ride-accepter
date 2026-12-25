/// The in-app user guide (2026-12-21). Plain data so it can be searched in the
/// app and checked by tests against the real settings screens.
///
/// Keep every entry true to the code: when a setting, label or default
/// changes, change its entry here too (test/user_guide_test.dart checks that
/// every Settings entry, dashboard count and status label is covered).
library;

class GuideEntry {
  const GuideEntry({
    required this.title,
    required this.what,
    this.when,
    this.where,
    this.pictures = const [],
  });

  /// The name exactly as the app shows it.
  final String title;

  /// What it does.
  final String what;

  /// When to use it, or what to do.
  final String? when;

  /// Where to find it in the app.
  final String? where;

  /// Example screens in assets/guide/ (sample data, drawn from the real
  /// screens by tool/guide_screens_test.dart).
  final List<String> pictures;

  bool matches(String query) {
    final q = query.trim().toLowerCase();
    if (q.isEmpty) return true;
    return [
      title,
      what,
      when ?? '',
      where ?? '',
    ].any((part) => part.toLowerCase().contains(q));
  }
}

class GuideSection {
  const GuideSection({
    required this.title,
    required this.intro,
    required this.entries,
  });

  final String title;
  final String intro;
  final List<GuideEntry> entries;
}

const userGuide = <GuideSection>[
  GuideSection(
    title: 'Start here: first-time setup',
    intro:
        'Do these steps once, in this order. After that you only start '
        'monitoring at the beginning of a shift.',
    entries: [
      GuideEntry(
        title: '1. Sign in',
        what:
            'Sign in with your Google account. It is used only for your '
            'account and subscription. Your rides never leave the phone.',
        where: 'First screen after opening the app.',
      ),
      GuideEntry(
        title: '2. Turn on the accessibility service',
        pictures: ['permissions'],
        what:
            'This is the one permission ShyBlack cannot work without. It lets '
            'ShyBlack read the offer card in your ride apps (fare, pickup '
            'distance, the Accept button) and, if you allow it, tap Accept. '
            'It receives events only from the supported ride driver apps '
            '(Uber, Rapido, Ola and the other listed platforms) and pauses '
            'completely while a payment or banking app is open.',
        when:
            'Settings → Access, overlay & alerts → Accessibility service → '
            'Enable. Android opens its own Accessibility screen: tap '
            '"Installed apps" (or "Downloaded apps"), choose ShyBlack, switch '
            'it on and confirm. If Android says the setting is restricted, '
            'open ShyBlack\'s App info, tap the ⋮ menu, choose "Allow '
            'restricted settings", then try again.',
        where: 'Settings → Permissions → Access, overlay & alerts.',
      ),
      GuideEntry(
        title: '3. Allow notifications',
        what:
            'Lets ShyBlack alert you about good offers and keep its '
            '"monitoring" notification visible, which keeps it running.',
        when: 'Tap Allow on the same Permissions screen.',
      ),
      GuideEntry(
        title: '4. Turn off battery optimisation for ShyBlack',
        what:
            'Phones close apps to save battery. Excluding ShyBlack stops '
            'Android from stopping it in the middle of a shift.',
        when:
            'Permissions → Battery optimisation → choose ShyBlack → "Don\'t '
            'optimise" / "Unrestricted". Recommended for everyone.',
      ),
      GuideEntry(
        title: '5. Allow "Display over other apps" (optional)',
        what:
            'Needed only for the floating control panel and the multi-clicker '
            'points on screen.',
        when: 'Permissions → Display over other apps → Grant.',
      ),
      GuideEntry(
        title: '6. Choose your ride apps',
        pictures: ['platforms'],
        what: 'Pick the driver apps ShyBlack should watch.',
        where: 'Dashboard → Platform selection.',
      ),
      GuideEntry(
        title: '7. Set your minimum fare and pickup distance',
        pictures: ['fare'],
        what:
            'These two rules decide which offers are good. Defaults are ₹50 '
            'and 2 km; set your own.',
        where: 'Settings → Minimum fare, and Settings → Pickup distance.',
      ),
      GuideEntry(
        title: '8. Start monitoring',
        pictures: ['monitoring'],
        what:
            'Monitoring is what makes ShyBlack watch your ride apps. Nothing '
            'is detected while it is stopped.',
        when:
            'Dashboard → Monitoring → Start monitoring. Then open your ride '
            'app and go online there as usual.',
      ),
      GuideEntry(
        title: '9. Turn on automatic acceptance (optional)',
        pictures: ['settings'],
        what:
            'With this on, ShyBlack taps Accept for you on offers that pass '
            'your rules. With it off, ShyBlack only alerts you and you accept '
            'yourself.',
        when:
            'Settings → Automatic acceptance. It needs an active ₹69 / 24-hour '
            'subscription, and you must confirm a warning. For safety it '
            'turns itself off after a phone restart or an app update: turn '
            'it on again each time.',
      ),
    ],
  ),
  GuideSection(
    title: 'Choosing platforms',
    intro:
        'ShyBlack only looks at the apps you enable. Everything else, '
        'including payment apps, is ignored.',
    entries: [
      GuideEntry(
        title: 'Platform selection',
        pictures: ['platforms'],
        what:
            'Switch each driver app on or off. Each one is independent. If no '
            'app is on, monitoring will not start.',
        when:
            'Enable only the apps you are online in. Rapido, Uber and Ola are '
            'on by default.',
        where: 'Dashboard → Platform selection.',
      ),
      GuideEntry(
        title: 'Rapido, Uber, Ola',
        what:
            'Fully supported: ShyBlack reads the offer and can tap Accept / '
            'Match / Confirm. Note: Uber and Ola sometimes ignore automatic '
            'taps, so keep an eye on offers from those two apps.',
      ),
      GuideEntry(
        title: 'Porter, Namma Yatri, inDrive, Jugnoo, RedTaxi, Bharat Taxi',
        what:
            'Prototype support, written from each app\'s own screens but not '
            'yet tested on a real offer. Off by default. They never tap a '
            'counter-bid, "+10", "Offer", "Raise" or price-increase button.',
        when:
            'Turn one on only if you drive on it, and check the first few '
            'offers yourself in History. inDrive and Jugnoo: ShyBlack only '
            'taps "Accept for ₹…" (the passenger\'s own price); the passenger '
            'still chooses the driver, so a tap is not a guaranteed ride.',
      ),
      GuideEntry(
        title: 'Offers on two apps at the same time',
        what:
            'If good offers arrive on two different apps together, ShyBlack '
            'taps only the one with the higher fare. Two offers inside the '
            'same app are not compared.',
      ),
    ],
  ),
  GuideSection(
    title: 'Minimum fare and pickup distance',
    intro:
        'Every offer is checked on the phone against these rules. An offer '
        'must pass both to be "eligible".',
    entries: [
      GuideEntry(
        title: 'Minimum fare',
        pictures: ['fare'],
        what:
            'Offers below this amount are ignored. Default ₹50. Enter ₹30 to '
            '₹5,000, decimals too (for example 149.50).',
        when:
            'Set it to the lowest fare you are happy to take. Example: '
            'minimum ₹150 → a ₹140 offer is ignored, a ₹150 or ₹600 offer passes.',
        where: 'Settings → Minimum fare → type the amount → Apply & save.',
      ),
      GuideEntry(
        title: 'Pickup distance',
        pictures: ['pickup'],
        what:
            'The farthest you are willing to drive to the customer. Offers '
            'with a longer pickup are rejected. Default 2 km; enter 0 to 10 km '
            '(decimals too, for example 0.5). 0 km accepts only offers whose '
            'pickup is 0 km away.',
        when:
            'Example: 2 km → an offer 1.5 km away passes, 2.6 km away is '
            'rejected. If the pickup distance cannot be read, the offer is '
            'never accepted automatically.',
        where: 'Settings → Pickup distance → Apply & save.',
      ),
      GuideEntry(
        title: 'Rules per platform',
        pictures: ['platform_rules'],
        what:
            'Give one app its own minimum fare and pickup limit (for example '
            'a higher minimum on Uber). Leave a box empty to use your main '
            'setting. Fare ₹30 to ₹5,000, pickup 0 to 10 km.',
        where: 'Settings → Rules per platform.',
      ),
      GuideEntry(
        title: 'Fail-closed detection',
        what:
            'If a fare is unreadable, missing, or there are two possible '
            'fares, the offer is rejected, never accepted. This protects you '
            'from wrong taps.',
      ),
      GuideEntry(
        title: 'Confidence threshold',
        what:
            'ShyBlack must be at least 60% sure it read the fare correctly '
            'before it treats an offer as good. Fixed; nothing to set.',
      ),
    ],
  ),
  GuideSection(
    title: 'Automatic acceptance and accept speed',
    intro:
        'How ShyBlack taps for you, and the rules that always stay in force.',
    entries: [
      GuideEntry(
        title: 'Automatic acceptance',
        pictures: ['settings'],
        what:
            'When on, ShyBlack taps Accept / Match / Confirm on eligible '
            'offers by itself. Off by default.',
        when:
            'Turn on when you trust your rules and want to be fastest. '
            'Ride platforms may not allow automated acceptance and could '
            'restrict your account: the choice is yours. It needs an active '
            'subscription and turns itself off after a phone restart or an '
            'app update (auto reject, Fast tap and the multi-clicker do too).',
        where: 'Settings → Detection & safety → Automatic acceptance.',
      ),
      GuideEntry(
        title: 'Never accepted automatically',
        what:
            'Offers below your minimum, beyond your pickup limit, with an '
            'unreadable pickup or an unclear fare. No tap is ever sent inside '
            'payment or banking apps. During a phone call (including WhatsApp '
            'calls) automatic acceptance keeps working; Auto reject and the '
            'Multi-clicker pause.',
      ),
      GuideEntry(
        title: 'Tap method & Fast tap (Premium)',
        pictures: ['fast_tap'],
        what:
            'One screen for how ShyBlack sends the accept tap. Fast tap adds '
            'two ways besides accessibility: the built-in fast tap helper and '
            'Wireless ADB tap. No other app is needed. The switch in Settings '
            'turns both on or off; the page has one switch for each. Each '
            'offer gets one tap: by the helper if it is connected, else '
            'Wireless ADB, else accessibility. The page shows "Connected" or '
            '"Paired" by itself once pairing is done. Below it, "How ShyBlack '
            'taps" chooses Automatic, Accessibility only or Manual only; Fast '
            'tap is used only with Automatic. When the subscription ends the '
            'switch turns off; after renewing, turn it on again.',
        when:
            'If accessibility taps do not work in your ride app. It needs '
            'Developer options and, once, Wireless debugging on any Wi-Fi or '
            'a friend\'s hotspot (no PC). After it connects, ShyBlack switches '
            'debugging to a fixed port, so Fast tap keeps working on mobile '
            'data with Wi-Fi off, until the phone restarts. Keep USB debugging '
            'on too, or it may stop when Wi-Fi goes off. After a restart, an '
            'app update or turning Fast tap off (this closes the port), turn '
            'it on and join Wi-Fi once with Wireless debugging on; it connects '
            'by itself. Without '
            'it, taps go back to accessibility. The page has buttons that open the right '
            'screens. Some banking apps may not open meanwhile, and ride apps '
            'may restrict or block your account for automation.',
        where:
            'Settings → Detection & safety → Tap method & Fast tap (switch, '
            'or tap the text for the page).',
      ),
      GuideEntry(
        title: 'Connect Fast tap (3 steps)',
        pictures: ['fast_tap_setup'],
        what:
            '1. Turn on Developer options: open About phone and tap "Build '
            'number" 7 times. 2. In Developer options turn on USB debugging '
            'and Wireless debugging, and allow this Wi-Fi. 3. Press Pair in '
            'ShyBlack, choose "Pair device with pairing code" in Wireless '
            'debugging, pull down the notifications and type the code into '
            'the ShyBlack notification.',
        when:
            'Do it once on any Wi-Fi or a friend\'s hotspot, before you start '
            'driving. When the page shows "Connected · works without Wi-Fi" '
            'you can turn Wi-Fi off. After a phone restart or an app update, '
            'join Wi-Fi once with Wireless debugging on; no new code is '
            'needed.',
        where: 'Settings → Tap method & Fast tap → Connect in 3 steps.',
      ),
      GuideEntry(
        title: 'The same order shown again',
        what:
            'If Uber shows the same order again in a new card, ShyBlack can '
            'accept it again. In one card it taps only once, and a ride that '
            'was already accepted is not tapped again.',
      ),
      GuideEntry(
        title: 'Auto reject (Premium)',
        pictures: ['auto_reject'],
        what:
            'Presses the ride app\'s Reject/Decline button on offers that '
            'were read clearly but fail your fare or pickup rule. Offers it '
            'cannot read clearly are left alone. When the subscription ends '
            'the switch turns off; after renewing, turn it on again.',
        when:
            'Use only if you want bad offers cleared quickly. Rejecting many '
            'offers can affect your standing on some platforms.',
        where:
            'Settings → Detection & safety → Auto reject (switch, or tap the '
            'text for the page).',
      ),
      GuideEntry(
        title: 'Multi-clicker',
        pictures: ['multi_clicker'],
        what:
            'Taps one screen position you choose again and again while '
            'monitoring runs, separately for each ride app. Add a point by '
            'dragging it on screen or typing X and Y. Green flash = tap sent, '
            'red = tap cancelled.',
        when:
            'An advanced tool for apps whose button ShyBlack cannot find. It '
            'pauses during calls, in payment apps and with the screen off. '
            'Premium only.',
        where: 'Settings → Multi-clicker.',
      ),
      GuideEntry(
        title: 'How ShyBlack taps (Action providers)',
        pictures: ['action_providers'],
        what:
            'Shows how ShyBlack taps on this phone. Automatic uses a connected '
            'Fast tap method, else Android accessibility; manual only never '
            'taps.',
        when: 'Useful for support, or to stop all automatic taps.',
        where: 'Settings → Tap method & Fast tap → How ShyBlack taps.',
      ),
    ],
  ),
  GuideSection(
    title: 'Everyday controls',
    intro: 'What you use during a shift.',
    entries: [
      GuideEntry(
        title: 'Start / Pause / Resume / STOP',
        pictures: ['dashboard'],
        what:
            'Start monitoring begins watching your apps. Pause stops checking '
            'offers for a while; Resume continues. STOP is an emergency stop: '
            'everything stops at once.',
        where: 'Dashboard → Monitoring, or the floating panel.',
      ),
      GuideEntry(
        title: 'Floating control panel',
        what:
            'A small draggable panel over your ride apps with START, PAUSE '
            'and STOP. It hides itself for a moment when ShyBlack taps Accept.',
        when: 'Turn on if you want controls without opening ShyBlack.',
        where: 'Settings → Preferences → Floating control panel.',
      ),
      GuideEntry(
        title: 'Eligible offer alerts',
        what:
            'One notification for each offer that passes your rules, with a '
            'button to open the ride app.',
        when: 'Keep on if you accept offers yourself.',
        where: 'Settings → Preferences → Eligible offer alerts.',
      ),
      GuideEntry(
        title: 'Alert: "Your ShyBlack pass has ended"',
        what:
            'Your 24-hour pass is over, so offers are shown but NOT accepted. '
            'Pay for a new pass and accepting starts again by itself.',
        where: 'Dashboard → Subscription card.',
      ),
      GuideEntry(
        title: 'Alert: "Fast tap is not connected"',
        what:
            'Ola and Uber often ignore taps without Fast tap. Join Wi-Fi or a '
            'hotspot once, turn on Wireless debugging and wait for '
            '"Connected". Needed again after every phone restart.',
        where: 'Settings → Tap method & Fast tap.',
      ),
      GuideEntry(
        title: 'UPI & banking safety',
        pictures: ['upi_safety'],
        what:
            'When you open Google Pay, PhonePe, Paytm or a banking app, '
            'ShyBlack hides its panel and pauses itself automatically. It '
            'never reads payment screens, OTPs or PINs.',
        when:
            'Keep "Automatic safe pause" on. You can add other payment apps '
            'by package name, or use "Pause for UPI payments" before paying.',
        where: 'Settings → UPI & banking safety.',
      ),
      GuideEntry(
        title: 'I accepted in app',
        what:
            'In History, mark an offer you accepted yourself. This is your '
            'own note; it does not tap anything.',
        where: 'History → open an offer.',
      ),
      GuideEntry(
        title: 'Clear ride history',
        what:
            'Deletes all offers stored on this phone. Your settings stay. '
            'This cannot be undone.',
        where: 'Settings → Data & privacy.',
      ),
      GuideEntry(
        title: 'Local-only storage',
        what:
            'Your ride history stays only on this phone. It is never uploaded '
            'or backed up, so uninstalling or changing phones deletes it.',
      ),
    ],
  ),
  GuideSection(
    title: 'What the statuses mean',
    intro:
        'Words you see on the Dashboard, the Monitoring screen and in History.',
    entries: [
      GuideEntry(
        title: 'Monitoring',
        what: 'Running and watching your enabled apps.',
      ),
      GuideEntry(
        title: 'Paused',
        what: 'Temporarily not checking offers. Tap Resume.',
      ),
      GuideEntry(title: 'Stopped', what: 'Not running. Tap Start monitoring.'),
      GuideEntry(title: 'Starting', what: 'Getting ready; takes a moment.'),
      GuideEntry(
        title: 'Accessibility off',
        what: 'The accessibility service is off, so nothing can be read.',
        when: 'Turn it on again (setup step 2).',
      ),
      GuideEntry(
        title: 'Permission missing',
        what: 'A required permission was removed.',
        when: 'Open Permissions.',
      ),
      GuideEntry(
        title: 'Service stopped',
        what: 'Android stopped ShyBlack\'s background service.',
        when: 'Start monitoring again and check battery optimisation.',
      ),
      GuideEntry(
        title: 'Reconnecting',
        what: 'ShyBlack is restarting itself after Android closed it.',
      ),
      GuideEntry(
        title: 'Screen locked',
        what: 'The phone is locked. Offers are read again once it is unlocked.',
      ),
      GuideEntry(
        title: 'Screen off',
        what: 'The screen is off. Offers are read again once it is on.',
      ),
      GuideEntry(
        title: 'Limited',
        what:
            'Running, but something reduces what it can do, for example no platform enabled.',
      ),
      GuideEntry(
        title: 'Error',
        what: 'Monitoring failed to start.',
        when: 'Tap Retry start, then check Permissions.',
      ),
      GuideEntry(
        title: 'Detected',
        what:
            'Dashboard count of offers ShyBlack saw; the line below says how many met your rules.',
      ),
      GuideEntry(
        title: 'Eligible',
        what: 'Passed your fare and pickup rules. Not the same as accepted.',
      ),
      GuideEntry(
        title: 'Tap sent',
        what:
            'ShyBlack tapped Accept. The ride app still has to confirm. '
            'Auto reject taps are not counted here.',
      ),
      GuideEntry(
        title: 'Accepted',
        what: 'The ride app confirmed the ride is yours.',
      ),
      GuideEntry(
        title: 'Rejected',
        what:
            'Dashboard count of offers that failed your rules or could not be read safely.',
      ),
      GuideEntry(
        title: 'Ignored',
        what:
            'History: the fare was read clearly but is below your minimum fare.',
      ),
      GuideEntry(
        title: 'Manual review',
        what:
            'History: ShyBlack could not tell whether the screen was a ride offer, so nothing was tapped. Check it yourself.',
      ),
      GuideEntry(
        title: 'Auto accepted',
        pictures: ['history'],
        what: 'History: automatic acceptance tapped Accept on this offer.',
      ),
      GuideEntry(
        title: 'Auto rejected',
        what: 'History: auto reject pressed the ride app\'s Reject button.',
      ),
      GuideEntry(
        title: 'Accepted with Multi-clicker (tap sent)',
        what:
            'History: the multi-clicker tapped your saved point on this offer.',
      ),
      GuideEntry(
        title: 'Auto-accept unavailable — authorization required',
        what:
            'History: the tap was held back because automatic acceptance is not allowed in this build.',
      ),
      GuideEntry(
        title: 'Blocked — subscription verification required',
        what:
            'Shown under Automatic acceptance: the switch is on, but your '
            'subscription could not be confirmed, so no taps are sent.',
        when: 'Open Settings → ShyBlack subscription and check it is active.',
      ),
      GuideEntry(
        title: 'Result unknown',
        what:
            'ShyBlack tapped, but the ride app did not show a clear result. '
            'Check the ride app to see if you got the ride.',
      ),
      GuideEntry(
        title: 'Fare read',
        what: 'History: the fare was read from the offer.',
      ),
      GuideEntry(
        title: 'Eligible — no tap sent',
        what:
            'Good offer, but nothing was tapped (automatic acceptance off, or you accept yourself).',
      ),
      GuideEntry(
        title: 'Not eligible',
        what: 'Failed your minimum fare or pickup rule.',
      ),
      GuideEntry(
        title: 'Approved — tap not yet sent',
        what: 'Passed every check; the tap is about to be sent.',
      ),
      GuideEntry(
        title: 'Tap blocked by safety check',
        what:
            'A safety rule stopped the tap: for example a payment app on '
            'screen, another ride app covering the offer or on a trip, the '
            'offer changed, or another '
            'app\'s offer was being accepted.',
      ),
      GuideEntry(
        title: 'Simulated — no tap sent',
        what: 'Test mode: ShyBlack showed what it would tap without tapping.',
      ),
      GuideEntry(
        title: 'Tap could not be delivered',
        what:
            'Android did not deliver the tap; the button may have disappeared.',
      ),
      GuideEntry(
        title: 'Tap delivered — awaiting app',
        what: 'Tap sent; waiting for the ride app to respond.',
      ),
      GuideEntry(
        title: 'Tap delivered — result unknown',
        what: 'Same as "Result unknown" above.',
      ),
      GuideEntry(
        title: 'Accepted (app confirmed)',
        what: 'The ride app showed the accepted-ride screen.',
      ),
      GuideEntry(
        title: 'Not accepted',
        what: 'The ride app showed the ride went elsewhere or failed.',
      ),
      GuideEntry(
        title: 'Offer expired',
        what: 'The offer disappeared before it could be accepted.',
      ),
      GuideEntry(
        title: 'Duplicate',
        what: 'The same offer seen again; it was not acted on twice.',
      ),
      GuideEntry(
        title: 'You reported accepting',
        what: 'You marked it with "I accepted in app".',
      ),
      GuideEntry(
        title: 'You dismissed',
        what: 'You dismissed the offer alert.',
      ),
      GuideEntry(
        title: 'You accepted (app confirmed)',
        what: 'You accepted it yourself and the ride app confirmed it.',
      ),
    ],
  ),
  GuideSection(
    title: 'Troubleshooting',
    intro:
        'Most problems are a permission or battery setting. Check these first.',
    entries: [
      GuideEntry(
        title: 'Nothing is detected',
        what:
            'Check, in order: monitoring is running; the accessibility service '
            'is on (Permissions shows "Accessibility ready"); your ride app '
            'is enabled in Platform selection; you are online in the ride app.',
      ),
      GuideEntry(
        title: 'A good offer was not accepted',
        what:
            'Open History and tap the offer: the decision reason says why. '
            'Common reasons: automatic acceptance is off (it turns off after '
            'every update), your pass had ended, the pickup distance was '
            'unreadable, the fare was below the minimum for that app (check '
            'Rules per platform), or another ride app covered the offer. An '
            'offer card on top of another ride app is accepted, except over '
            'a Rapido or Ola trip screen.',
      ),
      GuideEntry(
        title: 'Tapped but no ride (Uber / Ola)',
        what:
            'Uber and Ola sometimes ignore automatic taps or give the ride to '
            'another driver. History will show "Result unknown". After 3 Uber '
            'taps that Uber leaves on screen, ShyBlack stops tapping Uber by '
            'that method. Fast tap may help (after one Wi-Fi connection it '
            'works without Wi-Fi until a restart). Accept those offers yourself when you see '
            'the alert.',
      ),
      GuideEntry(
        title: 'ShyBlack stops after a while',
        what:
            'Turn off battery optimisation for ShyBlack, and on Xiaomi, '
            'Oppo, Vivo, Realme or Samsung also allow "Autostart" / '
            '"Background activity". Settings → Background reliability shows '
            'what Android is restricting.',
      ),
      GuideEntry(
        title: 'Accessibility keeps turning off',
        what:
            'Some phones switch it off after an update or a crash. Turn it on '
            'again in Permissions. If Android blocks it as "restricted", use '
            'App info → ⋮ → Allow restricted settings.',
      ),
      GuideEntry(
        title: 'GPay / PhonePe ask to turn accessibility off',
        what:
            'Some payment apps refuse to open or pay while any accessibility '
            'app is switched on, even though ShyBlack receives events only '
            'from ride apps and pauses completely in payment apps. If a payment '
            'app blocks you, switch ShyBlack\'s accessibility off for the '
            'payment, then on again in Permissions.',
      ),
      GuideEntry(
        title: 'Automatic acceptance will not turn on',
        what:
            'It needs an active ₹69 / 24-hour subscription. If you just paid, '
            'wait a moment and try again so the app can confirm the payment.',
        where: 'Settings → ShyBlack subscription.',
      ),
      GuideEntry(
        title: 'Wrong fare was read',
        what:
            'Open the offer in History to see the fare ShyBlack read, then '
            'send a Diagnostics report and a screenshot of the ride app\'s '
            'card to support.',
      ),
      GuideEntry(
        title: 'Diagnostics',
        what:
            'Shows the last event, fare, decision, timings and errors. '
            '"Export redacted diagnostics" makes a report you can share with '
            'support. It leaves out pickup and drop addresses, screen text, '
            'your account and phone numbers.',
        where: 'Settings → Diagnostics, or Dashboard → Diagnostics.',
      ),
      GuideEntry(
        title: 'Background reliability',
        pictures: ['reliability'],
        what:
            'Shows battery optimisation, Android\'s standby bucket and recent '
            'times Android closed the app.',
        when: 'Open it when ShyBlack keeps stopping.',
        where: 'Settings → Background reliability.',
      ),
      GuideEntry(
        title: 'Detection lab',
        what:
            'Tests ShyBlack\'s reading on sample offer pictures, on the phone. '
            'It is a demo; it does not touch your ride apps.',
        where: 'Dashboard → Detection lab.',
      ),
      GuideEntry(
        title: 'Getting help',
        what:
            'Updates are posted on the Official Telegram channel. "Help & '
            'support" has the support email. Download ShyBlack only from the '
            'official website, never from an APK someone sends you.',
        where: 'Settings → About → Official Telegram, or Help & support.',
      ),
      GuideEntry(
        title: 'Official website / Download latest version',
        what:
            'Opens the ShyBlack website, or downloads the newest version of '
            'the app from it. "Share app" sends the official download link; '
            '"Privacy policy" explains what ShyBlack reads, stores and sends.',
        where: 'Settings → About.',
      ),
    ],
  ),
  GuideSection(
    title: 'Account and subscription',
    intro:
        'Only your account, sign-in and payments go to ShyBlack\'s server. '
        'Ride data never does.',
    entries: [
      GuideEntry(
        title: 'ShyBlack subscription',
        pictures: ['subscription'],
        what:
            '₹69 for 24 hours of automatic acceptance. Pay once, or set up '
            'UPI AutoPay to renew automatically; your bank sends a notice '
            'before each debit. Cancel AutoPay at any time; the time you '
            'already paid for continues.',
        where: 'Settings → Subscription → ShyBlack subscription.',
      ),
      GuideEntry(
        title: 'Implementation charges',
        pictures: ['implementation_pay', 'implementation_paid'],
        what:
            'A one-time payment of ₹100 for set-up help. It is separate from '
            'the ₹69 daily payment and does not add access time.',
        when:
            'After paying, open our Telegram channel from the same card. We '
            'guide you and teach you how to use ShyBlack with Ola, Uber and '
            'Rapido. This User guide also opens after paying.',
        where: 'Settings > ShyBlack subscription > Implementation charges.',
      ),
      GuideEntry(
        title: 'Subscription time left',
        what:
            'The Dashboard card shows "Subscription active" with the time '
            'left (hours:minutes:seconds), counting down. When it reaches '
            'zero the card changes to "Subscription ended", and automatic '
            'acceptance stops until you renew. "No active subscription" '
            'means you have not bought a pass yet. Tap the card to renew.',
        where: 'Dashboard, below the status card; also ShyBlack subscription.',
      ),
      GuideEntry(
        title: 'Account',
        what:
            'Your signed-in Google account. One account works on one phone at '
            'a time: signing in on another phone signs this one out.',
        where: 'Top of Settings.',
      ),
      GuideEntry(
        title: 'Third-party platform disclaimer',
        what:
            'ShyBlack is not part of Uber, Ola, Rapido or any ride platform. '
            'Only the ride app can confirm that a ride is yours.',
        where: 'Settings → About.',
      ),
    ],
  ),
];
