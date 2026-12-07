import { posOperator, posSale } from '../../data/pos';
import { corsHeaders, paged } from '../../mock-api/mock-api';
import { Pagination } from '../../pages/components/pagination.po';
import { expect, loginAs, test } from '../../fixtures/workspace';

test.describe('Ventas POS', () => {
  test('heading, sede, reporte y paginación', async ({ page, mockApi }) => {
    const sales = Array.from({ length: 20 }, (_, i) =>
      posSale({ saleId: `sale-${i + 1}`, folio: `F-${i + 1}` }),
    );
    mockApi.stub('GET', '/pos/admin/operators', { json: paged([posOperator()], 0, 200, 1) });
    mockApi.stub('GET', '/pos/admin/reports/sales', async (route, request) => {
      const url = new URL(request.url());
      const pageNo = Number(url.searchParams.get('page') ?? '0');
      const size = Number(url.searchParams.get('size') ?? '20');
      const items = pageNo === 0 ? sales : [posSale({ saleId: 'sale-21', folio: 'F-21' })];
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        headers: corsHeaders(request),
        body: JSON.stringify(paged(items, pageNo, size, 21)),
      });
    });

    await page.goto('/app/ops/pos/ventas');
    await expect(page.getByRole('heading', { name: 'Ventas POS' })).toBeVisible();
    await expect(page.getByRole('combobox', { name: 'Sede activa' })).toBeVisible();
    await expect(page.getByRole('combobox', { name: 'Sede', exact: true })).toHaveCount(0);
    await expect(
      page.getByRole('button', { name: 'Ver detalle del ticket F-1', exact: true }).first(),
    ).toBeVisible();
    const salesCall = mockApi.lastCall('GET', '/pos/admin/reports/sales');
    expect(salesCall?.query.headquarterId).toBe('10');

    const pager = new Pagination(page);
    await expect(page.getByText('21 ventas')).toBeVisible();
    await pager.next().click();
    await expect(
      page.getByRole('button', { name: 'Ver detalle del ticket F-21', exact: true }).first(),
    ).toBeVisible();
  });

  test('recibo en modal sin costo unitario y con Motivo/Autorizó', async ({ page, mockApi }) => {
    mockApi.stub('GET', '/pos/admin/operators', {
      json: paged(
        [posOperator(), posOperator({ id: 2, displayName: 'Supervisor Luis' })],
        0,
        200,
        2,
      ),
    });
    mockApi.stub('GET', '/pos/admin/reports/sales', {
      json: paged([
        posSale({
          saleId: 'sale-disc',
          folio: 'F-DISC',
          grossCentavos: 20000,
          discountCentavos: 5000,
          totalCentavos: 15000,
          discountMode: 'AT_COST',
          discountReason: 'Producto dañado',
          discountAuthorizedByOperatorId: 2,
          lines: [
            {
              lineId: 'line-1',
              productId: 7,
              lineType: 'CATALOG',
              productName: 'Torta de jamón',
              saleCategory: 'COMIDA',
              quantity: 1,
              unitPriceCentavos: 20000,
              subtotalCentavos: 20000,
              unitCostCentavos: 4200,
            },
          ],
        }),
      ]),
    });

    await page.goto('/app/ops/pos/ventas');
    await page.getByRole('button', { name: 'Ver detalle del ticket F-DISC', exact: true }).first().click();

    const modal = page.getByTestId('sale-ticket-modal');
    await expect(modal).toBeVisible();
    await expect(modal.getByRole('heading', { name: 'Ticket de venta' })).toBeVisible();
    const receipt = modal.getByTestId('sale-receipt');
    await expect(receipt).toBeVisible();
    await expect(receipt.getByText('Torta de jamón')).toBeVisible();
    await expect(receipt.getByText('Cobro al costo')).toBeVisible();
    await expect(receipt.getByText(/Motivo:\s*Producto dañado/)).toBeVisible();
    await expect(receipt.getByText(/Autorizó:\s*Supervisor Luis/)).toBeVisible();
    await expect(page.getByText('Costo unitario')).toHaveCount(0);

    await modal.getByRole('button', { name: 'Cerrar' }).click();
    await expect(modal).toHaveCount(0);
  });

  test('en móvil muestra cards y abre el ticket en modal', async ({ page, mockApi }) => {
    mockApi.stub('GET', '/pos/admin/operators', { json: paged([posOperator()], 0, 200, 1) });
    mockApi.stub('GET', '/pos/admin/reports/sales', {
      json: paged([
        posSale({
          saleId: 'sale-m',
          folio: 'F-MOB',
          lines: [
            {
              lineId: 'line-m',
              productId: 1,
              lineType: 'CATALOG',
              productName: 'Agua',
              saleCategory: 'BEBIDAS',
              quantity: 1,
              unitPriceCentavos: 1500,
              subtotalCentavos: 1500,
              unitCostCentavos: 400,
            },
          ],
        }),
      ]),
    });

    await page.setViewportSize({ width: 390, height: 844 });
    await page.goto('/app/ops/pos/ventas');

    const mobileList = page.getByTestId('ventas-mobile-list');
    await expect(mobileList).toBeVisible();
    await expect(page.locator('table').filter({ hasText: 'Folio' })).toBeHidden();
    await expect(mobileList.getByText('F-MOB', { exact: true })).toBeVisible();
    await mobileList.getByRole('button', { name: 'Ver detalle del ticket F-MOB' }).click();

    const modal = page.getByTestId('sale-ticket-modal');
    await expect(modal).toBeVisible();
    await expect(modal.getByTestId('sale-receipt')).toBeVisible();
    await expect(modal.getByText('Agua')).toBeVisible();
    await expect(page.getByText('Costo unitario')).toHaveCount(0);

    const hasHorizontalOverflow = await page.evaluate(() => {
      const root = document.documentElement;
      return root.scrollWidth > root.clientWidth + 1;
    });
    expect(hasHorizontalOverflow).toBe(false);
  });

  test('gerente ve acceso restringido', async ({ page, mockApi }) => {
    await loginAs(mockApi, 'manager');
    await page.goto('/app/ops/pos/ventas');
    await expect(page).toHaveURL(/\/app\/acceso-restringido/);
    await expect(page.getByRole('heading', { name: 'Acceso restringido' })).toBeVisible();
  });
});
