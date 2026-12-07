import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';

import { SessionContextService } from '../../../../core/auth/session-context.service';
import { OpsBranchContextService } from '../../../../core/ops/ops-branch-context.service';
import { PosCatalogService } from '../../../../core/headquarters/pos-catalog.service';
import { PosLabelPrintService } from '../../../../core/pos/pos-label-print.service';
import { SedePosPageComponent } from './sede-pos-page';

describe('SedePosPageComponent (ops catalogo)', () => {
  const sedeId = signal<number | null>(10);
  const isUnassignedStaff = signal(false);
  const ensureConcreteSede = vi.fn();
  const listCategories = vi.fn(() => of([]));
  const listCatalog = vi.fn(() =>
    of({
      items: [],
      metadata: {
        pageNumber: 0,
        pageSize: 20,
        totalElements: 0,
        totalPages: 0,
        hasNext: false,
        hasPrevious: false,
      },
    }),
  );

  let fixture: ComponentFixture<SedePosPageComponent>;

  beforeEach(async () => {
    sedeId.set(10);
    isUnassignedStaff.set(false);
    ensureConcreteSede.mockClear();
    listCategories.mockClear();
    listCatalog.mockClear();

    await TestBed.configureTestingModule({
      imports: [SedePosPageComponent],
      providers: [
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { paramMap: convertToParamMap({}) } },
        },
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
          useValue: { sedeId, isUnassignedStaff, ensureConcreteSede },
        },
        {
          provide: PosCatalogService,
          useValue: {
            listCategories,
            listCatalog,
            getSettings: () => of({ openAmountCategories: [] }),
            updateSettings: () => of({}),
          },
        },
        { provide: PosLabelPrintService, useValue: { print: () => undefined } },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(SedePosPageComponent);
  });

  it('loads catalog for the concrete global sede with a plain Productos title', async () => {
    fixture.detectChanges();
    await fixture.whenStable();

    expect(ensureConcreteSede).toHaveBeenCalled();
    expect(listCatalog).toHaveBeenCalledWith(10, 0, 20, expect.any(Object));
    expect(fixture.nativeElement.querySelector('app-headquarter-select')).toBeNull();
    expect(fixture.nativeElement.textContent).toContain('Productos');
    expect(fixture.nativeElement.textContent).not.toContain('Productos —');
  });

  it('reloads catalog when the global sede changes', async () => {
    fixture.detectChanges();
    await fixture.whenStable();
    listCatalog.mockClear();

    sedeId.set(25);
    fixture.detectChanges();
    await fixture.whenStable();

    expect(listCatalog).toHaveBeenCalledWith(25, 0, 20, expect.any(Object));
  });
});
