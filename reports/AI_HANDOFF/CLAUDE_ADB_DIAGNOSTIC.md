# Claude Code ADB Diagnostic

Date: 2026-12-10, 21:57–22:00 IST. Read-only.
- No connection, pairing, install, server restart or phone change was made during this diagnosis.
- Raw output: `evidence/adb_diagnostic_raw.txt`, plus the command outputs quoted below.

## 1. Verdict

**Claude Code's ADB environment is the same as OpenCode's**: same Windows user, same adb key, the adb on PATH and the same machine. Claude Code can run ADB. Nothing in the Claude Code environment blocks ADB.

The confirmed causes of the failures were:

1. **Unstable physical USB link (confirmed).** The phone's ADB USB interface repeatedly disappeared and reappeared.
   - At 21:32 Windows enumerated only `MTP USB Device (PID_2E76 MI_00)`, with no ADB interface.
   - `adb shell` commands failed within one second of the device being listed.
   - The transport id kept climbing: 102 at 21:31, then (new server) 15 at 21:44, 22, then 29 at 21:57, which means repeated re-enumeration.
   - OpenCode hit the same problem on 2026-12-08: `DEVICE_RECONNECTION_REPORT.md` records "DEVICE_NOT_CONNECTED … device was briefly present earlier in the session, then dropped".
2. **Wrong wireless candidate.** `192.168.1.14:5555` (`adb-unidentified`, legacy `_adb._tcp`) is **not** the phone.
   - The phone advertises itself as `adb-ZN5224DQ2V-UZha9E  _adb-tls-connect._tcp  192.168.1.8:37399`.
   - This first appeared at 21:59, after Wireless debugging was switched on. Earlier mDNS scans (21:34, 21:50) showed only the `.14` service.
   - Correctly, no connection was attempted to either address.

There is one environment difference, which **I introduced** during Phase 7 recovery: the running ADB server is the SDK copy, not the copy on PATH (see §3). Both speak the same protocol and `adb devices` works, so it is **not** the cause. It is recorded for completeness.

## 2. Environment (commands and output)

| Check | Command | Result |
|---|---|---|
| User / profile | `whoami`, `$USERPROFILE` | `acer`, `C:\Users\acer` |
| Shell | `$SHELL`, `$MSYSTEM`, `$TERM_PROGRAM` | Git Bash `/bin/bash.exe`, MINGW64, launched from VS Code |
| `where adb` | `cmd /c where adb` | `C:\Users\acer\AppData\Local\Microsoft\WinGet\Packages\Google.PlatformTools_…\platform-tools\adb.exe` (single result) |
| `adb version` | `adb version` | 1.0.41, Version **37.0.1-15733141** (WinGet) |
| `adb devices -l` (21:57:41) | | `ZN5224DQ2V device product:mumba_gp model:moto_g57_power device:mumba transport_id:29` |
| Stability, server-side listing only (21:58:19–21:58:32) | `adb devices` ×10, 1 s apart | 10/10 `device` (no `adb shell` was sent over USB, per instruction) |
| ADB/ANDROID env vars | `env`, plus User and Machine scope | **None set** (no `ADB_VENDOR_KEYS`, `ANDROID_ADB_SERVER_PORT`, `ANDROID_SDK_HOME`, `ANDROID_USER_HOME`) |
| Key files | `ls ~/.android` | `adbkey` (1,732 B) and `adbkey.pub` (712 B), both dated 2026-07-05. Private key not displayed. |
| Public key identity | `adbkey.pub` comment + MD5 | `acer@RX-100`, fingerprint `65:88:40:51:3d:f6:8f:ae:df:74:21:38:cc:be:d6:73` |
| Can Claude Code run adb? | all of the above | **Yes** |

## 3. ADB server

```
Get-NetTCPConnection -LocalPort 5037  ->  127.0.0.1:5037 Listen, PID 10204
PID 10204  created 21:31:54
  C:\Users\acer\AppData\Local\Android\sdk\platform-tools\adb.exe  (37.0.0)
  adb -L tcp:5037 fork-server server
```

- This server was started by Claude Code at 21:31:52 during Phase 7 recovery (`adb kill-server`, then the SDK `adb start-server`; see `PRODUCTION_REMEDIATION/evidence/phase7/adb_recovery.txt`).
- The PATH client is 37.0.1 (WinGet). Both use ADB protocol 41, so the client accepts the server.
- There is one server on the default port 5037, and only one `adb.exe` process.
- **Not terminated**, per the instructions.

