# Changelog

What changed in each release of Eksoda. Earlier releases are described on the
[Releases](https://github.com/tsaklidis/MyEksoda/releases) page.

## 0.5.5

- Separate base salary, expected additional income and a possible raise in payday forecasts.
- Plan an initial savings contribution and optionally complete the remaining goal later.
- Include current carryover, daily spending and dated obligations in the next-payday projection.
- Keep planned income and savings out of actual balances; preserve existing plans with additive migration.

## 0.5.4

- Add account opening balances, savings envelopes, dated installments and recurring account-specific obligations.
- Add a payday allocation preview and spendable balance calculated from the existing cash/bank ledger.
- Record paired internal transfers atomically without counting them as income or expenses.
- Delete mistaken cash movements; paired internal transfers delete both legs together.
- Edit or remove account plans, savings envelopes and obligations without removing underlying history.
- Extend encrypted backup and additive Room migration to include allocation data.

## 0.5.3

- Delete individual imported bank movements or the reviewed movements of one account.
- Linked receipts remain saved. Bank links and tax reviews for deleted movements are removed.

## 0.5.2 - Piraeus PDF and receipt photos

Choose a digital Piraeus EUR statement in the bank importer. Check the preview and duplicate
count before saving. Scans, password-protected PDFs and other layouts are not supported.

Photograph a whole receipt or choose a saved image, even if it includes a QR code. You can
still scan just the QR. For supported AADE cash-register summaries, choose QR + photo to
review the printed items against the official total. The photo stays on the device. Existing
summaries can receive reviewed items without a second receipt or a change to the amount.

## 0.5.1 - Daily spending and simpler bank imports

Home now opens a new expense or the receipt scanner directly. Amount and description come
first. See today's recorded spending, refunds, remaining monthly limit and a separate estimate.
A balance appears only if you confirmed it today. Receipt analytics stay separate.

CSV, pasted CSV, XLS and XLSX can now use recognized Greek or English column names. You can
still set columns and formats manually. Review new rows and duplicates before saving.
Unknown layouts need manual mapping. No live bank access or database migration.

## 0.4.1 - Receipt photo details

The receipt photo review now suggests the merchant, valid Greek VAT number, date, receipt number,
optional MARK and payment method from clearly labelled OCR text. It also suggests the first
plausible merchant line. Conflicting, invalid or missing values stay blank for correction; the
user still reviews the items and total before saving. No receipt identity or amount is invented.
The photo remains on the phone and is not retained by the OCR flow.

## 0.4.0 - Personal finance candidate

Personal finance candidate with imported bank movements, cash, budgets, subscriptions, receipt
reconciliation, reviewed electronic-spending estimates, Lightyear file-based valuation and
dividends, dated net worth, payday planning and local financial observations. Includes reviewed
receipt OCR and historical price insights. MyEksoda now uses its own Android application ID and
launcher icon; it installs separately from Eksoda, so its data is separate too.

The full CI passed on 2026-12-05, including formatting, Detekt, Android lint, unit tests,
coverage and the debug APK build. Real-device installation, bank-specific export mappings and
native Freedom24/Lightyear statements are not yet verified. CSV/Excel and Lightyear interchange
formats require preview and confirmation. No automatic bank or broker account access.

## 0.3.6 - Clearer receipt warnings

A small update: fewer false warnings on receipts, and the ones that remain say what they mean.
Install it over 0.3.5 as usual: your data stays, and household sync keeps working between
0.3.5 and 0.3.6.

### Fixed

- **Masoutis receipts from `e-invoicing.gr` no longer warn on every item.** These receipts
  print the unit price before VAT (3,90 for a yogurt that costs 4,40 with 13% VAT), and
  Eksoda took it for the price with VAT, so every item showed "Η τιμή μονάδας μιας γραμμής
  δεν ταιριάζει με το ποσό της". Receipts imported before this version keep the warning:
  delete such a receipt and scan it again.

### Improved

- **Receipt warnings are easier to read.** When a receipt's amounts don't agree with each
  other, a calm card explains it and says the amounts are shown exactly as the shop printed
  them. Warnings of the same kind are shown once, naming the items they concern, instead of
  one "Γραμμή 1, Γραμμή 2…" line each, and every message says what doesn't add up.
- **Warnings that deserve a closer look stand out.** A QR code whose data or amount differs
  from what AADE holds, a receipt without a MARK, a receipt not in euros or of an unknown
  type each get their own message in a highlighted card.

## 0.3.5 - Masoutis receipts and supermarket logos

A small update: Masoutis receipts now import, and the big supermarket chains show their logo.
Install it over 0.3.4 as usual: your data stays, and household sync keeps working between
0.3.4 and 0.3.5.

### New

- **Receipts on `epsilondigital-3rdpartb.epsilonnet.gr`** now import, for example Masoutis'.
  Scan the receipt's QR code as usual. Scan these receipts again: the earlier attempt was
  refused before anything was saved.
- **Supermarket logos.** AB Vasilopoulos, Sklavenitis, Masoutis, Lidl and My Market show
  their logo instead of their initials in Home, Receipts and the shop list, drawn in the app's
  own colors. Other shops keep their initials. My Market's receipts are issued by METRO ΑΕΒΕ,
  which also runs Metro Cash & Carry under the same tax number: if that shop is Metro Cash &
  Carry for you, rename it (for example "Metro Cash & Carry") and it shows its initials again.

### Fixed

- **Epsilon Digital receipts without the shop's name** now import instead of being refused.
  Until a receipt names the shop, it is shown by its tax number (ΑΦΜ); you can rename it.
- **Shops named Ταξιάρχης** (or ταξίδια, travel agencies) are no longer taken for taxis: a
  new shop such as "Φούρνος Ταξιάρχης" gets the bakery category. Shops already in the app keep
  the category they have; change it on the shop's page if needed.
- **Initials are shown as the shop's name is written**, never turned into capitals.

## 0.3.4 - A way to support Eksoda

A small update. Install it over 0.3.3 as usual: your data stays, and household sync keeps
working between 0.3.3 and 0.3.4.

### New

- **Support Eksoda.** Eksoda is free. If you find it useful, Settings → About now has a
  "Support Eksoda" link that opens `paypal.me/stsaklidis` in your browser, where you can make
  a donation. It is optional, unlocks nothing, and the app sends nothing to PayPal: it only opens
  the link when you tap it.

### Under the hood

- More tests for how receipts are stored and how household sync finds the other phones. Nothing
  changes in how the app works.

## 0.3.3 - Discounts on receipts

A small update: discounted items on receipts from `einvoice.impact.gr` (My Market, for example)
now import with their discount. Install it over 0.3.2 as usual: your data stays, and household
sync keeps working between 0.3.2 and 0.3.3.

### Fixed

- **Discounted items no longer show a unit price warning.** The discount column of these
  receipts ("Έκπτ. 1") is now read, so an item at 30% or 50% off no longer shows "Η τιμή
  μονάδας μιας γραμμής δεν ταιριάζει με το ποσό της". The receipt's total discount is read too. Receipts
  imported before this version keep the warning: delete such a receipt and scan it again.

### Improved

- **A discount that cannot be read is shown as such.** If a receipt prints a discount in a way
  Eksoda does not recognize yet, the receipt still imports, leaves that discount out, and says
  so in its warnings.

## 0.3.2 - One more receipt site, and synced receipts at a glance

A small update: receipts from one more e-receipt site now import, and the lists show which
receipts came from another phone of the household. Install it over 0.3.1 as usual: your data
stays, and household sync keeps working between 0.3.1 and 0.3.2.

### New

- **Receipts on `einvoice.s1ecos.gr`** now import, for example Sephora's. Scan the receipt's
  QR code as usual; the link printed on the receipt's page works too. Scan these receipts
  again: the earlier attempt was refused before anything was saved.

### Improved

- **Receipts from another phone are marked in the lists.** With household sync on, a receipt
  that another phone of the household scanned shows a small ⇄ mark next to the shop's name,
  in Receipts and in Home's recent receipts, so you can tell before opening it. Inside the
  receipt, the note about where it came from stays as it was.

## 0.3.1 - More receipts import

A small update for receipts that some shops' e-receipt pages kept from importing. Install it
over 0.3.0 as usual: your data stays, and household sync keeps working between 0.3.0 and
0.3.1.

### Fixed

- **Impact receipts that said "The receipt page has conflicting information"** now import.
  Some shops put an id of their own in the receipt link instead of the receipt's official one.
  The app now accepts such a receipt when its page names the scanned link as its own
  ([#6](https://github.com/tsaklidis/MyEksoda/issues/6)). Receipts that failed this way are
  tried again automatically after the update, so there is no need to scan them again.
- **Epsilon Digital receipts from smaller shops**, such as fuel stations (links on
  `epsilondigital-3rd.epsilonnet.gr`), are now supported. The shop's name is shown as the
  receipt prints it, which may be the station's label (for example "R203-ΚΟΖΑΝΗ"); you can
  rename the shop in the app. Scan these receipts again: the earlier attempt was refused before
  anything was saved.

### Improved

- **Payments on Impact receipts are checked more carefully.** The amount and the tip must
  match in both parts of the receipt page; a page whose payment details disagree is refused
  instead of being saved with the wrong amount. The receipt shows the payment method as
  printed (for example "EPAY A80").

## 0.3.0

### New: household sync

The phones of a household can now share one set of receipts, directly with each other over the
same Wi-Fi. There is still no server and no account, and nothing goes over the internet.

- **Off by default.** Turn it on in **Settings → Household sync**. Everything about sync is on
  that screen.
- **Pairing with a QR code.** On one phone tap **Add a phone**; on the other tap **Join a
  household** and scan the code. Pair each phone of the household once. The code works like a
  password for the household's data, so the app does not allow screenshots of it.
- **What is shared:** receipts and their lines, products, categories, shops, budgets and the
  household's settings. A receipt imported on two phones appears once, and so does a product
  both phones created. Edits and deletions reach the other phones; when the same thing was
  changed on two phones, the later change wins.
- **When it syncs:** automatically when two phones of the household have Eksoda open on the
  same Wi-Fi, or at once with **Sync now**.
- **History:** every sync is listed with its time, the other phone, how many items were added,
  changed or deleted, and the reason when it failed.
- **Receipt links stay on the phone that scanned them.** A receipt that came from another phone
  says so, and has no "Open original".
- **Leave household sync** at any time: the phone stops syncing and forgets the paired phones.
  Your data stays on the phone.
- **Private by design:** each sync is encrypted with the household's key, only phones on the
  local network are contacted, and phones without the key are refused.

Good to know:

- Both phones need this version. With an older version on one of them, the sync stops and
  asks you to update the app on both.
- Sync needs Wi-Fi (or Ethernet), with Eksoda open on both phones. Guest networks and some
  routers keep devices from seeing each other; the Sync screen then says that no phone was
  found.

### Other changes

- **Settings → Data and privacy** now mentions household sync among the app's connections.
- The database is upgraded automatically on the first start (schema 7). Your data is kept. As
  always, exporting a backup before updating is a good idea.

No new permissions. Joining a household uses the camera, which the receipt scanner already
uses.
