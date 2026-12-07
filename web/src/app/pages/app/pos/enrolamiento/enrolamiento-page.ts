import { Component, effect, inject, OnInit, signal, untracked } from '@angular/core';
import { finalize } from 'rxjs';

import { SessionContextService } from '../../../../core/auth/session-context.service';
import { OpsBranchContextService } from '../../../../core/ops/ops-branch-context.service';
import { PosAdminService } from '../../../../core/pos/pos-admin.service';
import { formatDateTime } from '../../../../core/i18n/format-date';
import { parseApiError, type ParsedApiError } from '../../../../core/http/parse-api-error';
import type { EnrollmentCodeResponse } from '../../../../core/model/pos/pos.dto';
import { ApiFormErrorComponent } from '../../../../shared/ui/api-form-error/api-form-error';
import { PageHeaderComponent } from '../../../../shared/ui/page-header/page-header';

@Component({
  selector: 'app-enrolamiento-page',
  imports: [PageHeaderComponent, ApiFormErrorComponent],
  templateUrl: './enrolamiento-page.html',
})
export class EnrolamientoPageComponent implements OnInit {
  private readonly posAdmin = inject(PosAdminService);
  private readonly session = inject(SessionContextService);
  readonly branch = inject(OpsBranchContextService);

  readonly error = signal<ParsedApiError | null>(null);
  readonly generating = signal(false);
  readonly lastCode = signal<EnrollmentCodeResponse | null>(null);
  readonly staffUnassigned = signal(false);
  readonly booted = signal(false);

  constructor() {
    effect(() => {
      if (!this.booted()) return;
      const id = this.branch.sedeId();
      if (id == null) return;
      untracked(() => {
        this.lastCode.set(null);
        this.error.set(null);
      });
    });
  }

  ngOnInit(): void {
    this.session.ensureLoaded().subscribe({
      next: () => {
        this.branch.ensureConcreteSede();
        if (this.branch.isUnassignedStaff()) {
          this.staffUnassigned.set(true);
          return;
        }
        this.booted.set(true);
      },
    });
  }

  emitir(): void {
    const hqId = this.branch.sedeId();
    if (hqId == null) return;

    this.error.set(null);
    this.generating.set(true);
    this.posAdmin
      .createEnrollmentCode({ headquarterId: hqId })
      .pipe(finalize(() => this.generating.set(false)))
      .subscribe({
        next: (code) => this.lastCode.set(code),
        error: (err: unknown) => this.error.set(parseApiError(err)),
      });
  }

  formatExpiry(iso: string): string {
    return formatDateTime(iso);
  }
}
