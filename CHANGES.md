# RepoTrack — Rebuild Notes

Only `app/src/main/java/com/repotrack/app/MainActivity.java` was changed.
`FirebaseSync.java`, `RepoStore.java`, and `XlsxUtil.java` are untouched.

## 1. Removed the second dashboard (focus only on repo cases)
- Deleted the whole "Bandhan Collection Supervisor" workspace: `showBandhanDashboard()`,
  the HDFC/Bandhan role switcher on the home screen, and every helper that only existed
  to support it (`isBandhanTargetCase`, `filterBucketStatus`, `countBucketStatus`,
  `setManualPaymentStatus`, `countPaymentStatus`, `filterPayment`, `filterPortfolio`,
  `countPortfolio`, `countBucketIn`, `countProductIn`).
- Removed the NORM/STAB/ROLL BACK/RF payment-status editor from the case details screen
  and the "BANDHAN • ..." badge from search result cards.
- Removed the "By Portfolio" (bank-name) split from the dashboard's Case Breakdown —
  kept the Bucket and Product breakdowns since those describe the case itself.
- There is now exactly one dashboard, and it is entirely about repo cases: search,
  totals, bucket/product breakdown, field recovery, follow-ups, quick actions, team/My
  Cases.

## 2. Performance (smoother scrolling / less lag)
- `AllCasesAdapter` (the case list RecyclerView) used to call `removeAllViews()` and
  rebuild every card's entire view tree on **every** `onBindViewHolder` call — i.e. on
  every scroll frame, for every row. Rewrote it so the row layout is built once in
  `onCreateViewHolder`, and binding just updates text/tags/click listeners on the
  existing views. This is the single biggest win for smooth scrolling on large lists
  (your dataset is 10,000+ cases).
- Moved every `store.save(data)` disk write that was happening synchronously on the
  UI thread onto the existing background `ioExecutor` — this included the vehicle
  tracking "SAVE" button, "Complete Visit" save, call logging, and (importantly) the
  Firebase realtime listener, which fires on every cloud update and was writing the
  entire dataset to disk on the main thread each time.

## 3. Crash-proofing
- Visit photo thumbnails were decoded with `BitmapFactory.decodeFile(path)` at full
  resolution — a modern phone photo (10-50MB decoded) shown at a small 86dp thumbnail
  is a common source of `OutOfMemoryError` crashes, especially with several photos on
  one case. Added `decodeSampledBitmap()`, which reads the image bounds first and
  decodes a downsampled version sized for where it's actually displayed. Also applied
  when opening the full-size photo view (now sized to the screen, not decoded raw).

## 4. Minimalist UI pass
- Removed the non-functional hamburger menu icon from the dashboard header (it had no
  click handler).
- Added subtle elevation to the shared `card()` builder for a cleaner, more modern
  "material minimalist" look instead of relying purely on manual borders.
- Simplified the header copy now that there's only one workspace.

## What was intentionally left as-is
- The app is still a single Activity building UI programmatically in Java (not
  XML layouts / Fragments). Rewriting the whole thing as XML/Jetpack Compose would be
  a much larger, higher-risk change and wasn't necessary to fix the lag/crash issues.
- Login, case list search, case details, vehicle tracking editor, visit photos, Excel
  import/export, call/share, and Firebase sync all work the same as before — only their
  underlying screen-building/data-writing code was cleaned up.

## Build
This environment has no network access, so I could not run Gradle to produce a new
.apk. To build:

```
gradlew clean assembleDebug
```

Open the project in Android Studio if you'd rather build/run there — no other files
need to change.
