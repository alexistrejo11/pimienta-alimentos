---
name: pimienta-frontend-ui
description: >-
  Visual UI rules for the Pimienta Alimentos Angular app: Tailwind v4 theme tokens,
  typography (Manrope / Work Sans / Fraunces), Material Symbols, the public
  editorial design system (espresso hero, mono SVG logo, real photography,
  shared public shell / page header / legal layout), workspace and auth
  patterns, and Spanish readable UI copy (labels, messages, enums via
  enum-labels.ts). Apply when styling or building pages, components, or
  templates in web/src, especially public routes outside app/.
---

# Pimienta frontend — visual UI conventions

Stack: **Angular** (standalone), **Tailwind CSS v4** (`@import 'tailwindcss'`), fonts and icons loaded from `src/index.html`; component-level CSS only when a pattern is repeated.

Source of truth for tokens is **`src/styles.css`**. Do not invent brand colors. If a token is missing, add it to `@theme` / `html.dark` first, then use it.

## Design tokens (`src/styles.css`)

### Light (`@theme`)

| Token | Hex | Role |
|-------|-----|------|
| `--color-primary` | `#af101a` | Brand red. Primary CTAs only. |
| `--color-primary-container` | `#e57373` | Hover / softer red fill. |
| `--color-on-primary` | `#ffffff` | Text/icons on primary. |
| `--color-accent` | `#80c030` | Secondary highlight ( Distintivo H, active nav underline, trust). **Not** primary CTAs. |
| `--color-accent-container` | `#d4edaa` | Accent wash. |
| `--color-on-accent` | `#1a2e0a` | Text on accent fills. |
| `--color-background` | `#f7f6f4` | Page canvas. |
| `--color-surface` | `#f3f2ef` | Main content surface. |
| `--color-surface-container-lowest` | `#ffffff` | Highest lift / innermost panel. |
| `--color-surface-container-low` | `#f0efec` | |
| `--color-surface-container` | `#ebe9e5` | Inputs, recessed wells. |
| `--color-surface-container-high` | `#e4e2dd` | |
| `--color-surface-container-highest` | `#dbd8d2` | |
| `--color-on-background` / `--color-on-surface` | `#1a1c1c` | Body text. |
| `--color-on-surface-variant` | `#5f6367` | Muted / secondary text. |
| `--color-outline-variant` | `#8e918f` | Ghost borders only (low opacity). |
| `--color-secondary` | `#6f7478` | Neutral secondary. |
| `--color-error` | `#ba1a1a` | Errors. |
| `--color-success` | `#2e7d32` | Success states (alerts, badges, check-in actions). Not brand accent. |
| `--color-warning` | `#b45309` | Warning states. |
| `--color-primary-fixed` | `#ffdad6` | Tinted red wash. |
| `--color-on-primary-fixed` | `#410003` | Text on primary-fixed. |
| `--color-espresso` | `#181815` | Dark editorial band (public hero, filosofía, footer). Same in both themes. |
| `--color-espresso-elevated` | `#24231f` | Pills / ghost buttons on espresso. |
| `--color-on-espresso` | `#faf8f4` | Text and logo on espresso. |
| `--color-on-espresso-muted` | `#d6d3cd` | Secondary text on espresso. |

Prefer **`text-[var(--color-…)]`**, **`bg-[var(--color-…)]`**, or Tailwind aliases generated from `@theme` (`bg-primary`, `text-on-surface`).

### Dark (`html.dark`)

Theme is toggled at runtime via `ThemeService` (`localStorage` key `pimienta-theme`). On first visit, `prefers-color-scheme` applies; an inline script in `index.html` sets `html.dark` before paint to avoid flash.

`html.dark` remaps **surfaces and text only**. Brand red and accent stay the same.

| Token | Dark hex |
|-------|----------|
| `--color-background` / `--color-surface-container-lowest` | `#0c0a09` |
| `--color-surface` / `--color-surface-container-low` | `#1c1917` |
| `--color-surface-container` | `#292524` |
| `--color-surface-container-high` | `#44403c` |
| `--color-surface-container-highest` | `#57534e` |
| `--color-on-background` / `--color-on-surface` | `#fafaf9` |
| `--color-on-surface-variant` | `#a8a29e` |
| `--color-outline-variant` | `#78716c` |
| `--color-secondary` | `#a8a29e` |

