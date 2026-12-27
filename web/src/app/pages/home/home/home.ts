import { HttpClient } from '@angular/common/http';
import {
  AfterViewInit,
  Component,
  DestroyRef,
  ElementRef,
  OnInit,
  inject,
  PLATFORM_ID,
  computed,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { isPlatformBrowser } from '@angular/common';
import {
  FormBuilder,
  ReactiveFormsModule,
  Validators,
} from '@angular/forms';
import { RouterLink } from '@angular/router';
import { fromEvent, finalize } from 'rxjs';

import { PosReleaseService } from '../../../core/pos/pos-release.service';
import { PublicFooterComponent } from '../../../shared/public/public-footer';
import { BrandLogoComponent } from '../../../shared/ui/brand-logo/brand-logo';
import { ThemeToggleComponent } from '../../../shared/ui/theme-toggle/theme-toggle';
import { CONTACT_ENDPOINT } from '../contact-endpoint';
import { LANDING_CONTENT, LANDING_NAV } from './landing-content';

@Component({
  selector: 'app-home',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    ThemeToggleComponent,
    BrandLogoComponent,
    PublicFooterComponent,
  ],
  templateUrl: './home.html',
  styleUrl: './home.css',
})
export class Home implements OnInit, AfterViewInit {
  private readonly fb = inject(FormBuilder);
  private readonly http = inject(HttpClient);
  private readonly posRelease = inject(PosReleaseService);
  private readonly host = inject(ElementRef<HTMLElement>);
  private readonly destroyRef = inject(DestroyRef);
  private readonly platformId = inject(PLATFORM_ID);

  readonly content = LANDING_CONTENT;
  readonly navItems = LANDING_NAV;

  readonly navScrolled = signal(false);
  readonly activeSection = signal('inicio');
  readonly mobileMenuOpen = signal(false);
  /** Transparent nav with light text while it sits over the dark hero. */
  readonly navOverlay = computed(() => !this.navScrolled() && !this.mobileMenuOpen());

  readonly form = this.fb.nonNullable.group({
    nombre: ['', Validators.required],
    empresa: [''],
    correo: ['', [Validators.required, Validators.email]],
    mensaje: ['', Validators.required],
  });

  readonly statusMessage = signal<string | null>(null);
  readonly statusType = signal<'success' | 'error' | null>(null);
  readonly isSubmitting = signal(false);

  readonly apkVersionName = signal<string | null>(null);
  readonly apkLoading = signal(false);
  readonly apkDownloading = signal(false);
  readonly apkError = signal<string | null>(null);

  readonly desktopVersionName = signal<string | null>(null);
  readonly desktopLoading = signal(false);
  readonly desktopDownloading = signal(false);
  readonly desktopError = signal<string | null>(null);

  ngOnInit(): void {
    if (!isPlatformBrowser(this.platformId)) {
      return;
    }
    this.loadApkRelease();
    this.loadDesktopInstaller();
  }

  ngAfterViewInit(): void {
    if (!isPlatformBrowser(this.platformId)) {
      return;
    }
    this.setupScrollNav();
    this.setupRevealObserver();
  }

  scrollToSection(id: string): void {
    this.mobileMenuOpen.set(false);
    if (!isPlatformBrowser(this.platformId)) {
      return;
    }
    document.getElementById(id)?.scrollIntoView({ behavior: 'smooth' });
  }

  toggleMobileMenu(): void {
    this.mobileMenuOpen.update((open) => !open);
  }

  contactPhoneHref(): string {
    return `tel:${this.content.contacto.phone.replace(/\s/g, '')}`;
  }

  apkCtaLabel(): string {
    const version = this.apkVersionName();
    const base = this.content.plataformas.pos.cta;
    return version ? `${base} (v${version})` : base;
  }

  downloadPosApk(): void {
    if (!isPlatformBrowser(this.platformId) || this.apkDownloading()) {
      return;
    }
    this.apkError.set(null);
    this.apkDownloading.set(true);
    this.posRelease
      .getLatestAndroid()
      .pipe(finalize(() => this.apkDownloading.set(false)))
      .subscribe({
        next: (release) => {
          this.apkVersionName.set(release.versionName);
          window.location.assign(release.url);
        },
        error: () => {
          this.apkError.set(
            'La APK aún no está disponible. Intente de nuevo más tarde.',
          );
        },
      });
  }

  desktopCtaLabel(): string {
    const version = this.desktopVersionName();
    const base = this.content.plataformas.desktop.cta;
    return version ? `${base} (v${version})` : base;
  }

  downloadPosDesktopInstaller(): void {
    if (!isPlatformBrowser(this.platformId) || this.desktopDownloading()) {
      return;
    }
    this.desktopError.set(null);
    this.desktopDownloading.set(true);
    this.posRelease
      .getLatestDesktopLinuxInstaller()
      .pipe(finalize(() => this.desktopDownloading.set(false)))
      .subscribe({
        next: (release) => {
          this.desktopVersionName.set(release.versionName);
          window.location.assign(release.url);
        },
        error: () => {
          this.desktopError.set(
            'El instalador de Linux aún no está disponible. Intente de nuevo más tarde.',
          );
        },
      });
  }

