import { computed, inject, Injectable, signal } from '@angular/core';
import { catchError, map, Observable, of, switchMap, tap } from 'rxjs';

import { SessionContextService } from '../auth/session-context.service';
import { HeadquarterLookupService } from '../headquarters/headquarter-lookup.service';
import { HeadquarterService } from '../headquarters/headquarter.service';

export interface OpsBranchOption {
  readonly id: number;
  readonly name: string;
}

/**
 * Ops-area facade over {@link SessionContextService.activeHeadquarterId}.
 * Ensures a concrete sede inside `/app/ops` and exposes ergonomic signals for the shell switcher.
 */
@Injectable({ providedIn: 'root' })
export class OpsBranchContextService {
  private readonly session = inject(SessionContextService);
  private readonly hqService = inject(HeadquarterService);
  private readonly lookup = inject(HeadquarterLookupService);

  readonly availableSedes = signal<readonly OpsBranchOption[]>([]);
  readonly loading = signal(false);

  readonly sedeId = this.session.activeHeadquarterId;

  readonly sedeName = computed(() => {
    const id = this.sedeId();
    if (id == null) return '—';
    const fromList = this.availableSedes().find((sede) => sede.id === id);
    return fromList?.name ?? this.lookup.name(id);
  });

  readonly canSwitch = computed(() => this.availableSedes().length > 1);

  readonly isUnassignedStaff = computed(() => {
    if (this.session.isAdmin() || this.session.isDirector()) return false;
    return this.session.assignedHeadquarterIds().length === 0;
  });

  /** Full catalog for ADMIN/DIRECTOR; assigned sedes for everyone else. */
  private readonly usesFullCatalog = computed(
    () => this.session.isAdmin() || this.session.isDirector(),
  );

  /**
   * Load the role-appropriate catalog and force a concrete active sede when branches exist.
   * Call from the ops workspace shell on enter.
   */
  activate(): Observable<void> {
    this.loading.set(true);
    return this.session.ensureLoaded().pipe(
      switchMap(() => this.reloadAvailable()),
      tap(() => {
        this.ensureConcreteSede();
        this.loading.set(false);
      }),
      map(() => undefined),
      catchError(() => {
        this.loading.set(false);
        this.availableSedes.set([]);
        return of(undefined);
      }),
    );
  }

  /** If active sede is null (or no longer in the catalog), pick the first available branch. */
  ensureConcreteSede(): void {
    const options = this.availableSedes();
    if (options.length === 0) return;

    const current = this.sedeId();
    if (current != null && options.some((sede) => sede.id === current)) {
      return;
    }
    this.session.selectHeadquarter(options[0].id);
  }

  /** Switch to a concrete sede (ops never uses null / “Todas”). */
  select(id: number): void {
    if (!Number.isInteger(id) || id <= 0) return;
    if (!this.availableSedes().some((sede) => sede.id === id)) return;
    this.session.selectHeadquarter(id);
  }

  private reloadAvailable(): Observable<readonly OpsBranchOption[]> {
    if (this.usesFullCatalog()) {
      return this.hqService.list(0, 100).pipe(
        map((page) =>
          page.content
            .filter((hq) => hq.deletedAt == null)
            .map((hq) => ({ id: hq.id, name: hq.name }) satisfies OpsBranchOption),
        ),
        tap((options) => {
          this.availableSedes.set(options);
          void this.lookup.ensureLoaded();
        }),
        catchError(() => {
          this.availableSedes.set([]);
          return of([]);
        }),
      );
    }

    const ids = this.session.assignedHeadquarterIds();
    return new Observable<readonly OpsBranchOption[]>((subscriber) => {
      void this.lookup.ensureLoaded().then(() => {
        const options = ids.map((id) => ({ id, name: this.lookup.name(id) }));
        this.availableSedes.set(options);
        subscriber.next(options);
        subscriber.complete();
      });
    });
  }
}