## Typography

- **Headlines / titles:** `font-headline` (**Manrope** 400/600/700/800). `h1`–`h4` and strong page titles.
- **Body / UI:** **Work Sans** 300/400/500/600 via `body` / `font-body`.
- **Public display:** `font-display` (**Fraunces** 500–700, italic 500/600) only for marketing headings on public routes (home, legal, calidad). Never in `app/` workspace or auth.
- Muted copy: `--color-on-surface-variant`. Do not introduce a fourth typeface.
- **Workspace scale (`app/`):** page title `font-headline text-2xl font-extrabold tracking-tight` (use `app-page-header` when possible); section `text-lg font-bold`; body `text-sm`; captions `text-xs`; micro text `text-2xs` (11px, `@theme --text-2xs`). Never `text-[10px]` / `text-[11px]`.
- Uppercase metadata / KPI labels: `.ui-eyebrow` only. Tables get `tabular-nums` globally; use `font-mono` only for codes (folio, SKU).

## Logo

- `public/brand/logo-mono.svg` is a single-color trace of `logo.png`. Render it with `<app-brand-logo class="h-10 text-…" />` (`shared/ui/brand-logo/`); it paints with `currentColor`, so white on espresso and black / white with the theme elsewhere.
- Workspace chrome (sidebar `h-11`, mobile header `h-9`, hub `h-12`) uses `app-brand-logo` in `text-on-surface`, without repeating the name as text.
- `logo.png` (color) remains for auth and the touch icon.

## Icons

- **Material Symbols Outlined** only (`index.html`).
- Default: **`material-symbols-outlined`**. Filled: **`material-symbols-outlined--filled`**.
- Google's icon CSS is unlayered and sets `display: inline-block`, so it beats Tailwind utilities like `hidden` on the icon itself. To hide an icon responsively, wrap it: `<span class="hidden sm:inline-flex" aria-hidden="true"><span class="material-symbols-outlined">…</span></span>`.

## Public design system (norm for every route outside `app/`)

Public pages (home, `/calidad-higienica`, `/aviso-privacidad`, `/terminos-servicio`, and any new marketing route) must look editorial and designed, not templated. The reference implementation is `pages/home/home/` plus `shared/public/`. Mirror it; do not reinvent.

### Rhythm

- Alternate **espresso** bands (`bg-espresso text-on-espresso`: hero, filosofía, CTA bands, footer) with light sections (`.landing-section` / `.landing-section--alt` = background ↔ surface). Espresso is identical in light and dark theme.
- Each section opens with an **eyebrow** (`.landing-eyebrow`: Manrope 700, uppercase, tracked, primary red) and a **display title** (`.landing-title` = Fraunces, `clamp()` size, `text-wrap: balance`). One italic word in the title may carry emphasis (`<em class="italic text-primary-container">`), used sparingly (hero only by default).
- Generous vertical padding (`py-24 md:py-28`), content in `mx-auto max-w-[80rem] px-6 md:px-8`.

### Hero (home)

- **Full viewport, always:** `relative isolate flex min-h-svh supports-[height:100dvh]:min-h-dvh flex-col overflow-hidden bg-espresso`. Never a fixed `vh` percentage. It must fit exactly one screen at 1440×900 **and** 390×844; verify both by measuring `#inicio` height vs `innerHeight`.
- Full-bleed real photo (`object-cover`) under gradient scrims (espresso → transparent, left and bottom) so white text keeps contrast. Slow zoom on the image (`.landing-hero__image`).
- Content order: **mono logo** (`app-brand-logo`, white, `h-16 md:h-24`; the logo stays in the hero) → eyebrow pill (espresso-elevated, accent icon) → Fraunces h1 → lead (`text-on-espresso-muted`) → CTAs → stats row at the bottom (content block is `flex-1 justify-center`; stats get a `border-on-espresso/15` hairline and Fraunces values).
- Staggered entrance via `.landing-hero__content > *` (`landing-rise`, 0.1s steps).
- Mobile: tighten spacing with `md:` steps rather than shrinking desktop; both CTAs on one row (drop decorative icons below `sm`).

### Navigation

