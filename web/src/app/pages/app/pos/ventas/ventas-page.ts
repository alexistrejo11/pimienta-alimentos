import { NgTemplateOutlet } from '@angular/common';
import { Component, computed, effect, HostListener, inject, OnInit, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { forkJoin, finalize, map, Observable, of, switchMap } from 'rxjs';

import { SessionContextService } from '../../../../core/auth/session-context.service';
import { OpsBranchContextService } from '../../../../core/ops/ops-branch-context.service';
import { posDiscountModeLabel } from '../../../../core/i18n/enum-labels';
import { formatDateTime } from '../../../../core/i18n/format-date';
import { PosAdminService } from '../../../../core/pos/pos-admin.service';
import {
  formatCentavos,
  localDateTimeToExclusiveEndInstant,
  localDateTimeToInstant,
  todayDateTimeLocalEnd,
  todayDateTimeLocalStart,
} from '../../../../core/pos/pos-date.util';
import { parseApiError, type ParsedApiError } from '../../../../core/http/parse-api-error';
import type {
  PosProductReportResponse,
  PosReportFilterParams,
  PosSaleReportResponse,
} from '../../../../core/model/pos/pos.dto';
import type { PageMetadata } from '../../../../core/model/common/pagination';
import { PageHeaderComponent } from '../../../../shared/ui/page-header/page-header';
import { ProductSelectComponent } from '../../../../shared/ui/product-select/product-select';
import { DataStateComponent } from '../../../../shared/ui/data-state/data-state';

/** Mutually exclusive ticket filters on Ventas POS. */
export type PosSalesIncludeKind = 'all' | 'open' | 'pending' | 'courtesy' | 'discounted';

/** Maps the Ventas filter to the sales-report query flags. */
export function posSalesIncludeFilter(kind: PosSalesIncludeKind): Pick<
  PosReportFilterParams,
  'openProductsOnly' | 'lineType' | 'courtesyOnly' | 'discountedOnly'
> {
  return {
    openProductsOnly: kind === 'open',
    lineType: kind === 'pending' ? 'PENDING_CATALOG' : undefined,
    courtesyOnly: kind === 'courtesy',
    discountedOnly: kind === 'discounted',
  };
}

@Component({
  selector: 'app-ventas-page',
  imports: [
    NgTemplateOutlet,
    PageHeaderComponent,
    DataStateComponent,
    FormsModule,
    ProductSelectComponent,
  ],
  templateUrl: './ventas-page.html',
})
export class VentasPageComponent implements OnInit {
  private readonly posAdmin = inject(PosAdminService);
  private readonly session = inject(SessionContextService);
  private readonly branch = inject(OpsBranchContextService);

  readonly loading = signal(true);
  readonly error = signal<ParsedApiError | null>(null);
  readonly sales = signal<PosSaleReportResponse[]>([]);
  readonly metadata = signal<PageMetadata | null>(null);
  readonly page = signal(0);
  readonly staffUnassigned = signal(false);
  readonly booted = signal(false);
  readonly formatCentavos = formatCentavos;
  readonly formatDateTime = formatDateTime;
  readonly discountModeLabel = posDiscountModeLabel;

  readonly productRows = signal<PosProductReportResponse[]>([]);
  /** El último Consultar usó un producto del catálogo, montos abiertos, sin catalogar o cortesías. */
  readonly narrowed = signal(false);

  readonly productRowsView = computed(() =>
    [...this.productRows()].sort((a, b) => b.quantitySum - a.quantitySum),
  );

  /** Valores `datetime-local` (hora local del navegador). */
  dateTimeFrom = '';
  dateTimeTo = '';
  /** Un producto del catálogo. Acota tickets y resumen al pulsar Consultar. */
  filterProductId: number | null = null;
  /** `all` muestra todo. Las otras opciones se excluyen entre sí. */
  includeKind: PosSalesIncludeKind = 'all';
  /** `true` = más recientes primero (API `recent`). */
  readonly salesNewestFirst = signal(true);
  /** Sale opened in the ticket modal; `null` when closed. */
  readonly selectedSaleId = signal<string | null>(null);
  readonly selectedSale = computed(
    () => this.sales().find((sale) => sale.saleId === this.selectedSaleId()) ?? null,
  );

  private operatorNames = new Map<number, string>();

  constructor() {
    effect(() => {
      if (!this.booted()) return;
      const id = this.branch.sedeId();
      if (id == null) return;
      untracked(() => this.cargar(id));
    });
  }

  openSaleDetail(saleId: string): void {
    this.selectedSaleId.set(saleId);
  }

  closeSaleDetail(): void {
    this.selectedSaleId.set(null);
  }

  @HostListener('document:keydown.escape')
  onEscape(): void {
    if (this.selectedSaleId() != null) {
      this.closeSaleDetail();
    }
  }

  toggleSalesOrder(): void {
    this.salesNewestFirst.update((current) => !current);
    this.cargar();
  }

  ngOnInit(): void {
    this.dateTimeFrom = todayDateTimeLocalStart();
    this.dateTimeTo = todayDateTimeLocalEnd();

    this.session.ensureLoaded().subscribe({
      next: () => {
        this.branch.ensureConcreteSede();
        if (this.branch.isUnassignedStaff()) {
          this.staffUnassigned.set(true);
          this.loading.set(false);
          return;
        }
        this.booted.set(true);
      },
      error: () => this.loading.set(false),
    });
  }

  discountBadgeClass(mode: string | null | undefined): string {
    switch (mode) {
      case 'FULL_COURTESY':
        return 'ui-badge-info';
      case 'AT_COST':
        return 'ui-badge-warning';
      default:
        return 'ui-badge-neutral';
    }
  }

  operatorLabel(operatorId: number | null | undefined): string {
    if (operatorId == null) return '—';
    return this.operatorNames.get(operatorId) ?? `Operador #${operatorId}`;
  }

  cargar(headquarterId = this.branch.sedeId()): void {
    if (this.staffUnassigned() || headquarterId == null) {
      this.loading.set(false);
      return;
    }

    this.error.set(null);
    this.page.set(0);
    this.selectedSaleId.set(null);
    this.loading.set(true);
    const narrowing = this.isNarrowed();
    const from = localDateTimeToInstant(this.dateTimeFrom);
    const to = localDateTimeToExclusiveEndInstant(this.dateTimeTo);

    this.posAdmin.listOperators({ headquarterId, page: 0, size: 200 }).subscribe({
      next: (ops) => {
        this.operatorNames = new Map(ops.items.map((op) => [op.id, op.displayName]));
      },
      error: () => {
        this.operatorNames = new Map();
      },
    });

    forkJoin({
      sales: this.posAdmin.reportSales(this.salesQueryParams(headquarterId, from, to, this.page())),
      products: this.fetchAllProductRows(headquarterId, from, to),
    })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: ({ sales, products }) => {
          this.sales.set(sales.items);
          this.metadata.set(sales.metadata);
          this.productRows.set(products);
          this.narrowed.set(narrowing);
        },
        error: (err: unknown) => this.error.set(parseApiError(err)),
      });
  }

  siguiente(): void {
    if (this.metadata()?.hasNext) {
      this.page.update((p) => p + 1);
      this.cargarPagina();
    }
  }

  anterior(): void {
    if (this.metadata()?.hasPrevious) {
      this.page.update((p) => p - 1);
      this.cargarPagina();
    }
  }

  private cargarPagina(): void {
    const hqId = this.branch.sedeId();
    if (hqId == null) return;
    this.selectedSaleId.set(null);
    const from = localDateTimeToInstant(this.dateTimeFrom);
    const to = localDateTimeToExclusiveEndInstant(this.dateTimeTo);
    this.posAdmin.reportSales(this.salesQueryParams(hqId, from, to, this.page())).subscribe({
      next: (result) => {
        this.sales.set(result.items);
        this.metadata.set(result.metadata);
      },
      error: (err: unknown) => this.error.set(parseApiError(err)),
    });
  }

  private isNarrowed(): boolean {
    return this.filterProductId != null || this.includeKind !== 'all';
  }

  private salesQueryParams(
    headquarterId: number,
    from: string,
    to: string,
    page: number,
  ): PosReportFilterParams {
    return {
      ...this.reportBaseParams(headquarterId, from, to),
      discountedOnly: posSalesIncludeFilter(this.includeKind).discountedOnly,
      salesOrder: this.salesNewestFirst() ? 'recent' : 'oldest',
      page,
      size: 20,
    };
  }

  private reportBaseParams(headquarterId: number, from: string, to: string): PosReportFilterParams {
    const include = posSalesIncludeFilter(this.includeKind);
    return {
      headquarterId,
      from,
      to,
      productId: this.filterProductId ?? undefined,
      openProductsOnly: include.openProductsOnly,
      lineType: include.lineType,
      courtesyOnly: include.courtesyOnly,
    };
  }

  private fetchAllProductRows(
    headquarterId: number,
    from: string,
    to: string,
  ): Observable<PosProductReportResponse[]> {
    const base = this.reportBaseParams(headquarterId, from, to);
    return this.posAdmin.reportProducts({ ...base, page: 0, size: 100 }).pipe(
      switchMap((first) => {
        const totalPages = first.metadata.totalPages;
        if (totalPages <= 1) {
          return of(first.items);
        }
        const rest = Array.from({ length: totalPages - 1 }, (_, index) =>
          this.posAdmin.reportProducts({ ...base, page: index + 1, size: 100 }),
        );
        return forkJoin(rest).pipe(
          map((pages) => [...first.items, ...pages.flatMap((page) => page.items)]),
        );
      }),
    );
  }
}
