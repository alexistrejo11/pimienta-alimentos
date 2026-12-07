import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import { SessionContextService } from '../../../../core/auth/session-context.service';
import { OpsBranchContextService } from '../../../../core/ops/ops-branch-context.service';
import { PosAdminService } from '../../../../core/pos/pos-admin.service';
import { TurnosPageComponent } from './turnos-page';

describe('TurnosPageComponent', () => {
  const sedeId = signal<number | null>(10);
  const isUnassignedStaff = signal(false);
  const canViewPosFinancials = signal(true);
  const ensureConcreteSede = vi.fn();
  const listOperators = vi.fn(() => of({ items: [], metadata: null }));
  const listShifts = vi.fn(() => of({ items: [], metadata: null }));

  let fixture: ComponentFixture<TurnosPageComponent>;

  beforeEach(async () => {
    sedeId.set(10);
    isUnassignedStaff.set(false);
    ensureConcreteSede.mockClear();
    listOperators.mockClear();
    listShifts.mockClear();

    await TestBed.configureTestingModule({
      imports: [TurnosPageComponent],
      providers: [
        provideRouter([]),
        {
          provide: SessionContextService,
          useValue: {
            ensureLoaded: () => of({ userId: 1 }),
            canViewPosFinancials,
          },
        },
        {
          provide: OpsBranchContextService,
          useValue: { sedeId, isUnassignedStaff, ensureConcreteSede },
        },
        {
          provide: PosAdminService,
          useValue: {
            listOperators,
            listShifts,
            getShiftReconciliation: () => of(null),
          },
        },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(TurnosPageComponent);
  });

  it('loads shifts for the concrete global sede without a branch selector', async () => {
    fixture.detectChanges();
    await fixture.whenStable();

    expect(ensureConcreteSede).toHaveBeenCalled();
    expect(listShifts).toHaveBeenCalledWith(expect.objectContaining({ headquarterId: 10 }));
    expect(fixture.nativeElement.querySelector('app-headquarter-select')).toBeNull();
  });

  it('reloads when the global sede changes', async () => {
    fixture.detectChanges();
    await fixture.whenStable();
    listShifts.mockClear();

    sedeId.set(31);
    fixture.detectChanges();
    await fixture.whenStable();

    expect(listShifts).toHaveBeenCalledWith(expect.objectContaining({ headquarterId: 31 }));
  });
});
