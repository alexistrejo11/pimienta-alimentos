import type { HeadquarterPosCatalogItemResponse } from '../model/pos/pos.dto';

export type OfferRelation = 'ACTIVE' | 'PAUSED' | 'RETIRED' | 'ABSENT';

export function offerRelation(
  offer: HeadquarterPosCatalogItemResponse | null | undefined,
  retired?: HeadquarterPosCatalogItemResponse | null,
): OfferRelation {
  if (offer && !offer.deletedAt) return offer.available ? 'ACTIVE' : 'PAUSED';
  if (retired || offer?.deletedAt) return 'RETIRED';
  return 'ABSENT';
}

const LABELS: Record<OfferRelation, string> = {
  ACTIVE: 'En esta sede',
  PAUSED: 'Pausado',
  RETIRED: 'Retirado',
  ABSENT: 'No incorporado',
};

const BADGES: Record<OfferRelation, string> = {
  ACTIVE: 'ui-badge-success',
  PAUSED: 'ui-badge-warning',
  RETIRED: 'ui-badge-danger',
  ABSENT: 'ui-badge-neutral',
};

export function offerRelationLabel(relation: OfferRelation): string {
  return LABELS[relation];
}

export function offerRelationBadge(relation: OfferRelation): string {
  return BADGES[relation];
}
