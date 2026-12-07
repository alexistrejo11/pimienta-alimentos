import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import { SessionContextService } from '../../../core/auth/session-context.service';
import { OpsBranchContextService } from '../../../core/ops/ops-branch-context.service';
import { OperatingExpenseService } from '../../../core/operating-expenses/expense.service';
import { OperatingExpensesPageComponent } from './gastos-page';

describe('OperatingExpensesPageComponent', () => {
  const sedeId = signal<number | null>(10);
  const isUnassignedStaff = signal(false);
  const canManageOperatingExpenses = signal(true);
  const list = vi.fn(() =>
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
  const summary = vi.fn(() =>
    of({
      totalAmount: 0,
      byCategory: [],
      byDay: [],
      topCategory: null,
    }),
  );
  const ensureConcreteSede = vi.fn();

  let fixture: ComponentFixture<OperatingExpensesPageComponent>;
  let component: OperatingExpensesPageComponent;

  beforeEach(async () => {
    sedeId.set(10);
    isUnassignedStaff.set(false);
    canManageOperatingExpenses.set(true);
    list.mockClear();
    summary.mockClear();
    ensureConcreteSede.mockClear();

    await TestBed.configureTestingModule({
      imports: [OperatingExpensesPageComponent],
      providers: [
        provideRouter([]),
        {
          provide: SessionContextService,
          useValue: {
            ensureLoaded: () => of({ userId: 1 }),
            canManageOperatingExpenses,
            assignedHeadquarterIds: signal([10]),
            activeHeadquarterId: sedeId,
          },
        },
        {
          provide: OpsBranchContextService,
          useValue: {
            sedeId,
            isUnassignedStaff,
            ensureConcreteSede,
          },
        },
        {
          provide: OperatingExpenseService,
          useValue: { list, summary, delete: () => of(void 0) },
        },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(OperatingExpensesPageComponent);
    component = fixture.componentInstance;
  });

  it('loads list and summary with the concrete global sedeId', async () => {
    fixture.detectChanges();
    await fixture.whenStable();

    expect(ensureConcreteSede).toHaveBeenCalled();
    expect(list).toHaveBeenCalledWith(expect.objectContaining({ headquarterId: 10 }));
    expect(summary).toHaveBeenCalledWith(expect.objectContaining({ headquarterId: 10 }));
    expect(fixture.nativeElement.querySelector('app-headquarter-select')).toBeNull();
  });

  it('reloads when the global sede changes', async () => {
    fixture.detectChanges();
    await fixture.whenStable();
    list.mockClear();
    summary.mockClear();

    sedeId.set(22);
    fixture.detectChanges();
    await fixture.whenStable();

    expect(list).toHaveBeenCalledWith(expect.objectContaining({ headquarterId: 22 }));
    expect(summary).toHaveBeenCalledWith(expect.objectContaining({ headquarterId: 22 }));
  });

  it('blocks unassigned staff without querying expenses', async () => {
    isUnassignedStaff.set(true);
    fixture.detectChanges();
    await fixture.whenStable();

    expect(list).not.toHaveBeenCalled();
    expect(component.staffUnassigned()).toBe(true);
    expect(fixture.nativeElement.textContent).toContain('No tienes sede asignada');
  });
});
