import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';

import { categoryFixture, pageFixture, productFixture } from './product-fixtures';
import { ProductoAltaComponent, type ProductCreated } from './producto-alta';

describe('ProductoAltaComponent', () => {
  let fixture: ComponentFixture<ProductoAltaComponent>;
  let http: HttpTestingController;
  let cmp: ProductoAltaComponent;

  const post = (suffix: string) => http.expectOne((r) => r.method === 'POST' && r.url.endsWith(suffix));

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ProductoAltaComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ProductoAltaComponent);
    cmp = fixture.componentInstance;
    fixture.componentRef.setInput('headquarterId', 10);
    fixture.componentRef.setInput('categories', [categoryFixture()]);
    fixture.componentRef.setInput('canCreateMasterOnly', true);
    fixture.componentRef.setInput('initialTerm', 'Chilaquiles de pollo');
    fixture.detectChanges();
  });

  afterEach(() => {
    fixture.destroy();
    http.verify();
  });

  it('creates master and first offer with a single request', () => {
    let created: ProductCreated | undefined;
    cmp.created.subscribe((event) => (created = event));
    cmp.form.patchValue({ salePrice: 40 });
    cmp.submit();
    const req = post('/headquarters/10/pos-products');
    expect(req.request.body).toMatchObject({ name: 'Chilaquiles de pollo', posSaleCategoryId: 7, salePrice: 40 });
    req.flush({ id: 5 });
    expect(created).toEqual({ productId: 5, masterOnly: false });
  });

  it('creates only the master when requested', () => {
    cmp.masterOnly.set(true);
    cmp.submit();
    post('/products').flush(productFixture({ id: 6 }));
  });

  it('rejects a category from another sede', () => {
    cmp.form.patchValue({ salePrice: 10, categoryId: 99 });
    cmp.submit();
    expect(cmp.hint()).toContain('categoría');
  });

  it('shows the code owner on conflict instead of incorporating', () => {
    cmp.form.patchValue({ salePrice: 10, barcode: '75010001' });
    cmp.submit();
    post('/pos-products').flush({ errorCode: 'PRODUCT_BARCODE_ALREADY_EXISTS', message: 'x' }, { status: 409, statusText: 'c' });
    http.expectOne((r) => r.url.endsWith('/products')).flush(pageFixture([productFixture({ status: 'DISCONTINUED' })]));
    expect(cmp.owner()?.id).toBe(1);
  });

  it('blocks a blind retry after a network failure', () => {
    cmp.form.patchValue({ salePrice: 10 });
    cmp.submit();
    post('/pos-products').error(new ProgressEvent('error'));
    expect(cmp.uncertain()).toBe(true);
    cmp.submit();
  });

  it('warns about very similar names', async () => {
    await new Promise((resolve) => setTimeout(resolve, 400));
    for (const req of http.match((r) => r.url.endsWith('/products'))) req.flush(pageFixture([productFixture()]));
    expect(cmp.similar().map((row) => row.id)).toEqual([1]);
  });
});
