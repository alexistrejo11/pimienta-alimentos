export interface SorboPrice {
  label?: string;
  amount: number;
}

export interface SorboProduct {
  id: string;
  name: string;
  categoryId: string;
  prices: SorboPrice[];
  image: string;
  note?: string;
}

export interface SorboCategory {
  id: string;
  label: string;
}

/** Demo stock photos (Unsplash); replace with real product photos when available. */
function unsplash(id: string, width = 800): string {
  return `https://images.unsplash.com/photo-${id}?w=${width}&q=75&auto=format&fit=crop`;
}

const IMG = {
  americano: unsplash('1509042239860-f550ce710b93'),
  latte: unsplash('1495474472287-4d71bcdd2085'),
  chocolate: unsplash('1542990253-0d0f5be5f0ed'),
  te: unsplash('1544787219-7f47ccb76574'),
  matcha: unsplash('1515823064-d6e0c04616a7'),
  icedCoffee: unsplash('1461023058943-07fcbe16d735'),
  icedLatte: unsplash('1517701604599-bb29b565090c'),
  agua: unsplash('1523362628745-0c100150b504'),
  jugo: unsplash('1600271886742-f049cd451bba'),
  refresco: unsplash('1622483767028-3f66f32aef97'),
  smoothie: unsplash('1505252585461-04db1eb84625'),
  malteada: unsplash('1572490122747-3968b75cc699'),
  frappe: unsplash('1557142046-c704a3adf364'),
  vasoPostre: unsplash('1563805042-7684c019e1cb'),
  waffles: unsplash('1562376552-0d160a2f238d'),
  crepas: unsplash('1484723091739-30a097e8f929'),
  sandwich: unsplash('1528735602780-2552fd46c7af'),
  croissant: unsplash('1555507036-ab1f4038808a'),
  pizza: unsplash('1513104890138-7c749659a591'),
  burrito: unsplash('1565299585323-38d6b0865b47'),
  pollo: unsplash('1608039755401-742074f0548d'),
  molletes: unsplash('1525351484163-7529414344d8'),
  pasta: unsplash('1621996346565-e3dbc646d9a9'),
  pan: unsplash('1586444248902-2f64eddc13df'),
  huevo: unsplash('1533089860892-a7c6f0a88666'),
  hamburguesa: unsplash('1568901346375-23c9450c58cd'),
  hamburguesa2: unsplash('1586190848861-99aa4a171e90'),
  hotDog: unsplash('1612392062631-94dd858cba88'),
  nachos: unsplash('1513456852971-30c0b8199d4d'),
  fruta: unsplash('1490474418585-ba9bad8fd0ea'),
  yogurt: unsplash('1488477181946-6428a0291777'),
  ensalada: unsplash('1512621776951-a57141f2eefd'),
  ramen: unsplash('1569718212165-3a8278d5f624'),
  sushi: unsplash('1579871494447-9811cf80d66c'),
  galletas: unsplash('1499636136210-6f4ee915583e'),
  pay: unsplash('1488900128323-21503983a07e'),
  pastel: unsplash('1578985545062-69928b1d9587'),
  donas: unsplash('1551024601-bec78aea704b'),
} as const;

export const SORBO_CATEGORIES: SorboCategory[] = [
  { id: 'calientes', label: 'Bebidas calientes' },
  { id: 'frias', label: 'Bebidas frías' },
  { id: 'deli', label: 'Deli' },
  { id: 'mexicano', label: 'Mexicano' },
  { id: 'hamburguesas', label: 'Hamburguesas y snacks' },
  { id: 'saludable', label: 'Saludable' },
  { id: 'japonesa', label: 'Japonesa' },
  { id: 'postres', label: 'Postres' },
];

type Row = [name: string, image: string, ...amounts: number[]];

function products(
  categoryId: string,
  rows: Row[],
  options: { sizes?: string[]; notes?: Record<string, string> } = {},
): SorboProduct[] {
  return rows.map(([name, image, ...amounts], index) => ({
    id: `${categoryId}-${index + 1}`,
    name,
    categoryId,
    image,
    prices: amounts.map((amount, i) => ({ label: options.sizes?.[i], amount })),
    note: options.notes?.[name],
  }));
}

