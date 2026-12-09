import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import { SessionContextService } from '../../../core/auth/session-context.service';
import { HeadquarterService } from '../../../core/headquarters/headquarter.service';
import { SedesPageComponent } from './sedes-page';

describe('SedesPageComponent', () => {
  const isAdmin = signal(false);
  const assignedHeadquarterIds = signal<number[]>([10, 11]);
  const getById = vi.fn((id: number) =>
    of({
      id,
      name: `Sede ${id}`,
      address: '',
      description: '',
      createdAt: '',
      updatedAt: '',
      deletedAt: null,
      version: 0,
    }),
  );
  const list = vi.fn();
  const statistics = vi.fn();

  let fixture: ComponentFixture<SedesPageComponent>;

  beforeEach(async () => {
    isAdmin.set(false);
    assignedHeadquarterIds.set([10, 11]);
    getById.mockClear();
    list.mockClear();
    statistics.mockClear();

    await TestBed.configureTestingModule({
      imports: [SedesPageComponent],
      providers: [
        provideRouter([]),
        {
          provide: SessionContextService,
          useValue: {
            ensureLoaded: () => of({ userId: 1 }),
            isAdmin,
            assignedHeadquarterIds,
          },
        },
        {
          provide: HeadquarterService,
          useValue: { getById, list, statistics },
        },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(SedesPageComponent);
  });

  it('loads every assigned sede for multi-assigned staff', async () => {
    fixture.detectChanges();
    await fixture.whenStable();

    expect(getById).toHaveBeenCalledWith(10);
    expect(getById).toHaveBeenCalledWith(11);
    expect(list).not.toHaveBeenCalled();
    expect(fixture.nativeElement.textContent).toContain('Sede 10');
    expect(fixture.nativeElement.textContent).toContain('Sede 11');
  });

  it('shows unassigned empty state when staff has no sedes', async () => {
    assignedHeadquarterIds.set([]);
    fixture.detectChanges();
    await fixture.whenStable();

    expect(getById).not.toHaveBeenCalled();
    expect(fixture.componentInstance.managerUnassigned()).toBe(true);
    expect(fixture.nativeElement.textContent).toContain('No tienes sede asignada');
  });
});
