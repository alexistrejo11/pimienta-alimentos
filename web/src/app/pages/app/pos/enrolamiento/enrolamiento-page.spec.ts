import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of } from 'rxjs';

import { SessionContextService } from '../../../../core/auth/session-context.service';
import { OpsBranchContextService } from '../../../../core/ops/ops-branch-context.service';
import { PosAdminService } from '../../../../core/pos/pos-admin.service';
import { EnrolamientoPageComponent } from './enrolamiento-page';

describe('EnrolamientoPageComponent', () => {
  const sedeId = signal<number | null>(10);
  const isUnassignedStaff = signal(false);
  const ensureConcreteSede = vi.fn();
  const createEnrollmentCode = vi.fn(() =>
    of({ code: 'ABC123', headquarterId: 10, expiresAt: '2026-12-07T12:00:00Z' }),
  );

  let fixture: ComponentFixture<EnrolamientoPageComponent>;
  let component: EnrolamientoPageComponent;

  beforeEach(async () => {
    sedeId.set(10);
    isUnassignedStaff.set(false);
    ensureConcreteSede.mockClear();
    createEnrollmentCode.mockClear();

    await TestBed.configureTestingModule({
      imports: [EnrolamientoPageComponent],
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
          provide: PosAdminService,
          useValue: { createEnrollmentCode },
        },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(EnrolamientoPageComponent);
    component = fixture.componentInstance;
  });

  it('silently stamps headquarterId from context and hides the branch selector', async () => {
    fixture.detectChanges();
    await fixture.whenStable();

    expect(ensureConcreteSede).toHaveBeenCalled();
    expect(fixture.nativeElement.querySelector('app-headquarter-select')).toBeNull();

    component.emitir();
    await fixture.whenStable();

    expect(createEnrollmentCode).toHaveBeenCalledWith({ headquarterId: 10 });
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Código emitido');
    expect(fixture.nativeElement.textContent).not.toContain('Código para');
  });

  it('clears the last emitted code when the global sede changes', async () => {
    fixture.detectChanges();
    await fixture.whenStable();

    component.emitir();
    await fixture.whenStable();
    expect(component.lastCode()?.code).toBe('ABC123');

    sedeId.set(11);
    fixture.detectChanges();
    await fixture.whenStable();

    expect(component.lastCode()).toBeNull();
    expect(fixture.nativeElement.textContent).not.toContain('Código emitido');
  });
});
