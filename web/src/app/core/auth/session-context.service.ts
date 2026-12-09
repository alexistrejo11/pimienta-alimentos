import { computed, inject, Injectable, signal } from '@angular/core';
import { catchError, finalize, map, Observable, of, shareReplay, tap, throwError } from 'rxjs';

import { parseApiError, type ParsedApiError } from '../http/parse-api-error';
import { AppRole, type AccountStatus } from '../model/account/enums';
import type { UserResponse } from '../model/account/user.dto';
import { UserProfileService } from '../user/user-profile.service';

export interface SessionContext {
  readonly userId: number;
  readonly accountStatus: AccountStatus;
  readonly roles: AppRole[];
  readonly permissions: string[];
  readonly assignedHeadquarterIds: number[];
}

@Injectable({ providedIn: 'root' })
export class SessionContextService {
  private readonly profileService = inject(UserProfileService);
  private readonly storageKeyPrefix = 'pimienta.active-headquarter.';
  private loaded = false;
  private inFlight: Observable<SessionContext> | null = null;

  readonly loading = signal(false);
  readonly error = signal<ParsedApiError | null>(null);
  readonly accountStatus = signal<AccountStatus | null>(null);
  readonly roles = signal<AppRole[]>([]);
  readonly permissions = signal<string[]>([]);
  readonly assignedHeadquarterIds = signal<number[]>([]);
  readonly activeHeadquarterId = signal<number | null>(null);
  readonly userId = signal(0);

  readonly isAdmin = computed(() => this.roles().includes(AppRole.ADMIN));
  readonly isDirector = computed(() => this.roles().includes(AppRole.DIRECTOR));
  readonly isManager = computed(() => this.roles().includes(AppRole.MANAGER));
  readonly canViewPosFinancials = computed(() => this.isAdmin() || this.isDirector());
  /** Unrestricted operating-expense CRUD (all sedes and dates). MANAGER and EMPLOYEE stay on today. */
  readonly canManageOperatingExpenses = computed(() => this.isAdmin() || this.isDirector());
  readonly canOperateOps = computed(
    () =>
      this.isAdmin() ||
      this.isDirector() ||
      this.isManager() ||
      this.roles().includes(AppRole.EMPLOYEE),
  );
  readonly canAccessPos = this.canOperateOps;
  readonly isUnassigned = computed(
    () => this.roles().length === 1 && this.roles()[0] === AppRole.USER,
  );
  readonly ready = computed(() => this.loaded && this.error() === null);

  ensureLoaded(): Observable<SessionContext> {
    if (this.loaded) {
      return of(this.snapshot());
    }
    if (this.inFlight) {
      return this.inFlight;
    }

    this.loading.set(true);
    this.error.set(null);
    this.inFlight = this.profileService.getProfile().pipe(
      tap((user) => this.setProfile(user)),
      map(() => this.snapshot()),
      tap(() => {
        this.loaded = true;
      }),
      catchError((err: unknown) => {
        this.error.set(parseApiError(err));
        this.loaded = false;
        return throwError(() => err);
      }),
      finalize(() => {
        this.loading.set(false);
        this.inFlight = null;
      }),
      shareReplay({ bufferSize: 1, refCount: false }),
    );
    return this.inFlight;
  }

  clear(): void {
    this.loaded = false;
    this.inFlight = null;
    this.accountStatus.set(null);
    this.roles.set([]);
    this.permissions.set([]);
    this.assignedHeadquarterIds.set([]);
    this.activeHeadquarterId.set(null);
    this.userId.set(0);
    this.loading.set(false);
    this.error.set(null);
  }

  private setProfile(user: UserResponse): void {
    this.userId.set(user.id);
    this.accountStatus.set(user.accountStatus);
    this.roles.set(user.roles ?? []);
    this.permissions.set(user.permissions ?? []);
    const assignedIds = [...new Set(user.assignedHeadquarterIds ?? [])];
    this.assignedHeadquarterIds.set(assignedIds);
    this.activeHeadquarterId.set(this.restoreHeadquarter(assignedIds));
  }

  /**
   * Select a headquarters scope.
   * - ADMIN: concrete id or null (null only meaningful outside ops)
   * - DIRECTOR: any concrete id; reject null
   * - MANAGER / EMPLOYEE: only assigned ids; reject null / foreign ids
   */
  selectHeadquarter(id: number | null): void {
    if (this.isAdmin()) {
      if (id != null && (!Number.isInteger(id) || id <= 0)) return;
    } else if (this.isDirector()) {
      if (id == null || !Number.isInteger(id) || id <= 0) return;
    } else if (id == null || !this.assignedHeadquarterIds().includes(id)) {
      return;
    }
    this.activeHeadquarterId.set(id);
    this.persistHeadquarter(id);
  }

  private snapshot(): SessionContext {
    return {
      userId: this.userId() || 0,
      accountStatus: this.accountStatus() ?? 'PENDING_APPROVAL',
      roles: [...this.roles()],
      permissions: [...this.permissions()],
      assignedHeadquarterIds: [...this.assignedHeadquarterIds()],
    };
  }

  private restoreHeadquarter(assignedIds: number[]): number | null {
    const stored =
      this.userId() === 0 || typeof sessionStorage === 'undefined'
        ? null
        : sessionStorage.getItem(this.storageKeyPrefix + this.userId());
    const storedId = stored == null ? null : Number(stored);
    const concreteStored =
      storedId != null && Number.isInteger(storedId) && storedId > 0 ? storedId : null;

    // Full-catalog roles may restore any concrete id (ops ensureConcreteSede corrects null/invalid).
    if (this.isAdmin() || this.isDirector()) {
      return concreteStored;
    }
    return concreteStored != null && assignedIds.includes(concreteStored)
      ? concreteStored
      : (assignedIds[0] ?? null);
  }

  private persistHeadquarter(id: number | null): void {
    if (this.userId() === 0 || typeof sessionStorage === 'undefined') return;
    const key = this.storageKeyPrefix + this.userId();
    if (id == null) sessionStorage.removeItem(key);
    else sessionStorage.setItem(key, String(id));
  }
}
