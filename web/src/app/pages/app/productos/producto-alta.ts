import { Component, OnInit, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Observable, catchError, debounceTime, finalize, map, of, switchMap } from 'rxjs';

import { markFormPristine } from '../../../core/forms/mark-form-pristine';
import { PosCatalogService } from '../../../core/headquarters/pos-catalog.service';
import { parseApiError, type ParsedApiError } from '../../../core/http/parse-api-error';
import { itemStatusLabel, itemUnitLabel, stockPolicyLabel } from '../../../core/i18n/enum-labels';
import type { ItemUnit } from '../../../core/model/inventory/inventory.enums';
import type { PosSaleCategoryResponse } from '../../../core/model/pos/pos.dto';
import type { StockPolicy } from '../../../core/model/pos/pos.enums';
import type { ProductResponse } from '../../../core/model/product/product.dto';
import { verySimilarProducts } from '../../../core/product/product-match';
import { ProductSearchService } from '../../../core/product/product-search.service';
import { ProductService } from '../../../core/product/product.service';
import { ApiFormErrorComponent } from '../../../shared/ui/api-form-error/api-form-error';
import { CODE_CONFLICTS, PRODUCT_UNITS, sedeCategories } from './producto-ficha';

export interface ProductCreated {
  productId: number;
  masterOnly: boolean;
}

function looksLikeCode(term: string): boolean {
  return /^\d{6,}$/.test(term) || /^caf-\d+$/i.test(term);
}

function isUncertainFailure(err: ParsedApiError): boolean {
  return err.httpStatus === 0 || err.httpStatus === 408 || err.httpStatus === 502 || err.httpStatus === 504;
}

/** New product form. One request: either the master alone or the master with its first offer. */
@Component({
  selector: 'app-producto-alta',
  imports: [ReactiveFormsModule, ApiFormErrorComponent],
  templateUrl: './producto-alta.html',
})
export class ProductoAltaComponent implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly products = inject(ProductService);
  private readonly search = inject(ProductSearchService);
  private readonly posCatalog = inject(PosCatalogService);

  readonly headquarterId = input.required<number>();
  readonly headquarterName = input('');
  readonly categories = input<readonly PosSaleCategoryResponse[]>([]);
  readonly canCreateMasterOnly = input(false);
  readonly initialTerm = input('');

  readonly created = output<ProductCreated>();
  readonly openProduct = output<number>();

  readonly units = PRODUCT_UNITS;
  readonly stockPolicies: StockPolicy[] = ['CONTROLLED', 'NOT_CONTROLLED'];
  readonly itemStatusLabel = itemStatusLabel;
  readonly itemUnitLabel = itemUnitLabel;
  readonly stockPolicyLabel = stockPolicyLabel;

  readonly masterOnly = signal(false);
  readonly saving = signal(false);
  readonly error = signal<ParsedApiError | null>(null);
  readonly hint = signal('');
  readonly owner = signal<ProductResponse | null>(null);
  readonly similar = signal<ProductResponse[]>([]);
  readonly uncertain = signal(false);
  readonly barcodeOwner = signal<ProductResponse | null>(null);

  readonly choices = computed(() => sedeCategories(this.categories(), this.headquarterId()));

  readonly form = this.fb.group({
    name: this.fb.nonNullable.control('', [Validators.required, Validators.maxLength(300)]),
    barcode: this.fb.nonNullable.control('', Validators.maxLength(64)),
    unit: this.fb.nonNullable.control<ItemUnit>('PIECE', Validators.required),
    description: this.fb.nonNullable.control('', Validators.maxLength(4000)),
    trackStock: this.fb.nonNullable.control(false),
    salePrice: this.fb.control<number | null>(null, Validators.min(0)),
    categoryId: this.fb.nonNullable.control(0),
    available: this.fb.nonNullable.control(true),
    stockPolicy: this.fb.nonNullable.control<StockPolicy>('NOT_CONTROLLED'),
  });

  constructor() {
    effect(() => {
      const choices = this.choices();
      untracked(() => {
        const control = this.form.controls.categoryId;
        if (!choices.some((c) => c.id === control.value)) control.setValue(choices[0]?.id ?? 0, { emitEvent: false });
      });
    });

    this.form.controls.name.valueChanges
      .pipe(
        debounceTime(350),
        switchMap((name) =>
          name.trim().length < 3
            ? of([] as ProductResponse[])
            : this.search.search(name).pipe(
                map((result) => verySimilarProducts(result.matches.map((m) => m.product), name)),
                catchError(() => of([] as ProductResponse[])),
              ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe((rows) => this.similar.set(rows));

    this.form.controls.barcode.valueChanges
      .pipe(
        debounceTime(350),
        switchMap((code) =>
          code.trim() ? this.search.findByCode(code).pipe(catchError(() => of(null))) : of(null),
        ),
        takeUntilDestroyed(),
      )
      .subscribe((owner) => this.barcodeOwner.set(owner));
  }

  ngOnInit(): void {
    const term = this.initialTerm().trim();
    if (term) {
      if (looksLikeCode(term)) this.form.controls.barcode.setValue(term);
      else this.form.controls.name.setValue(term);
    }
    if (this.canCreateMasterOnly() && !this.choices().length) this.masterOnly.set(true);
    markFormPristine(this.form);
  }

  get dirty(): boolean {
    return this.form.dirty;
  }

  submit(): void {
    if (this.saving() || this.uncertain()) return;
    this.error.set(null);
    this.hint.set('');
    this.owner.set(null);
    const masterOnly = this.masterOnly() && this.canCreateMasterOnly();
    const v = this.form.getRawValue();
    if (this.form.invalid || !v.name.trim()) {
      this.form.markAllAsTouched();
      this.hint.set('Revisa los datos del producto.');
      return;
    }
    const global = {
      name: v.name.trim(),
      barcode: v.barcode.trim() || undefined,
      unit: v.unit,
      description: v.description.trim() || undefined,
    };

    let request$: Observable<number>;
    if (masterOnly) {
      request$ = this.products.create({ ...global, trackStock: v.trackStock }).pipe(map((p) => p.id));
    } else {
      if (v.salePrice == null || v.salePrice < 0) {
        this.hint.set('Indica el precio de venta en esta sede.');
        return;
      }
      if (!this.choices().some((c) => c.id === v.categoryId)) {
        this.hint.set('Elige una categoría activa de esta sede.');
        return;
      }
      request$ = this.posCatalog
        .createPosProduct(this.headquarterId(), {
          ...global,
          salePrice: v.salePrice,
          posSaleCategoryId: v.categoryId,
          available: v.available,
          stockPolicy: v.stockPolicy,
        })
        .pipe(map((created) => created.id));
    }

    this.saving.set(true);
    request$.pipe(finalize(() => this.saving.set(false))).subscribe({
      next: (productId) => {
        markFormPristine(this.form);
        this.created.emit({ productId, masterOnly });
      },
      error: (err: unknown) => {
        const parsed = parseApiError(err);
        this.error.set(parsed);
        if (isUncertainFailure(parsed)) this.uncertain.set(true);
        else if (!CODE_CONFLICTS.includes(parsed.errorCode ?? '')) return;
        if (!global.barcode) return;
        this.search.findByCode(global.barcode).subscribe({
          next: (owner) => this.owner.set(owner),
          error: () => undefined,
        });
      },
    });
  }

  acknowledgeUncertain(): void {
    this.uncertain.set(false);
    this.error.set(null);
    this.owner.set(null);
  }
}
