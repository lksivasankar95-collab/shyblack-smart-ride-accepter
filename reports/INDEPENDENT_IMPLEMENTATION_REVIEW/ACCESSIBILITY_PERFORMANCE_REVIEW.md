# Accessibility Performance Review — node reading

## Is `P1_node_prefetch.diff` implemented?

**No.** Current code (`svc.inspectRelevantWindows`): `val root = try { window.root } …`;
`svc.collectText`: `val child = node.getChild(index) ?: continue`. The patch
(`reports/FULL_PROJECT_AUDIT/proposed_patches/P1_node_prefetch.diff`, 71 lines) was never compiled,
tested or installed.

## Current traversal (verified in code)

* Recursive depth-first walk of every root of an enabled ride app, every pass (event, periodic
  800 ms tick, retry). Per node: `text`, `contentDescription`, `hintText`, flags; per label node:
  `clickableAncestor()` (parent walk); per action candidate: `getBoundsInScreen` +
  `AccessibilityNodeInfo.obtain` copy.
* Runs on the **main looper** (`private val handler = Handler(Looper.getMainLooper())`).
* Measured: 376 passes ≥ 40 ms in 7.5 min, max 607 ms, 27.9 s main-thread time (REAL DEVICE, L2).

## Proposed strategy (patch) — assessment

| Aspect | Assessment |
|---|---|
| What it does | API 33+: `window.getRoot(FLAG_PREFETCH_DESCENDANTS_HYBRID)`, `node.getChild(i, FLAG_PREFETCH_DESCENDANTS_HYBRID)`; older APIs unchanged |
| Expected effect | Fewer IPC round trips per pass; Android caps a prefetch batch, so a large tree still needs several requests. **Size of the gain is unknown until measured** |
| Stale-node risk | Unchanged at tap time: `executeAcceptAction` still calls `actionNode.refresh()`, re-checks package/visibility/label. Prefetched data is the same snapshot type the cache already returns |
| Memory | Prefetched nodes go into the framework cache (bounded); traversal already copies only action candidates. No new retained objects in ShyBlack code |
| Detection reliability | Same nodes, same order, same text — no policy change. Risk: an OEM/ROM bug in the prefetch flags; mitigated by API gate and fallback |
| Main-thread blocking | Reduced, not removed. Moving the traversal to a worker is the structural fix (higher risk: node ownership, ordering with verification) |
| Event handling | Unchanged (coalescing via `removeCallbacks(scheduled)` stays) |

**Do not apply blindly** — apply only with: (1) the `nodes=` counter in `slow-inspection`
(also in the patch) to compare node counts before/after, (2) an A/B on device over ≥ 30 Rapido
cards, (3) unchanged Kotlin suite. Reject if the node count or `rapido-target` selections change.

## Other node-reading costs found

* `clickableAncestor()` per label node (parent IPC walk) — prefetch flags do not cover ancestors;
  `FLAG_PREFETCH_ANCESTORS` could be considered separately.
* Extra `rootInActiveWindow` per pass (`activeWindowPackage()` in `captureScreen` and again in
  `inspectRelevantWindows`) — B6.
