# Usage and Device Report Worker

Part of #70 (server PR). No runtime package dependencies. Node 24+ and the pinned
Wrangler development dependency are used for tests, local D1 and packaging.
Nothing in this directory deploys automatically or contains real account IDs,
database IDs, service hostnames, API tokens or other credentials.

## Endpoints and data

- `POST /v1/usage`: JSON, at most 4 KiB, exact #70 client fields. Unknown keys,
  invalid types, encoded/compressed bodies and malformed JSON are rejected. No IP,
  device/install ID, cookie, user-agent or incoming authorization is inspected,
  hashed or stored. UTC day comes from the server, not the caller. D1 stores only
  daily totals and one counter per field, each in its own dimension: version,
  model, mixer capability, model × capability, Android version, ROM (per model) and
  recent USB audio. No raw ping is stored and the fields are never combined into one
  record. Each dimension accepts at most 500 distinct values per UTC day
  (`src/limits.js`); later new values count as `other`, so forged pings cannot grow
  storage without bound. Known values keep counting.
- `POST /v1/reports`: JSON, at most 256 KiB. Validates the actual #69 schema (PR #83),
  including confidence, time, sources, dependency closure, reason codes and the
  field privacy allowlists. Optional filename is only a basename; no library,
  listening-history, path, Bluetooth-name, MAC or arbitrary exception-text fields.
  The optional `crashes` group (#113) carries exception types and stack frames only:
  class and method names must match the contract's patterns and length limits, and
  record, exception and frame counts are capped. Deploy this server before an app
  that sends `crashes`, because older servers reject the unknown field.
  The response contains a random **report** receipt ID, not a device/client ID.
  Only the exact JSON text the user previewed (after validation) plus server
  receipt/expiry times are stored, not HTTP headers, IP or the raw HTTP request. Upload must be invoked only after
  #69's full preview/user confirmation. This PR does not silently enable its client
  uploader or add a public report-reading API.

Both endpoints have bounded streaming reads (5 seconds) and generic error codes.
No exception text is returned. Rate-limit bindings use only two fixed route keys:
120 usage/minute and 10 reports/minute per Cloudflare location. These limits are
approximate per-location controls, **not per-device or global rate limits**. Atomic
D1 CHECK constraints additionally cap accepted writes at 10,000 pings and 100
reports per UTC day globally. Batch failure rolls back every affected counter or
report. Change these SQL ceilings via a reviewed migration if growth warrants it.
Attackers can consume shared quotas or forge valid pings; figures are approximate.
No attempt is made to obtain a stable identity to prevent that.

**Open owner decision (abuse):** because the limits are shared, one client can use
up a day's report or ping quota for everyone. The usual remedy is a per-IP rate
limiting rule at Cloudflare's edge (WAF), whose counters Cloudflare holds briefly;
this Worker would still read and store no IP. It needs a sentence in the privacy
policy, so it is decided together with the Cloudflare setup.

`daily_active` sums `firstToday`. Sum `first_in_week` across an ISO Monday week and
`first_in_month` across a UTC calendar month for the corresponding activity
estimates. Client failures, reinstalls, clock changes and malicious requests can
undercount or overcount. They are not independently deduplicated unique-user counts.

## Pausing (#96)

The owner can stop either endpoint at once without touching the app:

- `USAGE_INGEST` and `REPORT_INGEST` (Worker variables, default `open`). Set one to `closed`
  in the Cloudflare dashboard or with `wrangler`, and that endpoint answers `503
  {"error":"SERVICE_PAUSED"}` before rate limiting and before reading the body; nothing is
  stored. Any value other than `open` or `closed` also closes the endpoint, with the same `SERVICE_PAUSED` answer.
- This stops collection, including from old or forged clients. To make current apps stop
  sending at all, change `service/status.json` on the website as well (#96): apps read it
  right before each ping or upload and send nothing unless the matching entry is `enabled`.

## Diagnosing delivery without collecting more data

Compare UTC daily totals and `report-counts` separately with the configured caps.
A `429 DAILY_LIMIT_REACHED` means that endpoint reached its daily budget.
A `429 RATE_LIMITED` can reflect a short burst even when the daily totals are low.
Each endpoint shares its budget across callers. Check `SERVICE_PAUSED` and the site
switch before investigating `SERVICE_UNAVAILABLE` or a transport failure with no
HTTP response. Missing submissions alone cannot distinguish those cases from
opt-out or offline use. Successful totals do not measure rejected demand.

Use existing counts and coarse response categories only. Do not log request bodies,
receipts, addresses or device identifiers. Escalate sustained capacity pressure to
the owner before changing limits, collection, retention or consent.

## Existing updates (#68 / #78)

There is **no new version-file endpoint**. #78 already consumes/generated stable
and beta manifests at the owner's static website origin. Set
`UPDATE_MANIFEST_BASE_URL` to that existing HTTPS directory when it is published.
The Worker fetches only `stable.json` and `beta.json` with a 1-hour cache hint and
a 2.5-second timeout, in parallel with the D1 write, without forwarding any user
headers or payload. Redirects are not followed (`redirect: 'manual'`; Workers does
not support `'error'`). Fields the static files gain later are ignored, as the
app's parser does. Valid files are included under `updateManifests` in the usage
response for the client's existing updater seam. Only pings from the `github`
channel fetch them: Google Play updates the Play build, so its pings get an empty
`updateManifests` and cause no fetch. When none is included, the app
runs its own update check for that day (#84), so an unconfigured relay cannot stop
automatic updates.
A failed/unconfigured/oversized source simply yields no manifest and does not
undo accepted statistics. Each file is capped at 60,000 bytes so the combined
response stays below the Android 128 KiB bound. The client independently validates
and verifies updates. No release workflow, static-file generator or website is
modified here; the owner must still complete #68's static artifact publication.

## Release download counts

Owner decision (2026-10-08): the hourly trigger reads GitHub's public download
counters for the release APKs once per UTC day. It sends one unauthenticated
`GET https://api.github.com/repos/<DOWNLOAD_COUNTS_REPO>/releases?per_page=100`
with a fixed User-Agent and no user data, and stores
`(day, release_tag, asset, downloads)` for each `.apk` attachment of a published
release in `daily_downloads`. Drafts, checksums and the manifest are skipped. Once
a day is stored it is not fetched again; a failed read (GitHub's unauthenticated
limit is shared by Cloudflare's addresses) stores nothing and the next hourly run
retries. Leave `DOWNLOAD_COUNTS_REPO` empty to turn it off.

In production the anonymous limit is usually already used up by other Cloudflare customers
(2026-10-12: every hourly read got 4xx). Give the Worker its own limit with a fine-grained
GitHub token that has read-only access to public repositories and no other permission:
`npx wrangler secret put GITHUB_TOKEN --config wrangler.local.jsonc`. The token is sent only to
`api.github.com`; rotate it when it expires. If GitHub rejects the token (401, for example after
it expires), the Worker repeats the read without it and stores the day if that succeeds. Every
run that reads GitHub still ends with the error `github_token_rejected` until the token is
replaced, even when the anonymous read stored the day, so the failing scheduled run is the sign
to rotate it.

`downloads` is GitHub's cumulative `download_count`. It counts every fetch of the
file: browser downloads, in-app updates (#68 points them at the same GitHub file),
scripts and retries. It is a trend, not a number of people. These rows hold only
public counters and are not removed by the retention job; delete them by hand if
they are ever unwanted.

## Website purchases (#120, #222, #277)

`GET /v1/buy?lang=zh-hant` redirects to a localized Stripe checkout or back to
the website with `sales=closed` or `region=unavailable`. The signed
`POST /v1/stripe/webhook` and the Stripe-backed fallback in
`GET /v1/activation?session=...` share the same Payment Link, live/test mode and
sales-region checks. Eligible purchases return one 16-character activation code.
The database stores its SHA-256 fingerprint and generation, along with Stripe's
order/payment identifiers. Migration 0005 adds the purchase and installation
records without importing the historical pre-signed codes.

Enable `ACTIVATION_INGEST=open` for fulfillment and redemption before opening
checkout with `SALES_OPEN=open`. Both default to closed. To pause sales, close
only the latter and deactivate the Payment Link in Stripe. Existing buyers can
still redeem. Activation lookup returns the current `emailStatus` without resending.
Keep the link's Checkout quantity fixed at one. See the
[license design](../../docs/LICENSES.md) and the isolated
[test configuration template](wrangler.test.example.jsonc).
The API host also serves `/.well-known/assetlinks.json` and `/activate` while sales
are closed.

### Purchase email

Apply migration 0007 in each database before deploying this version. Verify the sender
domain, leave open and click tracking off, and set `CODE_MAIL_FROM` and
`CODE_MAIL_REPLY_TO` in each configuration. Store the domain-scoped, send-only
`RESEND_API_KEY` as a separate Worker secret in each environment. Missing settings,
an absent address or a full quota skip mail without blocking activation. Keep request
and response logging disabled. Never include a recipient, message or code in diagnostics.

The first writer claims mail in the purchase insert. `waitUntil` keeps sending off
the payment response path. `sent` means provider acceptance only. A `sending` claim
expires after ten minutes. The hourly job handles up to 20 due rows sequentially
while ingestion is open. It retrieves the Checkout Session again, checks the payment,
generation and quota, then uses the same [idempotency key](https://resend.com/docs/dashboard/emails/idempotency-keys).
Keep sender settings and copy stable during the 23-hour recovery window.
The initial attempt and at most two retries share a limit of 50 active or accepted
purchases per UTC day and 1,500 per UTC month. Permanent failures need manual review.

Use `node scripts/licenses.js pending-emails` for skipped purchases (including
pre-migration rows), terminal failures and claims older than 24 hours. Verify delivery
and the buyer in the provider dashboards before manually resending. The following
commands default to local D1. Remote reads require `--remote --config <path> --database <name>`.

- `node scripts/licenses.js show --payment-intent <pi_…>` includes email attempts, the last attempt time and activation counts including valid reservations.
- `node scripts/licenses.js code --purchase <id> --code-key-file <path>` accepts `--session <id>` in place of the purchase ID. It verifies the fingerprint and prints the current code locally. Do not capture this output in logs. It never sends mail or rotates a code.

### Redemption and revocations

`POST /v1/licenses/redeem` verifies an installation's P-256 proof before reserving
one of three activations per purchase in a rolling 365-day window. An installation
retry recovers its stored license or completes an interrupted signature within
15 minutes. Expired unsigned reservations are reclaimed atomically on redemption
and pruned hourly. Only signed licenses count toward the reported usage. Revoking
an individual license frees its slot. The revoked installation key cannot
redeem again for that purchase.

`GET /v1/licenses/revocations` works while the sales switch is closed. It uses a
fixed route rate-limit key (approximately 120 requests per minute per Cloudflare
location) and caches the signed list for up to one hour in each data center.
Cache hits skip D1 and signing. The list includes revoked IDs only for purchases
and installations that had a signed license. The isolated
[signer Worker](../signer/wrangler.jsonc) signs both responses via `SIGNER` and
has no public route or preview URL. See the [Workers Cache API documentation](https://developers.cloudflare.com/workers/runtime-apis/cache/).

Use `npm run check` and `npm run check:signer` to dry-run both builds. The test
template points to [a separate signer template](../signer/wrangler.test.example.jsonc).
See [LICENSES.md](../../docs/LICENSES.md#服务端接口) for the wire formats, response
codes, secret names and owner operations. Run `node scripts/licenses.js show`
with a purchase selector to inspect activation timestamps before deciding on a
refund. Mutation commands emit SQL
for the owner to run against the intended database. Share a rotated code only
after the matching `UPDATE ... RETURNING` confirms the change.

### Regional refund review

Before enabling sales, repeat these steps in each environment, starting in test mode.

1. Apply D1 migrations through 0007 **before** deploying the updated API.
2. Grant the restricted key refund read/list access alongside refund creation and the existing Checkout, PaymentIntent and payment method reads. Keep the existing webhook subscriptions and add `refund.updated` and `refund.failed` to the signed endpoint.
3. Set the Payment Link redirect to `https://vesqen.sumirenokai.com/buy/return/?session_id={CHECKOUT_SESSION_ID}`. Use the test site origin in test mode. Verify the language redirect, fulfillment and refund events before opening sales. Either closed switch sends buyers to the sales pause page.

Run `node scripts/licenses.js pending-region-refunds` daily. For deployed D1 add
`--remote` and the explicit `--config` and `--database` for that environment.
Keep all identifiers private. The list includes every region block until its
refund reports `succeeded`. A charge notification alone cannot clear it.
A later failure puts the order back on the list. Access remains revoked.

- Match the payment and refund IDs to Stripe and check for an overlapping dispute before moving funds. For missing IDs or statuses, including old records, reconcile the payment and all refunds. Multiple refunds require manual review. Never assume a missing status means no refund was sent.
- Monitor `pending` and check the available balance. For `requires_action`, follow Stripe's instructions. If an event is missing, check webhook delivery and resend the matching signed event after fixing delivery.
- For `failed` or `canceled`, check the failure details, the returned funds and any dispute with Stripe. Contact the buyer privately to arrange an alternative if necessary. Record the resolution privately, including for rows that remain listed. Do not blindly submit another refund. The Worker does not retry a recorded failure, and reusing the idempotency key may replay the original result.


## Retention and logs

Owner-selected defaults: **reports 7 days, daily aggregates 90 UTC date buckets**.
These are `REPORT_RETENTION_DAYS` (1–30) and `AGGREGATE_RETENTION_DAYS` (1–365).
The hourly scheduled handler deletes expired reports and old counts/dimensions;
owner queries hide expired reports immediately. Physical live-table removal may
lag by up to an hour, or longer if a scheduled run fails. Lowering report retention
also removes older existing rows on the next scheduled run. Monitor scheduled
success and storage size using aggregate platform metrics, without enabling logs.

Worker logs/traces and Wrangler metrics are explicitly disabled. There are no
console calls, Logpush, tail or analytics bindings. **Cloudflare still processes
network traffic**; account-level security features and D1 Time Travel/backups have
independent behavior/retention. The owner must review those settings and explain
app retention versus platform recovery windows in the policy. Do not promise that
this code controls Cloudflare's own network/security data. Restoring a D1 backup
requires immediately rerunning retention before querying reports.

## Local verification (no account needed)

```sh
cd server/usage
npm ci --ignore-scripts
npm test
npm run check
npm run check:signer
```

When refreshing the Worker toolchain, run both `npm audit` and `npm audit --omit=dev`.
For each action in [usage.yml](../../.github/workflows/usage.yml), verify the new
release in the upstream `actions/checkout` or `actions/setup-node` repository and
resolve its tag to the commit. Update the full SHA and adjacent version comment
together, then check the read-only CI run. Both packaging commands use dry runs.

Tests cover real SQLite migrations/atomic rollback, a local Workers+D1 runtime,
strict schemas, #69 group combinations, privacy rejection, rate limits, retention,
owner-query injection rejection and static-update reuse. Report validation imports
`../../contracts/device-report/vocabulary.json`: enums, allowed text and encoding
patterns, metric IDs/value kinds/units, and error-history limits come from the app.
`sample-report.json` is accepted unchanged by both schema tests and the local Worker;
mutations outside the vocabulary, incompatible confidence and wrong units fail.
The optional `appSegment` is accepted only alongside `chainEvidence`. Its enums
come from the same vocabulary; validation checks the complete, unique condition
list, metric references (missing evidence is explicit), reasons, aggregate status
and Bluetooth second-segment shape. Older clients may omit it. A snapshot capture
failure keeps all conditions `UNKNOWN` with `MISSING` and preserves the capture
reason in `chainEvidence`. No new free-text field is accepted. This is Vesqen's
assessment of its own PCM path, separate from `route.output_declaration`; the
Worker never upgrades it to a bit-perfect claim. Deploy the updated validator
before accepting reports from clients that include this new optional field;
older server versions reject unknown fields.
There is no private metric-catalog copy or Kotlin-source parser in the server tests.
The app's `DeviceReportContractTest` checks and regenerates these shared artifacts;
review its generated output when changing the app contract. CI also runs when
`contracts/device-report/**` changes. `npm run check` uses **dry-run**, not deployment.
The test harness creates disposable local databases and never contacts remote D1.

For manual local requests, run `npx wrangler d1 migrations apply vesqen-usage --local`
then `npm run dev -- --config wrangler.jsonc --config ../signer/wrangler.jsonc`
to start both Workers together. Deployed cache and account settings require
verification on the configured custom domain.

## Owner setup and deployment (manual; no commands run by this PR)

1. Review/approve the public-document changes listed in both #70 PR descriptions,
   the regional consent policy and the limits/retention above. Connect the client
   explanation UI before enabling its endpoint. Check the quota/storage impact;
   a free plan is not a guarantee of unlimited abuse tolerance.
2. Authenticate locally with `npx wrangler login`, or supply a least-privileged
   Cloudflare token via environment/CI secret storage. Never commit credentials.
3. Create the database: `npx wrangler d1 create vesqen-usage`.
4. Copy `wrangler.jsonc` to the ignored `wrangler.local.jsonc`. Replace the zero UUID
   with the returned D1 UUID. Add `account_id: "YOUR_ACCOUNT_ID"` locally if needed;
   no real account value belongs in this repository. Choose unused numeric rate
   limit namespace IDs within your account. The checked-in IDs are placeholders.
5. In that local config set `routes` to
   `[{ "pattern": "YOUR_USAGE_SUBDOMAIN", "custom_domain": true }]` on your zone.
   Keep `workers_dev` and `preview_urls` false. Turn on **Always Use HTTPS** for the
   domain: the Worker does not reject plain HTTP itself (the app only uses HTTPS).
   Configure the existing static update directory if ready, and set
   `DOWNLOAD_COUNTS_REPO` to `Sumire-no-kai/Vesqen` to record daily APK download
   counts. Verify all
   observability/logging remains off. With the 500-value cap per dimension, a day's
   aggregates stay within a few thousand rows, well inside D1's free tier; reports
   are at most 100 a day of up to 256 KiB, kept 7 days.
6. Apply remote migrations explicitly:
   `npx wrangler d1 migrations apply vesqen-usage --remote --config wrangler.local.jsonc`.
7. Deploy the signer before the API. From `server/usage`, use
   `npx wrangler deploy --config ../signer/wrangler.local.jsonc` with a copy of the
   signer template for that environment. Keep its routes empty and keep
   `workers_dev` and preview URLs disabled. The signer can be provisioned
   before loading `LICENSE_SIGNING_KEY` and `LICENSE_KEY_ID`. Signing requests
   return 503 until both are valid. The matching signer must already exist
   before any API deployment, including statistics-only changes. Deploy the
   test signer first as well and verify that each API's `SIGNER` points to the
   signer in its own environment. See [Cloudflare service bindings](https://developers.cloudflare.com/workers/runtime-apis/bindings/service-bindings/).
8. Set up the Cloudflare WAF rate limit on the API hostname before deploying the
   public route. Cover `/v1/licenses/revocations` alongside the existing
   statistics and report paths. The Worker-side limit and cache run after the
   request enters the Worker and do not protect its invocation quota.
9. Deploy the API with `npx wrangler deploy --config wrangler.local.jsonc`.
   Verify the custom domain, TLS, D1 binding and scheduled trigger. Perform a
   synthetic ping/report acceptance test, expiry test and endpoint/limit checks.
   Before opening sales, back up the environment's `CODE_KEY` securely. Keep
   that exact key on every redeploy after the first code is generated. A
   replacement key cannot regenerate stored purchases' activation codes for the
   success page or recovery.
10. Configure the Android build's `vesqen.usageEndpoint` to
   `https://YOUR_USAGE_SUBDOMAIN/v1/usage`: for GitHub releases, set the repository
   variable `VESQEN_USAGE_ENDPOINT` (Settings → Secrets and variables → Actions →
   Variables), which the release workflow passes to Gradle. A future #69 uploader posts its exact
   previewed bytes to `/v1/reports`. No client secret or new public identifier is
   needed or useful for an open-source anonymous endpoint.

## Owner-only queries

These use Wrangler/D1 account authentication; there is no public admin endpoint.
They default to local storage. Add `--remote --config=wrangler.local.jsonc` only
when intentionally querying the owner's live database.

```sh
npm run query -- daily 2026-10-04
npm run query -- weekly 2026-09-28        # an ISO week, given by its Monday
npm run query -- monthly 2026-10
npm run query -- downloads                 # daily APK counters and the change since the previous day
npm run query -- report-counts
npm run query -- reports
npm run query -- report 12345678-1234-1234-1234-123456789abc
npm run query -- delete-report 12345678-1234-1234-1234-123456789abc
```

`weekly` and `monthly` add up `first_in_week` / `first_in_month`, the estimates of
weekly and monthly active installs. `delete-report` removes one report before its
expiry, for example on a user's request. Use `--database=NAME` when the D1 database
is not named `vesqen-usage`.

`reports` lists up to 50 unexpired receipts without documents; `report UUID` reads
one unexpired document. Treat opted-in filenames/report text as private: do not
paste query output into issues, public logs or analytics tools. The script validates
all SQL-interpolated values and returns JSON, not rendered HTML.
