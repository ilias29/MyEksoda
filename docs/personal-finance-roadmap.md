# Personal Finance & Wealth Tracker

Started 2026-11-25. Based on Eksoda, retain GPL notices and use distinct branding, icon and application ID before distribution.

## Scope
Preserve existing QR receipt scanning, products, price history, budgets and tax allowance. Add local CSV/XLSX imports with configurable column mapping, accounts, income, expenses, refunds and transfers; preview and validate imports, preserve source identifiers and avoid repeated imports. Match receipts to bank payments without double counting; ambiguous matches require confirmation. Add cash/manual transactions and category overrides.

Add on-device Greek/English receipt OCR, line items, quantities, original/net prices, discounts, coupons, VAT and total validation. Do not infer discounts absent from the source. Avoid counting discounts twice. Preserve QR workflow.

Add investment account imports, trades, dividends, fees, currencies, holdings, cost basis, valuation and net worth (assets minus liabilities). Internal transfers and purchases of investments are not consumption expenses. Optional market data retrieval must not transmit holdings or transactions.

## Implementation sequence
1. Audit existing schema, migrations, receipt and security workflows; establish regression tests.
2. Introduce ledger and account models using exact monetary arithmetic, source provenance and reversible imports.
3. CSV/XLSX import and reconciliation, then OCR and discount extraction.
4. Investment import and valuation, unified reports, budgets and goals.
5. Distinct branding and application ID, security checks, migration tests, Android build and APK.

## Acceptance tests
Repeated imports are idempotent; ambiguous identical payments are not silently merged; transfers net to zero in spending reports; linked receipts count once; refunds reduce relevant expenses; discounts reconcile with payable totals; investment funding does not count as spending; existing QR and budget workflows remain functional. No credentials, analytics or remote financial-data uploads. Use anonymized sample statements to validate each bank/broker format.

Status (2026-12-05): the offline finance candidate is implemented and its full CI and debug
build passed. A separately signed release candidate is being validated. Native bank/broker
exports, real-device installation and the complete v1.0 acceptance gates remain pending;
the listed acceptance tests describe the intended behavior, not blanket verification of
every institution's real statements.

## Unified account view and optional bank connection (requested 2026-12-05)

- Present National Bank of Greece, Piraeus, Alpha Bank, Eurobank and manual investment
  accounts in one finance UI, with consolidated income, spending and reviewed categories.
- Existing CSV/XLS/XLSX imports and Lightyear snapshots remain the offline path.
- Evaluate Enable Banking for opt-in, read-only payment-account balances and transactions.
  Its free restricted production access is for a private individual's own linked accounts;
  it does not provide a public multi-user integration under those terms. Each bank must be
  confirmed through its actual account-authorization flow before claiming support.
- Enable Banking signs API requests with an application RSA private key and explicitly warns
  against embedding the key in an installed mobile app. Do not commit credentials or package
  a signing key in this APK. A secure user-controlled credential service and bank consent
  design are prerequisites for any live connection.
- Do not infer investment holdings or trades from payment-account APIs. Freedom24, Lightyear
  and other brokers require separately verified export formats or supported integrations.
- Reconcile imported and connected bank transactions by account and source identifier before
  adding them to the ledger. Transfers must not become spending, and linked receipts must
  count only once. This enhancement is pending; no bank connection is implemented yet.
