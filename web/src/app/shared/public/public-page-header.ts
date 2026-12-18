import { Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';

@Component({
  selector: 'app-public-page-header',
  imports: [RouterLink],
  template: `
    <section class="relative overflow-hidden bg-espresso text-on-espresso">
      @if (image(); as src) {
        <img class="absolute inset-0 h-full w-full object-cover opacity-45" [src]="src" alt="" fetchpriority="high" />
        <div class="absolute inset-0 bg-linear-to-r from-espresso via-espresso/85 to-espresso/30" aria-hidden="true"></div>
      }
      <div class="relative mx-auto max-w-[80rem] px-6 py-16 md:px-8 md:py-20">
        <nav aria-label="Ruta de navegación" class="mb-8 text-xs font-semibold text-on-espresso-muted">
          <ol class="flex flex-wrap items-center gap-1.5" role="list">
            <li><a routerLink="/" fragment="inicio" class="transition hover:text-on-espresso">Inicio</a></li>
            <li aria-hidden="true" class="material-symbols-outlined text-sm">chevron_right</li>
            <li>{{ section() }}</li>
            <li aria-hidden="true" class="material-symbols-outlined text-sm">chevron_right</li>
            <li aria-current="page" class="text-on-espresso">{{ title() }}</li>
          </ol>
        </nav>
        <p class="font-headline text-xs font-bold uppercase tracking-[0.2em] text-accent">{{ eyebrow() }}</p>
        <h1 class="mt-4 max-w-3xl font-display text-4xl font-semibold leading-[1.1] tracking-tight text-balance md:text-5xl">
          {{ title() }}
        </h1>
        @if (lead(); as text) {
          <p class="mt-5 max-w-2xl text-lg leading-relaxed text-on-espresso-muted text-pretty">{{ text }}</p>
        }
        @if (updated(); as when) {
          <p class="mt-8 inline-flex items-center gap-2 text-xs font-semibold text-on-espresso-muted">
            <span class="material-symbols-outlined text-base" aria-hidden="true">event</span>
            Última actualización: {{ when }}
          </p>
        }
      </div>
    </section>
  `,
})
export class PublicPageHeaderComponent {
  readonly section = input.required<string>();
  readonly eyebrow = input.required<string>();
  readonly title = input.required<string>();
  readonly lead = input<string>();
  readonly updated = input<string>();
  readonly image = input<string>();
}
