import { Component, DestroyRef, HostListener, computed, effect, inject, OnInit, signal, untracked, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute } from '@angular/router';
import { EMPTY, Observable, Subscription, expand, finalize, forkJoin, reduce } from 'rxjs';

import { SessionContextService } from '../../../../core/auth/session-context.service';
import { OpsBranchContextService } from '../../../../core/ops/ops-branch-context.service';
import { PosCatalogService } from '../../../../core/headquarters/pos-catalog.service';
import {
  offerRelation,
  offerRelationBadge,
  offerRelationLabel,
  type OfferRelation,
} from '../../../../core/headquarters/offer-relation';
import { PosLabelPrintService } from '../../../../core/pos/pos-label-print.service';
import { parseApiError, type ParsedApiError } from '../../../../core/http/parse-api-error';
import { itemStatusLabel, stockPolicyLabel } from '../../../../core/i18n/enum-labels';
import type {
  HeadquarterPosCatalogItemResponse,
  PosSaleCategoryResponse,
} from '../../../../core/model/pos/pos.dto';
import type { StockPolicy } from '../../../../core/model/pos/pos.enums';
import type { PageMetadata } from '../../../../core/model/common/pagination';
import type { ProductResponse, ProductStatus } from '../../../../core/model/product/product.dto';
import { matchLabel, type ProductMatch, type ProductMatchKind } from '../../../../core/product/product-match';
import { ProductSearchService } from '../../../../core/product/product-search.service';
import { ProductService } from '../../../../core/product/product.service';
import { PageHeaderComponent } from '../../../../shared/ui/page-header/page-header';
import { DataStateComponent } from '../../../../shared/ui/data-state/data-state';
import { ListSearchFieldComponent } from '../../../../shared/ui/list-search-field/list-search-field';
import { ProductoAltaComponent, type ProductCreated } from '../../productos/producto-alta';
import { ProductoFichaComponent } from '../../productos/producto-ficha';

export interface CatalogRow {
  productId: number;
  name: string;
  sku: string;
  barcode: string | null;
  status: ProductStatus | null;
  offer: HeadquarterPosCatalogItemResponse | null;
  relation: OfferRelation;
  match: ProductMatchKind | null;
}

type CatalogView = 'list' | 'detail' | 'create';

const PAGE_SIZE = 20;

