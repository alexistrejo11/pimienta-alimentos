-- Local UI check: seed today's POS sales of different kinds for Ventas POS.
-- HQ 1 = DGB Heroico Colegio Militar. Safe to re-run: uses fixed seed UUIDs.

BEGIN;

INSERT INTO pos_devices (
  id, headquarter_id, visible_code, device_name, app_version, status, min_app_version,
  last_device_sequence, created_at, updated_at, version
)
VALUES (
  'aaaaaaaa-bbbb-4ccc-8aaa-000000000001',
  1,
  'CAJA-DEMO',
  'Caja demo UI',
  '1.0.0',
  'AUTHORIZED',
  '1.0.0',
  0,
  NOW(),
  NOW(),
  1
)
ON CONFLICT (id) DO UPDATE
SET status = EXCLUDED.status,
    deleted_at = NULL,
    updated_at = NOW();

INSERT INTO pos_sync_events (
  event_id, event_type, schema_version, device_id, headquarter_id, device_sequence,
  aggregate_id, shift_id, occurred_at, payload, status, server_received_at,
  created_at, updated_at, version
)
VALUES (
  'aaaaaaaa-bbbb-4ccc-8eee-000000000001',
  'SHIFT_OPENED',
  1,
  'aaaaaaaa-bbbb-4ccc-8aaa-000000000001',
  1,
  1,
  'aaaaaaaa-bbbb-4ccc-8bbb-000000000001',
  'aaaaaaaa-bbbb-4ccc-8bbb-000000000001',
  date_trunc('day', NOW()) + TIME '07:55',
  '{"shiftId":"aaaaaaaa-bbbb-4ccc-8bbb-000000000001","openingCashCentavos":50000}'::jsonb,
  'ACCEPTED',
  NOW(),
  NOW(),
  NOW(),
  1
)
ON CONFLICT (event_id) DO NOTHING;

INSERT INTO pos_shifts (
  shift_id, headquarter_id, device_id, cashier_operator_id, opening_cash_centavos,
  opened_at, closed_at, status, opened_event_id, created_at, updated_at, version
)
VALUES (
  'aaaaaaaa-bbbb-4ccc-8bbb-000000000001',
  1,
  'aaaaaaaa-bbbb-4ccc-8aaa-000000000001',
  1,
  50000,
  date_trunc('day', NOW()) + TIME '07:55',
  NULL,
  'OPEN',
  'aaaaaaaa-bbbb-4ccc-8eee-000000000001',
  NOW(),
  NOW(),
  1
)
ON CONFLICT (shift_id) DO UPDATE
SET status = 'OPEN',
    closed_at = NULL,
    closed_event_id = NULL,
    updated_at = NOW();

CREATE TEMP TABLE seed_sales (
  seq            INT PRIMARY KEY,
  sale_uuid      UUID NOT NULL,
  event_uuid     UUID NOT NULL,
  folio          TEXT NOT NULL,
  cashier_id     BIGINT NOT NULL,
  hour_offset    INT NOT NULL,
  minute_offset  INT NOT NULL,
  gross          BIGINT NOT NULL,
  discount       BIGINT NOT NULL,
  total          BIGINT NOT NULL,
  discount_mode  TEXT,
  discount_reason TEXT,
  authorizer_id  BIGINT,
  payment_method TEXT NOT NULL
) ON COMMIT DROP;

