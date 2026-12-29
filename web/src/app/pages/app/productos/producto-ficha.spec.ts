import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, TestRequest, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';

import type { HeadquarterPosCatalogItemResponse } from '../../../core/model/pos/pos.dto';
import type { ProductResponse } from '../../../core/model/product/product.dto';
import { categoryFixture, offerFixture, pageFixture, productFixture } from './product-fixtures';
import { ProductoFichaComponent } from './producto-ficha';

describe('ProductoFichaComponent', () => {
  let fixture: ComponentFixture<ProductoFichaComponent>;
  let http: HttpTestingController;
  let cmp: ProductoFichaComponent;

  const expectCall = (method: string, suffix: string): TestRequest =>
    http.expectOne((req) => req.method === method && req.url.endsWith(suffix));
  const fail = (req: TestRequest, status: number, errorCode: string) =>
    req.flush({ errorCode, message: errorCode }, { status, statusText: 'error' });

  async function open(product: ProductResponse = productFixture(), offer: HeadquarterPosCatalogItemResponse | null | 'error' = offerFixture(), admin = true) {
    fixture.componentRef.setInput('productId', product.id);
    fixture.componentRef.setInput('headquarterId', 10);
    fixture.componentRef.setInput('headquarterName', 'Centro');
    fixture.componentRef.setInput('categories', [categoryFixture()]);
    fixture.componentRef.setInput('canEditMaster', admin);
    fixture.componentRef.setInput('canCorrectIdentity', true);
    fixture.componentRef.setInput('canEditOffer', true);
    fixture.detectChanges();
    expectCall('GET', `/products/${product.id}`).flush(product);
    fixture.detectChanges();
    const req = expectCall('GET', `/headquarters/10/pos-catalog/${product.id}`);
    expect(req.request.params.get('includeRetired')).toBe('true');
    if (offer === 'error') fail(req, 404, 'HEADQUARTER_NOT_FOUND');
    else if (offer) req.flush(offer);
    else fail(req, 404, 'HEADQUARTER_ITEM_NOT_FOUND');
    fixture.detectChanges();
    await fixture.whenStable();
  }

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ProductoFichaComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ProductoFichaComponent);
    cmp = fixture.componentInstance;
    vi.spyOn(globalThis, 'confirm').mockReturnValue(true);
  });

  afterEach(() => {
    http.verify();
    vi.restoreAllMocks();
  });

  it('saves the offer without touching the master', async () => {
    await open();
    cmp.offerForm.controls.salePrice.setValue(0);
    cmp.saveOffer();
    const req = expectCall('PUT', '/headquarters/10/pos-catalog/1');
    expect(req.request.body).toEqual({ saleCategory: 'Comidas', salePrice: 0, available: true, stockPolicy: 'CONTROLLED' });
    req.flush(offerFixture({ salePrice: 0 }));
    http.expectNone((r) => r.url.includes('/products'));
  });

  it('saves the master without writing an offer and omits an unchanged SKU', async () => {
    await open();
    cmp.masterForm.controls.name.setValue('Chilaquiles verdes');
    cmp.saveMaster();
    const req = expectCall('PUT', '/products/1');
    expect(req.request.body.sku).toBeUndefined();
    expect(req.request.body.trackStock).toBe(true);
    req.flush(productFixture({ name: 'Chilaquiles verdes' }));
    http.expectNone((r) => r.url.includes('/pos-catalog'));
  });

  it('sends a changed SKU and blocks the reserved range', async () => {
    await open();
    cmp.masterForm.controls.sku.setValue('CAF-000099');
    cmp.saveMaster();
    http.expectNone((r) => r.method === 'PUT');
    cmp.masterForm.controls.sku.setValue('CHILA-1');
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('afecta a todas las sedes');
    cmp.saveMaster();
    const req = expectCall('PUT', '/products/1');
    expect(req.request.body.sku).toBe('CHILA-1');
    fail(req, 409, 'PRODUCT_SKU_ALREADY_EXISTS');
    expectCall('GET', '/products').flush(pageFixture([productFixture({ id: 2, sku: 'CHILA-1', status: 'DISCONTINUED' })]));
    expect(cmp.conflictOwner()?.id).toBe(2);
  });

  it('incorporates an existing product into the sede', async () => {
    await open(productFixture({ trackStock: false, inventoryItemId: null }), null);
    expect(cmp.relation()).toBe('ABSENT');
    expect(fixture.nativeElement.textContent).toContain('Incorporar a esta sede');
    cmp.offerForm.patchValue({ salePrice: 30 });
    cmp.saveOffer();
    expectCall('PUT', '/headquarters/10/pos-catalog/1').flush(offerFixture({ salePrice: 30, stockPolicy: 'NOT_CONTROLLED' }));
    http.expectNone((r) => r.url.includes('/products'));
    expect(cmp.relation()).toBe('ACTIVE');
  });

  it('does not enable global stock tracking from a controlled offer', async () => {
    await open(productFixture({ trackStock: false, inventoryItemId: null }), offerFixture({ stockPolicy: 'NOT_CONTROLLED' }));
    cmp.offerForm.controls.stockPolicy.setValue('CONTROLLED');
    cmp.saveOffer();
    expect(cmp.offerHint()).toContain('Controlar existencias');
  });

  it('keeps a paused offer and resumes it in place', async () => {
    await open(productFixture(), offerFixture({ available: false }));
    expect(cmp.relation()).toBe('PAUSED');
    cmp.toggleAvailability();
    const req = expectCall('PUT', '/headquarters/10/pos-catalog/1');
    expect(req.request.body.available).toBe(true);
    req.flush(offerFixture());
    expect(cmp.relation()).toBe('ACTIVE');
  });

  it('retires and reincorporates with the previous values', async () => {
    await open();
    cmp.retireOffer();
    expectCall('DELETE', '/headquarters/10/pos-catalog/1').flush(offerFixture({ deletedAt: '2026-12-01T00:00:00' }));
    expect(cmp.relation()).toBe('RETIRED');
    expect(cmp.offerForm.controls.salePrice.value).toBe(45);
    cmp.saveOffer();
    expectCall('PUT', '/headquarters/10/pos-catalog/1').flush(offerFixture({ id: 101 }));
    expect(cmp.relation()).toBe('ACTIVE');
    expect(cmp.retiredOffer()).toBeNull();
  });

  it('shows a retired offer returned by the server', async () => {
    await open(productFixture(), offerFixture({ deletedAt: '2026-12-01T00:00:00' }));
    expect(cmp.relation()).toBe('RETIRED');
    expect(cmp.hasOffer()).toBe(false);
    expect(cmp.offerForm.controls.salePrice.value).toBe(45);
    expect(fixture.nativeElement.textContent).toContain('Reincorporar a esta sede');
  });

  it('discontinues globally without retiring offers', async () => {
    await open();
    cmp.toggleDiscontinued();
    const req = expectCall('PUT', '/products/1');
    expect(req.request.body.status).toBe('DISCONTINUED');
    req.flush(productFixture({ status: 'DISCONTINUED' }));
  });

  it('does not treat a sede failure as a missing offer', async () => {
    await open(productFixture(), 'error');
    expect(cmp.offerState()).toBe('error');
    cmp.saveOffer();
    expect(fixture.nativeElement.textContent).not.toContain('Incorporar a esta sede');
  });

  it('discards late responses and foreign categories when the sede changes', async () => {
    await open();
    fixture.componentRef.setInput('headquarterId', 20);
    fixture.detectChanges();
    const late = expectCall('GET', '/headquarters/20/pos-catalog/1');
    expect(late.request.params.get('includeRetired')).toBe('true');
    fixture.componentRef.setInput('headquarterId', 30);
    fixture.componentRef.setInput('categories', [categoryFixture(), categoryFixture({ id: 9, headquarterId: 30, name: 'Bebidas' })]);
    fixture.detectChanges();
    expect(late.cancelled).toBe(true);
    fail(expectCall('GET', '/headquarters/30/pos-catalog/1'), 404, 'HEADQUARTER_ITEM_NOT_FOUND');
    fixture.detectChanges();
    expect(cmp.categoryOptions()).toEqual(['Bebidas']);
    cmp.offerForm.patchValue({ saleCategory: 'Comidas', salePrice: 10 });
    cmp.saveOffer();
    expect(cmp.offerHint()).toContain('categoría');
  });

  it('limits non-admin identity corrections to name and barcode', async () => {
    await open(productFixture(), offerFixture(), false);
    expect(cmp.masterForm.controls.sku.disabled).toBe(true);
    expect(cmp.masterForm.controls.trackStock.disabled).toBe(true);
    expect(fixture.nativeElement.textContent).not.toContain('Descontinuar producto');
    cmp.masterForm.controls.name.setValue('Nuevo');
    cmp.saveMaster();
    const req = expectCall('PUT', '/products/1');
    expect(req.request.body).toMatchObject({ name: 'Nuevo', status: 'ACTIVE', trackStock: true, unit: 'PIECE' });
    req.flush(productFixture({ name: 'Nuevo' }));
  });
});
