import { signal } from '@angular/core';
import { Component, input, output } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FormsModule } from '@angular/forms';
import { NgTemplateOutlet } from '@angular/common';
import { of } from 'rxjs';

import { SessionContextService } from '../../../../core/auth/session-context.service';
import { OpsBranchContextService } from '../../../../core/ops/ops-branch-context.service';
import { posDiscountModeLabel } from '../../../../core/i18n/enum-labels';
import type { PosSaleReportResponse } from '../../../../core/model/pos/pos.dto';
import { PosAdminService } from '../../../../core/pos/pos-admin.service';
import { DataStateComponent } from '../../../../shared/ui/data-state/data-state';
import { PageHeaderComponent } from '../../../../shared/ui/page-header/page-header';
import { VentasPageComponent, posSalesIncludeFilter } from './ventas-page';

@Component({
  selector: 'app-product-select',
  template: '',
})
class StubProductSelect {
  readonly label = input('');
  readonly placeholder = input('');
  readonly value = input<number | null>(null);
  readonly valueChange = output<number | null>();
}

function saleFixture(overrides: Partial<PosSaleReportResponse> = {}): PosSaleReportResponse {
  return {
    saleId: 'sale-1',
    eventId: 'evt-1',
    headquarterId: 10,
    deviceId: 'dev-1',
    shiftId: 'shift-1',
    cashierOperatorId: 1,
    folio: 'F-100',
    grossCentavos: 15000,
    discountCentavos: 0,
    totalCentavos: 15000,
    status: 'COMPLETED',
    syncStatus: 'SYNCED',
    occurredAt: '2026-11-17T12:00:00Z',
    lines: [
      {
        lineId: 'line-1',
        productId: 7,
        lineType: 'CATALOG',
        productName: 'Torta de jamón',
        saleCategory: 'COMIDA',
        quantity: 1,
        unitPriceCentavos: 15000,
        subtotalCentavos: 15000,
        unitCostCentavos: 4200,
      },
    ],
    ...overrides,
  };
}

describe('Ventas POS discount filter', () => {
  it('sends discountedOnly for any discounted or courtesy ticket', () => {
    const filter = posSalesIncludeFilter('discounted');
    expect(filter.discountedOnly).toBe(true);
    expect(filter.courtesyOnly).toBe(false);
  });

  it('sends courtesyOnly only for full courtesies', () => {
    const filter = posSalesIncludeFilter('courtesy');
    expect(filter.courtesyOnly).toBe(true);
    expect(filter.discountedOnly).toBe(false);
  });

  it('labels the three discount modes in Spanish', () => {
    expect(posDiscountModeLabel('FULL_COURTESY')).toBe('Cortesía total');
    expect(posDiscountModeLabel('AT_COST')).toBe('Cobro al costo');
    expect(posDiscountModeLabel('TARGET_AMOUNT')).toBe('Monto a cobrar');
    expect(posDiscountModeLabel(null)).toBe('Descuento');
  });
});

describe('VentasPageComponent', () => {
  const sedeId = signal<number | null>(10);
  const isUnassignedStaff = signal(false);
  const ensureConcreteSede = vi.fn();
  const reportSales = vi.fn(() => of({ items: [], metadata: null }));
  const reportProducts = vi.fn(() => of({ items: [], metadata: { totalPages: 1 } }));
  const listOperators = vi.fn(() => of({ items: [], metadata: null }));

  let fixture: ComponentFixture<VentasPageComponent>;
  let component: VentasPageComponent;

  beforeEach(async () => {
    sedeId.set(10);
    isUnassignedStaff.set(false);
    ensureConcreteSede.mockClear();
    reportSales.mockClear();
    reportProducts.mockClear();
    listOperators.mockClear();

    await TestBed.configureTestingModule({
      imports: [VentasPageComponent],
      providers: [
        {
          provide: SessionContextService,
          useValue: {
            ensureLoaded: () => of({ userId: 1 }),
          },
        },
        {
          provide: OpsBranchContextService,
          useValue: { sedeId, isUnassignedStaff, ensureConcreteSede },
        },
        {
          provide: PosAdminService,
          useValue: { listOperators, reportSales, reportProducts },
        },
      ],
    })
      .overrideComponent(VentasPageComponent, {
        set: {
          imports: [
            NgTemplateOutlet,
            FormsModule,
            PageHeaderComponent,
            DataStateComponent,
            StubProductSelect,
          ],
        },
      })
      .compileComponents();

    fixture = TestBed.createComponent(VentasPageComponent);
    component = fixture.componentInstance;
  });

  it('loads reports for the concrete global sede and hides the branch selector', async () => {
    fixture.detectChanges();
    await fixture.whenStable();

    expect(ensureConcreteSede).toHaveBeenCalled();
    expect(reportSales).toHaveBeenCalledWith(expect.objectContaining({ headquarterId: 10 }));
    expect(fixture.nativeElement.querySelector('app-headquarter-select')).toBeNull();
  });

  it('reloads when the global sede changes', async () => {
    fixture.detectChanges();
    await fixture.whenStable();
    reportSales.mockClear();

    sedeId.set(22);
    fixture.detectChanges();
    await fixture.whenStable();

    expect(reportSales).toHaveBeenCalledWith(expect.objectContaining({ headquarterId: 22 }));
  });

  it('opens a modal receipt without costo unitario and pairs Motivo/Autorizó', async () => {
    fixture.detectChanges();
    await fixture.whenStable();

    const discounted = saleFixture({
      saleId: 'sale-discount',
      folio: 'F-DESC',
      grossCentavos: 20000,
      discountCentavos: 5000,
      totalCentavos: 15000,
      discountMode: 'FULL_COURTESY',
      discountReason: 'Cliente frecuente',
      discountAuthorizedByOperatorId: 9,
    });

    component.sales.set([discounted]);
    component.loading.set(false);
    component.openSaleDetail('sale-discount');
    fixture.detectChanges();
    await fixture.whenStable();

    const root = fixture.nativeElement as HTMLElement;
    const modal = root.querySelector('[data-testid="sale-ticket-modal"]');
    expect(modal).toBeTruthy();
    const text = modal?.textContent ?? '';
    expect(text).not.toContain('Costo unitario');
    expect(text).toContain('Torta de jamón');
    expect(text).toContain('Cortesía total');
    expect(text).toMatch(/Motivo:\s*Cliente frecuente/);
    expect(text).toMatch(/Autorizó:\s*Operador #9/);
    expect(root.querySelector('[data-testid="ventas-mobile-list"]')).toBeTruthy();
    expect(root.textContent).toContain('Ver detalle');
  });

  it('keeps basic sale lines without unit cost in the modal', async () => {
    fixture.detectChanges();
    await fixture.whenStable();

    const basic = saleFixture({ saleId: 'sale-basic', folio: 'F-BASIC' });
    component.sales.set([basic]);
    component.loading.set(false);
    component.openSaleDetail('sale-basic');
    fixture.detectChanges();
    await fixture.whenStable();

    const modal = (fixture.nativeElement as HTMLElement).querySelector(
      '[data-testid="sale-ticket-modal"]',
    );
    const text = modal?.textContent ?? '';
    expect(text).not.toContain('Costo unitario');
    expect(text).toContain('Torta de jamón');
    expect(text).not.toMatch(/Motivo:/);
    expect(text).not.toMatch(/Autorizó:/);

    component.closeSaleDetail();
    fixture.detectChanges();
    await fixture.whenStable();
    expect(
      (fixture.nativeElement as HTMLElement).querySelector('[data-testid="sale-ticket-modal"]'),
    ).toBeNull();
  });
});
