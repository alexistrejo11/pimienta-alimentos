import { posCatalogItem, posCategory, product } from '../../data/catalog';
import { apiErrorBody, paged } from '../../mock-api/mock-api';
import { ListSearchField } from '../../pages/components/list-search-field.po';
import { expect, test } from '../../fixtures/workspace';

test.describe('Catálogo POS', () => {
  test('catálogo unificado, ficha con guardados separados y alta tras buscar', async ({ page, mockApi }) => {
    const other = product({ id: 51, sku: 'SKU-51', name: 'Atole de guayaba', barcode: '750999' });
    const retired = product({ id: 52, sku: 'SKU-52', name: 'Torta', barcode: null });
    mockApi.stub('GET', '/headquarters/10/pos-categories', { json: [posCategory()] });
    mockApi.stub('GET', '/headquarters/10/pos-catalog', { json: paged([posCatalogItem()]) });
    mockApi.stub('GET', '/headquarters/10/pos-catalog/retired', {
      json: [posCatalogItem({ id: 20, productId: 52, productName: 'Torta', productSku: 'SKU-52', productBarcode: null, deletedAt: '2026-12-01T00:00:00Z' })],
    });
    mockApi.stub('GET', '/products', { json: paged([product(), other, retired]) });
    mockApi.stub('GET', '/products/52', { json: retired });
    mockApi.stub('GET', '/headquarters/10/pos-catalog/52', {
      json: posCatalogItem({ id: 20, productId: 52, productName: 'Torta', productSku: 'SKU-52', productBarcode: null, deletedAt: '2026-12-01T00:00:00Z' }),
    });
    mockApi.stub('GET', '/products/51', { json: other });
    mockApi.stub('GET', '/headquarters/10/pos-catalog/51', {
      status: 404,
      json: apiErrorBody('HEADQUARTER_ITEM_NOT_FOUND', 'No está'),
    });
    mockApi.stub('PUT', '/headquarters/10/pos-catalog/51', {
      json: posCatalogItem({ id: 12, productId: 51, productName: other.name, productSku: other.sku, salePrice: 20 }),
    });
    mockApi.stub('PUT', '/products/51', { json: { ...other, name: 'Atole de fresa' } });

    await page.goto('/app/ops/pos/catalogo');
    await expect(page.getByRole('heading', { name: 'Productos', exact: true })).toBeVisible();
    const table = page.getByRole('table', { name: 'Catálogo de productos' });
    await expect(table.getByText('En esta sede')).toBeVisible();
    await expect(table.getByText('No incorporado')).toBeVisible();
    await expect(table.getByText('Retirado')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Crear nuevo producto' })).toHaveCount(0);

    await page.getByRole('button', { name: 'Abrir Torta' }).click();
    await expect(page.getByRole('dialog', { name: 'Detalle del producto' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Reincorporar a esta sede' })).toBeVisible();
    await page.getByRole('button', { name: 'Cerrar' }).click();

    const search = mockApi.nextCall('GET', '/products');
    await new ListSearchField(page).search('750999');
    expect((await search).query.search).toBe('750999');
    await expect(table.getByText('Código de barras exacto')).toBeVisible();

    await page.getByRole('button', { name: 'Abrir Atole de guayaba' }).click();
    await expect(page.getByRole('dialog', { name: 'Detalle del producto' })).toBeVisible();
    await expect(page.getByRole('table', { name: 'Catálogo de productos' })).toBeVisible();
    await expect(page.getByRole('heading', { name: 'Producto maestro' })).toBeVisible();
    await expect(page.getByRole('heading', { name: 'En Sede Centro' })).toBeVisible();

    const offer = page.getByRole('form', { name: 'En esta sede' });
    await offer.getByLabel('Precio de venta').fill('20');
    const incorporate = mockApi.nextCall('PUT', '/headquarters/10/pos-catalog/51');
    await offer.getByRole('button', { name: 'Incorporar a esta sede' }).click();
    expect((await incorporate).json).toMatchObject({ salePrice: 20, saleCategory: 'Comidas', available: true });
    await expect(page.getByText('Producto incorporado a esta sede.')).toBeVisible();
    expect(mockApi.callsMatching('PUT', '/products/51')).toHaveLength(0);

    const master = page.getByRole('form', { name: 'Producto maestro' });
    await master.getByLabel('Nombre').fill('Atole de fresa');
    const masterSave = mockApi.nextCall('PUT', '/products/51');
    await master.getByRole('button', { name: 'Guardar producto maestro' }).click();
    expect((await masterSave).json).toMatchObject({ name: 'Atole de fresa', trackStock: true });
    await expect(page.getByText('Producto maestro guardado.')).toBeVisible();
    expect(mockApi.callsMatching('PUT', '/headquarters/10/pos-catalog/51')).toHaveLength(1);

    await page.getByRole('button', { name: 'Cerrar' }).click();
    mockApi.stub('GET', '/products', { json: paged([]) });
    await new ListSearchField(page).search('999888777');
    await page.getByRole('button', { name: 'Crear nuevo producto' }).click();
    const create = page.getByRole('form', { name: 'Crear nuevo producto' });
    await expect(create.getByLabel('Código de barras (opcional)')).toHaveValue('999888777');
    await page.waitForTimeout(500);
  });

  test('cambiar de sede actualiza la relación con el catálogo', async ({ page, mockApi }) => {
    mockApi.stub('GET', '/headquarters/10/pos-categories', { json: [posCategory()] });
    mockApi.stub('GET', '/headquarters/10/pos-catalog', { json: paged([posCatalogItem()]) });
    mockApi.stub('GET', '/headquarters/10/pos-catalog/retired', { json: [] });
    mockApi.stub('GET', '/headquarters/11/pos-categories', { json: [posCategory({ id: 2, headquarterId: 11 })] });
    mockApi.stub('GET', '/headquarters/11/pos-catalog/retired', { json: [] });
    mockApi.stub('GET', '/headquarters/11/pos-catalog', {
      json: paged([posCatalogItem({ headquarterId: 11, available: false, salePrice: 50 })]),
    });
    mockApi.stub('GET', '/products', { json: paged([product()]) });
    await page.goto('/app/ops/pos/catalogo');
    const table = page.getByRole('table', { name: 'Catálogo de productos' });
    await expect(table.getByText('En esta sede')).toBeVisible();
    await page.getByLabel('Contexto de sede').getByLabel('Sede activa').selectOption({ label: 'Sede Norte' });
    await expect(table.getByText('Pausado')).toBeVisible();
    await expect(table.getByText('$50')).toBeVisible();
  });
});
