import { Component } from '@angular/core';

/** Pimienta logo as a single-color mark; set its color with a text utility (e.g. `text-on-espresso`). */
@Component({
  selector: 'app-brand-logo',
  template: '',
  host: {
    class: 'brand-logo',
    role: 'img',
    'aria-label': 'Pimienta Alimentos',
  },
})
export class BrandLogoComponent {}
