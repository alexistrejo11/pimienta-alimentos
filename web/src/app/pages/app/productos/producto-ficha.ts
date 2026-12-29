import { Component, DestroyRef, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Subscription, catchError, debounceTime, finalize, map, of, switchMap } from 'rxjs';

import { markFormPristine } from '../../../core/forms/mark-form-pristine';
import { offerRelation, offerRelationBadge, offerRelationLabel } from '../../../core/headquarters/offer-relation';
import { PosCatalogService } from '../../../core/headquarters/pos-catalog.service';
import { parseApiError, type ParsedApiError } from '../../../core/http/parse-api-error';
import { itemStatusLabel, itemUnitLabel, stockPolicyLabel } from '../../../core/i18n/enum-labels';
import type { ItemUnit } from '../../../core/model/inventory/inventory.enums';
import type { HeadquarterPosCatalogItemResponse, PosSaleCategoryResponse } from '../../../core/model/pos/pos.dto';
import type { StockPolicy } from '../../../core/model/pos/pos.enums';
import type { ProductResponse, ProductUpdateRequest } from '../../../core/model/product/product.dto';
import { verySimilarProducts } from '../../../core/product/product-match';
import { ProductSearchService } from '../../../core/product/product-search.service';
import { ProductService } from '../../../core/product/product.service';
import { ApiFormErrorComponent } from '../../../shared/ui/api-form-error/api-form-error';

export const PRODUCT_UNITS: ItemUnit[] = ['PIECE', 'KG', 'GRAM', 'LITER', 'ML', 'BOX', 'DOZEN', 'METER', 'SQUARE_METER'];
export const CODE_CONFLICTS = ['PRODUCT_BARCODE_ALREADY_EXISTS', 'PRODUCT_SKU_ALREADY_EXISTS'];
export const GENERATED_SKU = /^caf-\d+$/i;

/** Active categories that belong to the given sede. */
export function sedeCategories(categories: readonly PosSaleCategoryResponse[], headquarterId: number): PosSaleCategoryResponse[] {
  return categories.filter((category) => category.active && category.headquarterId === headquarterId);
}

type OfferState = 'loading' | 'ready' | 'error';

/** One product sheet: global master and the offer of the selected sede, saved independently. */
@Component({
  selector: 'app-producto-ficha',
  imports: [ReactiveFormsModule, ApiFormErrorComponent],
  templateUrl: './producto-ficha.html',
})
export class ProductoFichaComponent {
  private readonly fb = inject(FormBuilder);
  private readonly products = inject(ProductService);
  private readonly search = inject(ProductSearchService);
  private readonly posCatalog = inject(PosCatalogService);
  private readonly destroyRef = inject(DestroyRef);

  readonly productId = input.required<number>();
  readonly headquarterId = input.required<number>();
  readonly headquarterName = input('');
  readonly categories = input<readonly PosSaleCategoryResponse[]>([]);
  /** Full global editor (admin). */
  readonly canEditMaster = input(false);
  /** Name and barcode correction previously available from the sede catalog. */
  readonly canCorrectIdentity = input(false);
  readonly canEditOffer = input(false);
  readonly initialNotice = input('');

  readonly changed = output<void>();
  readonly openProduct = output<number>();

  readonly units = PRODUCT_UNITS;
  readonly stockPolicies: StockPolicy[] = ['CONTROLLED', 'NOT_CONTROLLED'];
  readonly itemStatusLabel = itemStatusLabel;
  readonly itemUnitLabel = itemUnitLabel;
  readonly stockPolicyLabel = stockPolicyLabel;
  readonly offerRelationLabel = offerRelationLabel;
  readonly offerRelationBadge = offerRelationBadge;

  readonly product = signal<ProductResponse | null>(null);
  readonly productLoading = signal(true);
  readonly productError = signal<ParsedApiError | null>(null);
  readonly masterSaving = signal(false);
  readonly masterError = signal<ParsedApiError | null>(null);
  readonly masterNotice = signal('');
  readonly conflictOwner = signal<ProductResponse | null>(null);
  readonly similar = signal<ProductResponse[]>([]);