## 4. USB enumeration (Get-PnpDevice, VID_22B8)

| Present | Interface | Instance |
|---|---|---|
| True (OK) | USB Composite Device | `USB\VID_22B8&PID_2E76\ZN5224DQ2V` |
| True (OK) | MTP USB Device | `…PID_2E76&MI_00…` |
| True (OK) | **ADB Interface** | `…PID_2E76&MI_01…` (absent at 21:32, present at 21:59) |
| False | moto g57 power / WinUsb (PID 2E81, 2E82, 2E84) | Earlier USB-mode personalities, i.e. the phone has switched USB mode before |

The ADB interface appearing and disappearing, together with the history of several PIDs, points to the cable, port or phone USB mode, not to software on the PC.

## 5. Network and firewall

- PC Wi-Fi: `192.168.1.10/24`, on the same subnet as the phone's `192.168.1.8`.
- Network profile: **Public**.
- Firewall:
  - Inbound **Allow** rules for both `adb.exe` copies (TCP and UDP), profile **Public**.
  - No block rules for adb.
  - Default outbound action is not configured (Windows default: allow).
- `adb connect` is outbound, and mDNS discovery works (both services are visible). **No network or firewall block was found.**

## 6. Comparison with OpenCode evidence

| Item | OpenCode | Claude Code |
|---|---|---|
| Windows user / key | `acer`, same `~/.android/adbkey` (only one exists) | same |
| adb binary | platform-tools 37.0.1 on Windows (`DEVICE_RECONNECTION_REPORT.md`) | same binary on PATH; server currently the SDK 37.0.0 copy |
| Transport used | USB: `evidence/live_final_20261210_185953/adb_devices.txt` shows `ZN5224DQ2V device … transport_id:3` (18:59 today) | USB, same serial |
| USB instability | Yes: 2026-12-08 report, device dropped and never returned (0/5 checks) | Yes: 2026-12-10, 21:31–21:44 |
| Wireless ADB | No `adb connect` or `adb pair` evidence in the repository | Not attempted |

OpenCode's local database (`~/.local/share/opencode/opencode.db`) was too large to scan within the time limit. The scan was stopped, and no OpenCode history is claimed beyond the repository evidence.

## 7. Cause classification

| Candidate | Finding |
|---|---|
| Different ADB executable | **Minor difference, not causal.** The server is SDK 37.0.0, the client 37.0.1; both use protocol 41 and work. |
| Different Windows user/profile | Ruled out (`acer`, only one profile and key) |
| Different ADB key | Ruled out (only one key pair; the device is listed as `device`, not `unauthorized`) |
| Different ADB server | Only one server, on port 5037 |
| Missing device authorization | Ruled out for USB (`device` state). Wireless: unknown until paired or connected. |
| Terminal execution restriction | Ruled out (all adb commands executed) |
| Network/firewall | Ruled out (same subnet, allow rules, mDNS works) |
| **Other: unstable USB link** | **Confirmed root cause** (§1, §4) |
| **Other: wrong wireless endpoint** | **Confirmed**: `.14:5555` is not the phone; the phone is `192.168.1.8:37399` |

## 8. Safe recommended fix (awaiting approval)

1. **Wireless route.** Recommended, because USB is unreliable.
   - The phone must show **IP address & Port = `192.168.1.8:37399`** on its Wireless debugging screen. Wireless ports change whenever wireless debugging restarts.
   - **If this PC appears under Paired devices:** with your approval, run `adb connect 192.168.1.8:37399`.
   - **If it is not paired:** you run `! adb pair <pairing IP>:<pairing port>` and type the code yourself. Then I run `adb connect 192.168.1.8:37399`.
   - After connecting, check identity with `adb -s 192.168.1.8:37399 shell getprop ro.serialno` (expect `ZN5224DQ2V`) and `ro.product.model`.
2. **Optional (approval needed):** restore the PATH ADB server so client and server versions match (`adb kill-server` then `adb start-server`). It isn't required for the fix, and it would drop the current USB transport.
3. **USB route.** If preferred: use a different data cable, a direct USB port (no hub), and USB mode "File transfer". Then confirm `adb shell echo ok` succeeds 10 times in a row before any install.

Nothing further will be done until you approve.
