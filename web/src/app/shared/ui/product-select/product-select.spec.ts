import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';

import { ProductService } from '../../../core/product/product.service';
import { pageFixture, productFixture } from '../../../pages/app/productos/product-fixtures';
import { ProductSelectComponent } from './product-select';

describe('ProductSelectComponent', () => {
  it('selects an exact barcode typed by a scanner', () => {
    const product = productFixture();
    const lookup = vi.fn();
    TestBed.configureTestingModule({
      imports: [ProductSelectComponent],
      providers: [{ provide: ProductService, useValue: { search: () => of(pageFixture([product])), lookup, get: () => of(product) } }],
    });
    const fixture = TestBed.createComponent(ProductSelectComponent);
    fixture.detectChanges();
    const cmp = fixture.componentInstance;
    let picked: number | null = null;
    cmp.valueChange.subscribe((id) => (picked = id));
    cmp.options.set([product]);
    cmp.query.set(' 75010001 ');
    cmp['onKeydown'](new KeyboardEvent('keydown', { key: 'Enter' }));
    expect(picked).toBe(1);
    expect(lookup).not.toHaveBeenCalled();
  });
});
