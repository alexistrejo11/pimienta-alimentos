import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';

import { LANDING_NAV } from '../../pages/home/home/landing-content';
import { BrandLogoComponent } from '../ui/brand-logo/brand-logo';
import { ThemeToggleComponent } from '../ui/theme-toggle/theme-toggle';
import { PublicFooterComponent } from './public-footer';

@Component({
  selector: 'app-public-shell',
  imports: [RouterLink, ThemeToggleComponent, BrandLogoComponent, PublicFooterComponent],
  templateUrl: './public-shell.html',
})
export class PublicShellComponent {
  readonly navItems = LANDING_NAV;
}
