import 'package:path/path.dart' as path;
import 'package:sqflite/sqflite.dart';

import '../../domain/entities/outcome_evidence.dart';

class AppDatabase {
  const AppDatabase._();

  static const String fileName = 'shyblack_smart_ride.db';
  static const int version = 9;

  static Future<Database> open({
    String? databasePath,
    DatabaseFactory? factory,
  }) async {
    final selectedFactory = factory ?? databaseFactory;
    final resolvedPath =
        databasePath ?? path.join(await getDatabasesPath(), fileName);
    final db = await selectedFactory.openDatabase(
      resolvedPath,
      options: OpenDatabaseOptions(
        version: version,
        onCreate: createSchema,
        onUpgrade: upgradeSchema,
        onConfigure: (db) async {
          await db.execute('PRAGMA foreign_keys = ON');
        },
      ),
    );
    return db;
  }

  static Future<void> createSchema(Database db, int version) async {
    await db.execute('''
      CREATE TABLE settings (
        key TEXT PRIMARY KEY NOT NULL,
        value TEXT NOT NULL
      )
    ''');
    await db.execute('''
      CREATE TABLE offers (
        id TEXT PRIMARY KEY NOT NULL,
        platform TEXT NOT NULL,
        fare REAL,
        detected_at INTEGER NOT NULL,
        eligibility TEXT NOT NULL,
        ocr_confidence REAL NOT NULL DEFAULT 0,
        fingerprint TEXT NOT NULL DEFAULT '',
        source TEXT NOT NULL DEFAULT 'accessibility',
        driver_confirmation TEXT NOT NULL DEFAULT 'pending',
        acceptance_result TEXT NOT NULL DEFAULT 'notAttempted',
        acceptance_state TEXT NOT NULL DEFAULT 'driverActionRequired',
        fare_paise INTEGER,
        minimum_fare_paise INTEGER,
        decision_reason TEXT,
        acceptance_method TEXT,
        acceptance_attempted_at INTEGER,
        confirmation_at INTEGER,
        failure_reason TEXT,
        category TEXT,
        payment_type TEXT,
        rider_rating REAL,
        earning_per_km TEXT,
        premium_amount TEXT,
        action_label TEXT,
        dedupe_key TEXT NOT NULL DEFAULT '',
        pickup_address TEXT,
        drop_address TEXT,
        validity TEXT NOT NULL DEFAULT 'genuine'
      )
    ''');
    await addOutcomeEvidenceColumns(db);
    await addV7Columns(db);
    await addV8Columns(db);
    await addV9Tables(db);
    await db.execute(
      'CREATE INDEX idx_offers_detected_at ON offers (detected_at DESC)',
    );
    await db.execute(
      'CREATE INDEX idx_offers_platform ON offers (platform, detected_at DESC)',
    );
    await db.execute(
      'CREATE INDEX idx_offers_fingerprint ON offers (fingerprint)',
    );
    await db.execute(
      'CREATE INDEX idx_offers_dedupe_key '
      'ON offers (dedupe_key, detected_at DESC)',
    );
    await db.execute(
      'CREATE INDEX idx_offers_validity ON offers (validity, detected_at DESC)',
    );
  }

