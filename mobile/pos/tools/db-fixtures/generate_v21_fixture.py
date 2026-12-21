#!/usr/bin/env python3
"""Builds the anonymized Room v21 fixture used by the POS schema and data safety tests.

The DDL comes only from the committed Room export (app/schemas/.../21.json), so the file has exactly
the tables, columns, indices and room_master_table hash that a fresh v21 install creates.
Every row is fictitious: no real people, sites, devices, prices or sales.

Usage (from mobile/pos):  python3 tools/db-fixtures/generate_v21_fixture.py
Output:                   app/src/androidTest/assets/fixtures/pos-v21-fixture.db

The script refuses to run if 21.json no longer carries the v21 baseline identity hash: the fixture
is a frozen snapshot of the schema shipped to tablets, not something to regenerate after a change.
"""
import json
import pathlib
import sqlite3
import sys

POS_ROOT = pathlib.Path(__file__).resolve().parents[2]
SCHEMA = POS_ROOT / "app/schemas/io.github.alexistrejo.pimienta.pos.data.local.PosDatabase/21.json"
OUTPUT = POS_ROOT / "app/src/androidTest/assets/fixtures/pos-v21-fixture.db"
BASELINE_VERSION = 21
BASELINE_IDENTITY_HASH = "1c12ae8839f6149404b63720eed89235"

# Fixed clock: closed shift on 2026-01-01 (UTC), open shift on 2026-01-02. No wall-clock reads.
DAY_1 = 1_767_225_600_000
DAY_2 = DAY_1 + 86_400_000
MIN = 60_000

SITE = "site-fx-0001"
DEVICE = "device-fx-0001"
VISIBLE = "FX01"
CLOSED_SHIFT = "c105ed00-0000-4000-8000-000000000001"
OPEN_SHIFT = "0be70000-0000-4000-8000-000000000002"
MANAGER = "user-fx-manager"
CASHIER = "user-fx-cashier"
ADMIN = "user-fx-admin"
# Not a real Argon2/SHA hash: fixture users are never meant to log in.
FAKE_PIN_HASH = "fixture-not-a-real-pin-hash"


def folio(shift_id, number):
    return f"{VISIBLE}-{shift_id[:4].upper()}-{number:04d}"


def event(seq, type_, aggregate, status, shift, at, payload, attempts=0, next_at=0, error=None, result=None):
    return dict(
        id=f"evt-fx-{seq:04d}", sequence=seq, type=type_, aggregateId=aggregate, status=status,
        createdAtEpochMillis=at, schemaVersion=1, deviceId=DEVICE, siteId=SITE, shiftId=shift,
        occurredAtEpochMillis=at, payloadJson=json.dumps(payload, sort_keys=True, separators=(",", ":")),
        attemptCount=attempts, nextAttemptAtEpochMillis=next_at, lastError=error, resultStatus=result, incidentId=None,
    )


def print_job(id_, document, status, at, document_type="SALE", duplicate=0, attempts=0, last_attempt=None, error=None):
    return dict(
        id=id_, saleId=document, status=status, duplicate=duplicate, createdAtEpochMillis=at,
        documentType=document_type, templateVersion=1, attemptCount=attempts,
        lastAttemptAtEpochMillis=last_attempt, lastError=error,
    )


def line(id_, sale, product, name, category, qty, unit, line_type="CATALOG", policy="UNLIMITED", cost=None, barcode=None):
    return dict(
        id=id_, saleId=sale, productId=product, productName=name, categoryName=category, quantity=qty,
        unitPriceCentavos=unit, subtotalCentavos=qty * unit, stockPolicy=policy, lineType=line_type,
        sourceBarcode=barcode, authorizedByOperatorId=None, authorizedAtEpochMillis=None, unitCostCentavos=cost,
    )


