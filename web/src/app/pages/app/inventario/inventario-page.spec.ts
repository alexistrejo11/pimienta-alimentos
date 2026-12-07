import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of } from 'rxjs';

import { SessionContextService } from '../../../core/auth/session-context.service';
import { InventoryService } from '../../../core/inventory/inventory.service';
import { OpsBranchContextService } from '../../../core/ops/ops-branch-context.service';
import { InventarioPageComponent } from './inventario-page';

describe('InventarioPageComponent', () => {
  const sedeId = signal<number | null>(10);
  const isUnassignedStaff = signal(false);
  const ensureConcreteSede = vi.fn();
  const searchGlobalSummary = vi.fn(() =>
    of({
      items: [
        {
          itemId: 1,
          sku: 'SKU-1',
          name: 'Harina',
          headquarterId: 10,
          headquarterName: 'Centro',
          availableQuantity: 5,
          totalQuantity: 5,
          totalValue: 100,
          status: 'NORMAL',
        },
      ],
      metadata: {
        pageNumber: 0,
        pageSize: 20,
        totalElements: 1,
        totalPages: 1,
        hasNext: false,
        hasPrevious: false,
      },
    }),
  );

  let fixture: ComponentFixture<InventarioPageComponent>;

  beforeEach(async () => {
    sedeId.set(10);
    isUnassignedStaff.set(false);
    ensureConcreteSede.mockClear();
    searchGlobalSummary.mockClear();

    await TestBed.configureTestingModule({
      imports: [InventarioPageComponent],
      providers: [
        {
          provide: SessionContextService,
          useValue: { ensureLoaded: () => of({ userId: 1 }) },
        },
        {
          provide: OpsBranchContextService,
          useValue: { sedeId, isUnassignedStaff, ensureConcreteSede },
        },
        {
          provide: InventoryService,
          useValue: { searchGlobalSummary },
        },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(InventarioPageComponent);
  });

  it('loads stock for the concrete global sede and removes the Sede column', async () => {
    fixture.detectChanges();
    await fixture.whenStable();

    expect(ensureConcreteSede).toHaveBeenCalled();
    expect(searchGlobalSummary).toHaveBeenCalledWith(
      expect.objectContaining({ headquarterId: 10 }),
    );
    expect(fixture.nativeElement.querySelector('app-headquarter-select')).toBeNull();
    const headers = Array.from(
      fixture.nativeElement.querySelectorAll('thead th') as NodeListOf<HTMLElement>,
    ).map((th) => th.textContent?.trim());
    expect(headers).not.toContain('Sede');
    expect(fixture.nativeElement.textContent).not.toContain('Centro');
  });

  it('reloads when the global sede changes', async () => {
    fixture.detectChanges();
    await fixture.whenStable();
    searchGlobalSummary.mockClear();

    sedeId.set(22);
    fixture.detectChanges();
    await fixture.whenStable();

    expect(searchGlobalSummary).toHaveBeenCalledWith(
      expect.objectContaining({ headquarterId: 22 }),
    );
  });
});