INSERT INTO seed_sales VALUES
  (2,  'aaaaaaaa-bbbb-4ccc-8ddd-000000000002', 'aaaaaaaa-bbbb-4ccc-8eee-000000000002', 'DGB-2801', 1, 8,  5,  4000, 0, 4000, NULL, NULL, NULL, 'CASH'),
  (3,  'aaaaaaaa-bbbb-4ccc-8ddd-000000000003', 'aaaaaaaa-bbbb-4ccc-8eee-000000000003', 'DGB-2802', 2, 8, 18,  6500, 0, 6500, NULL, NULL, NULL, 'CASH'),
  (4,  'aaaaaaaa-bbbb-4ccc-8ddd-000000000004', 'aaaaaaaa-bbbb-4ccc-8eee-000000000004', 'DGB-2803', 1, 8, 42,  9000, 0, 9000, NULL, NULL, NULL, 'EXTERNAL_CARD_MP'),
  (5,  'aaaaaaaa-bbbb-4ccc-8ddd-000000000005', 'aaaaaaaa-bbbb-4ccc-8eee-000000000005', 'DGB-2804', 3, 9, 10,  2500, 0, 2500, NULL, NULL, NULL, 'CASH'),
  (6,  'aaaaaaaa-bbbb-4ccc-8ddd-000000000006', 'aaaaaaaa-bbbb-4ccc-8eee-000000000006', 'DGB-2805', 2, 9, 25, 10000, 0,10000, NULL, NULL, NULL, 'CASH'),
  (7,  'aaaaaaaa-bbbb-4ccc-8ddd-000000000007', 'aaaaaaaa-bbbb-4ccc-8eee-000000000007', 'DGB-2806', 1, 9, 40,  4500, 0, 4500, NULL, NULL, NULL, 'EXTERNAL_CARD_MP'),
  (8,  'aaaaaaaa-bbbb-4ccc-8ddd-000000000008', 'aaaaaaaa-bbbb-4ccc-8eee-000000000008', 'DGB-2807', 3,10,  5,  8000, 0, 8000, NULL, NULL, NULL, 'CASH'),
  (9,  'aaaaaaaa-bbbb-4ccc-8ddd-000000000009', 'aaaaaaaa-bbbb-4ccc-8eee-000000000009', 'DGB-2808', 1,10, 22,  3500, 0, 3500, NULL, NULL, NULL, 'CASH'),
  (10, 'aaaaaaaa-bbbb-4ccc-8ddd-000000000010', 'aaaaaaaa-bbbb-4ccc-8eee-000000000010', 'DGB-2809', 2,10, 45, 12000, 0,12000, NULL, NULL, NULL, 'EXTERNAL_CARD_MP'),
  (11, 'aaaaaaaa-bbbb-4ccc-8ddd-000000000011', 'aaaaaaaa-bbbb-4ccc-8eee-000000000011', 'DGB-2810', 1,11,  8,  4000, 4000, 0, 'FULL_COURTESY', 'Cortesía dirección', 2, 'CORTESIA'),
  (12, 'aaaaaaaa-bbbb-4ccc-8ddd-000000000012', 'aaaaaaaa-bbbb-4ccc-8eee-000000000012', 'DGB-2811', 2,11, 20,  7500, 7500, 0, 'FULL_COURTESY', 'Invitado especial', 3, 'CORTESIA'),
  (13, 'aaaaaaaa-bbbb-4ccc-8ddd-000000000013', 'aaaaaaaa-bbbb-4ccc-8eee-000000000013', 'DGB-2812', 1,11, 35,  5000, 2000, 3000, 'AT_COST', 'Personal: cobro al costo', 2, 'CASH'),
  (14, 'aaaaaaaa-bbbb-4ccc-8ddd-000000000014', 'aaaaaaaa-bbbb-4ccc-8eee-000000000014', 'DGB-2813', 3,12,  2,  9000, 3600, 5400, 'AT_COST', 'Staff cafeteria', 1, 'CASH'),
  (15, 'aaaaaaaa-bbbb-4ccc-8ddd-000000000015', 'aaaaaaaa-bbbb-4ccc-8eee-000000000015', 'DGB-2814', 2,12, 15, 10000, 1500, 8500, 'TARGET_AMOUNT', 'Cliente frecuente', 3, 'CASH'),
  (16, 'aaaaaaaa-bbbb-4ccc-8ddd-000000000016', 'aaaaaaaa-bbbb-4ccc-8eee-000000000016', 'DGB-2815', 1,12, 28,  6000, 1000, 5000, 'TARGET_AMOUNT', 'Promoción del día', 2, 'EXTERNAL_CARD_MP'),
  (17, 'aaaaaaaa-bbbb-4ccc-8ddd-000000000017', 'aaaaaaaa-bbbb-4ccc-8eee-000000000017', 'DGB-2816', 2,12, 40,  5500, 0, 5500, NULL, NULL, NULL, 'CASH'),
  (18, 'aaaaaaaa-bbbb-4ccc-8ddd-000000000018', 'aaaaaaaa-bbbb-4ccc-8eee-000000000018', 'DGB-2817', 1,13,  5,  3200, 0, 3200, NULL, NULL, NULL, 'CASH'),
  (19, 'aaaaaaaa-bbbb-4ccc-8ddd-000000000019', 'aaaaaaaa-bbbb-4ccc-8eee-000000000019', 'DGB-2818', 3,13, 18,  2800, 0, 2800, NULL, NULL, NULL, 'CASH'),
  (20, 'aaaaaaaa-bbbb-4ccc-8ddd-000000000020', 'aaaaaaaa-bbbb-4ccc-8eee-000000000020', 'DGB-2819', 2,13, 30,  4100, 0, 4100, NULL, NULL, NULL, 'EXTERNAL_CARD_MP'),
  (21, 'aaaaaaaa-bbbb-4ccc-8ddd-000000000021', 'aaaaaaaa-bbbb-4ccc-8eee-000000000021', 'DGB-2820', 1,13, 45, 13500, 500, 13000, 'TARGET_AMOUNT', 'Ajuste redondeo', 2, 'CASH'),
  (22, 'aaaaaaaa-bbbb-4ccc-8ddd-000000000022', 'aaaaaaaa-bbbb-4ccc-8eee-000000000022', 'DGB-2821', 3,14, 10,  4500, 0, 4500, NULL, NULL, NULL, 'CASH'),
  (23, 'aaaaaaaa-bbbb-4ccc-8ddd-000000000023', 'aaaaaaaa-bbbb-4ccc-8eee-000000000023', 'DGB-2822', 1,14, 25,  3000, 3000, 0, 'FULL_COURTESY', 'Muestra producto', 1, 'CORTESIA'),
  (24, 'aaaaaaaa-bbbb-4ccc-8ddd-000000000024', 'aaaaaaaa-bbbb-4ccc-8eee-000000000024', 'DGB-2823', 2,14, 40,  8500, 0, 8500, NULL, NULL, NULL, 'CASH'),
  (25, 'aaaaaaaa-bbbb-4ccc-8ddd-000000000025', 'aaaaaaaa-bbbb-4ccc-8eee-000000000025', 'DGB-2824', 1,15,  5,  7000, 2500, 4500, 'AT_COST', 'Colaborador turno tarde', 3, 'CASH');

