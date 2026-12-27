/** Landing copy and asset paths. */

export interface LandingNavItem {
  id: string;
  label: string;
}

export interface LandingPillar {
  title: string;
  description: string;
  icon: string;
}

export interface LandingSector {
  label: string;
  icon: string;
}

export interface LandingStat {
  value: string;
  label: string;
}

export interface LandingClientLogo {
  name: string;
  src: string;
}

export const LANDING_NAV: LandingNavItem[] = [
  { id: 'empresa', label: 'Empresa' },
  { id: 'servicios', label: 'Servicios' },
  { id: 'higiene', label: 'Higiene' },
  { id: 'clientes', label: 'Clientes' },
  { id: 'plataformas', label: 'Plataformas' },
];

export const LANDING_CONTENT = {
  tagline: 'Un toque de placer a tus sentidos',
  missionSummary:
    'Desarrollar nuestros productos y servicios de manera continua para satisfacer las necesidades de alimentación de nuestros clientes en higiene, presentación, sabor, valor alimenticio, cantidad y atención.',
  sinceYear: '2010',

  hero: {
    brandName: 'Pimienta Alimentos',
    eyebrow: 'Alimentación institucional',
    lead: 'Administramos cafeterías escolares, comedores empresariales y servicios para hospitales e instituciones en todo México, con sabor, higiene certificada y calidez humana.',
    leadShort: 'Cafeterías, comedores y hospitales en todo México.',
    image: '/landing/hero-mesa.webp',
    imageAlt: 'Platillos recién servidos con ingredientes frescos sobre una mesa de madera',
    stats: [
      { value: '2010', label: 'Sirviendo a instituciones' },
      { value: 'Distintivo H', label: 'Higiene certificada' },
      { value: '24 / 365', label: 'Soporte operativo continuo' },
      { value: '+20 años', label: 'Experiencia de nuestro equipo' },
    ] satisfies LandingStat[],
  },

  empresa: {
    eyebrow: 'Nuestra historia',
    headline: 'La satisfacción más grande es servir',
    paragraphs: [
      'Surgimos en el año 2010 con la misión de brindar al mercado una propuesta de servicio de alimentos institucionales con el más alto sentido de calidez humana.',
      'Somos una empresa mexicana comprometida con la calidad en el servicio de alimentos, especializada en la administración de cafeterías y comedores institucionales.',
      'Nuestra labor se centra en emplear el mejor talento de nuestros colaboradores para brindar a nuestros clientes una experiencia personalizada.',
    ],
    highlight: {
      title: 'Personal altamente calificado',
      text: 'Más de 20 años de experiencia en la industria de alimentos y muchas ganas de sobresalir.',
    },
    images: {
      main: { src: '/landing/empresa-cocina.webp', alt: 'Cocina profesional en plena operación' },
      top: { src: '/landing/empresa-emplatado.webp', alt: 'Cocinero emplatando con precisión bajo lámparas de calor' },
      bottom: { src: '/landing/empresa-platillos.webp', alt: 'Ensalada fresca con verduras de temporada' },
    },
  },

  compromiso: {
    eyebrow: 'Nuestro compromiso',
    headline: 'Calidad que se nota en cada servicio',
    intro:
      'Generar en nuestros clientes la mayor satisfacción a través de un servicio personalizado y de la más alta calidad en alimentos, siempre brindando un trato de calidez.',
    badge: 'Atendiendo profesionalmente desde 2010',
    pillars: [
      {
        title: 'Calidad de materia prima',
        description: 'Insumos frescos seleccionados bajo estrictos criterios de inocuidad.',
        icon: 'eco',
      },
      {
        title: 'Personal altamente calificado',
        description: 'Capacitación continua y experiencia comprobada en la industria.',
        icon: 'groups',
      },
      {
        title: 'Buena imagen del personal',
        description: 'Presentación impecable del equipo en cada línea de servicio.',
        icon: 'badge',
      },
      {
        title: 'Excelente atención personal',
        description: 'Trato cercano y respuesta rápida ante las necesidades de cada sede.',
        icon: 'support_agent',
      },
      {
        title: 'Magnífica presentación de los platillos',
        description: 'Menús con sazón, valor alimenticio y porciones adecuadas.',
        icon: 'restaurant',
      },
      {
        title: 'Higiene y pulcritud',
        description: 'Manuales operativos y análisis microbiológicos periódicos.',
        icon: 'clean_hands',
      },
    ] satisfies LandingPillar[],
  },

  servicios: {
    eyebrow: 'Cobertura nacional',
    headline: 'Servicios a la medida de su institución',
    intro:
      'Atendemos miles de comensales diariamente, asegurándonos que cada detalle y cada platillo esté elaborado con los mejores ingredientes, la mayor higiene y la mejor sazón.',
    paragraphs: [
      'Nuestra infraestructura empresarial nos permite atender a cualquier cliente dentro de la República Mexicana, siempre brindando un soporte y atención personalizada las 24 horas los 365 días del año.',
    ],
    sectors: [
      { label: 'Cafeterías escolares', icon: 'school' },
      { label: 'Hospitales', icon: 'local_hospital' },
      { label: 'Comedores empresariales', icon: 'apartment' },
      { label: 'Instituciones', icon: 'account_balance' },
      { label: 'Aeropuertos y terminales de autobuses', icon: 'flight' },
    ] satisfies LandingSector[],
    offers: [
      'Confianza',
      'Capacitación',
      'Seguridad en el servicio',
      'Experiencia de nuestro personal de más de 10 años',
      'Apoyo las 24 horas los 365 días del año',
      'Capacidad de respuesta rápida a las necesidades del cliente',
      'Conocimiento de la industria',
      'Capacidad financiera',
      'Infraestructura e innovación de vanguardia en el mercado de la alimentación',
      'Conocimiento y aplicación de las normas de higiene',
    ],
    image: {
      src: '/landing/servicios-buffet.webp',
      alt: 'Línea de servicio con charolas de alimentos calientes',
    },
  },

  higiene: {
    eyebrow: 'Inocuidad comprobable',
    headline: 'Higiene y seguridad con estándares de laboratorio',
    intro:
      'Incluimos semestralmente a nuestro personal en un Programa de Análisis Clínicos, aplicable a los colaboradores que manipulan alimentos.',
    clinicalTests: [
      'Coproparasitoscópico',
      'Exudado faríngeo',
      'Frotis de mano',
      'Reacciones febriles',
    ],
    detail:
      'Realizamos el Programa de Análisis Microbiológico a alimentos y superficies inertes cada cuatro meses, en laboratorios acreditados ante la EMA. Contamos con manual operativo de todos los procesos y con Consultor de Distintivo "H" interno.',
    distintivo: {
      title: 'Distintivo "H" en 4 a 6 meses',
      text: 'Garantizado según las instalaciones y con apoyo del cliente.',
    },
    distintivoImage: '/landing/distintivo-h.png',
    image: {
      src: '/landing/higiene-preparacion.webp',
      alt: 'Manos con guantes picando hierbas frescas sobre una tabla limpia',
    },
  },

  filosofia: {
    eyebrow: 'Nuestra filosofía',
    quote:
      'Lograr tener clientes satisfechos es una tarea de equipo, trabajo constante, honesto y un compromiso inamovible con la calidad en todo sentido. Tratar a tus colaboradores como a tu familia, a tus proveedores como a tus amigos y a tus clientes como los invitados de honor definitivamente es una fórmula para el éxito en cualquier empresa.',
    author: 'Marcos F. Pérez Zúñiga',
    role: 'Director General',
    image: '/landing/marcos.png',
    imageAlt: 'Marcos F. Pérez Zúñiga, Director General',
  },

  clientes: {
    eyebrow: 'Respaldo institucional',
    headline: 'Instituciones que confían en nosotros',
    intro: 'Escuelas, hospitales, dependencias y empresas que confían en nuestro servicio de alimentación.',
    logos: [
      { name: 'Colegio México', src: '/landing/colegio-mexico.png' },
      { name: 'Ceneval', src: '/landing/ceneval.png' },
      { name: 'DGB', src: '/landing/dgb.png' },
      { name: 'Hospital Ángeles', src: '/landing/hospital-angeles.png' },
      { name: 'Grupo Cudec', src: '/landing/grupo-cudec.png' },
      { name: 'Consar', src: '/landing/consar.png' },
      { name: 'Posadas', src: '/landing/posadas.png' },
      { name: 'Bocanegra', src: '/landing/bocanegra.png' },
    ] satisfies LandingClientLogo[],
  },

  plataformas: {
    eyebrow: 'Ecosistema digital',
    headline: 'Nuestras plataformas',
    intro:
      'Herramientas propias: la web central de operaciones, el punto de venta Android y el POS de escritorio para Linux.',
    web: {
      title: 'ERP y Web Central',
      description:
        'Sistema de gestión administrativa y auditoría multi-sede para el equipo de Pimienta.',
      cta: 'Iniciar sesión en Web',
      icon: 'dns',
    },
    pos: {
      title: 'Android POS',
      description:
        'Punto de venta táctil offline-first para operadoras de caja en cafeterías escolares.',
      cta: 'Descargar APK',
      icon: 'tablet_mac',
    },
    desktop: {
      title: 'POS Desktop Linux',
      description:
        'Punto de venta de escritorio para cajas Linux. El zip trae el paquete, el instalador y las instrucciones.',
      cta: 'Descargar instalador Linux',
      icon: 'computer',
    },
  },

  contacto: {
    eyebrow: 'Contacto',
    headline: 'Hablemos de su próximo proyecto',
    intro:
      'Diseñamos una propuesta de alimentación institucional a la medida de sus comensales e instalaciones. Contáctenos hoy mismo.',
    phone: '(+52) 55 3639 1856',
    email: 'perezmarcos25@hotmail.com',
    address:
      'Ahuejote 288, Colonia Pedregal de Santo Domingo, Ciudad de México, C.P. 04369',
  },

  footer: {
    tagline:
      'Servicio de alimentación institucional con calidez humana, higiene y excelencia desde 2010.',
  },
} as const;
