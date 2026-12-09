import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of } from 'rxjs';

import { SessionContextService } from '../../../../core/auth/session-context.service';
import { InventoryService } from '../../../../core/inventory/inventory.service';
import { OpsBranchContextService } from '../../../../core/ops/ops-branch-context.service';
import { InventarioLedgerPageComponent } from './inventario-ledger-page';

describe('InventarioLedgerPageComponent', () => {
  const sedeId = signal<number | null>(10);
  const isUnassignedStaff = signal(false);
  const ensureConcreteSede = vi.fn();
  const searchMovements = vi.fn(() =>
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

  let fixture: ComponentFixture<InventarioLedgerPageComponent>;

  beforeEach(async () => {
    sedeId.set(10);
    isUnassignedStaff.set(false);
    ensureConcreteSede.mockClear();
    searchMovements.mockClear();

    await TestBed.configureTestingModule({
      imports: [InventarioLedgerPageComponent],
      providers: [
        {
          provide: SessionContextService,
          useValue: {
            ensureLoaded: () => of({ userId: 1 }),
            canOperateOps: () => true,
          },
        },
        {
          provide: OpsBranchContextService,
          useValue: { sedeId, isUnassignedStaff, ensureConcreteSede },
        },
        {
          provide: InventoryService,
          useValue: { searchMovements },
        },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(InventarioLedgerPageComponent);
  });

  it('scopes movement search to the concrete global sede', async () => {
    fixture.detectChanges();
    await fixture.whenStable();

    expect(ensureConcreteSede).toHaveBeenCalled();
    expect(searchMovements).toHaveBeenCalledWith(
      expect.objectContaining({ headquarterId: 10 }),
    );
  });

  it('reloads movements when the global sede changes', async () => {
    fixture.detectChanges();
    await fixture.whenStable();
    searchMovements.mockClear();

    sedeId.set(33);
    fixture.detectChanges();
    await fixture.whenStable();

    expect(searchMovements).toHaveBeenCalledWith(
      expect.objectContaining({ headquarterId: 33 }),
    );
  });
});