- Home nav is fixed; transparent with on-espresso text over the hero (`.landing-nav--overlay` + `.on-espresso-chrome`, bound to `navOverlay()`), solid blurred surface once scrolled or with the mobile menu open (`.landing-nav`).
- Active link: primary text + accent underline. Nav CTA is a rounded-full primary pill ("Cotizar servicio" / "Contacto").
- Secondary public pages use `PublicShellComponent` (sticky header, logo, section links back to `/` with `fragment`, theme toggle, contact pill) and `PublicFooterComponent`.

### Buttons on public pages

- Primary: `rounded-full bg-primary text-on-primary font-headline font-bold`, hover `primary-container` + slight lift. One primary per block.
- Ghost on espresso: `rounded-full border border-on-espresso/30 bg-espresso-elevated/60 text-on-espresso backdrop-blur-sm`, hover `bg-espresso-elevated`.
- Neutral strong: `.landing-button-dark` (inverts with theme, hovers to primary).

### Cards, chips, forms

- `.landing-card` (lowest surface, 20% ghost border, very soft shadow) for pillars, offers, practices. Bento/asymmetric grids over uniform card grids.
- `.landing-chip` for sector / tag pills with an icon.
- Forms: `.landing-label` + `.landing-input` (`--error`, `--textarea`).
- Client logos: `.landing-client` light tile in both themes, logo grayscale + multiply, color on hover.

### Secondary public pages

- Header: `<app-public-page-header section eyebrow title lead? updated? image? />` (espresso band, breadcrumb, Fraunces h1, optional photo with gradient).
- Legal text: define content as data (`LegalSection { id, title, paragraphs?, bullets? }`) in the page `.ts` and render with `<app-legal-document [path] [sections] />` (sticky numbered TOC, `scroll-mt-28` anchors, contact CTA). No hand-written legal markup.
- Close long pages with an espresso CTA band linking to `/#contacto`.
- Fragment links: `routerLink="/" [fragment]="'servicios'"` (anchor scrolling is enabled in the router).

### Motion

- Scroll reveal: `.landing-reveal` → `.is-visible` (opacity + 1rem rise). Hover lifts ≤ 2px.
- Always honor `prefers-reduced-motion` (disable zoom, rise, and reveal).

### Photography

- Real food / kitchen / service photos only. **No AI-looking or artificial renders** on the public site (internal Lumion-style proposal renders are not stock imagery). `marcos.png` (founder) stays as is.
- Store in `public/landing/` as **WebP**, ~2000px on the long edge, descriptive kebab-case names by section (`hero-mesa.webp`, `empresa-cocina.webp`, `servicios-buffet.webp`). No pixelated or upscaled PNGs.
- Image paths live in `landing-content.ts`, not hard-coded across templates. Always set meaningful Spanish `alt`, `loading="lazy"` below the fold, `fetchpriority="high"` on the hero.
- Dark, warm, moody shots for espresso bands; brighter shots for light sections.

### Content

- Home copy and data live in `pages/home/home/landing-content.ts` (hero, stats, pillars, sectors, offers…). Templates iterate; they don't hold copy.
- Component CSS budget: `anyComponentStyle` warns at 6kB. Move shared rules to `styles.css` before exceeding it.

## Layout and spacing

- Full-height shells: `min-h-screen`, flex column, `max-w-*` + `px-6` / `px-8`.
- Auth: centered column `max-w-[440px]`–`max-w-[480px]`, `gap-8`, padding `p-8` / `md:p-12`.
- **No-line rule:** section with **surface-tier shifts**, not 1px solid borders. Ghost border (`outline-variant` at ~30% opacity) only when a control needs an accessible edge.

## Component patterns

- **Primary CTA:** `bg-primary` / `bg-[var(--color-primary)]`, `text-on-primary`, `rounded-lg` or `rounded-xl`, `font-bold`. Hover to `primary-container`.
- **Secondary / outline:** light/dark surface fill, ghost border. Not a second red button.
- Public routes follow **Public design system** above (rounded-full pills, espresso bands, Fraunces); workspace and auth keep `rounded-lg`/`rounded-xl` and Manrope.
- **Inputs:** `rounded-lg`, fill `surface-container` (auth uses `.auth-field`). Focus ring `color-mix` with primary at ~20%. No heavy chrome borders.
- **Auth chrome:** `.auth-shell`, `.auth-card` (frosted **surface**, not opaque white cards on dark).
- **Workspace:** sidebar + main on `--color-surface` / `text-on-surface`.

## Theme toggle

