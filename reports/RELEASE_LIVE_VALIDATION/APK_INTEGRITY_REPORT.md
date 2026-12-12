# APK integrity report

Date: 2026-12-12. **No new release APK exists.** The files below are identified so neither is mistaken for one (`logs/stale_apk_and_device.txt`).

| File | Built | Size | SHA-256 | Signer | Contains Phase 1–3? | Use |
|---|---|---|---|---|---|---|
| `app-release.apk` | 2026-12-11 23:11 | 86,582,741 | `9162bc3109dc15e2ab5fe5db3908b1f2b7aa9e2feeac92b7953dfed11dab1cc3` | v2, **CN=ShyBlack E2E, OU=QA** (cert SHA-256 `cbec7421…43463a6`) | **No** (predates them) | **STALE**: not this test's build |
| `app-debug.apk` | 2026-12-12 08:07 | 206,106,752 | `2ecb0663659488aa3dddca25b0de744d1f1575b06fb59b95f7ca7dd463d7e48b` | v2, **CN=Android Debug** (`454793cc…089e7c`) | Yes | Debug only. **Not production-ready** |

Both report `com.shyblack.shyblack_smart_ride_accepter` 1.0.14 (16).

**Note:** the previous release build was signed with a key named **"ShyBlack E2E / QA"**. A release built with that key is QA-signed, not production-signed. Whether a production key exists is for the owner to confirm.