def rows():
    """Fictitious data: one closed shift fully synced, one open shift with pending sync and print work."""
    t1 = DAY_2 + 8 * 60 * MIN  # open shift starts 08:00
    t0 = DAY_1 + 8 * 60 * MIN  # closed shift starts 08:00
    sale1, sale2 = "sale-fx-0001", "sale-fx-0002"
    sale_a, sale_b, sale_c = "sale-fx-0003", "sale-fx-0004", "sale-fx-0005"
    withdrawal = "withdrawal-fx-0001"
    close = "shift-close-fx-0001"
    return {
        "site": [dict(id=SITE, name="Sede Ficticia Norte", address="Calle Ejemplo 123, Ciudad Demo", currency="MXN")],
        "device": [dict(id=DEVICE, name="Caja Fixture", visibleCode=VISIBLE, nextEventSequence=11, siteId=SITE,
                        status="ACTIVE", minAppVersion=None, schemaVersionsJson=None)],
        "local_user": [
            dict(id=MANAGER, displayName="Gerente Ficticio", role="MANAGER", pinHash=FAKE_PIN_HASH, active=1),
            dict(id=CASHIER, displayName="Cajero Ficticio", role="CASHIER", pinHash=FAKE_PIN_HASH, active=1),
            dict(id=ADMIN, displayName="Admin Ficticio", role="ADMIN", pinHash=FAKE_PIN_HASH, active=0),
        ],
        "catalog_category": [
            dict(siteId=SITE, name="Bebidas", active=1),
            dict(siteId=SITE, name="Snacks", active=1),
            dict(siteId=SITE, name="Comida", active=0),
        ],
        "product": [
            dict(id="prod-fx-agua", sku="FX-AGUA", barcode="0000000000017", name="Agua Demo 600ml", saleCategory="Bebidas",
                 unit="PZA", price="15.00", cost="6.00", available=1, stock="0", stockMin="0", stockPolicy="UNLIMITED",
                 negativeStockLimit=None, centralStock="0"),
            dict(id="prod-fx-galleta", sku="FX-GALL", barcode="0000000000024", name="Galletas Demo", saleCategory="Snacks",
                 unit="PZA", price="12.50", cost="7.25", available=1, stock="18", stockMin="5", stockPolicy="CONTROLLED",
                 negativeStockLimit=2, centralStock="20"),
            dict(id="prod-fx-torta", sku="FX-TORT", barcode=None, name="Torta Demo", saleCategory="Comida",
                 unit="PZA", price="45.00", cost="20.00", available=0, stock="0", stockMin="0", stockPolicy="UNLIMITED",
                 negativeStockLimit=None, centralStock="0"),
        ],
        "bootstrap_snapshot": [dict(snapshotId="snapshot-fx-0001", schemaVersion=1, appliedAtEpochMillis=DAY_1)],
        "pos_policy": [dict(id=1, siteId=SITE, allowNegativeStock=1, allowOpenProducts=1, defaultNegativeStockLimit=2,
                            staleCatalogWarnHours=24, staleCatalogBlockHours=72,
                            openAmountCategoriesJson='["Comida"]', stockless=0,
                            highSaleWarningCentavos=100_000, highChangeWarningCentavos=50_000)],
        "sync_state": [dict(id=1, baseUrl="https://pos.example.invalid/", changesCursor="cursor-fx-0001",
                            bootstrapSnapshotId="snapshot-fx-0001", lastSuccessfulAtEpochMillis=t1 + 30 * MIN,
                            lastError=None, status="ONLINE")],
        "shift": [
            dict(id=CLOSED_SHIFT, deviceId=DEVICE, siteId=SITE, cashierId=CASHIER, openingCashCentavos=50_000,
                 openedAtEpochMillis=t0, status="CLOSED", nextFolioNumber=3),
            dict(id=OPEN_SHIFT, deviceId=DEVICE, siteId=SITE, cashierId=CASHIER, openingCashCentavos=80_000,
                 openedAtEpochMillis=t1, status="OPEN", nextFolioNumber=4),
        ],
        "sale": [
            # Closed shift: one cash sale and one external card sale.
            dict(id=sale1, folio=folio(CLOSED_SHIFT, 1), shiftId=CLOSED_SHIFT, cashierId=CASHIER, grossCentavos=3_000,
                 discountCentavos=0, totalCentavos=3_000, paymentMethod="CASH", tenderedCentavos=5_000,
                 changeCentavos=2_000, confirmedAtEpochMillis=t0 + 10 * MIN, status="CONFIRMED"),
            dict(id=sale2, folio=folio(CLOSED_SHIFT, 2), shiftId=CLOSED_SHIFT, cashierId=CASHIER, grossCentavos=2_500,
                 discountCentavos=0, totalCentavos=2_500, paymentMethod="EXTERNAL_CARD_MP", tenderedCentavos=2_500,
                 changeCentavos=0, confirmedAtEpochMillis=t0 + 20 * MIN, status="CONFIRMED"),
            # Open shift: discounted cash sale with an open-amount line, a courtesy, and a cancelled cash sale.
            dict(id=sale_a, folio=folio(OPEN_SHIFT, 1), shiftId=OPEN_SHIFT, cashierId=CASHIER, grossCentavos=7_000,
                 discountCentavos=500, totalCentavos=6_500, paymentMethod="CASH", tenderedCentavos=10_000,
                 changeCentavos=3_500, confirmedAtEpochMillis=t1 + 10 * MIN, status="CONFIRMED"),
            dict(id=sale_b, folio=folio(OPEN_SHIFT, 2), shiftId=OPEN_SHIFT, cashierId=CASHIER, grossCentavos=1_250,
                 discountCentavos=0, totalCentavos=0, paymentMethod="CORTESIA", tenderedCentavos=0,
                 changeCentavos=0, confirmedAtEpochMillis=t1 + 20 * MIN, status="CONFIRMED"),
            dict(id=sale_c, folio=folio(OPEN_SHIFT, 3), shiftId=OPEN_SHIFT, cashierId=CASHIER, grossCentavos=1_500,
                 discountCentavos=0, totalCentavos=1_500, paymentMethod="CASH", tenderedCentavos=2_000,
                 changeCentavos=500, confirmedAtEpochMillis=t1 + 30 * MIN, status="CANCELLED"),
        ],
        "sale_line": [
            line("line-fx-0001", sale1, "prod-fx-agua", "Agua Demo 600ml", "Bebidas", 2, 1_500, cost=600, barcode="0000000000017"),
            line("line-fx-0002", sale2, "prod-fx-galleta", "Galletas Demo", "Snacks", 2, 1_250, policy="CONTROLLED", cost=725),
            line("line-fx-0003", sale_a, "prod-fx-agua", "Agua Demo 600ml", "Bebidas", 2, 1_500, cost=600),
            line("line-fx-0004", sale_a, None, "Comida", "Comida", 1, 4_000, line_type="OPEN_AMOUNT"),
            line("line-fx-0005", sale_b, "prod-fx-galleta", "Galletas Demo", "Snacks", 1, 1_250, policy="CONTROLLED", cost=725),
            line("line-fx-0006", sale_c, "prod-fx-agua", "Agua Demo 600ml", "Bebidas", 1, 1_500, cost=600),
        ],
        "payment": [
            dict(id="payment-fx-0001", saleId=sale1, method="CASH", amountCentavos=3_000),
            dict(id="payment-fx-0002", saleId=sale2, method="EXTERNAL_CARD_MP", amountCentavos=2_500),
            dict(id="payment-fx-0003", saleId=sale_a, method="CASH", amountCentavos=6_500),
            dict(id="payment-fx-0004", saleId=sale_b, method="CORTESIA", amountCentavos=0),
            dict(id="payment-fx-0005", saleId=sale_c, method="CASH", amountCentavos=1_500),
        ],
        "sale_discount": [dict(id="discount-fx-0001", saleId=sale_a, amountCentavos=500, reason="Descuento de prueba",
                               authorizedByUserId=MANAGER, authorizedByRole="MANAGER",
                               authorizedAtEpochMillis=t1 + 9 * MIN, mode=None)],
        "sale_cancellation": [dict(id="cancel-fx-0001", saleId=sale_c, shiftId=OPEN_SHIFT, reason="Cancelación de prueba",
                                   authorizedByUserId=MANAGER, authorizedByRole="MANAGER", createdAtEpochMillis=t1 + 35 * MIN)],
        "cash_withdrawal": [dict(id=withdrawal, folio=f"SG-{VISIBLE}-{OPEN_SHIFT[:4].upper()}-0010", shiftId=OPEN_SHIFT,
                                 cashierId=CASHIER, amountCentavos=20_000, reason="Sangría de prueba",
                                 authorizedByUserId=MANAGER, authorizedByRole="MANAGER", createdAtEpochMillis=t1 + 40 * MIN)],
        "inventory_movement": [
            dict(id="movement-fx-0001", saleId=sale2, productId="prod-fx-galleta", quantityDelta=-2,
                 createdAtEpochMillis=t0 + 20 * MIN, movementType="SALE", syncEventId="evt-fx-0003"),
            dict(id="movement-fx-0002", saleId=sale_b, productId="prod-fx-galleta", quantityDelta=-1,
                 createdAtEpochMillis=t1 + 20 * MIN, movementType="SALE", syncEventId="evt-fx-0007"),
        ],
        "cash_count_attempt": [dict(id="count-fx-0001", shiftId=CLOSED_SHIFT, cashierId=CASHIER, totalCentavos=53_000,
                                    denominations="total=53000", status="APPROVED", note=None,
                                    createdAtEpochMillis=t0 + 9 * 60 * MIN)],
        "shift_close": [dict(id=close, shiftId=CLOSED_SHIFT, expectedCashCentavos=53_000, countedCashCentavos=53_000,
                             differenceCentavos=0, approvedByUserId=MANAGER, approvedAtEpochMillis=t0 + 9 * 60 * MIN + 5 * MIN)],
        "outbox_event": [
            event(1, "SHIFT_OPENED", CLOSED_SHIFT, "SYNCED", CLOSED_SHIFT, t0, {"shiftId": CLOSED_SHIFT}, result="ACCEPTED"),
            event(2, "SALE_CONFIRMED", sale1, "SYNCED", CLOSED_SHIFT, t0 + 10 * MIN, {"saleId": sale1}, result="ACCEPTED"),
            event(3, "SALE_CONFIRMED", sale2, "SYNCED", CLOSED_SHIFT, t0 + 20 * MIN, {"saleId": sale2}, result="ACCEPTED"),
            event(4, "SHIFT_CLOSED", close, "SYNCED", CLOSED_SHIFT, t0 + 9 * 60 * MIN + 5 * MIN, {"shiftId": CLOSED_SHIFT}, result="ACCEPTED"),
            event(5, "SHIFT_OPENED", OPEN_SHIFT, "SYNCED", OPEN_SHIFT, t1, {"shiftId": OPEN_SHIFT}, result="ACCEPTED"),
            event(6, "SALE_CONFIRMED", sale_a, "PENDING", OPEN_SHIFT, t1 + 10 * MIN, {"saleId": sale_a}),
            event(7, "SALE_CONFIRMED", sale_b, "PENDING", OPEN_SHIFT, t1 + 20 * MIN, {"saleId": sale_b}),
            event(8, "SALE_CONFIRMED", sale_c, "SYNCED", OPEN_SHIFT, t1 + 30 * MIN, {"saleId": sale_c}, result="ACCEPTED"),
            event(9, "SALE_CANCELLED", sale_c, "PENDING", OPEN_SHIFT, t1 + 35 * MIN, {"saleId": sale_c}),
            event(10, "CASH_WITHDRAWAL_RECORDED", withdrawal, "FAILED_RETRYABLE", OPEN_SHIFT, t1 + 40 * MIN,
                  {"withdrawalId": withdrawal}, attempts=2, next_at=t1 + 50 * MIN, error="HTTP 503"),
        ],
        "print_job": [
            print_job("print-fx-0001", sale1, "PRINTED", t0 + 10 * MIN, attempts=1, last_attempt=t0 + 10 * MIN),
            print_job("print-fx-0002", sale2, "PRINTED", t0 + 20 * MIN, attempts=1, last_attempt=t0 + 20 * MIN),
            print_job("print-fx-0003", close, "PRINTED", t0 + 9 * 60 * MIN + 5 * MIN, document_type="SHIFT_CLOSE",
                      attempts=1, last_attempt=t0 + 9 * 60 * MIN + 5 * MIN),
            print_job("print-fx-0004", sale_a, "FAILED", t1 + 10 * MIN, attempts=1, last_attempt=t1 + 10 * MIN, error="NO_PRINTER"),
            print_job("print-fx-0005", sale_b, "PENDING", t1 + 20 * MIN),
            print_job("print-fx-0006", sale_a, "PENDING", t1 + 25 * MIN, duplicate=1),
        ],
        "telemetry_event": [dict(id="telemetry-fx-0001", schemaVersion=1, eventType="PRINT_FAILED", level="WARN",
                                 message="Impresora no disponible (fixture)", stack=None,
                                 occurredAtEpochMillis=t1 + 10 * MIN, createdAtEpochMillis=t1 + 10 * MIN,
                                 traceId="trace-fx-0001")],
    }


