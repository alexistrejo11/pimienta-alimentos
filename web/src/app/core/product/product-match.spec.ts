import { productFixture } from '../../pages/app/productos/product-fixtures';
import { probeTerms, rankProducts, verySimilarProducts } from './product-match';

describe('product matching', () => {
  const chilaquiles = productFixture();
  const agua = productFixture({ id: 2, sku: 'AGUA-1', name: 'Agua natural', barcode: '111222333' });

  it('ranks exact SKU and barcode first', () => {
    expect(rankProducts([chilaquiles, agua], 'agua-1')[0]).toMatchObject({ kind: 'sku' });
    expect(rankProducts([chilaquiles, agua], '111222333')[0]).toMatchObject({ kind: 'barcode' });
  });

  it('treats reworded names as very similar', () => {
    expect(verySimilarProducts([chilaquiles, agua], 'Chilaquiles de pollo')).toEqual([chilaquiles]);
    expect(verySimilarProducts([chilaquiles, agua], 'Plato de chilaquiles pollo')).toEqual([chilaquiles]);
    expect(verySimilarProducts([chilaquiles], 'Chilaquile con pollo')).toEqual([chilaquiles]);
  });

  it('keeps unrelated products apart', () => {
    expect(rankProducts([chilaquiles, agua], 'Enchiladas verdes')).toEqual([]);
  });

  it('builds probes from meaningful words only', () => {
    expect(probeTerms('Plato de chilaquiles pollo')).toEqual(['chilaqu', 'pollo']);
    expect(probeTerms('75010001')).toEqual([]);
  });
});