- Component: `shared/ui/theme-toggle/` (sun/moon icon, calls `ThemeService`).
- Landing: nav in `pages/home/home/home.html`.
- Workspace: footer in `shared/workspace/workspace-footer/`.

## Shared UI utilities (`styles.css` `@layer components`)

- `.ui-panel` — elevated card/panel (replaces `bg-white dark:bg-stone-950` pairs).
- `.ui-panel-muted` — recessed table header / secondary surface.
- `.ui-chrome` — sidebar/footer chrome.
- `.ui-badge-success` / `-warning` / `-danger` / `-info` / `-neutral` — status pills.
- **Buttons:** `.ui-btn` + one of `.ui-btn-primary` / `-secondary` / `-ghost` / `-danger` / `-success`; add `.ui-btn-sm` in dense rows. Templates only add layout (`w-full`, `mt-3`, `gap-1`, `shrink-0`). One primary per view block.
- **Forms:** `<label class="ui-field"><span class="ui-label">Nombre</span><input class="ui-input w-full" /></label>`. Standalone label: `.ui-label`. Compact control (chrome bar, inline time inputs): `ui-input min-h-9`.
- **Tables:** `<thead class="ui-table-head text-left">` (uppercase 12px muted headers); cells keep `px-4 py-3`.
- **Alerts / status text:** `.ui-alert-danger` / `-success` / `-warning` (add padding + `text-sm`), `.ui-text-danger` / `-success` / `-warning`. They mix with `on-surface`, so they read in both themes with no `dark:` pair.
- **Tabs:** `.ui-tabs` container, `.ui-tab` + `[class.ui-tab--active]`.
- **Sidebar active link:** `routerLinkActive="ui-nav-active"` (tinted fill + 3px inset bar).

Prefer these over Tailwind `stone-*`, raw `red-*` / `green-*` / `amber-*`, `bg-white`, or `dark:` duplication. Workspace templates should have **zero** `dark:` variants; if one seems needed, a token or `ui-*` class is missing. Write tokens as Tailwind aliases (`bg-primary`, `text-error`), not `bg-[var(--color-primary)]`.

## Spanish UI copy (mandatory)

User-facing text is **Spanish and readable**. That includes:

- Field labels, buttons, placeholders, empty/error/loading states
- Table headers and status chips
- **Enum / status / role values** shown in the UI

Wire values stay English (`ACTIVE`, `MANAGER`, `FINISHED_GOOD`). Never bind raw enum codes into templates.

Use `src/app/core/i18n/enum-labels.ts` (`roleLabel`, `itemStatusLabel`, `itemCategoryLabel`, `inventoryStatusLabel`, `stockPolicyLabel`, …). When introducing a new enum in the UI, extend that file in the same change.

## What to avoid

- `stone-*`, `bg-white` + `dark:bg-stone-*` in workspace templates — use semantic tokens or `.ui-*` classes.
- Ad-hoc hex for core UI (purple/teal Material defaults, “AI dashboard” palettes, neon gradients).
- Generic **elevated card grids**: stacked `shadow-lg` cards, thick borders, and decorative Material cards as the default layout. Depth comes from **surface tiers** and spacing.
- Mixing icon families.
- Pasting full HTML documents or CDN Tailwind into component templates.
- Inline `<style>` when the rule belongs in `styles.css` or the component `.css`.

Auth and marketing may use a single contained panel (`.auth-card`, philosophy blocks). That is not a license to wrap every list row in a card.

## File touchpoints

| Area | Location |
|------|----------|
| Global theme | `src/styles.css` (`@theme` + `html.dark` + `.ui-*`) |
| Theme init script | `src/index.html` |
| Enum Spanish labels | `src/app/core/i18n/enum-labels.ts` |
| Theme service | `src/app/core/theme/theme.service.ts` |
| Landing layout | `src/app/pages/home/home/home.css` |
| Landing copy / images / stats | `src/app/pages/home/home/landing-content.ts` |
| Public chrome (shell, footer, page header, legal layout) | `src/app/shared/public/` |
| Mono logo | `public/brand/logo-mono.svg` + `src/app/shared/ui/brand-logo/` |
| Public photography | `public/landing/*.webp` |
| Page-specific | `*.html` + optional `*.css` |

When adding large new UI surfaces, **mirror existing files** (`pages/auth/login`, `pages/home/home`, workspace pages) before inventing new patterns.
