import type { PagedResponse } from '../../../core/model/common/pagination';
import type { HeadquarterPosCatalogItemResponse, PosSaleCategoryResponse } from '../../../core/model/pos/pos.dto';
import type { ProductResponse } from '../../../core/model/product/product.dto';

export function productFixture(overrides: Partial<ProductResponse> = {}): ProductResponse {
  return {
    id: 1,
    sku: 'CAF-000001',
    name: 'Chilaquiles con pollo',
    description: '',
    unit: 'PIECE',
    barcode: '75010001',
    status: 'ACTIVE',
    trackStock: true,
    inventoryItemId: 80,
    createdAt: '',
    updatedAt: '',
    version: 1,
    ...overrides,
  };
}

export function offerFixture(overrides: Partial<HeadquarterPosCatalogItemResponse> = {}): HeadquarterPosCatalogItemResponse {
  return {
    id: 100,
    headquarterId: 10,
    productId: 1,
    productName: 'Chilaquiles con pollo',
    productSku: 'CAF-000001',
    productBarcode: '75010001',
    saleCategory: 'Comidas',
    salePrice: 45,
    available: true,
    stockPolicy: 'CONTROLLED',
    createdAt: '',
    updatedAt: '',
    deletedAt: null,
    version: 1,
    ...overrides,
  };
}

export function categoryFixture(overrides: Partial<PosSaleCategoryResponse> = {}): PosSaleCategoryResponse {
  return { id: 7, headquarterId: 10, name: 'Comidas', active: true, ...overrides };
}

export function pageFixture<T>(items: T[]): PagedResponse<T> {
  return {
    items,
    metadata: {
      pageNumber: 0,
      pageSize: 20,
      totalElements: items.length,
      totalPages: items.length ? 1 : 0,
      first: true,
      last: true,
      hasNext: false,
      hasPrevious: false,
    },
  };
}
