import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';

import { PublicPageHeaderComponent } from '../../../shared/public/public-page-header';
import { PublicShellComponent } from '../../../shared/public/public-shell';
import { LANDING_CONTENT } from '../home/landing-content';

@Component({
  selector: 'app-calidad-higienica-page',
  imports: [RouterLink, PublicShellComponent, PublicPageHeaderComponent],
  templateUrl: './calidad-higienica-page.html',
})
export class CalidadHigienicaPage {
  readonly higiene = LANDING_CONTENT.higiene;

  readonly programs = [
    {
      icon: 'stethoscope',
      cadence: 'Cada 6 meses',
      title: 'Análisis clínicos del personal',
      description: 'Aplicable a todos los colaboradores que manipulan alimentos.',
      items: LANDING_CONTENT.higiene.clinicalTests,
    },
    {
      icon: 'biotech',
      cadence: 'Cada 4 meses',
      title: 'Análisis microbiológico',
      description: 'A alimentos y superficies inertes, en laboratorios acreditados ante la EMA.',
      items: ['Alimentos preparados', 'Superficies inertes', 'Laboratorios acreditados EMA'],
    },
    {
      icon: 'menu_book',
      cadence: 'Permanente',
      title: 'Manual operativo y supervisión',
      description: 'Procesos documentados y supervisión constante de las normas de seguridad e higiene.',
      items: ['Manual de todos los procesos', 'Consultor de Distintivo "H" interno', 'Supervisión en sitio'],
    },
  ] as const;

  readonly practices = [
    'Capacitación continua del personal en higiene y manipulación de alimentos.',
    'Recepción y almacenamiento de insumos bajo criterios de temperatura y cadena de frío cuando aplique.',
    'Limpieza y saneamiento documentados de áreas y equipos.',
    'Trazabilidad de insumos y control de procesos en cocinas y puntos de distribución institucional.',
  ] as const;
}
