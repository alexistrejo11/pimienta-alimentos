import { signal } from '@angular/core';
import { Component, input, output } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FormsModule } from '@angular/forms';
import { of } from 'rxjs';

import { SessionContextService } from '../../../../core/auth/session-context.service';
import { InventoryService } from '../../../../core/inventory/inventory.service';
import { OpsBranchContextService } from '../../../../core/ops/ops-branch-context.service';
import { RegistrarMovimientoModalComponent } from './registrar-movimiento-modal';

@Component({
  selector: 'app-item-select',
  template: '',
})
class StubItemSelect {
  readonly value = input<number | null>(null);
  readonly valueChange = output<number | null>();
  readonly itemChange = output<unknown>();
}

describe('RegistrarMovimientoModalComponent', () => {
  const sedeId = signal<number | null>(10);
  const ensureConcreteSede = vi.fn();
  const searchLocations = vi.fn(() =>
    of({
      items: [
        { id: 7, code: 'Bodega', name: 'Principal', headquarterId: 10 },
        { id: 8, code: 'POS', name: 'Caja', headquarterId: 10 },
      ],
      metadata: null,
    }),
  );

  let fixture: ComponentFixture<RegistrarMovimientoModalComponent>;
  let component: RegistrarMovimientoModalComponent;

  beforeEach(async () => {
    sedeId.set(10);
    ensureConcreteSede.mockClear();
    searchLocations.mockClear();

    await TestBed.configureTestingModule({
      imports: [RegistrarMovimientoModalComponent],
      providers: [
        {
          provide: SessionContextService,
          useValue: {
            isAdmin: () => true,
            userId: () => 1,
          },
        },
        {
          provide: OpsBranchContextService,
          useValue: { sedeId, ensureConcreteSede },
        },
        {
          provide: InventoryService,
          useValue: {
            searchLocations,
            stockIn: () => of({}),
            stockOut: () => of({}),
            createInitialStock: () => of({}),
            adjustment: () => of({}),
          },
        },
      ],
    })
      .overrideComponent(RegistrarMovimientoModalComponent, {
        set: { imports: [FormsModule, StubItemSelect] },
      })
      .compileComponents();

    fixture = TestBed.createComponent(RegistrarMovimientoModalComponent);
    component = fixture.componentInstance;
  });

  it('filters locations by the global sede and hides the branch selector', async () => {
    fixture.detectChanges();
    await fixture.whenStable();

    expect(ensureConcreteSede).toHaveBeenCalled();
    expect(searchLocations).toHaveBeenCalledWith(
      expect.objectContaining({ headquarterId: 10 }),
    );
    expect(fixture.nativeElement.querySelector('app-headquarter-select')).toBeNull();
    expect(component.locations().map((loc) => loc.id)).toEqual([7, 8]);
  });

  it('reloads locations for the active sede when switching movement kind', async () => {
    fixture.detectChanges();
    await fixture.whenStable();
    searchLocations.mockClear();

    component.selectKind('exit');
    await fixture.whenStable();

    expect(searchLocations).toHaveBeenCalledWith(
      expect.objectContaining({ headquarterId: 10 }),
    );
  });
});