export const SORBO_PRODUCTS: SorboProduct[] = [
  ...products(
    'calientes',
    [
      ['Café americano', IMG.americano, 23, 26],
      ['Café americano cortado', IMG.americano, 28, 30],
      ['Café capuchino', IMG.latte, 35, 40],
      ['Café capuchino con sabor', IMG.latte, 37, 42],
      ['Café latte', IMG.latte, 35, 40],
      ['Chocolate caliente', IMG.chocolate, 35, 40],
      ['Té', IMG.te, 18, 22],
      ['Té chai', IMG.te, 35, 40],
      ['Matcha', IMG.matcha, 35, 40],
    ],
    { sizes: ['Mediano', 'Grande'] },
  ),
  ...products('frias', [
    ['Agua de fruta embotellada 500 ml', IMG.jugo, 17],
    ['Agua de fruta embotellada 1 L', IMG.jugo, 25],
    ['Agua natural 500 ml', IMG.agua, 12],
    ['Agua natural 1 L', IMG.agua, 15],
    ['Electrolit o Suerox', IMG.agua, 30],
    ['Coca-Cola 600 ml', IMG.refresco, 25],
    ['Refresco de sabor 600 ml', IMG.refresco, 25],
    ['Licuado de chocolate o plátano 500 ml', IMG.icedLatte, 35],
    ['Licuado de fresa o nuez', IMG.smoothie, 40],
    ['Malteada', IMG.malteada, 45],
    ['Jugos naturales', IMG.jugo, 30],
    ['Frappé', IMG.frappe, 45],
    ['Smoothies', IMG.smoothie, 45],
    ['Soda italiana', IMG.icedCoffee, 45],
    ['Matcha frío', IMG.matcha, 40],
    ['Taro', IMG.vasoPostre, 40],
  ]),
  ...products('deli', [
    ['Waffles', IMG.waffles, 35],
    ['Crepas dulces y saladas', IMG.crepas, 65],
    ['Chapata de jamón de pavo o pechuga con queso panela', IMG.sandwich, 45],
    ['Chapata de bistec con queso', IMG.sandwich, 45],
    ['Chapa pizza', IMG.pizza, 45],
    ['Cuernito', IMG.croissant, 40],
    ['Sándwich integral con jamón y queso panela', IMG.sandwich, 25],
    ['Sándwich de pollo o atún', IMG.sandwich, 30],
    ['Club sándwich', IMG.sandwich, 30],
    ['Pepitos', IMG.sandwich, 50],
    ['Sincronizadas', IMG.sandwich, 30],
    ['Burrito de carne', IMG.burrito, 50],
    ['Pizza', IMG.pizza, 50],
    ['Chicken bake', IMG.pollo, 50],
    ['Molletes sencillos', IMG.molletes, 35],
    ['Molletes con jamón', IMG.molletes, 40],
    ['Sopa de pasta con jamón', IMG.pasta, 40],
  ]),
  ...products(
    'mexicano',
    [
      ['Torta de pollo', IMG.pan, 40],
      ['Torta de huevo', IMG.huevo, 35],
      ['Torta de pierna española', IMG.pan, 40],
      ['Torta de jamón', IMG.pan, 35],
      ['Torta de salchicha', IMG.pan, 35],
      ['Ingrediente extra', IMG.pan, 10],
    ],
    { notes: { 'Ingrediente extra': 'Agrégalo a cualquier torta' } },
  ),
  ...products(
    'hamburguesas',
    [
      ['Hamburguesa sencilla', IMG.hamburguesa, 35],
      ['Hamburguesa hawaiana', IMG.hamburguesa2, 45],
      ['Hot dog jumbo sencillo (1 pz)', IMG.hotDog, 50],
      ['Nachos con carne, queso y guacamole', IMG.nachos, 45],
    ],
    { notes: { 'Hamburguesa hawaiana': 'Carne, queso americano, jamón y piña' } },
  ),
  ...products('saludable', [
    ['Coctel de fruta de temporada', IMG.fruta, 35],
    ['Vaso de fruta con yogurt, miel y granola', IMG.yogurt, 30],
    ['Ensalada de pollo', IMG.ensalada, 50],
    ['Ensalada de pechuga asada con pasta', IMG.ensalada, 50],
    ['Ensalada César', IMG.ensalada, 50],
    ['Crudités de pepino, jícama y zanahoria', IMG.ensalada, 30],
    ['Ensalada de frutos rojos con pollo', IMG.ensalada, 60],
  ]),
  ...products('japonesa', [
    ['Yakimeshi mixto', IMG.ramen, 50],
    ['Rollo de sushi', IMG.sushi, 60],
    ['Ramen de pollo o carne', IMG.ramen, 35],
  ]),
  ...products('postres', [
    ['Gelatinas', IMG.vasoPostre, 25],
    ['Galleta con chispas de chocolate', IMG.galletas, 30],
    ['Flan napolitano', IMG.pay, 40],
    ['Rebanada de pastel', IMG.pastel, 40],
    ['Arroz con leche', IMG.vasoPostre, 25],
    ['Pay de queso', IMG.pay, 45],
    ['Pay de limón', IMG.pay, 35],
    ['Pastel imposible (rebanada)', IMG.pastel, 40],
    ['Muffin', IMG.galletas, 25],
    ['Donas', IMG.donas, 20],
    ['Pan de dulce', IMG.croissant, 20],
    ['Paleta de agua michoacana', IMG.frappe, 25],
    ['Paleta de leche michoacana', IMG.malteada, 35],
    ['Fresas con crema', IMG.yogurt, 40],
  ]),
];

export const SORBO_SEDE = {
  name: 'Sorbo Café',
  slug: 'sorbo-cafe',
  campus: 'ESM – Escuela Superior de Medicina – IPN',
  campusShort: 'ESM · IPN',
  spot: 'A un lado del auditorio',
  address:
    'Salvador Díaz Mirón esq. Plan de San Luis S/N, Casco de Santo Tomás, Miguel Hidalgo, 11340 Ciudad de México, CDMX',
  heroImage: unsplash('1495474472287-4d71bcdd2085', 2000),
  schedule: [{ days: 'Lunes a viernes', hours: '7:00 – 20:00' }],
  /** Machine-readable twin of `schedule` (weekday 0 = domingo, minutes since midnight, CDMX time). */
  openingHours: { weekdays: [1, 2, 3, 4, 5], opens: 7 * 60, closes: 20 * 60, closesLabel: '20:00' },
} as const;
