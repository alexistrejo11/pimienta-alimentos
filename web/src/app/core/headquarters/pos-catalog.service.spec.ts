import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { PosCatalogService } from './pos-catalog.service';

describe('PosCatalogService category administration', () => {
  let service: PosCatalogService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [PosCatalogService, provideHttpClient(), provideHttpClientTesting()] });
    service = TestBed.inject(PosCatalogService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('loads inactive categories for structured administration', () => {
    service.listCategories(7, true).subscribe();
    const request = http.expectOne((req) => req.url.endsWith('/headquarters/7/pos-categories'));
    expect(request.request.params.get('includeInactive')).toBe('true');
    request.flush([]);
  });

  it('renames a category through the category endpoint', () => {
    service.updateCategory(7, 12, 'Bebidas frías').subscribe();
    const request = http.expectOne('http://localhost:8080/api/v1/headquarters/7/pos-categories/12');
    expect(request.request.method).toBe('PUT');
    expect(request.request.body).toEqual({ name: 'Bebidas frías' });
    request.flush({ id: 12, headquarterId: 7, name: 'Bebidas frías', active: true });
  });

  it('archives a category through the category endpoint', () => {
    service.archiveCategory(7, 12).subscribe();
    const request = http.expectOne('http://localhost:8080/api/v1/headquarters/7/pos-categories/12');
    expect(request.request.method).toBe('DELETE');
    request.flush(null);
  });

  it('returns null only for a missing offer', () => {
    let result: unknown = 'unset';
    service.findCatalogItem(7, 3).subscribe((row) => (result = row));
    const missing = http.expectOne((r) => r.url.endsWith('/headquarters/7/pos-catalog/3'));
    expect(missing.request.params.get('includeRetired')).toBe('true');
    missing.flush({ errorCode: 'HEADQUARTER_ITEM_NOT_FOUND', message: 'x' }, { status: 404, statusText: 'nf' });
    expect(result).toBeNull();

    let failed = false;
    service.findCatalogItem(7, 3).subscribe({ error: () => (failed = true) });
    http.expectOne((r) => r.url.endsWith('/headquarters/7/pos-catalog/3'))
      .flush({ errorCode: 'HEADQUARTER_NOT_FOUND', message: 'x' }, { status: 404, statusText: 'nf' });
    expect(failed).toBe(true);
  });

  it('lists retired offers of the sede', () => {
    let rows: unknown[] = [];
    service.listRetiredCatalog(7).subscribe((all) => (rows = all));
    http.expectOne((r) => r.url.endsWith('/headquarters/7/pos-catalog/retired')).flush([{ id: 8 }]);
    expect(rows).toHaveLength(1);
  });

  it('walks every catalog page', () => {
    const meta = (pageNumber: number, hasNext: boolean) => ({ pageNumber, hasNext, pageSize: 100 });
    let rows: unknown[] = [];
    service.listAllCatalog(7).subscribe((all) => (rows = all));
    http.expectOne((r) => r.params.get('page') === '0').flush({ items: [{ id: 1 }], metadata: meta(0, true) });
    http.expectOne((r) => r.params.get('page') === '1').flush({ items: [{ id: 2 }], metadata: meta(1, false) });
    expect(rows).toHaveLength(2);
  });

  it('creates master and first offer through pos-products', () => {
    const body = { name: 'Agua', salePrice: 12, posSaleCategoryId: 4 };
    service.createPosProduct(7, body).subscribe();
    const request = http.expectOne((r) => r.url.endsWith('/headquarters/7/pos-products'));
    expect(request.request.method).toBe('POST');
    request.flush({});
  });
});