INSERT INTO pos_sync_events (
  event_id, event_type, schema_version, device_id, headquarter_id, device_sequence,
  aggregate_id, shift_id, occurred_at, payload, status, server_received_at,
  created_at, updated_at, version
)
SELECT
  s.event_uuid,
  'SALE_CONFIRMED',
  1,
  'aaaaaaaa-bbbb-4ccc-8aaa-000000000001',
  1,
  s.seq,
  s.sale_uuid,
  'aaaaaaaa-bbbb-4ccc-8bbb-000000000001',
  date_trunc('day', NOW()) + make_time(s.hour_offset, s.minute_offset, 0),
  jsonb_build_object(
    'saleId', s.sale_uuid,
    'folio', s.folio,
    'grossCentavos', s.gross,
    'discountCentavos', s.discount,
    'totalCentavos', s.total
  ),
  'ACCEPTED',
  NOW(),
  NOW(),
  NOW(),
  1
FROM seed_sales s
ON CONFLICT (event_id) DO NOTHING;

INSERT INTO pos_sales (
  sale_id, event_id, headquarter_id, device_id, shift_id, cashier_operator_id,
  folio, gross_centavos, discount_centavos, total_centavos, status, occurred_at,
  created_at, updated_at, version, discount_mode, discount_reason, discount_authorized_by_operator_id
)
SELECT
  s.sale_uuid,
  s.event_uuid,
  1,
  'aaaaaaaa-bbbb-4ccc-8aaa-000000000001',
  'aaaaaaaa-bbbb-4ccc-8bbb-000000000001',
  s.cashier_id,
  s.folio,
  s.gross,
  s.discount,
  s.total,
  'CONFIRMED',
  date_trunc('day', NOW()) + make_time(s.hour_offset, s.minute_offset, 0),
  NOW(),
  NOW(),
  1,
  s.discount_mode,
  s.discount_reason,
  s.authorizer_id
FROM seed_sales s
ON CONFLICT (sale_id) DO UPDATE
SET
  gross_centavos = EXCLUDED.gross_centavos,
  discount_centavos = EXCLUDED.discount_centavos,
  total_centavos = EXCLUDED.total_centavos,
  discount_mode = EXCLUDED.discount_mode,
  discount_reason = EXCLUDED.discount_reason,
  discount_authorized_by_operator_id = EXCLUDED.discount_authorized_by_operator_id,
  deleted_at = NULL,
  updated_at = NOW();

