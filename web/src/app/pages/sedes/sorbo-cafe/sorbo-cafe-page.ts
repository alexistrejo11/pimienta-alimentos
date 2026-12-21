import { isPlatformBrowser } from '@angular/common';
import {
  AfterViewInit,
  Component,
  DestroyRef,
  PLATFORM_ID,
  computed,
  inject,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { fromEvent } from 'rxjs';

import { PublicFooterComponent } from '../../../shared/public/public-footer';
import { ThemeToggleComponent } from '../../../shared/ui/theme-toggle/theme-toggle';
import {
  SORBO_CATEGORIES,
  SORBO_PRODUCTS,
  SORBO_SEDE,
  SorboCategory,
  SorboProduct,
} from './sorbo-cafe-menu';

const ALL = 'todos';
const PAGE_SIZE = 12;

const priceFormat = new Intl.NumberFormat('es-MX', {
  style: 'currency',
  currency: 'MXN',
  maximumFractionDigits: 0,
});

const categoryById = new Map<string, SorboCategory>(SORBO_CATEGORIES.map((c) => [c.id, c]));

function normalize(value: string): string {
  return value
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLowerCase();
}

@Component({
  selector: 'app-sorbo-cafe-page',
  imports: [RouterLink, ThemeToggleComponent, PublicFooterComponent],
  templateUrl: './sorbo-cafe-page.html',
  styleUrl: './sorbo-cafe-page.css',
})
export class SorboCafePage implements AfterViewInit {
  private readonly destroyRef = inject(DestroyRef);
  private readonly platformId = inject(PLATFORM_ID);

  readonly sede = SORBO_SEDE;
  readonly categories = SORBO_CATEGORIES;
  readonly all = ALL;

  readonly navScrolled = signal(false);
  readonly navOverlay = computed(() => !this.navScrolled());

  readonly activeCategory = signal<string>(ALL);
  readonly search = signal('');
  readonly visibleLimit = signal(PAGE_SIZE);

  ngAfterViewInit(): void {
    if (!isPlatformBrowser(this.platformId)) {
      return;
    }
    const update = () => this.navScrolled.set(window.scrollY > 40);
    update();
    fromEvent(window, 'scroll', { passive: true })
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe(update);
  }

  readonly stats = [
    { value: `${SORBO_PRODUCTS.length}`, label: 'Productos en menú' },
    { value: 'Auditorio', label: 'Kiosco a un lado' },
    { value: SORBO_SEDE.schedule[0].hours, label: SORBO_SEDE.schedule[0].days },
  ];

  readonly products = computed<SorboProduct[]>(() => {
    const active = this.activeCategory();
    const term = normalize(this.search().trim());
    return SORBO_PRODUCTS.filter(
      (product) =>
        (active === ALL || product.categoryId === active) &&
        (!term || normalize(product.name).includes(term)),
    );
  });

  readonly visibleProducts = computed<SorboProduct[]>(() =>
    this.products().slice(0, this.visibleLimit()),
  );

  readonly remainingCount = computed(() =>
    Math.max(0, this.products().length - this.visibleLimit()),
  );

  selectCategory(id: string): void {
    this.activeCategory.set(id);
    this.visibleLimit.set(PAGE_SIZE);
  }

  onSearch(event: Event): void {
    this.search.set((event.target as HTMLInputElement).value);
    this.visibleLimit.set(PAGE_SIZE);
  }

  showMore(): void {
    this.visibleLimit.update((limit) => limit + PAGE_SIZE);
  }

  clearFilters(): void {
    this.search.set('');
    this.activeCategory.set(ALL);
    this.visibleLimit.set(PAGE_SIZE);
  }

  categoryLabel(product: SorboProduct): string {
    return categoryById.get(product.categoryId)?.label ?? '';
  }

  formatPrice(amount: number): string {
    return `${priceFormat.format(amount)} MXN`;
  }
}
