import { posCatalogItem, posCategory, product } from '../../data/catalog';
import { apiErrorBody, paged } from '../../mock-api/mock-api';
import { expect, test } from '../../fixtures/workspace';

test('capturas móviles y ficha desplazable', async ({ page, mockApi }) => {
  const other = product({ id: 51, sku: 'SKU-51', name: 'Atole de guayaba', barcode: '750999' });
  mockApi.stub('GET', '/headquarters/10/pos-categories', { json: [posCategory()] });
  mockApi.stub('GET', '/headquarters/10/pos-catalog', { json: paged([posCatalogItem()]) });
  mockApi.stub('GET', '/headquarters/10/pos-catalog/retired', { json: [] });
  mockApi.stub('GET', '/products', { json: paged([product(), other]) });
  mockApi.stub('GET', '/products/50', { json: product() });
  mockApi.stub('GET', '/headquarters/10/pos-catalog/50', { json: posCatalogItem() });

  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto('/app/ops/pos/catalogo');
  await expect(page.getByRole('heading', { name: 'Catálogo' })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Abrir navegación' })).toBeVisible();
  await page.screenshot({ path: '/tmp/catalog-mobile-list.png', fullPage: true });

  await page.setViewportSize({ width: 1440, height: 900 });
  await page.getByRole('button', { name: 'Abrir Salsa verde' }).click();
  const dialog = page.getByRole('dialog', { name: 'Detalle del producto' });
  await expect(dialog).toBeVisible();
  await dialog.locator('.overflow-y-auto').evaluate((el) => {
    el.scrollTop = el.scrollHeight;
  });
  await page.screenshot({ path: '/tmp/catalog-modal-scrolled.png' });
  await expect(dialog.getByRole('button', { name: 'Descontinuar producto' })).toBeVisible();
});