DELETE FROM pos_sale_payments WHERE sale_id IN (SELECT sale_uuid FROM seed_sales);
DELETE FROM pos_sale_lines WHERE sale_id IN (SELECT sale_uuid FROM seed_sales);

CREATE TEMP TABLE seed_lines (
  sale_seq INT NOT NULL,
  line_n INT NOT NULL,
  product_id BIGINT,
  product_name TEXT NOT NULL,
  sale_category TEXT,
  quantity INT NOT NULL,
  unit_price BIGINT NOT NULL,
  subtotal BIGINT NOT NULL,
  line_type TEXT NOT NULL,
  unit_cost BIGINT
) ON COMMIT DROP;

INSERT INTO seed_lines VALUES
  (2, 1, 1, 'Hot Cakes con Avena y Plátano', 'Deli', 1, 4000, 4000, 'CATALOG', 1600),
  (3, 1, 6, 'Sándwich De Jamón', 'Deli', 1, 2500, 2500, 'CATALOG', 1000),
  (3, 2, 9, 'Sincronizadas', 'Deli', 1, 3000, 3000, 'CATALOG', 1200),
  (3, 3, NULL, 'Agua embotellada', 'Agua', 1, 1000, 1000, 'CATALOG', 400),
  (4, 1, 10, 'Burrito', 'Deli', 1, 5000, 5000, 'CATALOG', 2000),
  (4, 2, 2, 'Chapata de Jamón de Pavo/Pollo', 'Deli', 1, 4000, 4000, 'CATALOG', 1600),
  (5, 1, 6, 'Sándwich De Jamón', 'Deli', 1, 2500, 2500, 'CATALOG', 1000),
  (6, 1, 11, 'Pizza', 'Deli', 2, 5000, 10000, 'CATALOG', 2000),
  (7, 1, 8, 'Gringa', 'Deli', 1, 4500, 4500, 'CATALOG', 1800),
  (8, 1, 3, 'Chapata de Bistec', 'Deli', 1, 4500, 4500, 'CATALOG', 1800),
  (8, 2, 7, 'Sándwich de Pollo', 'Deli', 1, 3500, 3500, 'CATALOG', 1400),
  (9, 1, 13, 'Molletes Sencillos', 'Deli', 1, 3500, 3500, 'CATALOG', 1400),
  (10,1, 12, 'Chicken Bake', 'Deli', 1, 5000, 5000, 'CATALOG', 2000),
  (10,2, 19, 'Tacos De Bistec 3pz', 'Mexicano', 1, 5000, 5000, 'CATALOG', 2000),
  (10,3, 6, 'Sándwich De Jamón', 'Deli', 1, 2000, 2000, 'CATALOG', 800),
  (11,1, 1, 'Hot Cakes con Avena y Plátano', 'Deli', 1, 4000, 4000, 'CATALOG', 1600),
  (12,1, 5, 'Lasaña de Carne', 'Deli', 1, 4500, 4500, 'CATALOG', 1800),
  (12,2, 9, 'Sincronizadas', 'Deli', 1, 3000, 3000, 'CATALOG', 1200),
  (13,1, 10, 'Burrito', 'Deli', 1, 5000, 5000, 'CATALOG', 3000),
  (14,1, 11, 'Pizza', 'Deli', 1, 5000, 5000, 'CATALOG', 3000),
  (14,2, 2, 'Chapata de Jamón de Pavo/Pollo', 'Deli', 1, 4000, 4000, 'CATALOG', 2400),
  (15,1, 12, 'Chicken Bake', 'Deli', 2, 5000, 10000, 'CATALOG', 2000),
  (16,1, 16, 'Chilaquiles Sencillos', 'Mexicano', 1, 3500, 3500, 'CATALOG', 1400),
  (16,2, 6, 'Sándwich De Jamón', 'Deli', 1, 2500, 2500, 'CATALOG', 1000),
  (17,1, NULL, 'Monto abierto · Bebidas', 'Bebidas preparadas', 1, 5500, 5500, 'OPEN_AMOUNT', NULL),
  (18,1, NULL, 'Monto abierto · Varios', 'Deli', 1, 3200, 3200, 'OPEN_AMOUNT', NULL),
  (19,1, NULL, 'Producto sin catalogar (barcode 750123)', NULL, 1, 2800, 2800, 'PENDING_CATALOG', NULL),
  (20,1, NULL, 'Producto sin catalogar (barcode 750999)', NULL, 1, 4100, 4100, 'PENDING_CATALOG', NULL),
  (21,1, 4, 'Chapa Pizza', 'Deli', 1, 4500, 4500, 'CATALOG', 1800),
  (21,2, 8, 'Gringa', 'Deli', 1, 4500, 4500, 'CATALOG', 1800),
  (21,3, 20, 'Quesadilla 3pz', 'Mexicano', 1, 3500, 3500, 'CATALOG', 1400),
  (21,4, NULL, 'Monto abierto · Extra', 'Deli', 1, 1000, 1000, 'OPEN_AMOUNT', NULL),
  (22,1, 18, 'Enchiladas', 'Mexicano', 1, 4500, 4500, 'CATALOG', 1800),
  (23,1, 9, 'Sincronizadas', 'Deli', 1, 3000, 3000, 'CATALOG', 1200),
  (24,1, 14, 'Molletes con Jamón', 'Deli', 1, 4000, 4000, 'CATALOG', 1600),
  (24,2, 7, 'Sándwich de Pollo', 'Deli', 1, 3500, 3500, 'CATALOG', 1400),
  (24,3, NULL, 'Producto sin catalogar (barcode 750555)', NULL, 1, 1000, 1000, 'PENDING_CATALOG', NULL),
  (25,1, 3, 'Chapata de Bistec', 'Deli', 1, 4500, 4500, 'CATALOG', 2700),
  (25,2, 6, 'Sándwich De Jamón', 'Deli', 1, 2500, 2500, 'CATALOG', 1500);

