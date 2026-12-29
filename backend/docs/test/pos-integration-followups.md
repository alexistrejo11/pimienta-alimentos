# POS integration test follow-ups

## 2026-09-08 — B6 incidents & reports

- Waste / shift-close reports project from ACCEPTED `pos_sync_events` ledger rows (JSONB payload). Dedicated fact tables for waste/cancellations/shift closes are still out of B6; richer report columns will need those tables later.
- Product report aggregation loads all matching groups then pages in memory (cafeteria-scale). Revisit if HQ volume grows.
- Incident list `openOnly` Boolean JPQL filter is intentional; confirm index usage when open incidents grow large.
- Method-security denials (`AuthorizationDeniedException` from `@PreAuthorize`) now map to **403** `FORBIDDEN` in `GlobalExceptionHandler` (previously fell through to 500).

No extra follow-ups blocking B6 merge from this pass.

## 2026-09-10 — Public Android APK release endpoint

- `GET /api/v1/pos/releases/android/latest` is public (`permitAll`). Anyone who can hit the API can obtain a time-limited pre-signed APK URL once CI has published the manifest. Acceptable for internal staff distribution via the marketing home; revisit if the APK must stay staff-JWT only.
- Until the first POS CI publish, the endpoint returns `404` / `POS_APK_NOT_FOUND`; the landing CTA shows a soft error rather than a hard failure of the page.

No extra follow-ups blocking this pass.

## 2026-09-11 — Role hardening (operators)

- `GET /api/v1/pos/admin/operators` now filters by HQ for MANAGER (`enforceHeadquarterFilter` + paged `findByHeadquarterId`). Optional `headquarterId` query for ADMIN.
- `CreatePosOperatorRequest.headquarterIds` is `@NotEmpty` (400 `VALIDATION_FAILED` when missing/empty).
- `requireOperatorAccess` denies MANAGER when operator HQs do not contain the manager HQ (previously always allowed).

No extra follow-ups from this pass.

## 2026-09-15 — Sales/cortes sync visibility

- Android now enqueues `SyncWorker` after sale, shift, sangría, and cash-count facts; one-time unique work uses `REPLACE` so drains are not stuck behind `KEEP`.
- Shift materialization failures return per-event `REJECTED` (HTTP 200 batch) instead of aborting the whole ingest with `MALFORMED_PAYLOAD` 400.
- Ventas report includes `REQUIRES_REVIEW` sales and exposes `syncStatus`; product/summary reports remain ACCEPTED-only.
- Web Cortes reads `GET /pos/admin/shifts` with `status=CLOSED` and local-day `closedAt` filters instead of raw ledger JSON.
- POS Mermas web route removed; HQ scrap remains at `/app/inventario/mermas`. Tablet `WASTE_RECORDED` is still ledger-only on the backend.

No extra follow-ups blocking this pass.

## 2026-09-16 — Admin shift list on PostgreSQL

- `GET /pos/admin/shifts?status=OPEN` 500’d with `could not determine data type of parameter $7`. JPQL still bound unused `Instant` filters (`openedFrom`/`closedFrom`) as untyped nulls. Criteria now adds date predicates only when those values are present. H2 ITs did not catch it.

No extra follow-ups blocking this pass.

## 2026-09-17 — Device catalog create

- `POST /api/v1/pos/sync/products` uses device JWT and HQ from the token. Staff JWT is 403 (`SCOPE_pos:sync` only).
- `createdByOperatorId` is validated when present but not persisted on `headquarter_items` (no column). Audit is request-time only.
- Empty barcode is omitted from JSON (`NON_NULL`) rather than returned as `null`.

No extra follow-ups from this pass.

## 2026-09-21 — Open amount without PIN

- Ingest of `OPEN_AMOUNT` no longer requires `authorizedByOperatorId` / `authorizedAt`. Sales still land in `REQUIRES_REVIEW` with `OPEN_PRODUCT`.
- `OPEN_PRODUCT_AUTHORIZATION_INVALID` remains mapped for historic incidents but is no longer emitted.

No extra follow-ups from this pass.

## 2026-09-23 — Sales accepted without review

- `SALE_CONFIRMED` is stored as `ACCEPTED` with no sync incident. Open amount, pending catalog, price mismatch, and negative stock no longer open a review queue.
- A `saleId` already stored under another `eventId` is `REJECTED` and does not overwrite the sale. No incident is created.
- `V20` marks existing `REQUIRES_REVIEW` events `ACCEPTED` and closes open incidents so those tickets enter ACCEPTED-only reports. Sale lines and prices are unchanged.
- The admin accept API remains in the backend. The web no longer lists or accepts incidents.
- Linking a later catalog barcode back onto `PENDING_CATALOG` lines is not implemented in this pass.

## 2026-09-23 — Stockless / sales-only HQ mode

