import { Component, inject } from '@angular/core';
import { FormsModule } from '@angular/forms';

import { OpsBranchContextService } from '../../../core/ops/ops-branch-context.service';

@Component({
  selector: 'app-ops-branch-switcher',
  imports: [FormsModule],
  templateUrl: './ops-branch-switcher.html',
})
export class OpsBranchSwitcherComponent {
  protected readonly branch = inject(OpsBranchContextService);

  protected onSelect(raw: string | number): void {
    const id = typeof raw === 'number' ? raw : Number(raw);
    if (!Number.isFinite(id)) return;
    this.branch.select(id);
  }
}
