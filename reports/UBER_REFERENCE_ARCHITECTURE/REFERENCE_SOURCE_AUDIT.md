# Reference source audit (2026-12-14)

## SnapCopilot: `github.com/jsfhzlrvr/snapcopilot-app`
Cloned at commit `032a76c` (2026-09-09, a single squashed commit, "1.0.0"; there is **no history** to show how Uber support evolved). Read directly from source; nothing was copied into ShyBlack.

| Item | File (as found) | What the source actually does |
|---|---|---|
| SnapCopilotService | `android/.../snapcopilot/app/SnapCopilotService.kt` (194 lines) | Listens for `WINDOW_STATE_CHANGED` and `WINDOW_CONTENT_CHANGED`; no `packageNames` in XML; filters packages in code (`ubercab` etc.); uses `rootInActiveWindow` only as the trigger, then `OfferBot` |
| Accessibility config | `res/xml/accessibility_service_config.xml` | `flagIncludeNotImportantViews\|flagRetrieveInteractiveWindows`, `notificationTimeout=10`; at runtime adds `FLAG_REPORT_VIEW_IDS` and sets timeout to 100 ms; gestures and screenshots declared |
| OfferBot / OfferBotWorker | `ml/OfferBot.kt` (549) | `HandlerThread("OfferBotWorker")`: all node walking off the main thread. 60 ms debounce, `isProcessing` flag, 40 ms cooldown |
| Window traversal | `OfferBot.extractTextFromAllWindows` / `walkTree` | Active root **plus every `service.windows` root**; recursive with **no depth limit**; captures text or contentDescription, view id, bounds, clickable; keeps anonymous icon-sized clickables (Uber's "X"); merges same-line fragments |
| AppScreens | `ml/AppScreens.kt` (100) | View-id catalogue "extracted from decompiled APKs". Uber: `offer_detail_accept_button`, `offer_detail_container`, `offers_banner_accept_decline_buttons`, … |
| ButtonClassifier | `ml/ButtonClassifier.kt` (355) | Multilingual keyword sets. ACCEPT includes very broad words ("go", "ok", "continue", "start", "allow", "match") |
| Real-offer gate | `OfferBot.processOffer` | Offer if **any one** holds: confirm-modal phrase, offer-marker view id, accept **and** reject buttons, or **price + accept**. A lone close/X never counts |
| DecisionEngine | `ml/DecisionEngine.kt` (595) | Universal regex parser. **Missing distance becomes 0.0** in `Offer`; `decide()` then returns WAIT when a distance filter is set but distance is unreadable (so a filter cannot be bypassed, but the parsed value itself is zero) |
| Deduplication | `lastActedSignature` = app, price, distance, button texts | Single last signature; reset whenever a non-offer screen is seen |
| screenStillShowsTarget | `OfferBot.kt:405` | Before a coordinate tap, re-walks the live tree and checks the target text is still at that point |
| Tap order | `tapElement` | (1) `ACTION_CLICK` by view id → (2) `dispatchGesture` 100 ms at the centre → (3) `ACTION_CLICK` on the smallest clickable node there. With **no target**, ACCEPT taps the largest clickable button in the lower 35 % of the screen |
| UniversalConfirmHandler | `ml/UniversalConfirmHandler.kt` (130) | Decline-confirmation modal: up to 4 retries (300–2000 ms) |
| UberProfile | `ml/apps/UberProfile.kt` | Only finds Uber's anonymous "X" by geometry |
| Acceptance confirmation | — | **None.** A dispatched tap is never verified against the platform |
| Tests | `test/widget_test.dart` | Default Flutter counter template only. **No unit tests for any of the above** |
| Uber evidence | `uber.xml` (root of repo) | One uiautomator dump: US Uber Driver, 720×1529, Trip Radar card in the **main app window** with View-system nodes. "Match" is a clickable `android.widget.Button` with **no view id**; fare "$4.15", "7 min (2.7 mi)" are plain TextViews |

### What is claimed vs demonstrated
- **Claimed** (docs): "real-time, ~ms latency, deterministic", Uber supported, view-ids "verified in decompiled APKs".
- **Demonstrated in the repo:** one static dump of one US Uber screen. No logs, no test, no recorded acceptance. The dump was taken with **uiautomator**, a privileged client, so it does not even prove that an ordinary accessibility service sees those nodes (see ROOT_CAUSE_ANALYSIS.md, H1).
- **Not demonstrated:** that any Uber tap was accepted by Uber; anything about Uber India / app 4.6xx.

## SmartDrivo: `github.com/webkaleem-creator/smartdrivo`
**Not inspectable.** `git clone` → "Repository not found"; GitHub API `repos/...` → **HTTP 404**; the user `webkaleem-creator` exists (HTTP 200) with no public repositories. No file of it could be read; no claim about it is made.
