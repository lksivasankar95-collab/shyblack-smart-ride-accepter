# Diagnostics export audit (real device)

Date: 2026-12-12. **Result: NOT TESTED** (blocked by no ADB connection). No real export was generated.

| Check | Real device | Unit evidence (separate, not device proof) |
|---|---|---|
| Device details present | NOT TESTED | PASS: `diagnostics_export_test.dart` "keeps the diagnostic signal" |
| Error codes / event reasons present | NOT TESTED | PASS: same test |
| Sensitive information excluded | NOT TESTED | PASS: hostile synthetic data, `findLeaks` empty |
| Export opens and is readable | NOT TESTED | n/a |
