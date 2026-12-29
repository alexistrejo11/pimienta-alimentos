import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, TestRequest, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';

import { SessionContextService } from '../../../../core/auth/session-context.service';
import { OpsBranchContextService } from '../../../../core/ops/ops-branch-context.service';
import { PosLabelPrintService } from '../../../../core/pos/pos-label-print.service';
import { categoryFixture, offerFixture, pageFixture, productFixture } from '../../productos/product-fixtures';
import { SedePosPageComponent } from './sede-pos-page';

describe('SedePosPageComponent (ops catalogo)', () => {
  const sedeId = signal<number | null>(10);
  const ensureConcreteSede = vi.fn();
  const print = vi.fn();
  let fixture: ComponentFixture<SedePosPageComponent>;
  let http: HttpTestingController;
  let cmp: SedePosPageComponent;
  let route: { snapshot: Record<string, unknown> };

  const products = [
    productFixture(),
    productFixture({ id: 2, sku: 'CAF-000002', name: 'Atole', barcode: null }),
    productFixture({ id: 3, sku: 'CAF-000003', name: 'Jugo', barcode: '75090003' }),
    productFixture({ id: 4, sku: 'CAF-000004', name: 'Torta', barcode: null }),
  ];
  const get = (suffix: string): TestRequest => http.expectOne((r) => r.method === 'GET' && r.url.endsWith(suffix));

  function flushSede(
    id: number,
    offers = [offerFixture({ headquarterId: id }), offerFixture({ id: 102, headquarterId: id, productId: 2, available: false })],
    retired: ReturnType<typeof offerFixture>[] = [],
  ) {
    fixture.detectChanges();
    get(`/headquarters/${id}/pos-categories`).flush([categoryFixture({ headquarterId: id })]);
    get(`/headquarters/${id}/pos-catalog`).flush(pageFixture(offers));
    get(`/headquarters/${id}/pos-catalog/retired`).flush(retired);
  }

  function boot() {
    flushSede(10);
    get('/products').flush(pageFixture(products));
    fixture.detectChanges();
  }

  beforeEach(async () => {
    sedeId.set(10);
    ensureConcreteSede.mockClear();
    print.mockClear();
    route = { snapshot: { paramMap: convertToParamMap({}), data: {} } };
    await TestBed.configureTestingModule({
      imports: [SedePosPageComponent],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: ActivatedRoute, useValue: route },
        {
          provide: SessionContextService,
          useValue: {
            ensureLoaded: () => of({ userId: 1 }),
            canOperateOps: () => true,
            isAdmin: () => true,
            isDirector: () => false,
            assignedHeadquarterIds: () => [10],
          },
        },
        {
          provide: OpsBranchContextService,
          useValue: {
            sedeId,
            isUnassignedStaff: () => false,
            ensureConcreteSede,
            availableSedes: signal([{ id: 10, name: 'Centro' }, { id: 25, name: 'Norte' }]),
            sedeName: signal('Centro'),
            select: (id: number) => sedeId.set(id),
          },
        },
        { provide: PosLabelPrintService, useValue: { print } },
      ],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(SedePosPageComponent);
    cmp = fixture.componentInstance;
  });

  afterEach(() => http.verify());

  it('shows the global catalog with relations and no create action before searching', () => {
    flushSede(
      10,
      [offerFixture(), offerFixture({ id: 102, productId: 2, available: false })],
      [offerFixture({ id: 104, productId: 4, productName: 'Torta', deletedAt: '2026-12-01T00:00:00' })],
    );
    get('/products').flush(pageFixture(products));
    fixture.detectChanges();
    expect(ensureConcreteSede).toHaveBeenCalled();
    expect(cmp.rows().map((row) => row.relation)).toEqual(['ACTIVE', 'PAUSED', 'ABSENT', 'RETIRED']);
    const text = fixture.nativeElement.textContent as string;
    expect(text).toContain('En esta sede');
    expect(text).toContain('Pausado');
    expect(text).toContain('No incorporado');
    expect(text).toContain('Retirado');
    expect(text).not.toContain('Crear nuevo producto');
    expect(text).not.toContain('Sede consultada');
    expect(text).toContain('Mostrar categorías');
    expect(cmp.categoriesOpen()).toBe(false);
    expect(fixture.nativeElement.querySelectorAll('select option[value]').length).toBeGreaterThan(1);
  });

  it('updates only the local relation when the sede changes', () => {
    boot();
    sedeId.set(25);
    fixture.detectChanges();
    flushSede(25, []);
    get('/products').flush(pageFixture(products));
    expect(cmp.rows()[0]).toMatchObject({ productId: 1, sku: 'CAF-000001', relation: 'ABSENT' });
  });

  it('searches the whole global catalog and finds similar names', () => {
    boot();
    cmp.applyCatalogSearch('Plato de chilaquiles pollo');
    const calls = http.match((r) => r.url.endsWith('/products'));
    expect(calls[0].request.params.get('search')).toBe('Plato de chilaquiles pollo');
    expect(calls[0].request.params.has('status')).toBe(false);
    calls.forEach((call, i) => call.flush(pageFixture(i === 0 ? [] : [products[0]])));
    fixture.detectChanges();
    expect(cmp.rows()[0].match).toBe('similar');
    expect(fixture.nativeElement.textContent).toContain('Crear nuevo producto');
  });

  it('identifies exact barcodes', () => {
    boot();
    cmp.applyCatalogSearch('75090003');
    get('/products').flush(pageFixture([products[2]]));
    expect(cmp.rows()[0]).toMatchObject({ productId: 3, match: 'barcode', relation: 'ABSENT' });
  });

  it('offers creation when nothing matches', () => {
    boot();
    cmp.applyCatalogSearch('zzzz');
    get('/products').flush(pageFixture([]));
    fixture.detectChanges();
    expect(cmp.noResults()).toBe(true);
    cmp.startCreate();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[data-testid="producto-alta-modal"]')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('app-producto-alta')).not.toBeNull();
    expect(fixture.nativeElement.textContent).toContain('Catálogo');
    fixture.destroy();
  });

  it('filters by local availability and prints labels of those offers', () => {
    boot();
    cmp.catalogAvailability.set('false');
    cmp.onCatalogFilterChange();
    get('/products').flush(pageFixture(products));
    expect(cmp.rows().map((row) => row.productId)).toEqual([2]);
    cmp.printCatalogLabels();
    expect(print).toHaveBeenCalledWith([expect.objectContaining({ price: 45 })]);
  });

  it('opens a product from the legacy master route', () => {
    route.snapshot = { paramMap: convertToParamMap({ id: '3' }), data: { catalogView: 'detail' } };
    boot();
    expect(cmp.headquarterId()).toBe(10);
    get('/products/3').flush(products[2]);
    fixture.detectChanges();
    get('/headquarters/10/pos-catalog/3').flush({ errorCode: 'HEADQUARTER_ITEM_NOT_FOUND', message: 'x' }, { status: 404, statusText: 'nf' });
    expect(cmp.view()).toBe('detail');
    expect(fixture.nativeElement.querySelector('[data-testid="producto-ficha-modal"]')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('table[aria-label="Catálogo de productos"]')).not.toBeNull();
  });
});