  navLinkClass(id: string): string {
    const base = 'landing-nav__link font-headline border-b-2 pb-1 text-sm font-bold tracking-tight';
    return this.activeSection() === id ? `${base} landing-nav__link--active` : base;
  }

  onSubmit(): void {
    this.statusMessage.set(null);
    this.statusType.set(null);

    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }

    const { nombre, empresa, correo, mensaje } = this.form.getRawValue();
    const payload = {
      nombre: nombre.trim(),
      empresa: empresa.trim() || null,
      correo: correo.trim(),
      mensaje: mensaje.trim(),
    };

    this.isSubmitting.set(true);
    this.http
      .post<unknown>(CONTACT_ENDPOINT, payload, {
        headers: {
          Accept: 'application/json',
        },
      })
      .pipe(finalize(() => this.isSubmitting.set(false)))
      .subscribe({
        next: () => {
          this.statusType.set('success');
          this.statusMessage.set(
            'Gracias. Hemos recibido su mensaje; nos pondremos en contacto pronto.',
          );
          this.form.reset();
        },
        error: () => {
          this.statusType.set('error');
          this.statusMessage.set(
            'No se pudo enviar el mensaje. Compruebe su conexión o configure CONTACT_ENDPOINT.',
          );
        },
      });
  }

  clearStatusOnInput(): void {
    if (this.statusMessage()) {
      this.statusMessage.set(null);
      this.statusType.set(null);
    }
  }

  fieldError(field: 'nombre' | 'correo' | 'mensaje'): string | null {
    const c = this.form.controls[field];
    if (!c.touched && !c.dirty) {
      return null;
    }
    if (field === 'correo' && c.hasError('email')) {
      return 'Correo no válido.';
    }
    if (c.hasError('required')) {
      if (field === 'nombre') {
        return 'Ingrese su nombre.';
      }
      if (field === 'correo') {
        return 'Ingrese su correo.';
      }
      return 'Escriba un mensaje.';
    }
    return null;
  }

  controlClass(field: 'nombre' | 'correo' | 'mensaje'): string {
    const base = 'landing-input';
    const textarea = field === 'mensaje' ? ' landing-input--textarea' : '';
    const err = this.fieldError(field) ? ' landing-input--error' : '';
    return `${base}${textarea}${err}`.trim();
  }

  statusAlertClass(): string {
    const t = this.statusType();
    if (t === 'success') {
      return 'mb-5 rounded-lg border border-green-600/25 bg-green-50 px-4 py-3.5 text-[0.9375rem] leading-snug text-green-900';
    }
    if (t === 'error') {
      return 'mb-5 rounded-lg border border-[color-mix(in_srgb,var(--color-error)_25%,transparent)] bg-red-50 px-4 py-3.5 text-[0.9375rem] leading-snug text-red-900';
    }
    return '';
  }

  private loadApkRelease(): void {
    this.apkLoading.set(true);
    this.posRelease
      .getLatestAndroid()
      .pipe(finalize(() => this.apkLoading.set(false)))
      .subscribe({
        next: (release) => {
          this.apkVersionName.set(release.versionName);
          this.apkError.set(null);
        },
        error: () => {
          this.apkVersionName.set(null);
        },
      });
  }

  private loadDesktopInstaller(): void {
    this.desktopLoading.set(true);
    this.posRelease
      .getLatestDesktopLinuxInstaller()
      .pipe(finalize(() => this.desktopLoading.set(false)))
      .subscribe({
        next: (release) => {
          this.desktopVersionName.set(release.versionName);
          this.desktopError.set(null);
        },
        error: () => {
          this.desktopVersionName.set(null);
        },
      });
  }

  private setupScrollNav(): void {
    fromEvent(window, 'scroll', { passive: true })
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe(() => {
        this.navScrolled.set(window.scrollY > 24);
      });
  }

  private setupRevealObserver(): void {
    // jsdom (unit tests) and some browsers lack IntersectionObserver.
    if (typeof IntersectionObserver === 'undefined') {
      return;
    }

    const root = this.host.nativeElement;
    const sections = Array.from(
      root.querySelectorAll('[data-landing-section]'),
    ) as HTMLElement[];
    const revealBlocks = Array.from(root.querySelectorAll('.landing-reveal')) as HTMLElement[];

    const sectionObserver = new IntersectionObserver(
      (entries) => {
        for (const entry of entries) {
          if (entry.isIntersecting) {
            this.activeSection.set(entry.target.id);
          }
        }
      },
      { rootMargin: '-40% 0px -50% 0px', threshold: 0 },
    );

    for (const section of sections) {
      sectionObserver.observe(section);
    }

    const revealObserver = new IntersectionObserver(
      (entries) => {
        for (const entry of entries) {
          if (entry.isIntersecting) {
            entry.target.classList.add('is-visible');
            revealObserver.unobserve(entry.target);
          }
        }
      },
      { rootMargin: '0px 0px -8% 0px', threshold: 0.08 },
    );

    for (const block of revealBlocks) {
      revealObserver.observe(block);
    }

    this.destroyRef.onDestroy(() => {
      sectionObserver.disconnect();
      revealObserver.disconnect();
    });
  }
}
