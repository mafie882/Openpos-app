# OpenPOS

A free, open-source, offline point-of-sale app for Android — built as an
alternative to proprietary POS apps like Nexchar that lock features behind
a monthly subscription and an account login.

**No account. No login. No payment. No internet permission at all.**
Every feature in this app is unlocked from the moment you install it, and
all your data stays on your device, in a local database, forever. The app
doesn't even request the `INTERNET` permission — look at
`app/src/main/AndroidManifest.xml` and you'll see it isn't there. The only
permissions it asks for are the camera (to scan barcodes) and Bluetooth (to
reach a receipt printer you paired yourself).

## Features

### Selling

- **Sell screen** — product grid with photo, price per unit and stock;
  category filter chips; search by name / SKU / barcode; scan a barcode with
  the camera to add the item; tap a product to add it, long-press to edit it
- **Cart** — change quantity with +/– or by typing; a description per item
  that prints on the bill; an internal "sourced from another shop" note that
  never prints; extra charges (labour, delivery, VAT, …) as a fixed amount or
  a % of the subtotal
- **Hold orders** — park a cart with a label and customer, then resume it
  later or delete it
- **Checkout** — order-level discount, an editable amount due with
  *Round to 5 / Round to 10 / Exact* (the round-off is recorded), customer,
  payment by cash (with change due), card, bank transfer (with quick-pick
  bank chips), mobile payment or other, and *Paid in full* or *Due / credit*.
  Invoice numbers are generated automatically
- **Stock** — a sale deducts stock for products that track it; a refund puts
  it back

### Quotations

- Start one from the quote icon on the Sell screen, save it for a customer,
  share it as text, load it into the cart to turn it into a real sale, or
  delete it. Quotations never touch stock, payments or reports

### Bills & receipts

- View the receipt in the app, share it as text, print it on A4 / any printer,
  or print it on a Bluetooth thermal printer (58 mm or 80 mm, ESC/POS)
- Optional amount in words, staff name, customer name and item notes
- **Refunds** — partial refunds by item, with an optional reason
- **Void sale** — cancel a whole bill from its receipt (⋮ → *Void sale*), with
  a required reason. Whatever wasn't already refunded goes back into stock,
  and the sale drops out of reports, dues and the customer's total. The bill
  stays in sales history marked VOID (type "void" in the search to find
  them), and shows, shares and prints with a VOID mark, the reason, when and
  by whom
- **Sales history** (history icon on the Sell screen) — every past sale, tap
  through to its receipt. Search bills by invoice number, customer name, phone
  number or date, or filter by a date range. Saved quotations can be searched
  the same way

### Customers

- A customer list with search by name, phone or email; add and edit with name,
  phone, email and note; a customer page with their sales and total spent
- A search picker on checkout and on new quotations to find a saved customer
  by name or phone number

### Products & inventory

- **Products** — name, SKU, barcode (typed or scanned), sell and cost price,
  tax %, photo from the gallery, category, a unit (pcs, kg, g, l, … or your
  own), and optional stock tracking with a low-stock alert level
- **Duplicate product** — on a product's edit screen, make 1 to 50 copies
  (same price, cost, tax, unit, category and photo) instead of retyping them.
  SKU and barcode are left empty on the copies, and stock starts at 0 unless
  you switch on "also copy the stock quantity"
- **Categories** — create and delete product categories (tag icon on the
  Sell screen)
- **Inventory** — stock-on-hand per product, an *All stock* and a *Low stock*
  tab, and restock entries with a note that are logged as stock movements
- **Correct a stock count** — *Count* on an Inventory row sets the quantity
  actually on the shelf, with a reason (stock count, damaged, lost / stolen,
  expired, other) and a note; the difference is logged as a stock movement
- **Stock history** — the Inventory *History* tab lists the latest 200 stock
  movements: sales, returns, restocks and count corrections

### Money

The first three live on one screen, under
**Settings → Credit, payables & advance orders**:

- **They owe us** — credit / due sales, with partial payments recorded
- **We owe others** — payables to a supplier, landlord or another shop, with
  partial payments
- **Advance orders** — take a deposit for stock that isn't in yet, share a
  receipt for it, and mark it fulfilled

And on the **Expenses** tab:

- **Expenses** — categorized expense tracking with custom categories

### Reports

- Today / 7 / 30 / 90 / 365 days, or a custom number of days (1–365)
- Sales vs. expenses bar chart; sales, discounts, cost of goods, gross and net
  profit; money received by payment method; advance payments received; amounts
  still due; top 5 products
- **Export** the period's sales as an Excel or Word file, optionally wrapped
  in a password-protected zip

### Staff & permissions