INSERT INTO pos_sale_lines (
  sale_id, line_id, product_id, product_name, sale_category, quantity, unit,
  unit_price_centavos, subtotal_centavos, stock_policy,
  sold_while_unavailable, line_type, created_at, updated_at, version, unit_cost_centavos
)
SELECT
  s.sale_uuid,
  md5(s.sale_uuid::text || '-' || l.line_n::text)::uuid,
  l.product_id,
  l.product_name,
  l.sale_category,
  l.quantity,
  'PIECE',
  l.unit_price,
  l.subtotal,
  'NOT_CONTROLLED',
  FALSE,
  l.line_type,
  NOW(),
  NOW(),
  1,
  l.unit_cost
FROM seed_lines l
JOIN seed_sales s ON s.seq = l.sale_seq;

INSERT INTO pos_sale_payments (
  sale_id, payment_id, method, amount_centavos, tendered_centavos, change_centavos,
  created_at, updated_at, version
)
SELECT
  s.sale_uuid,
  md5(s.sale_uuid::text || '-pay')::uuid,
  s.payment_method,
  GREATEST(s.total, 0),
  CASE WHEN s.payment_method = 'CASH' THEN GREATEST(s.total, 0) ELSE NULL END,
  CASE WHEN s.payment_method = 'CASH' THEN 0 ELSE NULL END,
  NOW(),
  NOW(),
  1
FROM seed_sales s;

UPDATE pos_devices
SET last_device_sequence = (SELECT MAX(seq) FROM seed_sales),
    updated_at = NOW()
WHERE id = 'aaaaaaaa-bbbb-4ccc-8aaa-000000000001';

COMMIT;

SELECT
  COUNT(*) AS sales_today,
  COUNT(*) FILTER (WHERE discount_centavos > 0) AS discounted,
  COUNT(*) FILTER (WHERE discount_mode = 'FULL_COURTESY') AS courtesy,
  COUNT(*) FILTER (WHERE discount_mode = 'AT_COST') AS at_cost,
  COUNT(*) FILTER (WHERE discount_mode = 'TARGET_AMOUNT') AS target_amount
FROM pos_sales
WHERE headquarter_id = 1
  AND occurred_at >= date_trunc('day', NOW())
  AND occurred_at < date_trunc('day', NOW()) + INTERVAL '1 day'
  AND deleted_at IS NULL;

SELECT line_type, COUNT(*) AS lines
FROM pos_sale_lines l
JOIN pos_sales s ON s.sale_id = l.sale_id
WHERE s.headquarter_id = 1
  AND s.occurred_at >= date_trunc('day', NOW())
  AND s.deleted_at IS NULL
GROUP BY line_type
ORDER BY line_type;

SELECT folio, discount_mode, discount_reason, total_centavos
FROM pos_sales
WHERE headquarter_id = 1
  AND occurred_at >= date_trunc('day', NOW())
  AND discount_centavos > 0
ORDER BY folio;
