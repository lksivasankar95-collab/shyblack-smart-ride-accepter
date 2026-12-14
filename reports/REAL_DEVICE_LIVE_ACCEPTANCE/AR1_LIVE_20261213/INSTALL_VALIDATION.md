# Install Validation (Phase 2), REAL DEVICE

| Step | Evidence | Result |
|---|---|---|
| Pre-state | `../logs/preinstall_state.txt`: 1.0.14 (16), firstInstallTime 08:56:00, lastUpdateTime 22:58:07 | recorded |
| Phone state before install | foreground YouTube, `mCallState=0`, awake | safe (no tap involved) |
| Install | `adb install -r build/app/outputs/flutter-apk/app-release.apk` → `Success` (`../logs/install.txt`) | PASS |
| Installed hash | pulled base.apk SHA-256 `2079fce4…1a04c` = build | PASS |
| Data preserved | firstInstallTime still 08:56:00, lastUpdateTime 23:08:30. Dashboard after launch shows today's history counters (56 detected, 34 eligible, 14 tap sent, 4 accepted) and the ₹75 minimum | PASS |
| Accessibility service | still enabled; `ServiceRecord 26105f0` bound after update | PASS |
| Restore receiver | `23:08:31.927 ShyBlackRestart: restart-broadcast action=MY_PACKAGE_REPLACED status=stopped platforms=3` (M6: native production auto-accept forced OFF) | as designed |
| Launch | `am start …/.MainActivity` (no tap). Screenshot `../screens/01_launch.png` (local, gitignored) | PASS, no crash |

## State shown after launch (screenshot 23:08)
- Monitoring: **STOPPED** ("Monitoring is stopped.").
- Dashboard banner: "Blocked — subscription verification required. Automatic acceptance is switched ON, but no offer is accepted automatically until an active subscription is verified on this phone."
  The stored Flutter switch is ON; the native entitlement check (`EntitlementGate`, polled by `nativeEntitlementProvider`) is **not valid**.
  The previous billing report (`reports/POST_DEPLOYMENT_TEST_MODE/REAL_DEVICE_TEST_REPORT.md`) shows the subscription as "Not active" (Test Mode) on this phone.
- Firebase login / backend session / subscription screen: **not opened**. That needs taps in ShyBlack's UI, and the owner was using the phone (it switched to Rapido at 23:09:45). The login is kept per the previous report. Not re-verified here.
- Not done: no monitoring start, no switch change, no taps.
