# Indic Keyword Encoding Audit

Prepared: 2026-12-08
Scope: Blocker 3. Verify whether Indic keywords in `RidePlatform.kt` (and
related parsers) are actually corrupted.

## Method

Byte-level scan: read each source file as UTF-8 and count

- U+FFFD replacement characters
- literal mojibake (`ï¿½`, `Ã`, `Â`, `â€`)
- Indic script code points (Tamil U+0B80–U+0BFF, Devanagari U+0900–U+097F,
  Kannada U+0C80–U+0CFF, Telugu U+0C00–U+0C7F, Malayalam U+0D00–U+0D7F)

Files scanned: all `.kt`, `.dart`, `.xml` under `android/`, `lib/`, `test/`.

## Results

| File | U+FFFD | mojibake | Tamil | Other Indic |
| --- | --- | --- | --- | --- |
| `platform/RidePlatform.kt` | 0 | 0 | 373 | 0 |
| `platform/FareExtractor.kt` | 0 | 0 | 161 | 0 |
| `accessibility/UberOrderDetectionEngine.kt` | 0 | 0 | 34 | 0 |
| `ocr/TextNormalizer.kt` | 0 | 0 | 8 | 0 |
| `lib/.../platform_adapters.dart` | 0 | 0 | 199 | 0 |
| `lib/.../fare_parser.dart` | 0 | 0 | 195 | 0 |
| Dart/Kotlin tests | 0 | 0 | present | 0 |

`RidePlatform.kt` is 5,648 bytes; `questionMarks=6` are Kotlin nullable
annotations (`String?`), not corruption.

## Code-point spot check (RidePlatform.kt)

```
புதிய சவாரி      = U+0BAA U+0BC1 U+0BA4 U+0BBF U+0BAF U+0020 U+0B9A U+0BB5 U+0BBE U+0BB0 U+0BBF
சவாரி கோரிக்கை   = U+0B9A U+0BB5 U+0BBE U+0BB0 U+0BBF U+0020 U+0B95 U+0BCB U+0BB0 U+0BBF U+0B95 U+0BCD U+0B95 U+0BC8
புதிய பயணம்      = U+0BAA U+0BC1 U+0BA4 U+0BBF U+0BAF U+0020 U+0BAA U+0BAF U+0BA3 U+0BAE U+0BCD
ஏற்றுக்கொள்      = U+0B8F U+0BB1 U+0BCD U+0BB1 U+0BC1 U+0B95 U+0BCD U+0B95 U+0BCA U+0BB3 U+0BCD
மொத்த கட்டணம்   = U+0BAE U+0BCA U+0BA4 U+0BCD U+0BA4 U+0020 U+0B95 U+0B9F U+0BCD U+0B9F U+0BA3 U+0BAE U+0BCD
```

These are correct Tamil code points.

## Why it looked corrupted

Windows PowerShell 5.1's default console decoding rendered UTF-8 Tamil as
`?` / mojibake. The dedicated file reader displayed the same strings correctly,
and the byte scan found no replacement or mojibake characters. The suspicion
was a **display artifact**, not file corruption.

## History

`git log -- RidePlatform.kt` shows two commits. `git diff` between them changes
only the package allowlists (`com.rapido.rider` etc.) and comments; the Tamil
keyword lists are unchanged. There is no historical corruption to restore.

## Language variants

Only Tamil variants are present in these files. No Devanagari/Kannada/Telugu/
Malayalam keywords exist, so nothing was silently dropped; there is no other
language variant to preserve.

## Regression guard added

`android/app/src/test/java/.../platform/RidePlatformKeywordEncodingTest.kt`
(4 tests) asserts the compiled Rapido keyword lists contain the exact escaped
code-point strings, that `ActionLabelPolicy.TAMIL_ACCEPT` equals the escaped
accept token, and that no keyword contains U+FFFD or common mojibake
characters. A future re-save as Latin-1 or byte damage will fail the build.

## Conclusion

No true encoding corruption found and no keyword rewrite was required. The
encoding is now locked by tests.
