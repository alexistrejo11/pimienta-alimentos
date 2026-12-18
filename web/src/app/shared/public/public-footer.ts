import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';

import { LANDING_CONTENT, LANDING_NAV } from '../../pages/home/home/landing-content';
import { BrandLogoComponent } from '../ui/brand-logo/brand-logo';

@Component({
  selector: 'app-public-footer',
  imports: [RouterLink, BrandLogoComponent],
  templateUrl: './public-footer.html',
})
export class PublicFooterComponent {
  readonly content = LANDING_CONTENT;
  readonly navItems = LANDING_NAV;
  readonly year = new Date().getFullYear();

  phoneHref(): string {
    return `tel:${this.content.contacto.phone.replace(/[\s()]/g, '')}`;
  }
}
