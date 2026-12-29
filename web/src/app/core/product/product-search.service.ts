import { Injectable, inject } from '@angular/core';
import { Observable, catchError, forkJoin, map, of, switchMap } from 'rxjs';

import type { ProductResponse } from '../model/product/product.dto';
import { exactCodeMatch, probeTerms, rankProducts, type ProductMatch } from './product-match';
import { ProductService } from './product.service';

export interface ProductSearchResult {
  matches: ProductMatch[];
  /** True when the API had more rows than the probes collected. */
  truncated: boolean;
}

const PAGE = 100;

/** Tolerant search over the whole global catalog, built on GET /products. */
@Injectable({ providedIn: 'root' })
export class ProductSearchService {
  private readonly products = inject(ProductService);

  search(term: string): Observable<ProductSearchResult> {
    const q = term.trim();
    const probes = probeTerms(q).map((probe) =>
      this.products.search({ page: 0, size: PAGE, search: probe }).pipe(
        map((page) => ({ items: page.items, truncated: page.metadata.hasNext })),
        catchError(() => of({ items: [] as ProductResponse[], truncated: true })),
      ),
    );
    const main = this.products
      .search({ page: 0, size: PAGE, search: q })
      .pipe(map((page) => ({ items: page.items, truncated: page.metadata.hasNext })));

    return forkJoin([main, ...probes]).pipe(
      switchMap((pages) => {
        const items = pages.flatMap((page) => page.items);
        const truncated = pages.some((page) => page.truncated);
        if (!pages[0].truncated || items.some((product) => exactCodeMatch(product, q))) {
          return of({ matches: rankProducts(items, q), truncated });
        }
        return this.findByCode(q).pipe(
          map((exact) => ({ matches: rankProducts(exact ? [exact, ...items] : items, q), truncated })),
        );
      }),
    );
  }

  /** Exact SKU or barcode owner, including discontinued masters. */
  findByCode(code: string): Observable<ProductResponse | null> {
    const q = code.trim();
    if (!q) return of(null);
    return this.products.search({ page: 0, size: PAGE, search: q }).pipe(
      switchMap((page) => {
        const found = page.items.find((product) => exactCodeMatch(product, q));
        if (found || !page.metadata.hasNext) return of(found ?? null);
        return this.products.search({ page: 0, size: PAGE, search: q, status: 'DISCONTINUED' }).pipe(
          map((discontinued) => discontinued.items.find((product) => exactCodeMatch(product, q)) ?? null),
          switchMap((owner) =>
            owner ? of(owner) : this.products.lookup(q).pipe(catchError(() => of(null))),
          ),
        );
      }),
    );
  }
}
