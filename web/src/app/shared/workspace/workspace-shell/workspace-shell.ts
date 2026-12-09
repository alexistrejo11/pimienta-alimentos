import { Component, HostListener, inject, OnInit, signal } from '@angular/core';
import { ActivatedRoute, NavigationEnd, Router, RouterOutlet } from '@angular/router';
import { filter } from 'rxjs';

import { SessionContextService } from '../../../core/auth/session-context.service';
import type { WorkspaceArea } from '../../../core/auth/workspace-area';
import { OpsBranchContextService } from '../../../core/ops/ops-branch-context.service';
import { WorkspaceFooterComponent } from '../workspace-footer/workspace-footer';
import { WorkspaceSidebarComponent } from '../workspace-sidebar/workspace-sidebar';
import { OpsBranchSwitcherComponent } from '../ops-branch-switcher/ops-branch-switcher';
import { AsistenciaHoyModalComponent } from '../../ui/asistencia-hoy-modal/asistencia-hoy-modal';
import { AsistenciaBusquedaModalComponent } from '../../ui/asistencia-busqueda-modal/asistencia-busqueda-modal';
import { UserProfileModalComponent } from '../../ui/user-profile-modal/user-profile-modal';
import { BRAND_LOGO_URL } from '../../../pages/home/brand';

@Component({
  selector: 'app-workspace-shell',

  imports: [
    RouterOutlet,
    WorkspaceSidebarComponent,
    WorkspaceFooterComponent,
    OpsBranchSwitcherComponent,
    AsistenciaHoyModalComponent,
    AsistenciaBusquedaModalComponent,
    UserProfileModalComponent,
  ],
  templateUrl: './workspace-shell.html',
})
export class WorkspaceShellComponent implements OnInit {
  private readonly session = inject(SessionContextService);
  private readonly opsBranch = inject(OpsBranchContextService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  readonly area = (this.route.snapshot.data['workspaceArea'] as WorkspaceArea | undefined) ?? 'ops';
  readonly isOps = this.area === 'ops';
  readonly logoUrl = BRAND_LOGO_URL;
  readonly mobileNavOpen = signal(false);
  readonly mostrarAsistenciaHoy = signal(false);
  readonly mostrarAsistenciaBusqueda = signal(false);
  readonly mostrarPerfil = signal(false);

  ngOnInit(): void {
    if (this.isOps) {
      void this.opsBranch.activate().subscribe();
    } else {
      void this.session.ensureLoaded().subscribe();
    }
    this.router.events
      .pipe(filter((event) => event instanceof NavigationEnd))
      .subscribe(() => this.mobileNavOpen.set(false));
  }

  @HostListener('document:keydown.escape')
  closeMobileNav(): void {
    this.mobileNavOpen.set(false);
  }
}
