import type { Page } from '@playwright/test';

/** Global ops shell sede control (desktop context bar or mobile header). */
export class OpsBranchSwitcher {
  constructor(private readonly page: Page) {}

  /** Visible select when the user can switch among 2+ sedes. */
  select() {
    return this.page.getByRole('combobox', { name: 'Sede activa' });
  }

  async choose(name: string): Promise<void> {
    await this.select().selectOption({ label: name });
  }
}
