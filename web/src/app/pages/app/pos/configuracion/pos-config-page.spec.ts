import { signal } from '@angular/core';
import { FormControl, FormGroup } from '@angular/forms';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import { SessionContextService } from '../../../../core/auth/session-context.service';
import { OpsBranchContextService } from '../../../../core/ops/ops-branch-context.service';
import { PosCatalogService } from '../../../../core/headquarters/pos-catalog.service';
import { openAmountSettingsValidator, PosConfigPageComponent } from './pos-config-page';

describe('Open Product settings validation', () => {
  function form(enabled: boolean, categories: string[]): FormGroup {
    return new FormGroup(
      {
        allowOpenProducts: new FormControl(enabled),
        openAmountCategories: new FormControl(categories),
      },
      { validators: openAmountSettingsValidator },
    );
  }

  it('requires one category when monto abierto is enabled', () => {
    expect(form(true, []).hasError('openAmountCategoriesRequired')).toBe(true);
    expect(form(false, []).valid).toBe(true);
  });

  it('rejects duplicates ignoring case and categories over 64 characters', () => {
    expect(form(false, ['Bebidas', ' bebidas ']).hasError('duplicateOpenAmountCategories')).toBe(
      true,
    );
    expect(form(false, ['x'.repeat(65)]).hasError('openAmountCategoryTooLong')).toBe(true);
  });
});

describe('PosConfigPageComponent', () => {
  const sedeId = signal<number | null>(10);
  const isUnassignedStaff = signal(false);
  const ensureConcreteSede = vi.fn();
  const getSettings = vi.fn(() =>
    of({
      currency: 'MXN',
      catalogStaleWarnHours: 24,
      catalogStaleBlockHours: 72,
      openAmountCategories: [],
      allowOpenProducts: false,
      stockless: false,
      highSaleWarningCentavos: 1_000_000,
      highChangeWarningCentavos: 100_000,
    }),
  );
  const listCategories = vi.fn(() => of([]));
  const updateSettings = vi.fn(() => of({}));

  let fixture: ComponentFixture<PosConfigPageComponent>;

  beforeEach(async () => {
    sedeId.set(10);
    isUnassignedStaff.set(false);
    ensureConcreteSede.mockClear();
    getSettings.mockClear();
    listCategories.mockClear();

    await TestBed.configureTestingModule({
      imports: [PosConfigPageComponent],
      providers: [
        provideRouter([]),
        {
          provide: SessionContextService,
          useValue: { ensureLoaded: () => of({ userId: 1 }) },
        },
        {
          provide: OpsBranchContextService,
          useValue: { sedeId, isUnassignedStaff, ensureConcreteSede },
        },
        {
          provide: PosCatalogService,
          useValue: { getSettings, listCategories, updateSettings },
        },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(PosConfigPageComponent);
  });

  it('loads settings for the concrete global sede without a branch selector', async () => {
    fixture.detectChanges();
    await fixture.whenStable();

    expect(ensureConcreteSede).toHaveBeenCalled();
    expect(getSettings).toHaveBeenCalledWith(10);
    expect(fixture.nativeElement.querySelector('app-headquarter-select')).toBeNull();
  });

  it('reloads settings when the global sede changes', async () => {
    fixture.detectChanges();
    await fixture.whenStable();
    getSettings.mockClear();

    sedeId.set(44);
    fixture.detectChanges();
    await fixture.whenStable();

    expect(getSettings).toHaveBeenCalledWith(44);
  });
});
