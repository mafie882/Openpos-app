# OpenPOS — notes for Claude

Offline Android POS app (Kotlin, Jetpack Compose, Room). `README.md` says what
it does and shows the project layout; this file holds the rules for working
on it.

## Workflow

- The cloud sandbox has no Android SDK, so nothing can be compiled locally.
  GitHub Actions (`.github/workflows/build.yml`, runs `./gradlew assembleDebug`)
  is the only compile check, and the project has no automated tests. Say
  plainly what was NOT run on a real device.
- Make changes on a branch, push it, watch the run
  (`gh run list` / `gh run watch <id> --exit-status`), and merge to `master`
  only when it is green. A failed build never overwrites `dist/OpenPOS-debug.apk`,
  but it leaves `master` uncompilable.
- Every push builds, and a successful build commits `dist/OpenPOS-debug.apk`
  back to that same branch with `[skip ci]`. So fetch before merging (`master`
  may have gained bot commits). The APK is the only file that can conflict:
  merge with `git merge --no-ff -X theirs <branch>` so the branch's APK wins,
  then check `git diff --quiet HEAD <branch>` so the merged tree is identical
  to what CI built. Put `[skip ci]` in the merge message.
- Put `[skip ci]` in the message of docs-only commits to avoid a pointless rebuild.
- `git merge` has no `-F`; use several `-m` paragraphs. The clone is shallow and
  single-branch, so fetch another branch with an explicit refspec
  (`+refs/heads/X:refs/remotes/origin/X`).
- To hand the owner the app, send `dist/OpenPOS-debug.apk` from `master` as a file.
- Before the owner installs a build that changes the database, tell them to
  export a backup first (Settings → Backup & restore).

## Data safety (the owner's real shop data lives in this DB)

- A schema change means bumping `version` in `AppDatabase.kt` AND adding a
  `Migration` (see `MIGRATION_6_7`; the version is currently 7).
  `fallbackToDestructiveMigration()` is a last resort only — it wipes every
  sale and product.
- New columns must be nullable or have a default, and stay nullable in the
  entity: `BackupManager` serialises entities straight through Gson, which
  ignores Kotlin defaults when it restores an older backup.
- The backup must keep holding everything. A new table goes into a
  `BackupPart` in `BackupManager` (export, `restoreFrom`, `describe`) and into
  `PosRepository.replaceTables`; tables linked by a foreign key must share one
  part. A new stored file (like product photos) needs adding to the zip and to
  `PHOTO_ENTRY`. New `SettingsPrefs` keys are backed up automatically.
- The PIN lock must never be on without an active admin: only an admin PIN
  opens Settings, the only place to turn the lock off, and the way out would
  be a reinstall that wipes the data. `lastAdminProblem` (Permissions.kt),
  the admin-PIN dialog that turns the lock on, `BackupManager.guardPinLock`
  and the startup check in `NavGraph` enforce this; keep any new way of
  changing staff or settings behind the same check.
- The admin-PIN recovery code (`RecoveryCode`) is stored only as a salted
  hash in `SettingsPrefs` and shown once, when it's made. A restore keeps
  this phone's hash when it has one (`BackupManager.restoreSettings`), so
  the code on the owner's paper keeps working. Never store or log the code
  itself.
- Never add the `INTERNET` permission or a networking library. The only
  permissions are camera (barcode scanning) and Bluetooth (receipt printer).
- Don't touch the signing config or `keystore/openpos-debug.keystore`. The fixed
  key is what lets a new APK install over the old one without losing data.

## Behaviours decided with the owner

- Duplicating a product leaves SKU and barcode empty (a barcode scan must stay
  unambiguous), starts stock at 0 unless asked, and copies the photo file
  (`ImageStore.duplicate`). Replacing one product's photo deletes the old file,
  so two products must never share one.
- Search (`util/SearchUtil.kt`): every typed word must match, and phone numbers
  compare by digits only. Quotations remember their customer via `customerId`;
  an older quotation, or a free-typed name, has no phone to search.
- Staff permissions (`Permission` in Permissions.kt) are keys in
  `StaffUser.permissions`, so a new one needs no migration. Check them
  with `cartViewModel.can(...)` or the `RequiresPermission` route wrapper;
  both follow the live lock state. A cashier with no permissions can only
  sell. Which permission each area needs was chosen by Claude, not the
  owner. Change it if the owner asks.
- The default currency symbol is ৳ (`SettingsPrefs`). The owner's shop is in
  Bangladesh, and the bank quick-pick chips are local banks plus bKash/Nagad.
- Not in the UI, so don't claim it: per-line discounts (the data model has
  the field, no screen sets it).
- Void sale (`PosRepository.voidSale`, receipt ⋮ menu, `VOID_SALES`
  permission) keeps the sale and its lines, sets `isVoided` plus
  `voidedAt` / `voidReason` / `voidedBy`, and puts back only stock not already
  refunded. Anything that sums sale money must skip `isVoided` sales
  (`SaleDao.getBetween` and `observeDue` already do). The reason is required.
- Stock-count correction (Inventory → *Count*) sets the counted quantity and
  logs the difference as an `Adjustment` stock movement, behind the
  `ADJUST_STOCK` permission (separate from `RESTOCK`, since a lower count can
  hide missing stock).
- Keep the README "Features" and "What's not included" sections in step with any
  feature change. The README's License section is the owner's own wording —
  leave it alone.
