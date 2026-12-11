---
name: flutter-development
description: Build or change the ShyBlack Flutter/Dart layer, including screens, widgets, Riverpod 3 providers/notifiers, navigation, the sqflite schema and migrations, repositories, and the Dart side of the MethodChannel bridge. Use for any edit under lib/ or test/ that is not purely Kotlin.
---

# Flutter Development

## Objective
Make correct, convention-preserving changes to the Dart layer without breaking the
native contract, the SQLite data, or safety UX (auto-accept confirmation, UPI banners).

## When to use
- New or changed screens in `lib/features/*`, shared widgets in `lib/core/widgets/shy_widgets.dart`, theme.
- Riverpod providers/notifiers, settings persistence, history, dashboard stats.
- SQLite schema changes (`lib/core/database/app_database.dart`), repositories in `lib/data/`.
- Dart side of a bridge method (`lib/core/services/native_bridge.dart`). Pair with
  `android-native-engineering` for the Kotlin side.

## Required inspection steps
1. Read the target feature folder (page, controller), its entity, repository and tests.
2. For bridge or settings changes, read the matching `MainActivity.kt` handler and the `DetectionStore` keys.
3. Confirm the conventions below still hold in the current code.

## Project conventions
- Entry: `lib/main.dart` → `ProviderScope` → `lib/app.dart`; navigation is `HomeShell`
  (`IndexedStack` + `NavigationBar`) and `Navigator.push(MaterialPageRoute(...))` for sub-pages.
- DI: `lib/core/dependencies.dart` (`databaseProvider`, repository `FutureProvider`s,
  `nativeBridgeProvider`, `ocrServiceProvider`).
- Layering: `domain/entities` + `domain/repositories` (interfaces) → `data/repositories` (sqflite)
  → `features/*/..._controller.dart` (`Notifier`/`AsyncNotifier`) → pages.
- Money: use `lib/core/money.dart` (`rupeesToPaise`, `formatRupees`); compare fares in paise, not doubles.
- Settings flow: `SettingsController._persist` saves to SQLite; `MonitoringController` listens to
  `settingsProvider` and pushes to native via `syncSettings`. Any new setting must be added in
  **all** of: `AppSettings`, `sqlite_settings_repository.dart`, `native_bridge.syncSettings`,
  `MainActivity` `syncSettings`, `DetectionStore.saveSettings/loadSettings`.
- Offers arrive by polling (`MonitoringController.syncNow`, 1 s) → `OffersController.addDetections`
  → `acknowledgeDetections`. The EventChannel stream is currently unused.
- Lints: `analysis_options.yaml` (flutter_lints). Formatting: `dart format`.

## Workflow
1. Read the target feature folder, its controller, entity and repository, plus any test in `test/`.
2. Check `.claude/skills/project-audit/references/known-issues.md` for related open issues (e.g. H4, M6).
3. Implement the smallest change matching existing patterns (no new state-management or routing libraries
   without approval).
4. Schema change: bump `AppDatabase.version`, add an `if (oldVersion < N)` block in `upgradeSchema`
   *and* update `createSchema`; never drop or rewrite user data; add a migration test in
   `test/persistence_test.dart` style (`sqflite_common_ffi`, `databaseFactoryFfi`).
5. Bridge change: keep method names and argument keys identical on both sides; handle
   `PlatformException` explicitly. Do not silently swallow errors on safety-relevant calls
   (auto-accept toggle, stop, UPI protection). Surface failure to the UI.
6. Run `dart format <changed files>`, `flutter analyze`, `flutter test`.

## Safety restrictions
- Do not remove or weaken the production auto-accept confirmation dialog
  (`lib/features/settings/settings_page.dart`) or the dashboard "TURN OFF" banner.
- Do not change defaults: `automaticAcceptanceEnabled = false`, `upiProtectionEnabled = true`.
- UI text must describe actual behavior. Do not claim "manual only" when auto-accept exists, or the reverse.
- Do not display a native `acceptanceUnverified`/driver-reported state as "Accepted".
- Do not modify Kotlin in this skill unless the task explicitly spans both layers.

## Validation checklist
- [ ] `flutter analyze` reports no issues.
- [ ] `flutter test` passes, with the count reported, and new or changed behavior has a test.
- [ ] Migrations tested from the previous schema version with existing rows preserved.
- [ ] Bridge keys match `MainActivity.kt` exactly.
- [ ] No `print`; use `debugPrint` only for diagnostics without PII.

## Expected deliverables
Changed files list, test/analyze output summary, screenshots only if UI changed and a device/emulator
was available (label EMULATOR or REAL DEVICE).

## Failure handling
- Analyzer/test failure: fix the cause. Never add `// ignore:` or skip tests to pass.
- Native contract mismatch discovered: stop and coordinate with `android-native-engineering`.
- Migration risk to existing data: stop and ask before proceeding.

## Example triggers
- "Add a setting for maximum OCR frequency to the Settings page."
- "Show pickup distance in ride history."
- "Add a migration for a new column in offers."
- "The dashboard doesn't refresh after stopping monitoring."