  readonly offer = signal<HeadquarterPosCatalogItemResponse | null>(null);
  readonly retiredOffer = signal<HeadquarterPosCatalogItemResponse | null>(null);
  readonly offerState = signal<OfferState>('loading');
  readonly offerSaving = signal(false);
  readonly offerError = signal<ParsedApiError | null>(null);
  readonly offerNotice = signal('');
  readonly offerHint = signal('');
  /** Context the loaded offer belongs to; writes must match it. */
  private offerContext = '';

  readonly masterForm = this.fb.nonNullable.group({
    name: ['', [Validators.required, Validators.maxLength(300)]],
    sku: ['', [Validators.required, Validators.maxLength(64)]],
    barcode: ['', Validators.maxLength(64)],
    unit: ['PIECE' as ItemUnit, Validators.required],
    description: ['', Validators.maxLength(4000)],
    trackStock: [false],
  });

  readonly offerForm = this.fb.group({
    saleCategory: this.fb.nonNullable.control('', Validators.required),
    salePrice: this.fb.control<number | null>(null, [Validators.required, Validators.min(0)]),
    available: this.fb.nonNullable.control(true),
    stockPolicy: this.fb.nonNullable.control<StockPolicy>('NOT_CONTROLLED', Validators.required),
  });

  private readonly masterValue = toSignal(this.masterForm.valueChanges, { initialValue: null });
  private readonly policyValue = toSignal(this.offerForm.controls.stockPolicy.valueChanges, {
    initialValue: 'NOT_CONTROLLED' as StockPolicy,
  });

  readonly canWriteMaster = computed(() => this.canEditMaster() || this.canCorrectIdentity());
  readonly skuChanged = computed(() => {
    this.masterValue();
    const current = this.product();
    return !!current && this.masterForm.controls.sku.value.trim() !== current.sku;
  });
  readonly skuReserved = computed(() => {
    this.masterValue();
    return this.skuChanged() && GENERATED_SKU.test(this.masterForm.controls.sku.value.trim());
  });
  readonly relation = computed(() => offerRelation(this.offer(), this.retiredOffer()));
  readonly hasOffer = computed(() => this.offer() != null);
  readonly choices = computed(() => sedeCategories(this.categories(), this.headquarterId()));
  readonly categoryOptions = computed(() => {
    const names = this.choices().map((category) => category.name);
    const stored = this.offer()?.saleCategory;
    if (stored && !names.includes(stored)) names.unshift(stored);
    return names;
  });
  readonly needsStockLink = computed(() => this.policyValue() === 'CONTROLLED' && this.product()?.trackStock === false);
  readonly canIncorporate = computed(() => this.product()?.status === 'ACTIVE');

  private productSub?: Subscription;
  private offerSub?: Subscription;
  private conflictSub?: Subscription;

  constructor() {
    effect(() => {
      const id = this.productId();
      untracked(() => this.loadProduct(id));
    });
    effect(() => {
      const product = this.product();
      const hq = this.headquarterId();
      const id = this.productId();
      untracked(() => {
        if (!product || product.id !== id) return;
        const context = this.contextKey(hq, id);
        if (context === this.offerContext) return;
        this.loadOffer(hq, id);
      });
    });
    effect(() => {
      const choices = this.choices();
      untracked(() => this.alignCategory(choices));
    });

    this.masterForm.controls.name.valueChanges
      .pipe(
        debounceTime(400),
        switchMap((name) => {
          const current = this.product();
          if (!current || !this.masterForm.controls.name.dirty || name.trim().length < 3 || name.trim() === current.name) {
            return of([] as ProductResponse[]);
          }
          return this.search.search(name).pipe(
            map((result) => verySimilarProducts(result.matches.map((match) => match.product), name, current.id)),
            catchError(() => of([] as ProductResponse[])),
          );
        }),
        takeUntilDestroyed(),
      )
      .subscribe((rows) => this.similar.set(rows));

    this.destroyRef.onDestroy(() => {
      this.productSub?.unsubscribe();
      this.offerSub?.unsubscribe();
      this.conflictSub?.unsubscribe();
    });
  }

  get busy(): boolean {
    return this.masterSaving() || this.offerSaving();
  }

