import { posCategory, product } from '../../data/catalog';
import { apiErrorBody, paged } from '../../mock-api/mock-api';
import { ConfirmDialog } from '../../pages/components/confirm-dialog.po';
import { ListSearchField } from '../../pages/components/list-search-field.po';
import { expect, loginAs, test } from '../../fixtures/workspace';

test.describe('Productos maestros', () => {
  test('la ruta antigua abre el catálogo unificado', async ({ page, mockApi }) => {
    mockApi.stub('GET', '/headquarters/10/pos-categories', { json: [posCategory()] });
    mockApi.stub('GET', '/headquarters/10/pos-catalog', { json: paged([]) });
    mockApi.stub('GET', '/headquarters/10/pos-catalog/retired', { json: [] });
    mockApi.stub('GET', '/products', { json: paged([product()]) });
    await page.goto('/app/ops/productos-maestros');
    await expect(page.getByRole('heading', { name: 'Productos', exact: true })).toBeVisible();
    await expect(page.getByRole('table', { name: 'Catálogo de productos' }).getByText('Salsa verde')).toBeVisible();

    const search = mockApi.nextCall('GET', '/products');
    await new ListSearchField(page).search('salsa');
    expect((await search).query.search).toBe('salsa');

    await page.getByRole('button', { name: 'Crear nuevo producto' }).click();
    const create = page.getByRole('form', { name: 'Crear nuevo producto' });
    await create.getByLabel('Nombre').fill('Nuevo');
    const dialog = ConfirmDialog.once(page, false);
    await page.getByRole('button', { name: 'Cerrar' }).click();
    expect(await dialog).toMatch(/cambios sin guardar/i);
    await page.waitForTimeout(500);
  });

  test('gerente ve acceso restringido', async ({ page, mockApi }) => {
    await loginAs(mockApi, 'manager');
    await page.goto('/app/ops/productos-maestros');
    await expect(page).toHaveURL(/acceso-restringido/);
  });

  test('lista 500', async ({ page, mockApi }) => {
    mockApi.stub('GET', '/headquarters/10/pos-categories', { json: [posCategory()] });
    mockApi.stub('GET', '/headquarters/10/pos-catalog', { json: paged([]) });
    mockApi.stub('GET', '/headquarters/10/pos-catalog/retired', { json: [] });
    mockApi.stub('GET', '/products', { status: 500, json: apiErrorBody('INTERNAL', 'Catálogo caído') });
    await page.goto('/app/ops/productos-maestros');
    await expect(page.getByText('Catálogo caído')).toBeVisible();
  });
});
