# V9: Reboot

**NOT RUN (BLOCKED).** Stopped before V9 because:
- the host ran critically low on memory and Claude Code stopped the V5 script;
- ADB was lost at ~09:56:57 IST and the session resumed ≈8.5 h later;
- monitoring was found **stopped** (`monitoring_status=stopped` at 09:57:02.914 IST, cause unknown). Restarting it, or rebooting the phone, would override what may have been the user's own decision.

Known constraint for when V9 runs: the phone has a **PIN**. After reboot, credential-encrypted storage, `BOOT_COMPLETED` and the app stay unavailable until the user unlocks. Recovery can only be verified after a genuine user unlock; it can never be automated by bypassing the PIN.