  get dirty(): boolean {
    return this.masterForm.dirty || this.offerForm.dirty;
  }

  retry(): void {
    if (!this.product()) this.loadProduct(this.productId());
    else this.loadOffer(this.headquarterId(), this.productId());
  }

  saveMaster(): void {
    const current = this.product();
    if (!current || !this.canWriteMaster() || this.masterSaving()) return;
    if (this.masterForm.invalid) {
      this.masterForm.markAllAsTouched();
      return;
    }
    const v = this.masterForm.getRawValue();
    const body: ProductUpdateRequest = {
      ...this.masterSnapshot(current),
      name: v.name.trim(),
      barcode: v.barcode.trim() || undefined,
    };
    if (this.canEditMaster()) {
      const sku = v.sku.trim();
      if (!sku || this.skuReserved()) {
        this.masterForm.controls.sku.markAsTouched();
        return;
      }
      body.unit = v.unit;
      body.description = v.description.trim() || undefined;
      body.trackStock = v.trackStock;
      if (sku !== current.sku) body.sku = sku;
    }
    this.writeMaster(current, body, 'Producto maestro guardado. Los cambios aplican a todas las sedes.');
  }

  toggleDiscontinued(): void {
    const current = this.product();
    if (!current || !this.canEditMaster() || this.masterSaving()) return;
    if (this.masterForm.dirty) {
      this.masterNotice.set('Guarda o descarta los cambios del producto maestro antes de cambiar su estado global.');
      return;
    }
    const discontinue = current.status === 'ACTIVE';
    if (
      discontinue &&
      !this.confirm(
        `¿Descontinuar «${current.name}» globalmente?\n\nNo se podrá incorporar a nuevas sedes. Las sedes que ya lo tienen lo seguirán vendiendo hasta que se retire en cada una.`,
      )
    ) {
      return;
    }
    this.writeMaster(
      current,
      { ...this.masterSnapshot(current), status: discontinue ? 'DISCONTINUED' : 'ACTIVE' },
      discontinue ? 'Producto descontinuado globalmente.' : 'Producto reactivado globalmente.',
    );
  }

  resetMaster(): void {
    const current = this.product();
    if (current) this.fillMaster(current);
  }

  saveOffer(): void {
    const current = this.product();
    if (!current || !this.canEditOffer() || this.offerSaving() || !this.contextValid()) return;
    if (this.offerForm.invalid) {
      this.offerForm.markAllAsTouched();
      return;
    }
    const v = this.offerForm.getRawValue();
    this.offerHint.set('');
    if (!this.categoryOptions().includes(v.saleCategory)) {
      this.offerHint.set('Elige una categoría activa de esta sede.');
      return;
    }
    if (v.stockPolicy === 'CONTROLLED' && !current.trackStock) {
      this.offerHint.set(this.stockLinkMessage());
      return;
    }
    const existing = this.offer();
    if (!existing && !this.canIncorporate()) return;
    const wasRetired = this.relation() === 'RETIRED';
    this.writeOffer(
      { saleCategory: v.saleCategory, salePrice: Number(v.salePrice), available: v.available, stockPolicy: v.stockPolicy },
      existing ? 'Producto guardado en esta sede.' : wasRetired ? 'Producto reincorporado a esta sede.' : 'Producto incorporado a esta sede.',
    );
  }

  toggleAvailability(): void {
    const existing = this.offer();
    if (!existing || !this.canEditOffer() || this.offerSaving() || !this.contextValid()) return;
    const available = !existing.available;
    this.writeOffer(
      { saleCategory: existing.saleCategory, salePrice: existing.salePrice, available, stockPolicy: existing.stockPolicy },
      available ? 'Producto reanudado en esta sede.' : 'Producto pausado en esta sede.',
    );
  }

