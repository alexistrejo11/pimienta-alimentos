import { Component, inject, signal } from '@angular/core';
import {
  AbstractControl,
  FormBuilder,
  ReactiveFormsModule,
  ValidationErrors,
  Validators,
} from '@angular/forms';
import { RouterLink } from '@angular/router';
import { finalize } from 'rxjs';

import { AuthService } from '../../../core/auth/auth.service';
import { authUserMessage } from '../../../core/auth/auth-user-message';
import {
  fieldMessage,
  parseApiError,
  type ParsedApiError,
} from '../../../core/http/parse-api-error';
import type { RegisterRequest, RegisterResponse } from '../../../core/model/account/auth.dto';
import type { Gender } from '../../../core/model/account/enums';
import { accountStatusLabel, genderLabel } from '../../../core/i18n/enum-labels';
import { ThemeToggleComponent } from '../../../shared/ui/theme-toggle/theme-toggle';
import { BRAND_LOGO_URL, LANDING_COVER_IMAGE } from '../../home/brand';

function passwordsMatch(control: AbstractControl): ValidationErrors | null {
  const parent = control.parent;
  if (!parent) {
    return null;
  }
  const password = parent.get('password')?.value;
  const confirm = control.value;
  if (confirm === '' || password === confirm) {
    return null;
  }
  return { mismatch: true };
}

@Component({
  selector: 'app-register',
  imports: [ReactiveFormsModule, RouterLink, ThemeToggleComponent],
  templateUrl: './register.html',
})
export class Register {
  private readonly fb = inject(FormBuilder);
  private readonly auth = inject(AuthService);

  readonly logoUrl = BRAND_LOGO_URL;
  readonly coverImageUrl = LANDING_COVER_IMAGE;

  /** Options for {@link RegisterRequest.gender}; labels are UI-only. */
  readonly genderOptions: { value: Gender; label: string }[] = (
    ['MALE', 'FEMALE', 'OTHER'] as Gender[]
  ).map((value) => ({ value, label: genderLabel(value) }));

  readonly passwordVisible = signal(false);
  readonly submitting = signal(false);
  /** Set when the API returns an error (parsed {@link ParsedApiError} for template + logging). */
  readonly apiError = signal<ParsedApiError | null>(null);
  readonly apiErrorMessage = signal<string | null>(null);
  /** Set on successful registration (no session; user must wait for approval, then use login). */
  readonly registerSuccess = signal<RegisterResponse | null>(null);

  /**
   * Client-side constraints aligned with backend {@code RegisterRequest} / Bean Validation where possible.
   */
  readonly form = this.fb.nonNullable.group({
    firstName: ['', [Validators.required, Validators.maxLength(120)]],
    lastName: ['', [Validators.required, Validators.maxLength(120)]],
    gender: ['', [Validators.required]],
    email: ['', [Validators.required, Validators.email]],
    phone: [
      '',
      [
        Validators.required,
        Validators.pattern(/^[+]?[0-9\s().-]{8,31}$/),
        Validators.maxLength(32),
      ],
    ],
    password: ['', [Validators.required, Validators.minLength(8), Validators.maxLength(32)]],
    confirmPassword: ['', [Validators.required, passwordsMatch]],
  });

  constructor() {
    this.form.controls.password.valueChanges.subscribe(() => {
      this.form.controls.confirmPassword.updateValueAndValidity({ emitEvent: false });
    });
  }

  togglePasswordVisible(): void {
    this.passwordVisible.update((v) => !v);
  }

  submit(): void {
    this.apiError.set(null);
    this.apiErrorMessage.set(null);
    this.registerSuccess.set(null);
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const request: RegisterRequest = {
      firstName: v.firstName.trim(),
      lastName: v.lastName.trim(),
      gender: v.gender as Gender,
      email: v.email.trim().toLowerCase(),
      phone: v.phone.trim(),
      password: v.password,
    };

    this.submitting.set(true);

    // HttpClient returns an Observable: subscribe starts the request; finalize runs on success OR error.
    this.auth
      .register(request)
      .pipe(
        finalize(() => {
          this.submitting.set(false);
        }),
      )
      .subscribe({
        next: (body) => {
          this.registerSuccess.set(body);
          this.form.reset();
          this.passwordVisible.set(false);
        },
        error: (err: unknown) => {
          const parsed = parseApiError(err);
          if (parsed.traceId) {
            console.warn('[auth/register]', parsed.errorCode, parsed.traceId);
          }
          this.apiError.set(parsed);
          this.apiErrorMessage.set(authUserMessage(parsed, 'register'));
        },
      });
  }

  /** Vuelve al formulario para registrar otra cuenta. */
  clearSuccess(): void {
    this.registerSuccess.set(null);
  }

  readonly accountStatusLabel = accountStatusLabel;

  /** Validation message from the last API response for a specific field (e.g. `email`). */
  apiFieldMessage(field: string): string | undefined {
    const p = this.apiError();
    if (!p) {
      return undefined;
    }
    return fieldMessage(p, field);
  }
}
