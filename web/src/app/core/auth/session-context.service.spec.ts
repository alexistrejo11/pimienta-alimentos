import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';

import { AppRole } from '../model/account/enums';
import type { UserResponse } from '../model/account/user.dto';
import { UserProfileService } from '../user/user-profile.service';
import { SessionContextService } from './session-context.service';

function profile(overrides: Partial<UserResponse> = {}): UserResponse {
  return {
    id: 7,
    email: 'a@b.co',
    firstName: 'A',
    lastName: 'B',
    gender: 'OTHER',
    phone: '',
    accountStatus: 'ACTIVE',
    bannedReason: null,
    bannedAt: null,
    roles: [AppRole.MANAGER],
    permissions: [],
    assignedHeadquarterIds: [1, 2],
    createdAt: '',
    updatedAt: '',
    ...overrides,
  };
}

describe('SessionContextService headquarter rules', () => {
  let service: SessionContextService;
  let getProfile: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    sessionStorage.clear();
    getProfile = vi.fn();
    TestBed.configureTestingModule({
      providers: [
        SessionContextService,
        { provide: UserProfileService, useValue: { getProfile } },
      ],
    });
    service = TestBed.inject(SessionContextService);
  });

  async function load(user: UserResponse): Promise<void> {
    getProfile.mockReturnValue(of(user));
    await new Promise<void>((resolve, reject) => {
      service.ensureLoaded().subscribe({ next: () => resolve(), error: reject });
    });
  }

  it('lets ADMIN set null or any concrete id', async () => {
    await load(profile({ roles: [AppRole.ADMIN], assignedHeadquarterIds: [] }));
    service.selectHeadquarter(5);
    expect(service.activeHeadquarterId()).toBe(5);
    service.selectHeadquarter(null);
    expect(service.activeHeadquarterId()).toBeNull();
  });

  it('lets DIRECTOR set any concrete id but rejects null', async () => {
    await load(profile({ roles: [AppRole.DIRECTOR], assignedHeadquarterIds: [1] }));
    service.selectHeadquarter(40);
    expect(service.activeHeadquarterId()).toBe(40);
    service.selectHeadquarter(null);
    expect(service.activeHeadquarterId()).toBe(40);
  });

  it('restricts MANAGER/EMPLOYEE to assigned ids', async () => {
    await load(profile({ roles: [AppRole.MANAGER], assignedHeadquarterIds: [1, 2] }));
    service.selectHeadquarter(2);
    expect(service.activeHeadquarterId()).toBe(2);
    service.selectHeadquarter(9);
    expect(service.activeHeadquarterId()).toBe(2);
    service.selectHeadquarter(null);
    expect(service.activeHeadquarterId()).toBe(2);
  });

  it('restores a Director concrete id outside assignedHeadquarterIds', async () => {
    sessionStorage.setItem('pimienta.active-headquarter.7', '55');
    await load(profile({ roles: [AppRole.DIRECTOR], assignedHeadquarterIds: [1] }));
    expect(service.activeHeadquarterId()).toBe(55);
  });
});
