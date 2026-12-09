import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';

import { OpsBranchContextService } from '../../../core/ops/ops-branch-context.service';
import { OpsBranchSwitcherComponent } from './ops-branch-switcher';

describe('OpsBranchSwitcherComponent', () => {
  const loading = signal(false);
  const availableSedes = signal<readonly { id: number; name: string }[]>([]);
  const sedeId = signal<number | null>(null);
  const sedeName = signal('—');
  const canSwitch = signal(false);
  const isUnassignedStaff = signal(false);
  const select = vi.fn();

  let fixture: ComponentFixture<OpsBranchSwitcherComponent>;

  beforeEach(async () => {
    loading.set(false);
    availableSedes.set([]);
    sedeId.set(null);
    sedeName.set('—');
    canSwitch.set(false);
    isUnassignedStaff.set(false);
    select.mockClear();

    await TestBed.configureTestingModule({
      imports: [OpsBranchSwitcherComponent],
      providers: [
        {
          provide: OpsBranchContextService,
          useValue: {
            loading,
            availableSedes,
            sedeId,
            sedeName,
            canSwitch,
            isUnassignedStaff,
            select,
          },
        },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(OpsBranchSwitcherComponent);
  });

  it('shows loading copy while catalog is empty', async () => {
    loading.set(true);
    fixture.detectChanges();
    await fixture.whenStable();
    expect(fixture.nativeElement.textContent).toContain('Cargando sede…');
  });

  it('shows unassigned staff empty state', async () => {
    isUnassignedStaff.set(true);
    fixture.detectChanges();
    await fixture.whenStable();
    expect(fixture.nativeElement.textContent).toContain('Sin sede asignada');
  });

  it('shows empty catalog message for admin/director with no HQs', async () => {
    fixture.detectChanges();
    await fixture.whenStable();
    expect(fixture.nativeElement.textContent).toContain('No hay sedes disponibles');
  });

  it('renders a read-only badge when only one sede is available', async () => {
    availableSedes.set([{ id: 3, name: 'Centro' }]);
    sedeId.set(3);
    sedeName.set('Centro');
    canSwitch.set(false);
    fixture.detectChanges();
    await fixture.whenStable();

    expect(fixture.nativeElement.querySelector('select')).toBeNull();
    expect(fixture.nativeElement.textContent).toContain('Sede');
    expect(fixture.nativeElement.textContent).toContain('Centro');
  });

  it('renders a select when multiple sedes are available and forwards changes', async () => {
    availableSedes.set([
      { id: 1, name: 'Uno' },
      { id: 2, name: 'Dos' },
    ]);
    sedeId.set(1);
    sedeName.set('Uno');
    canSwitch.set(true);
    fixture.detectChanges();
    await fixture.whenStable();

    const selectEl = fixture.nativeElement.querySelector('select') as HTMLSelectElement;
    expect(selectEl).toBeTruthy();
    selectEl.value = selectEl.options[1].value;
    selectEl.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    // ngModelChange path via component method
    fixture.componentInstance['onSelect'](2);
    expect(select).toHaveBeenCalledWith(2);
  });
});
