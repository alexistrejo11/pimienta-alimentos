import { Component } from '@angular/core';

import { LegalDocumentComponent, LegalSection } from '../../../shared/public/legal-document';
import { PublicPageHeaderComponent } from '../../../shared/public/public-page-header';
import { PublicShellComponent } from '../../../shared/public/public-shell';

@Component({
  selector: 'app-aviso-privacidad-page',
  imports: [PublicShellComponent, PublicPageHeaderComponent, LegalDocumentComponent],
  templateUrl: './aviso-privacidad-page.html',
})
export class AvisoPrivacidadPage {
  readonly sections: readonly LegalSection[] = [
    {
      id: 'responsable',
      title: 'Responsable',
      paragraphs: [
        'Pimienta Alimentos (en adelante, “el responsable”) es quien trata los datos personales que usted proporciona a través de este sitio y los canales de contacto indicados.',
      ],
    },
    {
      id: 'datos',
      title: 'Datos que podemos recabar',
      paragraphs: [
        'Entre otros: nombre, correo electrónico, datos de contacto institucional y el contenido del mensaje que envíe mediante el formulario.',
      ],
    },
    {
      id: 'finalidades',
      title: 'Finalidades',
      bullets: [
        'Atender solicitudes de información y cotizaciones.',
        'Mantener comunicación relacionada con servicios institucionales de alimentación.',
        'Cumplir obligaciones legales aplicables.',
      ],
    },
    {
      id: 'derechos-arco',
      title: 'Derechos ARCO y limitación',
      paragraphs: [
        'Usted puede ejercer los derechos de acceso, rectificación, cancelación u oposición según la normativa vigente, contactando a los medios oficiales que el responsable publique para tal fin.',
      ],
    },
    {
      id: 'cambios',
      title: 'Cambios',
      paragraphs: [
        'Este aviso puede actualizarse. La versión vigente se publicará en esta misma ruta. Para dudas sobre privacidad, utilice el formulario de contacto.',
      ],
    },
  ];
}