  retireOffer(): void {
    const existing = this.offer();
    if (!existing || !this.canEditOffer() || this.offerSaving() || !this.contextValid()) return;
    const name = this.product()?.name ?? existing.productName;
    if (!this.confirm(`¿Retirar «${name}» de ${this.headquarterName() || 'esta sede'}?\n\nEl POS lo quitará en el próximo sync. El producto maestro y las demás sedes no cambian.`)) {
      return;
    }
    const hq = this.headquarterId();
    const id = this.productId();
    const context = this.contextKey(hq, id);
    this.offerSaving.set(true);
    this.offerError.set(null);
    this.posCatalog
      .deleteCatalogItem(hq, id)
      .pipe(finalize(() => this.offerSaving.set(false)))
      .subscribe({
        next: (removed) => {
          this.changed.emit();
          if (context !== this.currentContext()) return;
          this.retiredOffer.set({ ...removed, headquarterId: hq, productId: id });
          this.applyOffer(null);
          this.offerNotice.set('Producto retirado de esta sede.');
        },
        error: (err: unknown) => {
          if (context === this.currentContext()) this.offerError.set(parseApiError(err));
        },
      });
  }

  stockLinkMessage(): string {
    return this.canEditMaster()
      ? 'La política de stock controlado necesita que el producto maestro controle existencias. Activa «Controlar existencias» en Producto maestro, guarda y vuelve a intentar.'
      : 'La política de stock controlado necesita que el producto maestro controle existencias. Pide a un administrador que active ese seguimiento.';
  }

  discardChanges(): void {
    markFormPristine(this.masterForm);
    markFormPristine(this.offerForm);
  }

  submitLabel(): string {
    if (this.offerSaving()) return 'Guardando…';
    if (this.hasOffer()) return 'Guardar en esta sede';
    return this.relation() === 'RETIRED' ? 'Reincorporar a esta sede' : 'Incorporar a esta sede';
  }

  private loadProduct(id: number): void {
    this.productSub?.unsubscribe();
    this.offerSub?.unsubscribe();
    this.product.set(null);
    this.offer.set(null);
    this.retiredOffer.set(null);
    this.offerContext = '';
    this.productError.set(null);
    this.masterError.set(null);
    this.masterNotice.set('');
    this.offerNotice.set('');
    this.similar.set([]);
    this.productLoading.set(true);
    this.productSub = this.products
      .get(id)
      .pipe(finalize(() => this.productLoading.set(false)))
      .subscribe({
        next: (product) => {
          this.fillMaster(product);
          this.product.set(product);
          this.masterNotice.set(this.initialNotice());
        },
        error: (err: unknown) => this.productError.set(parseApiError(err)),
      });
  }

  private loadOffer(hq: number, id: number): void {
    this.offerSub?.unsubscribe();
    this.offerContext = this.contextKey(hq, id);
    this.offer.set(null);
    this.retiredOffer.set(null);
    this.offerError.set(null);
    this.offerNotice.set('');
    this.offerHint.set('');
    markFormPristine(this.offerForm);
    this.offerState.set('loading');
    this.offerSub = this.posCatalog.findCatalogItem(hq, id).subscribe({
      next: (offer) => {
        if (this.offerContext !== this.contextKey(hq, id)) return;
        if (offer?.deletedAt) {
          this.retiredOffer.set(offer);
          this.applyOffer(null);
        } else {
          this.retiredOffer.set(null);
          this.applyOffer(offer);
        }
        this.offerState.set('ready');
      },
      error: (err: unknown) => {
        this.offerState.set('error');
        this.offerError.set(parseApiError(err));
      },
    });
  }

  private applyOffer(offer: HeadquarterPosCatalogItemResponse | null): void {
    this.offer.set(offer);
    const previous = offer ?? this.retiredOffer();
    const choices = this.choices();
    const fallback = choices[0]?.name ?? '';
    const previousCategory = previous?.saleCategory ?? '';
    const category = offer ? previousCategory : choices.some((c) => c.name === previousCategory) ? previousCategory : fallback;
    const product = this.product();
    this.offerForm.reset({
      saleCategory: category,
      salePrice: previous?.salePrice ?? null,
      available: offer ? offer.available : true,
      stockPolicy: previous?.stockPolicy ?? (product?.trackStock ? 'CONTROLLED' : 'NOT_CONTROLLED'),
    });
    this.syncOfferEnabled();
  }

  private syncOfferEnabled(): void {
    if (this.canEditOffer()) this.offerForm.enable({ emitEvent: false });
    else this.offerForm.disable({ emitEvent: false });
  }