- `headquarter_pos_settings.stockless` defaults to `false`. When true, POS sale/cancel ingest skips `PosSaleInventoryUseCases`; web ledger movements are unchanged.
- Turning the flag off does not backfill missed POS deductions.
- Bootstrap/changes `policies.stockless` is the tablet source of truth for skipping local `inventory_movement` rows.

No extra follow-ups from this pass.

## 2026-09-23 — Device product rename and offer

No extra follow-ups from this pass. Name and offer are separate device PUTs so a tablet can skip the side that did not change. Staff item and catalog PUTs stay closed to the device JWT.

## 2026-09-28 — Re-enroll an already authorized device

- A fresh enrollment code re-issues tokens for the same `devicePublicId` while the device is still `AUTHORIZED`. The previous refresh is removed. The previous access JWT stays valid until its TTL (15 min); there is no access-token denylist.
- `POS_DEVICE_ALREADY_ENROLLED` is no longer thrown by enroll. The code and exception remain for older clients.
- A code for another headquarter returns 409 `POS_ENROLLMENT_HEADQUARTER_MISMATCH` and does not rotate the current refresh.
- Revoke still re-authorizes with a new code and still assigns the next visible code. An authorized re-enroll keeps the existing visible code.

No extra follow-ups from this pass.

## 2026-10-02 — Product name and barcode in POS changes

A name or barcode save publishes one catalog upsert per sede that sells the product. Description-only saves do not. Tablets already apply `data.name` and `data.barcode` on product upsert, so no APK change is required.

No extra follow-ups from this pass.

## 2026-10-17 — Sale discount trace and cost delta

- `V23` backfills `discount_mode` as `FULL_COURTESY` or `TARGET_AMOUNT`. Historical at-cost tickets cannot be distinguished from a custom amount, because older payloads had no mode.
- `discountedOnly` is on `GET /pos/admin/reports/sales` only. The product report still receives the flag as false from that controller.
- A reorder-point save with the same `costPrice` does not publish a catalog change. Cost edits do, for every sede that sells the linked product.
- Flyway is off under the `test` profile, so the JSON backfill is not exercised by H2. Ingest of an old payload (no `discount` object, discount equals gross) covers the inference the migration encodes.
- `discount_authorized_by_role` was removed from `V23` before that migration shipped. The authorizer column is `discount_authorized_by_operator_id` only.

No extra follow-ups from this pass.

## 2026-12-25 — Public Desktop Linux release endpoint

- `GET /api/v1/pos/releases/desktop/linux/latest` is public (`permitAll`), same trust model as the Android APK endpoint. Anyone who can hit the API can obtain a time-limited pre-signed `.deb` URL once CI has published `desktop/linux/current.json`.
- `GET /api/v1/pos/releases/desktop/linux/installer` is also public and returns a pre-signed zip URL for first install (`.deb` + `install.sh` + `README.md`). In-app updates keep using `/latest`.
- Until the first Desktop CI publish, both endpoints return `404` / `POS_DESKTOP_LINUX_NOT_FOUND`.
- Defaults `desktop/linux/latest.deb`, `desktop/linux/latest.zip`, and `desktop/linux/current.json` mean production can serve the package without new host env vars; override with `AWS_S3_POS_DESKTOP_LINUX_KEY` / `AWS_S3_POS_DESKTOP_LINUX_INSTALLER_KEY` / `AWS_S3_POS_DESKTOP_LINUX_MANIFEST_KEY` if the keys ever move.
- If an older `current.json` has no `installerS3Key`, the installer endpoint falls back to `desktop/linux/latest.zip`. That alias exists only after a publish that includes the zip.

No extra follow-ups from this pass.

## 2026-10-29 — Live site on changes and device rename

- `GET /pos/sync/changes` always includes `site`. It is not a change-log operation, so a headquarter rename already stored is visible on the next delta without a backfill row. Older POS builds that ignore unknown JSON keys keep syncing.
- `PATCH /pos/devices/me` updates only the authenticated device. Tokens, `visibleCode`, and site stay put. Blank or whitespace-only names, and names longer than 40 characters, return 400 `VALIDATION_FAILED` and do not persist. A revoked device returns 403 `POS_DEVICE_REVOKED`.

No extra follow-ups from this pass.

## 2026-12-28 — Device catalog writes are offer-only

- `POST /api/v1/pos/sync/products` and `PUT /api/v1/pos/sync/products/{itemId}` were removed and now return 404. Older POS builds fail when they try to create or rename a product, so update registers together with this backend.
- `PUT /api/v1/pos/sync/products/{itemId}/offer` only updates an existing offer. It no longer links an inventory item: `CONTROLLED` on a product that does not track stock returns 409 `PRODUCT_STOCK_REQUIRED`.
- A concurrent retirement and device edit rely on the existing `@Version` of `headquarter_items`; the losing write gets 409.
