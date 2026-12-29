import type { ProductResponse } from '../model/product/product.dto';

export type ProductMatchKind = 'sku' | 'barcode' | 'name' | 'similar';

export interface ProductMatch {
  product: ProductResponse;
  kind: ProductMatchKind;
  score: number;
}

const STOP_WORDS = new Set([
  'a', 'al', 'con', 'de', 'del', 'el', 'en', 'la', 'las', 'los', 'o', 'para', 'por', 'sin', 'un', 'una', 'y',
  'plato', 'orden', 'porcion', 'pieza', 'combo',
]);

export function normalizeText(value: string): string {
  return value
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, ' ')
    .trim();
}

function stem(token: string): string {
  if (token.length > 4 && token.endsWith('es')) return token.slice(0, -1);
  if (token.length > 3 && token.endsWith('s')) return token.slice(0, -1);
  return token;
}

export function nameTokens(value: string): string[] {
  const tokens = normalizeText(value)
    .split(' ')
    .filter((token) => token && !STOP_WORDS.has(token))
    .map(stem);
  return [...new Set(tokens)];
}

function sameToken(a: string, b: string): boolean {
  if (a === b) return true;
  if (a.length >= 4 && b.length >= 4 && (a.startsWith(b) || b.startsWith(a))) return true;
  return a.length >= 5 && b.length >= 5 && withinOneEdit(a, b);
}

function withinOneEdit(a: string, b: string): boolean {
  if (Math.abs(a.length - b.length) > 1) return false;
  let i = 0;
  let j = 0;
  let edits = 0;
  while (i < a.length && j < b.length) {
    if (a[i] === b[j]) {
      i++;
      j++;
      continue;
    }
    if (++edits > 1) return false;
    if (a.length > b.length) i++;
    else if (b.length > a.length) j++;
    else {
      i++;
      j++;
    }
  }
  return edits + (a.length - i) + (b.length - j) <= 1;
}

/** 0..1 overlap between the meaningful words of two product names. */
export function nameSimilarity(left: string, right: string): number {
  const a = nameTokens(left);
  const b = nameTokens(right);
  if (!a.length || !b.length) return 0;
  const shared = a.filter((token) => b.some((other) => sameToken(token, other))).length;
  if (!shared) return 0;
  const smaller = Math.min(a.length, b.length);
  const larger = Math.max(a.length, b.length);
  return (shared / smaller) * 0.7 + (shared / larger) * 0.3;
}

export const SIMILAR_THRESHOLD = 0.6;
export const VERY_SIMILAR_THRESHOLD = 0.75;

export function exactCodeMatch(product: ProductResponse, term: string): 'sku' | 'barcode' | null {
  const needle = term.trim().toLowerCase();
  if (!needle) return null;
  if (product.sku.trim().toLowerCase() === needle) return 'sku';
  if ((product.barcode ?? '').trim().toLowerCase() === needle) return 'barcode';
  return null;
}

export function classifyProduct(product: ProductResponse, term: string): ProductMatch | null {
  const code = exactCodeMatch(product, term);
  if (code) return { product, kind: code, score: 1 };
  const needle = term.trim().toLowerCase();
  const direct = [product.name, product.sku, product.barcode ?? ''].some((value) =>
    value.toLowerCase().includes(needle),
  );
  const score = nameSimilarity(term, product.name);
  if (direct) return { product, kind: 'name', score: Math.max(score, 0.8) };
  if (score >= SIMILAR_THRESHOLD) return { product, kind: 'similar', score };
  return null;
}

const KIND_ORDER: Record<ProductMatchKind, number> = { sku: 0, barcode: 0, name: 1, similar: 2 };

export function rankProducts(products: readonly ProductResponse[], term: string): ProductMatch[] {
  const seen = new Map<number, ProductMatch>();
  for (const product of products) {
    if (seen.has(product.id)) continue;
    const match = classifyProduct(product, term);
    if (match) seen.set(product.id, match);
  }
  return [...seen.values()].sort(
    (a, b) =>
      KIND_ORDER[a.kind] - KIND_ORDER[b.kind] ||
      b.score - a.score ||
      a.product.name.localeCompare(b.product.name, 'es'),
  );
}

/**
 * Extra substring probes for GET /products, which only matches a literal substring.
 * Probes keep the original spelling and use a short prefix so small variations still hit.
 */
export function probeTerms(term: string): string[] {
  const full = term.trim().toLowerCase();
  if (!full || /\d{3,}/.test(full)) return [];
  const words = full.split(/[\s,._/]+/).filter((word) => word.length >= 3 && !STOP_WORDS.has(normalizeText(word)));
  const longest = [...new Set(words)].sort((a, b) => b.length - a.length).slice(0, 2);
  return longest
    .map((word) => (word.length > 5 ? word.slice(0, Math.max(4, Math.ceil(word.length * 0.6))) : word))
    .filter((probe, index, all) => probe !== full && all.indexOf(probe) === index);
}

export function matchLabel(kind: ProductMatchKind): string {
  switch (kind) {
    case 'sku':
      return 'SKU exacto';
    case 'barcode':
      return 'Código de barras exacto';
    case 'similar':
      return 'Parecido';
    default:
      return '';
  }
}

/** Very similar existing products for a name about to be saved. */
export function verySimilarProducts(products: readonly ProductResponse[], name: string, excludeId?: number): ProductResponse[] {
  if (nameTokens(name).join('').length < 3) return [];
  return products
    .filter((product) => product.id !== excludeId && nameSimilarity(name, product.name) >= VERY_SIMILAR_THRESHOLD)
    .sort((a, b) => nameSimilarity(name, b.name) - nameSimilarity(name, a.name))
    .slice(0, 5);
}
