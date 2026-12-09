import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';

import { SessionContextService } from '../auth/session-context.service';
import { HeadquarterLookupService } from '../headquarters/headquarter-lookup.service';
import { HeadquarterService } from '../headquarters/headquarter.service';
import type { HeadQuarterResponse } from '../model/headquarter/headquarter.dto';
import { OpsBranchContextService } from './ops-branch-context.service';

function hq(id: number, name: string, deletedAt: string | null = null): HeadQuarterResponse {
  return {
    id,
    name,
    address: '',
    description: '',
    createdAt: '',
    updatedAt: '',
    deletedAt,
    version: 0,
  };
}

describe('OpsBranchContextService', () => {
  const activeHeadquarterId = signal<number | null>(null);
  const assignedHeadquarterIds = signal<number[]>([]);
  const isAdmin = signal(false);
  const isDirector = signal(false);
  const selectHeadquarter = vi.fn((id: number | null) => activeHeadquarterId.set(id));
  const list = vi.fn();
  const lookupName = vi.fn((id: number) => `Sede ${id}`);
  const ensureLoadedLookup = vi.fn(() => Promise.resolve());

  beforeEach(() => {
    activeHeadquarterId.set(null);
    assignedHeadquarterIds.set([]);
    isAdmin.set(false);
    isDirector.set(false);
    selectHeadquarter.mockClear();
    list.mockReset();
    lookupName.mockClear();
    ensureLoadedLookup.mockClear();

    TestBed.configureTestingModule({
      providers: [
        OpsBranchContextService,
        {
          provide: SessionContextService,
          useValue: {
            activeHeadquarterId,
            assignedHeadquarterIds,
            isAdmin,
            isDirector,
            ensureLoaded: () => of({ userId: 1 }),
            selectHeadquarter,
          },
        },
        {
          provide: HeadquarterService,
          useValue: { list },
        },
        {
          provide: HeadquarterLookupService,
          useValue: {
            name: lookupName,
            ensureLoaded: ensureLoadedLookup,
          },
        },
      ],
    });
  });

  it('loads full active catalog for ADMIN and ensures a concrete sede', async () => {
    isAdmin.set(true);
    list.mockReturnValue(
      of({
        content: [hq(1, 'Centro'), hq(2, 'Norte', '2024-01-01'), hq(3, 'Sur')],
        totalElements: 3,
        totalPages: 1,
        size: 100,
        number: 0,
      }),
    );

    const service = TestBed.inject(OpsBranchContextService);
    await new Promise<void>((resolve, reject) => {
      service.activate().subscribe({ next: () => resolve(), error: reject });
    });

    expect(service.availableSedes()).toEqual([
      { id: 1, name: 'Centro' },
      { id: 3, name: 'Sur' },
    ]);
    expect(selectHeadquarter).toHaveBeenCalledWith(1);
    expect(service.sedeId()).toBe(1);
    expect(service.canSwitch()).toBe(true);
  });

  it('loads full catalog for DIRECTOR even when not assigned', async () => {
    isDirector.set(true);
    assignedHeadquarterIds.set([]);
    activeHeadquarterId.set(9);
    list.mockReturnValue(
      of({
        content: [hq(9, 'Remota'), hq(10, 'Otra')],
        totalElements: 2,
        totalPages: 1,
        size: 100,
        number: 0,
      }),
    );

    const service = TestBed.inject(OpsBranchContextService);
    await new Promise<void>((resolve, reject) => {
      service.activate().subscribe({ next: () => resolve(), error: reject });
    });

    expect(service.availableSedes().map((s) => s.id)).toEqual([9, 10]);
    expect(selectHeadquarter).not.toHaveBeenCalled();
    expect(service.sedeId()).toBe(9);
  });

  it('maps assigned sedes for MANAGER/EMPLOYEE and marks unassigned staff', async () => {
    assignedHeadquarterIds.set([]);
    const service = TestBed.inject(OpsBranchContextService);
    await new Promise<void>((resolve, reject) => {
      service.activate().subscribe({ next: () => resolve(), error: reject });
    });

    expect(service.availableSedes()).toEqual([]);
    expect(service.isUnassignedStaff()).toBe(true);
    expect(list).not.toHaveBeenCalled();

    assignedHeadquarterIds.set([4]);
    await new Promise<void>((resolve, reject) => {
      service.activate().subscribe({ next: () => resolve(), error: reject });
    });
    expect(service.availableSedes()).toEqual([{ id: 4, name: 'Sede 4' }]);
    expect(service.isUnassignedStaff()).toBe(false);
    expect(service.canSwitch()).toBe(false);
    expect(selectHeadquarter).toHaveBeenCalledWith(4);
  });

  it('ensureConcreteSede replaces null or out-of-catalog ids', () => {
    const service = TestBed.inject(OpsBranchContextService);
    service.availableSedes.set([
      { id: 2, name: 'Dos' },
      { id: 5, name: 'Cinco' },
    ]);

    activeHeadquarterId.set(null);
    service.ensureConcreteSede();
    expect(selectHeadquarter).toHaveBeenCalledWith(2);

    selectHeadquarter.mockClear();
    activeHeadquarterId.set(99);
    service.ensureConcreteSede();
    expect(selectHeadquarter).toHaveBeenCalledWith(2);

    selectHeadquarter.mockClear();
    activeHeadquarterId.set(5);
    service.ensureConcreteSede();
    expect(selectHeadquarter).not.toHaveBeenCalled();
  });

  it('select validates against the available catalog', () => {
    const service = TestBed.inject(OpsBranchContextService);
    service.availableSedes.set([{ id: 7, name: 'Siete' }]);

    service.select(0);
    service.select(8);
    expect(selectHeadquarter).not.toHaveBeenCalled();

    service.select(7);
    expect(selectHeadquarter).toHaveBeenCalledWith(7);
  });

  it('clears catalog when activate fails', async () => {
    isAdmin.set(true);
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [
        OpsBranchContextService,
        {
          provide: SessionContextService,
          useValue: {
            activeHeadquarterId,
            assignedHeadquarterIds,
            isAdmin,
            isDirector,
            ensureLoaded: () => throwError(() => new Error('boom')),
            selectHeadquarter,
          },
        },
        { provide: HeadquarterService, useValue: { list } },
        {
          provide: HeadquarterLookupService,
          useValue: { name: lookupName, ensureLoaded: ensureLoadedLookup },
        },
      ],
    });

    const service = TestBed.inject(OpsBranchContextService);
    service.availableSedes.set([{ id: 1, name: 'Old' }]);
    await new Promise<void>((resolve, reject) => {
      service.activate().subscribe({ next: () => resolve(), error: reject });
    });
    expect(service.availableSedes()).toEqual([]);
    expect(service.loading()).toBe(false);
  });
});
