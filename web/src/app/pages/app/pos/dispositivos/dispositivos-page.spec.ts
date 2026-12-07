import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import { SessionContextService } from '../../../../core/auth/session-context.service';
import { OpsBranchContextService } from '../../../../core/ops/ops-branch-context.service';
import { PosAdminService } from '../../../../core/pos/pos-admin.service';
import { DispositivosPageComponent } from './dispositivos-page';

describe('DispositivosPageComponent', () => {
  const sedeId = signal<number | null>(10);
  const isUnassignedStaff = signal(false);
  const ensureConcreteSede = vi.fn();
  const listDevices = vi.fn(() =>
    of({
      items: [
        {
          id: 'd1',
          visibleCode: 'TAB-1',
          deviceName: 'Caja 1',
          headquarterId: 10,
          appVersion: '1.0',
          status: 'ACTIVE',
        },
      ],
      metadata: null,
    }),
  );

  let fixture: ComponentFixture<DispositivosPageComponent>;

  beforeEach(async () => {
    sedeId.set(10);
    isUnassignedStaff.set(false);
    ensureConcreteSede.mockClear();
    listDevices.mockClear();

    await TestBed.configureTestingModule({
      imports: [DispositivosPageComponent],
      providers: [
        provideRouter([]),
        {
          provide: SessionContextService,
          useValue: {
            ensureLoaded: () => of({ userId: 1 }),
            isAdmin: () => true,
          },
        },
        {
          provide: OpsBranchContextService,
          useValue: { sedeId, isUnassignedStaff, ensureConcreteSede },
        },
        {
          provide: PosAdminService,
          useValue: { listDevices, revokeDevice: () => of(void 0) },
        },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(DispositivosPageComponent);
  });

  it('lists devices for the concrete sede and removes sede filter/column', async () => {
    fixture.detectChanges();
    await fixture.whenStable();

    expect(ensureConcreteSede).toHaveBeenCalled();
    expect(listDevices).toHaveBeenCalledWith(expect.objectContaining({ headquarterId: 10 }));
    expect(fixture.nativeElement.querySelector('app-headquarter-select')).toBeNull();
    expect(fixture.nativeElement.textContent).not.toContain('Filtrar por sede');
    const headers = Array.from(
      fixture.nativeElement.querySelectorAll('thead th') as NodeListOf<HTMLElement>,
    ).map((th) => th.textContent?.trim());
    expect(headers).not.toContain('Sede');
  });

  it('reloads when the global sede changes', async () => {
    fixture.detectChanges();
    await fixture.whenStable();
    listDevices.mockClear();

    sedeId.set(18);
    fixture.detectChanges();
    await fixture.whenStable();

    expect(listDevices).toHaveBeenCalledWith(expect.objectContaining({ headquarterId: 18 }));
  });
});
