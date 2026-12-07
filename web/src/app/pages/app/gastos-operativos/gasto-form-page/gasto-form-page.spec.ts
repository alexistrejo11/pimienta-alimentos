import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import { SessionContextService } from '../../../../core/auth/session-context.service';
import { OpsBranchContextService } from '../../../../core/ops/ops-branch-context.service';
import { OperatingExpenseService } from '../../../../core/operating-expenses/expense.service';
import { OperatingExpenseFormPageComponent } from './gasto-form-page';

describe('OperatingExpenseFormPageComponent', () => {
  const sedeId = signal<number | null>(15);
  const isUnassignedStaff = signal(false);
  const canManageOperatingExpenses = signal(true);
  const create = vi.fn(() => of({ id: 1 }));
  const update = vi.fn(() => of({ id: 2 }));
  const getById = vi.fn(() =>
    of({
      id: 2,
      headquarterId: 99,
      amount: '10.00',
      category: 'RENT',
      concept: 'Renta',
      notes: null,
      occurredOn: '2026-12-01',
      attachments: [],
    }),
  );
  const ensureConcreteSede = vi.fn();

  let fixture: ComponentFixture<OperatingExpenseFormPageComponent>;
  let component: OperatingExpenseFormPageComponent;

  beforeEach(async () => {
    sedeId.set(15);
    isUnassignedStaff.set(false);
    canManageOperatingExpenses.set(true);
    create.mockClear();
    update.mockClear();
    getById.mockClear();
    ensureConcreteSede.mockClear();

    await TestBed.configureTestingModule({
      imports: [OperatingExpenseFormPageComponent],
      providers: [
        provideRouter([{ path: '**', component: OperatingExpenseFormPageComponent }]),
        {
          provide: SessionContextService,
          useValue: {
            ensureLoaded: () => of({ userId: 1 }),
            canManageOperatingExpenses,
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
          useValue: { create, update, getById },
        },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(OperatingExpenseFormPageComponent);
    component = fixture.componentInstance;
  });

  it('stamps headquarterId from global context on create and hides sede UI', async () => {
    fixture.detectChanges();
    await fixture.whenStable();

    expect(ensureConcreteSede).toHaveBeenCalled();
    expect(component.form.controls.headquarterId.value).toBe(15);
    expect(fixture.nativeElement.querySelector('app-headquarter-select')).toBeNull();
    expect(fixture.nativeElement.textContent).not.toContain('Todas las sedes');

    component.form.patchValue({
      amount: 25,
      category: 'RENT',
      concept: 'Agua',
      notes: '',
      occurredOn: '2026-12-06',
    });
    component.submit();
    await fixture.whenStable();

    expect(create).toHaveBeenCalledWith(
      expect.objectContaining({ headquarterId: 15, concept: 'Agua' }),
      [],
    );
  });

  it('keeps the loaded expense headquarterId on edit without a scope picker', async () => {
    fixture.detectChanges();
    await fixture.whenStable();
    expect(component.form.controls.headquarterId.value).toBe(15);

    component['expenseId'].set(2);
    component['loadOperatingExpense'](2);
    await fixture.whenStable();

    expect(getById).toHaveBeenCalledWith(2);
    expect(component.form.controls.headquarterId.value).toBe(99);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('app-headquarter-select')).toBeNull();
  });

  it('blocks unassigned staff before showing the form', async () => {
    isUnassignedStaff.set(true);
    fixture.detectChanges();
    await fixture.whenStable();

    expect(component.staffUnassigned()).toBe(true);
    expect(fixture.nativeElement.textContent).toContain('No tienes sede asignada');
    expect(create).not.toHaveBeenCalled();
  });
});
