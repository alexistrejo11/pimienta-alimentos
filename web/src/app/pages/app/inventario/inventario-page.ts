import { Component, effect, inject, OnInit, signal, untracked } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';

import { SessionContextService } from '../../../core/auth/session-context.service';
import { OpsBranchContextService } from '../../../core/ops/ops-branch-context.service';
import { InventoryService } from '../../../core/inventory/inventory.service';
import { parseApiError, type ParsedApiError } from '../../../core/http/parse-api-error';
import { inventoryStatusLabel, itemCategoryLabel } from '../../../core/i18n/enum-labels';
import type { GlobalInventoryResponse } from '../../../core/model/inventory/inventory.dto';
import type { InventoryStatus, ItemCategory } from '../../../core/model/inventory/inventory.enums';
import { PageHeaderComponent } from '../../../shared/ui/page-header/page-header';
import { DataStateComponent } from '../../../shared/ui/data-state/data-state';
import { ListSearchFieldComponent } from '../../../shared/ui/list-search-field/list-search-field';

@Component({
  selector: 'app-inventario-page',
  imports: [
    DecimalPipe,
    FormsModule,
    PageHeaderComponent,
    DataStateComponent,
    ListSearchFieldComponent,
  ],
  templateUrl: './inventario-page.html',
})
export class InventarioPageComponent implements OnInit {
  private readonly session = inject(SessionContextService);
  private readonly branch = inject(OpsBranchContextService);
  private readonly inventory = inject(InventoryService);

  readonly loading = signal(true);
  readonly error = signal<ParsedApiError | null>(null);
  readonly stock = signal<GlobalInventoryResponse[]>([]);
  readonly metadata = signal<{
    pageNumber: number;
    totalPages: number;
    totalElements: number;
    hasNext: boolean;
    hasPrevious: boolean;
  } | null>(null);
  readonly staffUnassigned = signal(false);
  readonly booted = signal(false);
  readonly categories: ItemCategory[] = [
    'RAW_MATERIAL',
    'FINISHED_GOOD',
    'CONSUMABLE',
    'SPARE_PART',
    'PACKAGING',
    'TOOL',
    'MACHINE',
    'FURNITURE',
    'OTHER',
  ];
  readonly statuses: InventoryStatus[] = ['NORMAL', 'LOW_STOCK', 'OUT_OF_STOCK'];

  searchDraft = '';
  searchApplied = '';
  selectedCategory: ItemCategory | '' = '';
  selectedStatus: InventoryStatus | '' = '';
  minCost: number | undefined;
  maxCost: number | undefined;
  page = 0;

  readonly inventoryStatusLabel = inventoryStatusLabel;
  readonly itemCategoryLabel = itemCategoryLabel;

  constructor() {
    effect(() => {
      if (!this.booted()) return;
      const id = this.branch.sedeId();
      if (id == null) return;
      untracked(() => {
        this.page = 0;
        this.cargarStock(id);
      });
    });
  }

  ngOnInit(): void {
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

  applySearch(term: string): void {
    const normalized = term.trim();
    if (normalized === this.searchApplied) {
      return;
    }
    this.searchApplied = normalized;
    this.searchDraft = normalized;
    this.page = 0;
    this.cargarStock();
  }

  onFilterChange(): void {
    this.page = 0;
    this.cargarStock();
  }

  setPage(page: number): void {
    this.page = page;
    this.cargarStock();
  }

  cargarStock(headquarterId = this.branch.sedeId()): void {
    if (this.staffUnassigned() || headquarterId == null) {
      this.loading.set(false);
      return;
    }
    this.error.set(null);
    this.loading.set(true);
    this.inventory
      .searchGlobalSummary({
        search: this.searchApplied,
        headquarterId,
        page: this.page,
        size: 20,
        category: this.selectedCategory || undefined,
        status: this.selectedStatus || undefined,
        minCost: this.minCost,
        maxCost: this.maxCost,
      })
      .subscribe({
        next: (page) => {
          this.stock.set(page.items);
          this.metadata.set(page.metadata);
          this.loading.set(false);
        },
        error: (err: unknown) => {
          this.error.set(parseApiError(err));
          this.loading.set(false);
        },
      });
  }
}