- Optional PIN lock (off by default). Staff accounts have a name, their own
  PIN of 4+ digits (two accounts can't share one), an active switch and a
  role: **Admin** or **Cashier**
- With the lock on, an admin can do everything. A cashier can sell (cart,
  checkout, held orders, quotations), pick or add customers, look up past
  bills and see stock levels. The admin areas of Settings (business details,
  bill layout, staff, backup) need an admin PIN
- An admin can grant each cashier extra permissions: view reports; give
  discounts and change the amount due at checkout; process refunds; void
  sales; manage
  credit / payables / advance orders; add, edit and duplicate products and
  manage categories; restock inventory; correct stock counts; view and record
  expenses. A change applies straight away, even to a cashier who is logged in
- **Lockout protection** — turning the lock on asks for an admin PIN, and
  while it's on the last active admin can't be deleted, switched off or made
  a cashier. If the lock is ever found on with no active admin (after a
  restore, or set up by an older version), it switches itself off
- **Recovery code** — when the lock is turned on, the app shows a 12-character
  recovery code once, to write down. If every admin PIN is forgotten,
  *Forgot admin PIN?* on the lock screen takes that code and lets you set a
  new PIN for an admin account; nothing is deleted. Only a scrambled (hashed)
  copy is stored, so the code can't be read back from the phone or a backup.
  An admin can make a new code in Settings, which stops the old one working.
  Restoring a backup keeps this phone's current code
- **Lock now / switch user** from Settings

### Settings & customization

- **Currency symbol** — defaults to ৳; change it to whatever you need
- **Business details** — name, address and phone
- **Bank names** — an editable list of the quick-pick chips shown at checkout
- **Appearance** — light, dark or follow-the-system theme, and 7 accent colors
  (including one taken from your wallpaper)
- **Printer** — thermal paper width, 58 mm or 80 mm
- **Bill layout** — logo, a custom footer message, show or hide each field
  (staff name, customer name, address, phone, item notes, amount in words),
  small / medium / large text, and a reorderable header
- **Backup & restore** — save everything in the app to a single .zip file you
  choose where to keep: sales and refunds (with credit/due details), products,
  categories and stock history, the product photos and shop logo themselves,
  customers, expenses, held orders, quotations, advance orders, payables,
  staff accounts, and every setting (currency, business details, bank list,
  bill layout, printer, theme, PIN lock). "Everything" is ticked by default;
  you can untick parts for a smaller file. Importing first shows what the file
  holds and when it was saved, then replaces only the parts that are in the
  file, all at once (if anything fails, nothing is changed). Older .json
  backups still import. This is the only "sync" the app has — it's a file you
  move yourself, never a server

## What's not included (yet)

This is not a byte-for-byte clone of every Nexchar feature. These aren't
built:

- Multi-store support
- Cloud sync, online ordering, or email / SMS (on purpose — the app has no
  internet access)
- Per-line discounts in the cart (discounts are at order level)

The architecture (Room database + repository pattern) is set up so any of
these can be added later without a rewrite.

## Tech stack

- Kotlin, Jetpack Compose (Material 3), Navigation Compose
- Room (local SQLite database) — the *only* place data lives. Schema changes
  ship as real migrations so existing shop data is kept on update
- Gson, used only to read/write the data inside your own local backup file
- zxing-android-embedded for the barcode scanner — a self-contained camera
  screen, no Google Play Services or network call involved
- zip4j for password-protected report exports
- MVVM: `data/` (entities, DAOs, repository) → `ui/<feature>/` (ViewModel + Composable screens)

No networking library is included anywhere in this project, on purpose.

## How to build it

**Just want the app?** Every push builds a debug APK on GitHub Actions and
commits it to `dist/OpenPOS-debug.apk`. Every build is signed with the same
checked-in debug key, so a new APK installs over the old one without losing
your data.

**To build it yourself:**

1. Install [Android Studio](https://developer.android.com/studio) (free).
2. Open this folder (`OpenPOS/`) as a project — **File → Open**.
3. Let Android Studio sync Gradle (first sync downloads dependencies and
   can take a few minutes). If it asks about the Gradle wrapper, let it
   regenerate `gradle-wrapper.jar` automatically — that one small binary
   file wasn't included in this delivery since it couldn't be downloaded
   from this environment, but Android Studio creates it for you on sync.
4. Press **Run ▶** with a device or emulator selected (minimum Android 7.0 / API 24).
5. To get an installable APK without Android Studio's Run button:
   **Build → Build Bundle(s) / APK(s) → Build APK(s)**, then find it in
   `app/build/outputs/apk/debug/`.

## Project layout

```
app/src/main/java/com/openpos/app/
  data/
    entity/          Room entities (Product, Sale, Customer, Quotation, ...)
    dao/             Room DAOs
    AppDatabase.kt   Database + migrations
    repository/      PosRepository — the single source of truth
    BackupManager.kt Backup .zip export/import (tables, settings, photos)
    SettingsPrefs.kt Local preferences (currency, bill layout, theme, ...)
    Permissions.kt   Cashier permissions
    HeldOrderCodec.kt, ChargeCodec.kt   Small JSON codecs for held orders,
                                        quotations and extra charges
  ui/
    products/        Sell screen + product editor (incl. duplicate)
    categories/      Category manager
    cart/            Cart + checkout + held orders + the shared CartViewModel
    sales/           Sales history + receipt + refunds + void + the Money screen
    customers/       Customer list/detail + the customer search picker
    quotations/      Saved quotations
    inventory/       Stock view + restock + count correction + history
    expenses/        Expense list + editor
    reports/         Charts, profit/loss and export
    staff/           PIN lock + staff accounts
    settings/        Business details, bill layout, theme, backup/restore
    navigation/      Bottom nav + NavHost wiring
    common/          Shared pieces (search bar, permission gate, images)
    theme/           Material 3 theme
  util/              Printing (ESC/POS, Bluetooth, A4), barcode scanner,
                     report export, search, formatters
  MainActivity.kt
  OpenPosApp.kt      Tiny manual DI container (repository + backup manager)
```

## License

Public domain / Try the app if you find any bugs contact us and feel free to suggest anything (equivalent to CC0 / Unlicense) —
it's open and free for all.Share this project with friends 👍😊
