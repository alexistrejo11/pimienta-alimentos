import { Component, effect, inject, OnInit, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { finalize } from 'rxjs';

import { SessionContextService } from '../../../core/auth/session-context.service';
import { OpsBranchContextService } from '../../../core/ops/ops-branch-context.service';
import { HeadquarterLookupService } from '../../../core/headquarters/headquarter-lookup.service';
import { parseApiError, type ParsedApiError } from '../../../core/http/parse-api-error';
import type { SupplierResponse } from '../../../core/model/supplier/supplier.dto';
import { SupplierService } from '../../../core/suppliers/supplier.service';
import { DataStateComponent } from '../../../shared/ui/data-state/data-state';
import { ListSearchFieldComponent } from '../../../shared/ui/list-search-field/list-search-field';
import { PageHeaderComponent } from '../../../shared/ui/page-header/page-header';

@Component({
  selector: 'app-proveedores-page',
  imports: [
    FormsModule,
    RouterLink,
    PageHeaderComponent,
    DataStateComponent,
    ListSearchFieldComponent,
  ],
  templateUrl: './proveedores-page.html',
})
export class ProveedoresPageComponent implements OnInit {
  readonly session = inject(SessionContextService);
  private readonly branch = inject(OpsBranchContextService);
  private readonly suppliers = inject(SupplierService);
  private readonly hqLookup = inject(HeadquarterLookupService);

  readonly loading = signal(true);
  readonly error = signal<ParsedApiError | null>(null);
  readonly items = signal<SupplierResponse[]>([]);
  readonly metadata = signal<{
    pageNumber: number;
    totalPages: number;
    totalElements: number;
    hasNext: boolean;
    hasPrevious: boolean;
  } | null>(null);
  readonly staffUnassigned = signal(false);
  readonly deletingId = signal<number | null>(null);
  readonly booted = signal(false);

  searchDraft = '';
  searchApplied = '';
  page = 0;

  constructor() {
    effect(() => {
      if (!this.booted()) return;
      const id = this.branch.sedeId();
      if (id == null) return;
      untracked(() => {
        this.page = 0;
        this.cargar(id);
      });
    });
  }

  ngOnInit(): void {
    void this.hqLookup.ensureLoaded();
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

  headquarterLabel(id: number): string {
    return this.hqLookup.name(id);
  }

  applySearch(term: string): void {
    const normalized = term.trim();
    if (normalized === this.searchApplied) {
      return;
    }
    this.searchApplied = normalized;
    this.searchDraft = normalized;
    this.page = 0;
    this.cargar();
  }

  setPage(page: number): void {
    this.page = page;
    this.cargar();
  }

  cargar(headquarterId = this.branch.sedeId()): void {
    if (this.staffUnassigned() || headquarterId == null) return;
    this.error.set(null);
    this.loading.set(true);
    this.suppliers
      .list({
        page: this.page,
        size: 20,
        headquarterId,
        search: this.searchApplied,
      })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (page) => {
          this.items.set(page.items);
          this.metadata.set(page.metadata);
        },
        error: (err: unknown) => this.error.set(parseApiError(err)),
      });
  }

  eliminar(item: SupplierResponse): void {
    const label = item.name;
    if (!confirm(`¿Eliminar el proveedor "${label}"?`)) return;
    this.deletingId.set(item.id);
    this.suppliers.delete(item.id).subscribe({
      next: () => {
        this.deletingId.set(null);
        this.cargar();
      },
      error: (err: unknown) => {
        this.deletingId.set(null);
        this.error.set(parseApiError(err));
      },
    });
  }
}
