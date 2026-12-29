import { routes } from './app.routes';
import { OPS_NAVIGATION } from './shared/workspace/workspace-sidebar/workspace-sidebar';
import { AppRole } from './core/model/account/enums';

describe('POS routes and permissions', () => {
  const app = routes.find((route) => route.path === 'app');
  const children = app?.children ?? [];
  const ops = children.find((route) => route.path === 'ops');
  const opsChildren = ops?.children ?? [];

  it('keeps /app/ops/pos/sedes as a compatibility redirect', () => {
    expect(opsChildren.find((route) => route.path === 'pos/sedes')).toEqual({
      path: 'pos/sedes',
      redirectTo: 'pos/configuracion',
      pathMatch: 'full',
    });
  });

  it('limits sales to admin and director and keeps ops open to floor staff', () => {
    const catalog = opsChildren.find((route) => route.path === 'pos/catalogo');
    const sales = opsChildren.find((route) => route.path === 'pos/ventas');
    const settings = opsChildren.find((route) => route.path === 'pos/configuracion');
    expect(catalog?.data?.['access']?.['roles']).toEqual([
      AppRole.ADMIN,
      AppRole.DIRECTOR,
      AppRole.MANAGER,
      AppRole.EMPLOYEE,
    ]);
    expect(sales?.data?.['access']?.['roles']).toEqual([AppRole.ADMIN, AppRole.DIRECTOR]);
    expect(settings?.data?.['access']?.['roles']).toContain(AppRole.EMPLOYEE);
  });

  it('opens gastos operativos to floor staff and limits edit to admin and director', () => {
    const list = opsChildren.find((route) => route.path === 'gastos-operativos');
    const create = opsChildren.find((route) => route.path === 'gastos-operativos/nuevo');
    const edit = opsChildren.find((route) => route.path === 'gastos-operativos/:id/editar');
    expect(list?.data?.['access']?.['roles']).toEqual([
      AppRole.ADMIN,
      AppRole.DIRECTOR,
      AppRole.MANAGER,
      AppRole.EMPLOYEE,
    ]);
    expect(create?.data?.['access']?.['roles']).toEqual([
      AppRole.ADMIN,
      AppRole.DIRECTOR,
      AppRole.MANAGER,
      AppRole.EMPLOYEE,
    ]);
    expect(edit?.data?.['access']?.['roles']).toEqual([AppRole.ADMIN, AppRole.DIRECTOR]);
  });

  it('limits product masters to admin', () => {
    const masters = opsChildren.find((route) => route.path === 'productos-maestros');
    expect(masters?.data?.['access']?.['roles']).toEqual([AppRole.ADMIN]);
  });

  it('renders the unified catalog for legacy master links', async () => {
    const catalog = opsChildren.find((route) => route.path === 'pos/catalogo');
    const unified = await catalog!.loadComponent!();
    for (const path of ['productos-maestros', 'productos-maestros/nuevo', 'productos-maestros/:id/editar']) {
      const legacy = opsChildren.find((route) => route.path === path);
      expect(legacy?.data?.['access']?.['roles']).toEqual([AppRole.ADMIN]);
      expect(await legacy!.loadComponent!()).toBe(unified);
    }
    const links = OPS_NAVIGATION.flatMap((section) => section.items.map((item) => item.route));
    expect(links.filter((link) => link === '/app/ops/pos/catalogo')).toHaveLength(1);
    expect(links).not.toContain('/app/ops/productos-maestros');
  });

  it('nests ERP under /app/erp for admins only', () => {
    const erp = children.find((route) => route.path === 'erp');
    expect(erp?.data?.['workspaceArea']).toBe('erp');
    expect(ops?.data?.['workspaceArea']).toBe('ops');
  });
});
