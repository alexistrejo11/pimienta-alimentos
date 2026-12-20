import { Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';

export interface LegalSection {
  id: string;
  title: string;
  paragraphs?: readonly string[];
  bullets?: readonly string[];
}

/** Numbered legal sections with a sticky index on large screens. */
@Component({
  selector: 'app-legal-document',
  imports: [RouterLink],
  templateUrl: './legal-document.html',
})
export class LegalDocumentComponent {
  /** Route of the page that hosts the document, used for in-page index links. */
  readonly path = input.required<string>();
  readonly sections = input.required<readonly LegalSection[]>();

  number(index: number): string {
    return String(index + 1).padStart(2, '0');
  }
}
