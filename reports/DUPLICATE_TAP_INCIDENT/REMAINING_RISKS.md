# Remaining Risks

| # | Risk | Severity | Status |
|---|---|---|---|
| R1 | Any Rapido card whose text changes between frames can be tapped twice when real actions are enabled | **Critical** | Open: contained only by test mode |
| R2 | The same gap applies to Ola (no uberDetails) and to any Uber offer without discriminators | High | Open (inferred from code; not observed) |
| R3 | History hides second records and their action events; the dashboard under-counts taps | High | Open |
| R4 | `diag_auto_accept_dispatch_count` counts blocked or simulated results as dispatches | Medium | Open (misleading diagnostic) |
| R5 | F2: method and attempt time are lost when a record arrives already advanced | Medium | Open |
| R6 | The kill switch is a debug-only intent. Re-enabling test mode off via intent, reinstalling, or clearing data restores real taps, because the production toggle is still `true` | **High** | User action: turn **Automatic acceptance OFF** in Settings as well |
| R7 | Rapido's outcome for both taps is unknown (possible double booking or penalty) | Unknown | Needs the user to check the Rapido app or trip history |
| R8 | The proposed guard's fail-closed key may skip a genuine second identical offer inside 60 s | Low | Accepted by design |
| R9 | Logcat retention: incident logs were lost within ~3 min | Medium | Recommend persisting dispatch events natively (see the lifecycle proposal) |
| R10 | Native queue holds 3 orphaned state events for record B, which expire in 24 h | Low | Kept as evidence; not deleted |
