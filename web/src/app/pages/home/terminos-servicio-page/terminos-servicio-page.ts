import { Component } from '@angular/core';

import { LegalDocumentComponent, LegalSection } from '../../../shared/public/legal-document';
import { PublicPageHeaderComponent } from '../../../shared/public/public-page-header';
import { PublicShellComponent } from '../../../shared/public/public-shell';

@Component({
  selector: 'app-terminos-servicio-page',
  imports: [PublicShellComponent, PublicPageHeaderComponent, LegalDocumentComponent],
  templateUrl: './terminos-servicio-page.html',
})
export class TerminosServicioPage {
  readonly sections: readonly LegalSection[] = [
    {
      id: 'uso',
      title: 'Uso del sitio',
      paragraphs: [
        'El acceso y uso de este sitio implica que usted acepta estos términos en su versión publicada al momento de la visita. Si no está de acuerdo, absténgase de utilizar el sitio.',
      ],
    },
    {
      id: 'propiedad',
      title: 'Información y propiedad',
      paragraphs: [
        'Los textos, imágenes y marcas mostrados son propiedad de Pimienta Alimentos o de terceros que han autorizado su uso. No se concede licencia de uso más allá de la consulta personal o institucional razonable.',
      ],
    },
    {
      id: 'servicios',
      title: 'Servicios',
      paragraphs: [
        'Las descripciones de servicios en este sitio son informativas. Condiciones comerciales, alcance contractual y precios se formalizan por escrito en los acuerdos correspondientes con cada cliente.',
      ],
    },
    {
      id: 'responsabilidad',
      title: 'Limitación de responsabilidad',
      paragraphs: [
        'En la medida permitida por la ley aplicable, el sitio se ofrece “tal cual”. Pimienta Alimentos no garantiza disponibilidad ininterrumpida ni ausencia de errores en los contenidos.',
      ],
    },
    {
      id: 'legislacion',
      title: 'Legislación aplicable',
      paragraphs: [
        'Para la interpretación de estos términos se aplicarán las leyes de los Estados Unidos Mexicanos, salvo disposición distinta obligatoria. Para aclaraciones, use el formulario de contacto.',
      ],
    },
  ];
}
