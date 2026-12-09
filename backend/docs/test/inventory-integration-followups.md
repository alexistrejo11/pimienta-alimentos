# Inventory integration follow-ups

## 2026-09-14 — HQ inventory boundary refactor

- **Count sessions at warehouse locations:** Sessions scoped by `storage_locations.headquarter_id`; warehouse rows with `headquarter_id IS NULL` remain ADMIN-only via `requireOwnedLocation`. Managers counting non-HQ warehouse stock is not supported until warehouse ownership is modeled per HQ.
- **POS operator inventory writes:** `POST /inventory/transactions/sale` is now ADMIN/MANAGER only; cafeteria stock reduction should flow through device `SALE_CONFIRMED` only.
- **Tablet waste/restock:** `WASTE_RECORDED` / `RESTOCK_RECORDED` are ledger-only after Phase 2; HQ scrap uses `POST /inventory/transactions/scrap`.

No extra follow-ups from RBAC/count-session test pass beyond the items above.

## 2026-09-20 — Item PUT catalogRole

- **Omitted `catalogRole` on PUT:** `Item.setCatalogRole(null)` stores `INVENTORY_ONLY`. A client that omits the field on update will reset a `POS_SELLABLE` item. The web form always sends the field; consider `@NotNull` on `ItemUpdateRequest.catalogRole` if other clients should be forced to send it.

No extra follow-ups from this pass beyond the item above.

## 2026-09-20 — Inventory dashboard KPIs

- **Low-stock vs row lists:** `GET /inventory/dashboard` groups by item (suma de ubicaciones), igual que el resumen global. `GET /inventory/stock/low-stock` sigue siendo por fila de ubicación; los conteos pueden no coincidir 1:1.

No extra follow-ups from this pass beyond the item above.

## 2026-09-23 — Item master delete is admin-only

No extra follow-ups from this pass. `DELETE /inventory/items/{id}` is global catalog data and is now `ADMIN` only; other inventory deletes stay available to managers.

## 2026-12-06 — Movement search by headquarterId

- Added assertions that `GET /inventory/movements?headquarterId={id}` returns only movements whose destination location belongs to that HQ.
- Added Director (no assignments) smoke for the same filter via full-catalog HQ access.

No extra follow-ups from this pass.