  static Future<void> upgradeSchema(
    Database db,
    int oldVersion,
    int newVersion,
  ) async {
    if (oldVersion < 2) {
      await db.execute(
        "ALTER TABLE offers ADD COLUMN acceptance_state TEXT NOT NULL "
        "DEFAULT 'driverActionRequired'",
      );
    }
    if (oldVersion < 3) {
      await db.execute('ALTER TABLE offers ADD COLUMN fare_paise INTEGER');
      await db.execute(
        'ALTER TABLE offers ADD COLUMN minimum_fare_paise INTEGER',
      );
      await db.execute('ALTER TABLE offers ADD COLUMN decision_reason TEXT');
      await db.execute('ALTER TABLE offers ADD COLUMN acceptance_method TEXT');
      await db.execute(
        'ALTER TABLE offers ADD COLUMN acceptance_attempted_at INTEGER',
      );
      await db.execute('ALTER TABLE offers ADD COLUMN confirmation_at INTEGER');
      await db.execute('ALTER TABLE offers ADD COLUMN failure_reason TEXT');
      await db.execute(
        'UPDATE offers SET acceptance_state = '
        "CASE acceptance_state "
        "WHEN 'waitingForDriverAction' THEN 'driverActionRequired' "
        "WHEN 'driverConfirmed' THEN 'acceptedConfirmed' "
        "WHEN 'failed' THEN 'acceptanceFailed' "
        "WHEN 'detected' THEN 'offerDetected' "
        "ELSE acceptance_state END",
      );
      await db.execute(
        'UPDATE offers SET acceptance_state = '
        "CASE "
        "WHEN driver_confirmation = 'confirmed' THEN 'acceptedConfirmed' "
        "WHEN driver_confirmation = 'dismissed' THEN 'acceptanceFailed' "
        "WHEN eligibility != 'eligible' THEN 'rejected' "
        'ELSE acceptance_state END',
      );
    }
    if (oldVersion < 4) {
      // Preserve every existing row before reclassifying anything.
      await db.execute(
        'CREATE TABLE IF NOT EXISTS offers_backup_v3 AS SELECT * FROM offers',
      );
      await db.execute('ALTER TABLE offers ADD COLUMN category TEXT');
      await db.execute('ALTER TABLE offers ADD COLUMN payment_type TEXT');
      await db.execute('ALTER TABLE offers ADD COLUMN rider_rating REAL');
      await db.execute('ALTER TABLE offers ADD COLUMN earning_per_km TEXT');
      await db.execute('ALTER TABLE offers ADD COLUMN premium_amount TEXT');
      await db.execute('ALTER TABLE offers ADD COLUMN action_label TEXT');
      await db.execute(
        "ALTER TABLE offers ADD COLUMN validity TEXT NOT NULL "
        "DEFAULT 'genuine'",
      );
      // Every row written before this release came from the detection
      // pipeline that could read ShyBlack's own dashboard as an Uber offer.
      // They are kept (and backed up) but hidden from counts and history.
      await db.execute(
        "UPDATE offers SET validity = 'legacy_self_detection_unverified'",
      );
      await db.execute(
        'CREATE INDEX IF NOT EXISTS idx_offers_validity '
        'ON offers (validity, detected_at DESC)',
      );
    }
    if (oldVersion < 5) {
      await db.execute(
        "ALTER TABLE offers ADD COLUMN dedupe_key TEXT NOT NULL DEFAULT ''",
      );
      await db.execute('ALTER TABLE offers ADD COLUMN pickup_address TEXT');
      await db.execute('ALTER TABLE offers ADD COLUMN drop_address TEXT');
      await db.execute(
        'CREATE INDEX IF NOT EXISTS idx_offers_dedupe_key '
        'ON offers (dedupe_key, detected_at DESC)',
      );
    }
    if (oldVersion < 6) {
      // v6 (Phase 2): additive, nullable evidence columns only. No existing
      // row or column is rewritten, so no backup table is needed; old rows
      // read back with null evidence ("not reported").
      await addOutcomeEvidenceColumns(db);
    }
    if (oldVersion < 7) {
      // v7: one additive, nullable column (eligible-offer notification
      // outcome). Existing rows read back as "not reported".
      await addV7Columns(db);
    }
    if (oldVersion < 8) {
      // v8: one additive, nullable column (drop distance shown on the card).
      // Existing rows read back as "not read".
      await addV8Columns(db);
    }
    if (oldVersion < 9) {
      // v9 (multi-platform engine): three new append-only history tables.
      // No existing table, row or column is touched.
      await addV9Tables(db);
    }
  }

  /// v9 history tables. `offers` remains the ride-offer table and `settings`
  /// the app-settings table; per-platform rules stay in the native store
  /// (single source of truth for the decision path).
  static Future<void> addV9Tables(Database db) async {
    await db.execute('''
      CREATE TABLE IF NOT EXISTS acceptance_events (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        offer_id TEXT NOT NULL,
        from_state TEXT,
        to_state TEXT NOT NULL,
        reason TEXT,
        source TEXT NOT NULL DEFAULT 'native',
        at INTEGER NOT NULL
      )
    ''');
    await db.execute(
      'CREATE INDEX IF NOT EXISTS idx_acceptance_events_offer '
      'ON acceptance_events (offer_id, at)',
    );
    await db.execute('''
      CREATE TABLE IF NOT EXISTS action_attempts (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        offer_id TEXT NOT NULL,
        provider TEXT NOT NULL,
        method TEXT,
        result TEXT NOT NULL,
        reason TEXT,
        at INTEGER NOT NULL
      )
    ''');
    await db.execute(
      'CREATE INDEX IF NOT EXISTS idx_action_attempts_offer '
      'ON action_attempts (offer_id, at)',
    );
    await db.execute('''
      CREATE TABLE IF NOT EXISTS action_provider_diagnostics (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        checked_at INTEGER NOT NULL,
        provider TEXT NOT NULL,
        status TEXT NOT NULL,
        reason TEXT
      )
    ''');
    await db.execute(
      'CREATE INDEX IF NOT EXISTS idx_provider_diag_checked '
      'ON action_provider_diagnostics (checked_at DESC)',
    );
  }

  static Future<void> addV8Columns(Database db) async {
    for (final entry in OutcomeEvidence.v8Columns.entries) {
      await db.execute(
        'ALTER TABLE offers ADD COLUMN ${entry.key} ${entry.value}',
      );
    }
  }

  static Future<void> addV7Columns(Database db) async {
    for (final entry in OutcomeEvidence.v7Columns.entries) {
      await db.execute(
        'ALTER TABLE offers ADD COLUMN ${entry.key} ${entry.value}',
      );
    }
  }

  static Future<void> addOutcomeEvidenceColumns(Database db) async {
    for (final entry in OutcomeEvidence.columns.entries) {
      await db.execute(
        'ALTER TABLE offers ADD COLUMN ${entry.key} ${entry.value}',
      );
    }
  }
}
