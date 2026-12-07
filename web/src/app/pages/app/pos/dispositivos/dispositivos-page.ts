import { Component, effect, inject, OnInit, signal, untracked } from '@angular/core';
import { finalize } from 'rxjs';

import { SessionContextService } from '../../../../core/auth/session-context.service';
import { OpsBranchContextService } from '../../../../core/ops/ops-branch-context.service';
import { PosAdminService } from '../../../../core/pos/pos-admin.service';
import { posDeviceStatusLabel } from '../../../../core/i18n/enum-labels';
import { parseApiError, type ParsedApiError } from '../../../../core/http/parse-api-error';
import type { PosDeviceAdminResponse } from '../../../../core/model/pos/pos.dto';
import { PageHeaderComponent } from '../../../../shared/ui/page-header/page-header';
import { DataStateComponent } from '../../../../shared/ui/data-state/data-state';
import { RouterLink } from '@angular/router';

@Component({
  selector: 'app-dispositivos-page',
  imports: [PageHeaderComponent, DataStateComponent, RouterLink],
  templateUrl: './dispositivos-page.html',
})
export class DispositivosPageComponent implements OnInit {
  private readonly posAdmin = inject(PosAdminService);
  private readonly session = inject(SessionContextService);
  private readonly branch = inject(OpsBranchContextService);

  readonly loading = signal(true);
  readonly error = signal<ParsedApiError | null>(null);
  readonly devices = signal<PosDeviceAdminResponse[]>([]);
  readonly revokingId = signal<string | null>(null);
  readonly staffUnassigned = signal(false);
  readonly booted = signal(false);

  readonly isAdmin = this.session.isAdmin;
  readonly posDeviceStatusLabel = posDeviceStatusLabel;

  constructor() {
    effect(() => {
      if (!this.booted()) return;
      const id = this.branch.sedeId();
      if (id == null) return;
      untracked(() => this.cargar(id));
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

  cargar(headquarterId = this.branch.sedeId()): void {
    if (this.staffUnassigned() || headquarterId == null) {
      this.loading.set(false);
      return;
    }
    this.error.set(null);
    this.loading.set(true);
    this.posAdmin
      .listDevices({
        page: 0,
        size: 50,
        headquarterId,
      })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (page) => this.devices.set(page.items),
        error: (err: unknown) => this.error.set(parseApiError(err)),
      });
  }

  revoke(device: PosDeviceAdminResponse): void {
    if (!confirm(`¿Revocar el dispositivo ${device.visibleCode}?`)) return;
    this.revokingId.set(device.id);
    this.posAdmin
      .revokeDevice(device.id)
      .pipe(finalize(() => this.revokingId.set(null)))
      .subscribe({
        next: () => this.cargar(),
        error: (err: unknown) => this.error.set(parseApiError(err)),
      });
  }
}