def main():
    bundle = json.loads(SCHEMA.read_text(encoding="utf-8"))["database"]
    if bundle["version"] != BASELINE_VERSION or bundle["identityHash"] != BASELINE_IDENTITY_HASH:
        sys.exit(
            f"21.json is version {bundle['version']} / hash {bundle['identityHash']}; expected "
            f"{BASELINE_VERSION} / {BASELINE_IDENTITY_HASH}. The v21 fixture must not follow schema changes."
        )

    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    OUTPUT.unlink(missing_ok=True)
    db = sqlite3.connect(OUTPUT)
    try:
        db.execute("PRAGMA journal_mode=DELETE")
        tables = {}
        for entity in bundle["entities"]:
            name = entity["tableName"]
            tables[name] = {field["columnName"] for field in entity["fields"]}
            db.execute(entity["createSql"].replace("${TABLE_NAME}", name))
            for index in entity.get("indices", []):
                db.execute(index["createSql"].replace("${TABLE_NAME}", name))
        for query in bundle["setupQueries"]:
            db.execute(query)

        data = rows()
        unknown = set(data) - set(tables)
        if unknown:
            sys.exit(f"Fixture rows reference tables missing from 21.json: {sorted(unknown)}")
        for table, records in data.items():
            for record in records:
                extra = set(record) - tables[table]
                if extra:
                    sys.exit(f"{table} has no columns {sorted(extra)} in 21.json")
                columns = sorted(record)
                db.execute(
                    f"INSERT INTO `{table}` ({', '.join(f'`{c}`' for c in columns)}) VALUES ({', '.join('?' for _ in columns)})",
                    [record[c] for c in columns],
                )
        db.execute(f"PRAGMA user_version = {BASELINE_VERSION}")
        db.commit()
        db.execute("VACUUM")
    finally:
        db.close()
    print(f"Wrote {OUTPUT.relative_to(POS_ROOT)}")


if __name__ == "__main__":
    main()