  private alignCategory(choices: PosSaleCategoryResponse[]): void {
    if (this.offerState() !== 'ready') return;
    const control = this.offerForm.controls.saleCategory;
    const stored = this.offer()?.saleCategory;
    if (control.value === stored || choices.some((c) => c.name === control.value)) return;
    control.setValue(choices[0]?.name ?? '');
  }

  private fillMaster(product: ProductResponse): void {
    this.masterForm.reset({
      name: product.name,
      sku: product.sku,
      barcode: product.barcode ?? '',
      unit: product.unit,
      description: product.description ?? '',
      trackStock: product.trackStock,
    });
    this.masterForm.enable({ emitEvent: false });
    if (!this.canEditMaster()) {
      for (const key of ['sku', 'unit', 'description', 'trackStock'] as const) {
        this.masterForm.controls[key].disable({ emitEvent: false });
      }
      if (!this.canCorrectIdentity()) {
        this.masterForm.controls.name.disable({ emitEvent: false });
        this.masterForm.controls.barcode.disable({ emitEvent: false });
      }
    }
    markFormPristine(this.masterForm);
    this.similar.set([]);
  }

  private masterSnapshot(product: ProductResponse): ProductUpdateRequest {
    return {
      name: product.name,
      description: product.description || undefined,
      unit: product.unit,
      barcode: product.barcode || undefined,
      status: product.status,
      trackStock: product.trackStock,
    };
  }

  private writeMaster(current: ProductResponse, body: ProductUpdateRequest, notice: string): void {
    this.masterSaving.set(true);
    this.masterError.set(null);
    this.masterNotice.set('');
    this.conflictOwner.set(null);
    this.conflictSub?.unsubscribe();
    this.products
      .update(current.id, body)
      .pipe(finalize(() => this.masterSaving.set(false)))
      .subscribe({
        next: (saved) => {
          this.changed.emit();
          if (this.productId() !== saved.id) return;
          this.product.set(saved);
          this.fillMaster(saved);
          this.masterNotice.set(notice);
          if (!this.needsStockLink()) this.offerHint.set('');
        },
        error: (err: unknown) => {
          if (this.productId() !== current.id) return;
          const parsed = parseApiError(err);
          this.masterError.set(parsed);
          if (!CODE_CONFLICTS.includes(parsed.errorCode ?? '')) return;
          const code = parsed.errorCode === 'PRODUCT_SKU_ALREADY_EXISTS' ? body.sku : body.barcode;
          if (!code) return;
          this.conflictSub = this.search.findByCode(code).subscribe({
            next: (owner) => this.conflictOwner.set(owner && owner.id !== current.id ? owner : null),
            error: () => undefined,
          });
        },
      });
  }

  private writeOffer(
    body: { saleCategory: string; salePrice: number; available: boolean; stockPolicy: StockPolicy },
    notice: string,
  ): void {
    const hq = this.headquarterId();
    const id = this.productId();
    const context = this.contextKey(hq, id);
    this.offerSaving.set(true);
    this.offerError.set(null);
    this.offerNotice.set('');
    this.posCatalog
      .upsertCatalogItem(hq, id, body)
      .pipe(finalize(() => this.offerSaving.set(false)))
      .subscribe({
        next: (saved) => {
          this.retiredOffer.set(null);
          this.changed.emit();
          if (context !== this.currentContext()) return;
          this.applyOffer(saved);
          this.offerNotice.set(notice);
        },
        error: (err: unknown) => {
          if (context !== this.currentContext()) return;
          const parsed = parseApiError(err);
          if (parsed.errorCode === 'PRODUCT_STOCK_REQUIRED') this.offerHint.set(this.stockLinkMessage());
          else this.offerError.set(parsed);
        },
      });
  }

  private contextKey(hq: number, id: number): string {
    return `${hq}:${id}`;
  }

  private currentContext(): string {
    return this.contextKey(this.headquarterId(), this.productId());
  }

  private contextValid(): boolean {
    return this.offerState() === 'ready' && this.offerContext === this.currentContext() && this.product()?.id === this.productId();
  }

  private confirm(message: string): boolean {
    return globalThis.confirm?.(message) ?? true;
  }
}
