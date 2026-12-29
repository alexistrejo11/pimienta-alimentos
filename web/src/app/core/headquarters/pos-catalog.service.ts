import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { EMPTY, Observable, catchError, expand, map, of, reduce, throwError } from 'rxjs';

import { API_BASE_URL } from '../config/api.config';
import { parseApiError } from '../http/parse-api-error';
import type {
  HeadquarterPosCatalogItemRequest,
  HeadquarterPosCatalogItemResponse,
  PosSettingsRequest,
  PosSettingsResponse,
  PosSaleCategoryResponse,
  CreatePosProductRequest,
  CreatedPosProductResponse,
  PosCatalogCandidateResponse,
} from '../model/pos/pos.dto';
import type { PagedResponse } from '../model/common/pagination';

export interface PosCatalogFilters {
  search?: string;
  saleCategory?: string;
  available?: boolean;
  stockPolicy?: string;
  hasBarcode?: boolean;
}

/** Error code the API returns when a product has no live offer in the sede. */
export const OFFER_NOT_FOUND = 'HEADQUARTER_ITEM_NOT_FOUND';

/** POS por sede: /api/v1/headquarters/{id}/pos-settings y pos-catalog */
@Injectable({ providedIn: 'root' })
export class PosCatalogService {
  private readonly http = inject(HttpClient);
  private readonly hqBase = `${API_BASE_URL}/headquarters`;

  getSettings(headquarterId: number): Observable<PosSettingsResponse> {
    return this.http.get<PosSettingsResponse>(`${this.hqBase}/${headquarterId}/pos-settings`);
  }

  updateSettings(headquarterId: number, body: PosSettingsRequest): Observable<PosSettingsResponse> {
    return this.http.put<PosSettingsResponse>(`${this.hqBase}/${headquarterId}/pos-settings`, body);
  }

  listCatalog(headquarterId: number, page = 0, size = 20, filters: PosCatalogFilters = {}): Observable<PagedResponse<HeadquarterPosCatalogItemResponse>> {
    let params = new HttpParams().set('page', page).set('size', size);
    if (filters.search?.trim()) params = params.set('search', filters.search.trim());
    if (filters.saleCategory) params = params.set('saleCategory', filters.saleCategory);
    if (filters.available != null) params = params.set('available', filters.available);
    if (filters.stockPolicy) params = params.set('stockPolicy', filters.stockPolicy);
    if (filters.hasBarcode != null) params = params.set('hasBarcode', filters.hasBarcode);
    return this.http.get<PagedResponse<HeadquarterPosCatalogItemResponse>>(
      `${this.hqBase}/${headquarterId}/pos-catalog`,
      { params },
    );
  }

  listCandidates(headquarterId: number): Observable<PosCatalogCandidateResponse[]> {
    return this.http.get<PosCatalogCandidateResponse[]>(`${this.hqBase}/${headquarterId}/pos-catalog/candidates`);
  }

  getCatalogItem(
    headquarterId: number,
    itemId: number,
    includeRetired = false,
  ): Observable<HeadquarterPosCatalogItemResponse> {
    const params = includeRetired ? new HttpParams().set('includeRetired', true) : undefined;
    return this.http.get<HeadquarterPosCatalogItemResponse>(
      `${this.hqBase}/${headquarterId}/pos-catalog/${itemId}`,
      params ? { params } : {},
    );
  }

  /** Latest retired offers of products that are not currently offered in the sede. */
  listRetiredCatalog(headquarterId: number): Observable<HeadquarterPosCatalogItemResponse[]> {
    return this.http.get<HeadquarterPosCatalogItemResponse[]>(
      `${this.hqBase}/${headquarterId}/pos-catalog/retired`,
    );
  }

  /** Every live offer of the sede, walking all pages. */
  listAllCatalog(headquarterId: number, filters: PosCatalogFilters = {}): Observable<HeadquarterPosCatalogItemResponse[]> {
    const size = 100;
    return this.listCatalog(headquarterId, 0, size, filters).pipe(
      expand((page) =>
        page.metadata.hasNext ? this.listCatalog(headquarterId, page.metadata.pageNumber + 1, size, filters) : EMPTY,
      ),
      reduce((acc, page) => acc.concat(page.items), [] as HeadquarterPosCatalogItemResponse[]),
    );
  }

  /** Live or latest retired offer of a product in a sede, or null only when neither exists. */
  findCatalogItem(headquarterId: number, productId: number): Observable<HeadquarterPosCatalogItemResponse | null> {
    return this.getCatalogItem(headquarterId, productId, true).pipe(
      map((row): HeadquarterPosCatalogItemResponse | null => row),
      catchError((err: unknown) => {
        const parsed = parseApiError(err);
        if (parsed.httpStatus === 404 && parsed.errorCode === OFFER_NOT_FOUND) return of(null);
        return throwError(() => err);
      }),
    );
  }

  upsertCatalogItem(
    headquarterId: number,
    itemId: number,
    body: HeadquarterPosCatalogItemRequest,
  ): Observable<HeadquarterPosCatalogItemResponse> {
    return this.http.put<HeadquarterPosCatalogItemResponse>(
      `${this.hqBase}/${headquarterId}/pos-catalog/${itemId}`,
      body,
    );
  }

  deleteCatalogItem(headquarterId: number, itemId: number): Observable<HeadquarterPosCatalogItemResponse> {
    return this.http.delete<HeadquarterPosCatalogItemResponse>(`${this.hqBase}/${headquarterId}/pos-catalog/${itemId}`);
  }

  listCategories(headquarterId: number, includeInactive = false): Observable<PosSaleCategoryResponse[]> {
    const params = new HttpParams().set('includeInactive', includeInactive);
    return this.http.get<PosSaleCategoryResponse[]>(`${this.hqBase}/${headquarterId}/pos-categories`, { params });
  }

  createCategory(headquarterId: number, name: string): Observable<PosSaleCategoryResponse> {
    return this.http.post<PosSaleCategoryResponse>(`${this.hqBase}/${headquarterId}/pos-categories`, { name });
  }

  updateCategory(headquarterId: number, categoryId: number, name: string): Observable<PosSaleCategoryResponse> {
    return this.http.put<PosSaleCategoryResponse>(`${this.hqBase}/${headquarterId}/pos-categories/${categoryId}`, { name });
  }

  archiveCategory(headquarterId: number, categoryId: number): Observable<void> {
    return this.http.delete<void>(`${this.hqBase}/${headquarterId}/pos-categories/${categoryId}`);
  }

  createPosProduct(headquarterId: number, body: CreatePosProductRequest): Observable<CreatedPosProductResponse> {
    return this.http.post<CreatedPosProductResponse>(`${this.hqBase}/${headquarterId}/pos-products`, body);
  }
}