/** Unified product catalog: global masters with their relation to the selected sede. */
@Component({
  selector: 'app-sede-pos-page',
  imports: [
    PageHeaderComponent,
    DataStateComponent,
    FormsModule,
    ListSearchFieldComponent,
    ProductoFichaComponent,
    ProductoAltaComponent,
  ],
  templateUrl: './sede-pos-page.html',
})
export class SedePosPageComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly session = inject(SessionContextService);
  private readonly branch = inject(OpsBranchContextService);
  private readonly posCatalog = inject(PosCatalogService);
  private readonly products = inject(ProductService);
  private readonly productSearch = inject(ProductSearchService);
  private readonly labelPrint = inject(PosLabelPrintService);
  private readonly ficha = viewChild(ProductoFichaComponent);
  private readonly alta = viewChild(ProductoAltaComponent);

  readonly headquarterId = signal(0);
  readonly pageLoading = signal(true);
  readonly sedeLoading = signal(false);
  readonly catalogLoading = signal(false);
  readonly error = signal<ParsedApiError | null>(null);
  readonly sedeError = signal<ParsedApiError | null>(null);
  readonly offers = signal<ReadonlyMap<number, HeadquarterPosCatalogItemResponse>>(new Map());
  readonly retiredOffers = signal<ReadonlyMap<number, HeadquarterPosCatalogItemResponse>>(new Map());
  readonly catalogMetadata = signal<PageMetadata | null>(null);
  readonly catalogPage = signal(0);
  private readonly pageRows = signal<CatalogRow[]>([]);
  readonly matches = signal<ProductMatch[]>([]);
  readonly searchTruncated = signal(false);

  readonly saleCategories = signal<PosSaleCategoryResponse[]>([]);
  readonly categoriesOpen = signal(false);
  readonly categoryNameDraft = signal('');
  readonly editingCategoryId = signal<number | null>(null);
  readonly editingCategoryName = signal('');
  readonly categoryError = signal<string | null>(null);
  readonly categorySaving = signal(false);

  readonly view = signal<CatalogView>('list');
  readonly selectedProductId = signal<number | null>(null);
  readonly fichaNotice = signal('');
  readonly notice = signal('');

  readonly catalogSearchDraft = signal('');
  readonly catalogSearchApplied = signal('');
  readonly masterStatus = signal<ProductStatus | ''>('');
  readonly catalogCategory = signal('');
  readonly catalogAvailability = signal('');
  readonly catalogStockPolicy = signal('');
  readonly relationFilter = signal<OfferRelation | ''>('');
  /** '' all, 'true' purchased (barcode set), 'false' in-house (barcode null or blank). */
  readonly catalogHasBarcode = signal('');
  readonly printingLabels = signal(false);
  readonly printNotice = signal<string | null>(null);
  readonly staffUnassigned = signal(false);
  readonly booted = signal(false);

  readonly stockPolicies: StockPolicy[] = ['CONTROLLED', 'NOT_CONTROLLED'];
  readonly statuses: ProductStatus[] = ['ACTIVE', 'DISCONTINUED'];
  readonly relations: OfferRelation[] = ['ACTIVE', 'PAUSED', 'RETIRED', 'ABSENT'];
  readonly stockPolicyLabel = stockPolicyLabel;
  readonly itemStatusLabel = itemStatusLabel;
  readonly offerRelationLabel = offerRelationLabel;
  readonly offerRelationBadge = offerRelationBadge;
  readonly matchLabel = matchLabel;
  readonly canEditCatalog = computed(() => this.session.canOperateOps());
  readonly isAdmin = this.session.isAdmin;
  readonly sedes = this.branch.availableSedes;
  readonly sedeName = computed(() => this.sedes().find((sede) => sede.id === this.headquarterId())?.name ?? this.branch.sedeName());

  readonly activeCategories = computed(() =>
    this.saleCategories()
      .filter((category) => category.active)
      .sort((a, b) => a.name.localeCompare(b.name, 'es', { sensitivity: 'base' })),
  );

  readonly searching = computed(() => this.catalogSearchApplied() !== '');
  readonly filtersActive = computed(
    () => !!this.masterStatus() || !!this.catalogHasBarcode() || this.offerFiltersActive(),
  );

  readonly rows = computed<CatalogRow[]>(() => {
    if (!this.searching()) return this.pageRows();
    const filtered = this.matches()
      .filter((match) => this.passesFilters(match.product))
      .map((match) => this.rowFor(match.product, match.kind));
    const start = this.catalogPage() * PAGE_SIZE;
    return filtered.slice(start, start + PAGE_SIZE);
  });

  readonly visibleMatches = computed(() => this.matches().filter((match) => this.passesFilters(match.product)).length);
  readonly hiddenMatches = computed(() => this.matches().length - this.visibleMatches());

  readonly metadata = computed<PageMetadata | null>(() => {
    if (!this.searching()) return this.catalogMetadata();
    const total = this.visibleMatches();
    const totalPages = Math.max(1, Math.ceil(total / PAGE_SIZE));
    const pageNumber = this.catalogPage();
    return {
      pageNumber,
      pageSize: PAGE_SIZE,
      totalElements: total,
      totalPages,
      first: pageNumber === 0,
      last: pageNumber >= totalPages - 1,
      hasNext: pageNumber < totalPages - 1,
      hasPrevious: pageNumber > 0,
    };
  });

  readonly canCreate = computed(
    () => this.canEditCatalog() && this.searching() && !this.catalogLoading() && !this.error() && !this.sedeError(),
  );
  readonly noResults = computed(() => this.searching() && this.matches().length === 0);

  /** Hook for dirtyFormGuard. */
  get form(): { dirty: boolean } {
    return { dirty: this.hasDirtyChanges() };
  }
  readonly saving = computed(() => !!this.ficha()?.busy || !!this.alta()?.saving());

  private sedeSub?: Subscription;
  private catalogSub?: Subscription;

  constructor() {
    inject(DestroyRef).onDestroy(() => {
      this.sedeSub?.unsubscribe();
      this.catalogSub?.unsubscribe();
    });
    effect(() => {
      if (!this.booted()) return;
      const id = this.branch.sedeId();
      if (id == null) return;
      untracked(() => {
        if (id === this.headquarterId()) return;
        this.switchSede(id);
      });
    });
  }

  hasDirtyChanges(): boolean {
    return !!this.ficha()?.dirty || !!this.alta()?.dirty;
  }

  ngOnInit(): void {
    const snapshot = this.route.snapshot;
    const initial = snapshot.data?.['catalogView'] as CatalogView | undefined;
    const queryProduct = snapshot.queryParamMap?.get('producto');
    const initialId = Number(initial === 'detail' ? snapshot.paramMap.get('id') : queryProduct);

    this.session.ensureLoaded().subscribe({
      next: () => {
        this.branch.ensureConcreteSede();
        if (this.branch.isUnassignedStaff()) {
          this.staffUnassigned.set(true);
          this.pageLoading.set(false);
          return;
        }
        const id = this.branch.sedeId() ?? 0;
        this.headquarterId.set(id);
        this.booted.set(true);
        if (id > 0) {
          if (initial === 'create') this.view.set('create');
          else if (Number.isInteger(initialId) && initialId > 0) this.showProduct(initialId);
          this.loadSede(id);
        } else this.pageLoading.set(false);
      },
      error: () => this.pageLoading.set(false),
    });
  }

  loadSede(id: number): void {
    this.sedeSub?.unsubscribe();
    this.sedeError.set(null);
    this.sedeLoading.set(true);
    this.sedeSub = forkJoin({
      categories: this.posCatalog.listCategories(id),
      offers: this.posCatalog.listAllCatalog(id),
      retired: this.posCatalog.listRetiredCatalog(id),
    }).subscribe({
      next: ({ categories, offers, retired }) => {
        this.saleCategories.set(categories);
        this.categoriesOpen.set(false);
        this.offers.set(new Map(offers.map((offer) => [offer.productId, offer])));
        this.retiredOffers.set(new Map(retired.map((offer) => [offer.productId, offer])));
        this.sedeLoading.set(false);
        this.pageLoading.set(false);
        this.reloadCatalog();
      },
      error: (err: unknown) => {
        this.saleCategories.set([]);
        this.offers.set(new Map());
        this.retiredOffers.set(new Map());
        this.pageRows.set([]);
        this.matches.set([]);
        this.sedeLoading.set(false);
        this.pageLoading.set(false);
        this.sedeError.set(parseApiError(err));
      },
    });
  }

  reloadCatalog(): void {
    const id = this.headquarterId();
    if (id <= 0) return;
    this.catalogSub?.unsubscribe();
    this.error.set(null);
    this.catalogLoading.set(true);
    const term = this.catalogSearchApplied();
    const done = () => this.catalogLoading.set(false);

    if (term) {
      this.catalogSub = this.productSearch.search(term).subscribe({
        next: (result) => {
          this.matches.set(result.matches);
          this.searchTruncated.set(result.truncated);
          done();
        },
        error: (err: unknown) => {
          this.matches.set([]);
          this.error.set(parseApiError(err));
          done();
        },
      });
      return;
    }

    const page = this.catalogPage();
    const status = this.masterStatus() || undefined;
    if (!this.filtersActive() || (!this.offerFiltersActive() && !this.catalogHasBarcode())) {
      this.catalogSub = this.products.search({ page, size: PAGE_SIZE, status }).subscribe({
        next: (result) => {
          this.pageRows.set(result.items.map((product) => this.rowFor(product, null)));
          this.catalogMetadata.set(result.metadata);
          done();
        },
        error: (err: unknown) => {
          this.error.set(parseApiError(err));
          done();
        },
      });
      return;
    }

    this.catalogSub = this.allProducts(status).subscribe({
      next: (all) => {
        const filtered = all.filter((product) => this.passesFilters(product));
        const totalPages = Math.max(1, Math.ceil(filtered.length / PAGE_SIZE));
        const pageNumber = Math.min(page, totalPages - 1);
        this.catalogPage.set(pageNumber);
        this.pageRows.set(filtered.slice(pageNumber * PAGE_SIZE, (pageNumber + 1) * PAGE_SIZE).map((p) => this.rowFor(p, null)));
        this.catalogMetadata.set({
          pageNumber,
          pageSize: PAGE_SIZE,
          totalElements: filtered.length,
          totalPages,
          first: pageNumber === 0,
          last: pageNumber >= totalPages - 1,
          hasNext: pageNumber < totalPages - 1,
          hasPrevious: pageNumber > 0,
        });
        done();
      },
      error: (err: unknown) => {
        this.error.set(parseApiError(err));
        done();
      },
    });
  }

  applyCatalogSearch(term: string): void {
    const normalized = term.trim();
    this.catalogSearchApplied.set(normalized);
    this.catalogSearchDraft.set(normalized);
    this.catalogPage.set(0);
    this.matches.set([]);
    this.searchTruncated.set(false);
    this.notice.set('');
    this.reloadCatalog();
  }

  clearFilters(): void {
    this.masterStatus.set('');
    this.catalogCategory.set('');
    this.catalogAvailability.set('');
    this.catalogStockPolicy.set('');
    this.catalogHasBarcode.set('');
    this.relationFilter.set('');
    this.onCatalogFilterChange();
  }

  previousCatalogPage(): void {
    if (this.metadata()?.hasPrevious) {
      this.catalogPage.update((page) => page - 1);
      if (!this.searching()) this.reloadCatalog();
    }
  }

  nextCatalogPage(): void {
    if (this.metadata()?.hasNext) {
      this.catalogPage.update((page) => page + 1);
      if (!this.searching()) this.reloadCatalog();
    }
  }

  onCatalogFilterChange(): void {
    this.catalogPage.set(0);
    if (!this.searching()) this.reloadCatalog();
  }

  openProduct(id: number): void {
    if (!this.leaveAllowed()) return;
    this.showProduct(id);
  }

  startCreate(): void {
    if (!this.canCreate() || !this.leaveAllowed()) return;
    this.notice.set('');
    this.selectedProductId.set(null);
    this.view.set('create');
  }

  closeModal(): void {
    if (!this.leaveAllowed()) return;
    this.selectedProductId.set(null);
    this.view.set('list');
  }

  @HostListener('document:keydown.escape')
  onEscape(): void {
    if (this.view() !== 'list') this.closeModal();
  }

  onCreated(created: ProductCreated): void {
    this.showProduct(created.productId, created.masterOnly ? 'Maestro creado, todavía no está en esta sede.' : 'Producto creado y puesto en esta sede.');
    this.refreshOffers();
  }

  onChanged(): void {
    this.fichaNotice.set('');
    this.refreshOffers();
  }

  printCatalogLabels(): void {
    const id = this.headquarterId();
    if (id <= 0 || this.printingLabels()) return;
    this.printNotice.set(null);

    if (this.filtersActive() || this.searching()) {
      const offers = this.searching()
        ? this.matches().filter((m) => this.passesFilters(m.product)).map((m) => this.offers().get(m.product.id)).filter((o): o is HeadquarterPosCatalogItemResponse => !!o)
        : [...this.offers().values()].filter((offer) => this.passesOfferFilters(offer) && this.passesBarcode(offer.productBarcode));
      if (!this.searching() && this.masterStatus()) {
        this.printingLabels.set(true);
        this.allProducts(this.masterStatus() || undefined)
          .pipe(finalize(() => this.printingLabels.set(false)))
          .subscribe({
            next: (all) => {
              const ids = new Set(all.map((p) => p.id));
              this.printOffers(id, offers.filter((o) => ids.has(o.productId)));
            },
            error: (err: unknown) => this.printNotice.set(parseApiError(err).message),
          });
        return;
      }
      this.printOffers(id, offers);
      return;
    }

    this.printingLabels.set(true);
    this.posCatalog
      .listAllCatalog(id)
      .pipe(finalize(() => this.printingLabels.set(false)))
      .subscribe({
        next: (rows) => this.printOffers(id, rows),
        error: (err: unknown) => this.printNotice.set(parseApiError(err).message),
      });
  }

  printItemLabel(row: CatalogRow): void {
    if (!row.offer) return;
    if (!row.sku) {
      this.printNotice.set('Este producto no tiene SKU; no se puede imprimir la etiqueta.');
      return;
    }
    this.printNotice.set(null);
    void this.labelPrint.print([{ sku: row.sku, name: row.name, price: row.offer.salePrice }]);
  }

  canAccess(): boolean {
    const id = this.headquarterId();
    if (id <= 0) return false;
    if (this.session.isAdmin() || this.session.isDirector()) return true;
    return this.session.assignedHeadquarterIds().includes(id);
  }

  private printOffers(id: number, rows: HeadquarterPosCatalogItemResponse[]): void {
    if (id !== this.headquarterId()) return;
    const labels = rows
      .map((row) => ({ sku: row.productSku || '', name: row.productName || `Producto #${row.productId}`, price: row.salePrice }))
      .filter((label) => label.sku);
    const skipped = rows.length - labels.length;
    if (!labels.length) {
      this.printNotice.set(skipped > 0 ? 'Ningún producto del filtro tiene SKU para imprimir.' : 'No hay productos de esta sede para imprimir con el filtro actual.');
      return;
    }
    if (skipped > 0) this.printNotice.set(`Se omitieron ${skipped} producto${skipped === 1 ? '' : 's'} sin SKU.`);
    void this.labelPrint.print(labels);
  }

  private showProduct(id: number, notice = ''): void {
    this.notice.set('');
    this.fichaNotice.set(notice);
    this.selectedProductId.set(id);
    this.view.set('detail');
  }

  private leaveAllowed(): boolean {
    if (this.saving()) return false;
    if (!this.hasDirtyChanges()) return true;
    const leave = globalThis.confirm?.('Hay cambios sin guardar. ¿Deseas salir sin guardar?') ?? true;
    if (leave) this.ficha()?.discardChanges();
    return leave;
  }

  private refreshOffers(): void {
    const id = this.headquarterId();
    this.sedeSub?.unsubscribe();
    this.sedeLoading.set(false);
    this.sedeSub = forkJoin({
      offers: this.posCatalog.listAllCatalog(id),
      retired: this.posCatalog.listRetiredCatalog(id),
    }).subscribe({
      next: ({ offers, retired }) => {
        if (id !== this.headquarterId()) return;
        this.offers.set(new Map(offers.map((offer) => [offer.productId, offer])));
        this.retiredOffers.set(new Map(retired.map((offer) => [offer.productId, offer])));
        this.reloadCatalog();
      },
      error: (err: unknown) => this.error.set(parseApiError(err)),
    });
  }

  private switchSede(id: number): void {
    this.catalogSub?.unsubscribe();
    this.catalogLoading.set(false);
    this.cancelCategoryEdit();
    this.categoryNameDraft.set('');
    this.catalogCategory.set('');
    this.printNotice.set(null);
    this.notice.set('');
    this.saleCategories.set([]);
    this.offers.set(new Map());
    this.retiredOffers.set(new Map());
    this.pageRows.set([]);
    this.selectedProductId.set(null);
    this.view.set('list');
    this.headquarterId.set(id);
    this.loadSede(id);
  }

  private allProducts(status?: ProductStatus): Observable<ProductResponse[]> {
    return this.products.search({ page: 0, size: 100, status }).pipe(
      expand((page) =>
        page.metadata.hasNext ? this.products.search({ page: page.metadata.pageNumber + 1, size: 100, status }) : EMPTY,
      ),
      reduce((acc, page) => acc.concat(page.items), [] as ProductResponse[]),
    );
  }

  private offerFiltersActive(): boolean {
    return !!(this.catalogCategory() || this.catalogAvailability() || this.catalogStockPolicy() || this.relationFilter());
  }

  private relationOf(productId: number): OfferRelation {
    return offerRelation(this.offers().get(productId), this.retiredOffers().get(productId));
  }

  private passesFilters(product: ProductResponse): boolean {
    if (this.masterStatus() && product.status !== this.masterStatus()) return false;
    if (!this.passesBarcode(product.barcode)) return false;
    if (this.relationFilter() && this.relationOf(product.id) !== this.relationFilter()) return false;
    if (!this.catalogCategory() && !this.catalogAvailability() && !this.catalogStockPolicy()) return true;
    const offer = this.offers().get(product.id);
    return !!offer && this.passesOfferFilters(offer);
  }

  private passesBarcode(barcode: string | null): boolean {
    if (!this.catalogHasBarcode()) return true;
    return !!(barcode ?? '').trim() === (this.catalogHasBarcode() === 'true');
  }

  private passesOfferFilters(offer: HeadquarterPosCatalogItemResponse): boolean {
    if (this.relationFilter() && this.relationOf(offer.productId) !== this.relationFilter()) return false;
    if (this.catalogCategory() && offer.saleCategory.toLowerCase() !== this.catalogCategory().toLowerCase()) return false;
    if (this.catalogAvailability() && offer.available !== (this.catalogAvailability() === 'true')) return false;
    if (this.catalogStockPolicy() && offer.stockPolicy !== this.catalogStockPolicy()) return false;
    return true;
  }

  private rowFor(product: ProductResponse, match: ProductMatchKind | null): CatalogRow {
    return {
      productId: product.id,
      name: product.name,
      sku: product.sku,
      barcode: product.barcode,
      status: product.status,
      offer: this.offers().get(product.id) ?? null,
      relation: this.relationOf(product.id),
      match,
    };
  }

  createCategory(): void {
    const name = this.categoryNameDraft().trim();
    if (!name || name.length > 64) {
      this.categoryError.set('La categoría debe tener entre 1 y 64 caracteres.');
      return;
    }
    if (this.activeCategories().some((category) => this.sameCategory(category.name, name))) {
      this.categoryError.set('Ya existe una categoría con ese nombre.');
      return;
    }
    this.categoryError.set(null);
    this.categorySaving.set(true);
    this.posCatalog
      .createCategory(this.headquarterId(), name)
      .pipe(finalize(() => this.categorySaving.set(false)))
      .subscribe({
        next: () => {
          this.categoryNameDraft.set('');
          this.reloadCategories();
        },
        error: (err: unknown) => this.categoryError.set(parseApiError(err).message),
      });
  }

  beginCategoryEdit(category: PosSaleCategoryResponse): void {
    this.editingCategoryId.set(category.id);
    this.editingCategoryName.set(category.name);
    this.categoryError.set(null);
  }

  cancelCategoryEdit(): void {
    this.editingCategoryId.set(null);
    this.editingCategoryName.set('');
    this.categoryError.set(null);
  }

  saveCategoryEdit(category: PosSaleCategoryResponse): void {
    if (this.categorySaving()) return;
    const name = this.editingCategoryName().trim();
    if (!name || name.length > 64) {
      this.categoryError.set('La categoría debe tener entre 1 y 64 caracteres.');
      return;
    }
    if (this.activeCategories().some((item) => item.id !== category.id && this.sameCategory(item.name, name))) {
      this.categoryError.set('Ya existe una categoría con ese nombre.');
      return;
    }
    this.categorySaving.set(true);
    this.posCatalog
      .updateCategory(this.headquarterId(), category.id, name)
      .pipe(finalize(() => this.categorySaving.set(false)))
      .subscribe({
        next: () => {
          this.syncOpenAmountCategory(category.name, name);
          this.cancelCategoryEdit();
          this.reloadCategories();
        },
        error: (err: unknown) => this.categoryError.set(parseApiError(err).message),
      });
  }

  archiveCategory(category: PosSaleCategoryResponse): void {
    if (this.categorySaving()) return;
    if (typeof globalThis.confirm === 'function' && !globalThis.confirm(`¿Archivar la categoría ${category.name}?`)) return;
    this.categorySaving.set(true);
    this.posCatalog
      .archiveCategory(this.headquarterId(), category.id)
      .pipe(finalize(() => this.categorySaving.set(false)))
      .subscribe({
        next: () => {
          this.syncOpenAmountCategory(category.name, null);
          this.reloadCategories();
        },
        error: (err: unknown) => this.categoryError.set(parseApiError(err).message),
      });
  }

  setCategoryNameDraft(event: Event): void {
    this.categoryNameDraft.set((event.target as HTMLInputElement).value);
  }

  setEditingCategoryName(event: Event): void {
    this.editingCategoryName.set((event.target as HTMLInputElement).value);
  }

  private reloadCategories(): void {
    const id = this.headquarterId();
    this.posCatalog.listCategories(id).subscribe({
      next: (categories) => {
        if (id !== this.headquarterId()) return;
        this.saleCategories.set(categories);
        this.refreshOffers();
      },
      error: (err: unknown) => this.categoryError.set(parseApiError(err).message),
    });
  }

  private syncOpenAmountCategory(previous: string, next: string | null): void {
    const id = this.headquarterId();
    this.posCatalog.getSettings(id).subscribe({
      next: (settings) => {
        const current = settings.openAmountCategories ?? [];
        const updated = current.flatMap((name) => {
          if (!this.sameCategory(name, previous)) return [name];
          return next ? [next] : [];
        });
        if (updated.length === current.length && updated.every((name, index) => name === current[index])) return;
        this.posCatalog
          .updateSettings(id, {
            currency: settings.currency,
            catalogStaleWarnHours: settings.catalogStaleWarnHours,
            catalogStaleBlockHours: settings.catalogStaleBlockHours,
            openAmountCategories: updated,
            allowOpenProducts: settings.allowOpenProducts,
            stockless: settings.stockless,
            highSaleWarningCentavos: settings.highSaleWarningCentavos,
            highChangeWarningCentavos: settings.highChangeWarningCentavos,
          })
          .subscribe({ error: () => {} });
      },
      error: () => {},
    });
  }

  private sameCategory(left: string, right: string): boolean {
    return left.localeCompare(right, undefined, { sensitivity: 'base' }) === 0;
  }

}
