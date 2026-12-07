import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import { SessionContextService } from '../../core/auth/session-context.service';
import { InventoryService } from '../../core/inventory/inventory.service';
import { OperatingExpenseService } from '../../core/operating-expenses/expense.service';
import { OpsBranchContextService } from '../../core/ops/ops-branch-context.service';
import { PosAdminService } from '../../core/pos/pos-admin.service';
import { DashboardPageComponent } from './dashboard-page';

describe('DashboardPageComponent', () => {
  const sedeId = signal<number | null>(10);
  const isUnassignedStaff = signal(false);
  const canViewPosFinancials = signal(true);
  const ensureConcreteSede = vi.fn();
  const reportSummary = vi.fn(() => of({ rows: [] }));
  const reportSales = vi.fn(() => of({ items: [], metadata: null }));
  const expenseSummary = vi.fn(() => of({ totalAmount: 0, byCategory: [], byDay: [], topCategory: null }));
  const getDashboard = vi.fn(() =>
    of({
      skuCount: 1,
      lowStockCount: 0,
      outOfStockCount: 0,
      totalAvailableQuantity: 5,
      totalStockValue: 10,
    }),
  );

  let fixture: ComponentFixture<DashboardPageComponent>;
  let component: DashboardPageComponent;

  beforeEach(async () => {
    sedeId.set(10);
    isUnassignedStaff.set(false);
    canViewPosFinancials.set(true);
    ensureConcreteSede.mockClear();
    reportSummary.mockClear();
    reportSales.mockClear();
    expenseSummary.mockClear();
    getDashboard.mockClear();

    await TestBed.configureTestingModule({
      imports: [DashboardPageComponent],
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
          useValue: {
            sedeId,
            isUnassignedStaff,
            ensureConcreteSede,
          },
        },
        {
          provide: PosAdminService,
          useValue: { reportSummary, reportSales },
        },
        {
          provide: OperatingExpenseService,
          useValue: { summary: expenseSummary },
        },
        {
          provide: InventoryService,
          useValue: { getDashboard },
        },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(DashboardPageComponent);
    component = fixture.componentInstance;
  });

  it('loads POS, expenses, and inventory for the concrete global sede', async () => {
    fixture.detectChanges();
    await fixture.whenStable();

    expect(ensureConcreteSede).toHaveBeenCalled();
    expect(reportSummary).toHaveBeenCalledWith(10, expect.any(String), expect.any(String));
    expect(expenseSummary).toHaveBeenCalledWith(expect.objectContaining({ headquarterId: 10 }));
    expect(getDashboard).toHaveBeenCalledWith(10);
    expect(reportSales).toHaveBeenCalledWith(expect.objectContaining({ headquarterId: 10 }));
    expect(fixture.nativeElement.querySelector('app-headquarter-select')).toBeNull();
  });

  it('reloads metrics when the global sede changes', async () => {
    fixture.detectChanges();
    await fixture.whenStable();
    reportSummary.mockClear();
    expenseSummary.mockClear();
    getDashboard.mockClear();
    reportSales.mockClear();

    sedeId.set(22);
    fixture.detectChanges();
    await fixture.whenStable();

    expect(reportSummary).toHaveBeenCalledWith(22, expect.any(String), expect.any(String));
    expect(expenseSummary).toHaveBeenCalledWith(expect.objectContaining({ headquarterId: 22 }));
    expect(getDashboard).toHaveBeenCalledWith(22);
    expect(reportSales).toHaveBeenCalledWith(expect.objectContaining({ headquarterId: 22 }));
  });

  it('blocks unassigned staff without querying dashboard APIs', async () => {
    isUnassignedStaff.set(true);
    fixture.detectChanges();
    await fixture.whenStable();

    expect(component.staffUnassigned()).toBe(true);
    expect(reportSummary).not.toHaveBeenCalled();
    expect(getDashboard).not.toHaveBeenCalled();
    expect(fixture.nativeElement.textContent).toContain('No tienes sede asignada');
  });
});
