import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';

import { ThemeToggleComponent } from '../../../shared/ui/theme-toggle/theme-toggle';

@Component({
  selector: 'app-pending-approval',
  imports: [RouterLink, ThemeToggleComponent],
  templateUrl: './pending-approval.html',
})
export class PendingApprovalPage {}
