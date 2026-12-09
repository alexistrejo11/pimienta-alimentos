import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import { SessionContextService } from '../../../core/auth/session-context.service';
import { HeadquarterLookupService } from '../../../core/headquarters/headquarter-lookup.service';
import { OpsBranchContextService } from '../../../core/ops/ops-branch-context.service';
import { SupplierService } from '../../../core/suppliers/supplier.service';
import { ProveedoresPageComponent } from './proveedores-page';

describe('ProveedoresPageComponent', () => {
  const sedeId = signal<number | null>(10);
  const isUnassignedStaff = signal(false);
  const ensureConcreteSede = vi.fn();
  const list = vi.fn(() =>
    of({
      items: [
        {
          id: 1,
          name: 'Acme',
          phone: '555',
          brand: 'Marca',
          headquarters: [{ headquarterId: 10, active: true }],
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

  let fixture: ComponentFixture<ProveedoresPageComponent>;
  let component: ProveedoresPageComponent;

  beforeEach(async () => {
    sedeId.set(10);
    isUnassignedStaff.set(false);
    ensureConcreteSede.mockClear();
    list.mockClear();

    await TestBed.configureTestingModule({
      imports: [ProveedoresPageComponent],
      providers: [
        provideRouter([]),
        {
          provide: SessionContextService,
          useValue: {
            ensureLoaded: () => of({ userId: 1 }),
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
          provide: SupplierService,
          useValue: { list, delete: () => of(void 0) },
        },
        {
          provide: HeadquarterLookupService,
          useValue: {
            name: (id: number) => `Sede ${id}`,
            ensureLoaded: () => Promise.resolve(),
          },
        },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(ProveedoresPageComponent);
    component = fixture.componentInstance;
  });

  it('lists suppliers for the concrete global sede and keeps the Sedes column', async () => {
    fixture.detectChanges();
    await fixture.whenStable();

    expect(ensureConcreteSede).toHaveBeenCalled();
    expect(list).toHaveBeenCalledWith(expect.objectContaining({ headquarterId: 10 }));
    expect(fixture.nativeElement.querySelector('app-headquarter-select')).toBeNull();
    expect(fixture.nativeElement.textContent).toContain('Sedes');
    expect(fixture.nativeElement.textContent).toContain('Sede 10');
  });

  it('reloads when the global sede changes', async () => {
    fixture.detectChanges();
    await fixture.whenStable();
    list.mockClear();

    sedeId.set(33);
    fixture.detectChanges();
    await fixture.whenStable();

    expect(list).toHaveBeenCalledWith(expect.objectContaining({ headquarterId: 33 }));
  });

  it('blocks unassigned staff without querying suppliers', async () => {
    isUnassignedStaff.set(true);
    fixture.detectChanges();
    await fixture.whenStable();

    expect(component.staffUnassigned()).toBe(true);
    expect(list).not.toHaveBeenCalled();
    expect(fixture.nativeElement.textContent).toContain('No tienes sede asignada');
  });
});
