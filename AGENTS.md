# Pimienta Alimentos

Operations software for **Pimienta Alimentos** (food company): public site, staff workspace, REST API, and a school-cafeteria POS in early development. The former CRM module has been retired; convocatorias live in `module.opportunity` (see [`opportunity-plan.md`](opportunity-plan.md)).

## Apps

| App | Role |
|-----|------|
| [backend/AGENTS.md](backend/AGENTS.md) | Spring Boot API (`/api/v1`) |
| [web/AGENTS.md](web/AGENTS.md) | Angular 21 marketing site + authenticated workspace |
| [mobile/pos/AGENTS.md](mobile/pos/AGENTS.md) | Android Compose POS (scaffold) |

Work in the app folder that owns the change. Read that app’s `AGENTS.md` before coding.

## Skills

App skills live **per app**:

- [backend/.agents/skills/](backend/.agents/skills/)
- [web/.agents/skills/](web/.agents/skills/)
- [mobile/pos/.agents/skills/](mobile/pos/.agents/skills/)

Repo-wide:

- [`.agents/skills/pimienta-git-commits/SKILL.md`](.agents/skills/pimienta-git-commits/SKILL.md) — atomic conventional commits; use whenever committing (or preparing merges/releases onto `main`)

Open a skill when the task matches it (OpenAPI, domain model, UI tokens, Angular conventions, git commits). For **backend/** work, always start with `backend/.agents/skills/pimienta-backend-conventions/SKILL.md` (see `backend/AGENTS.md`). Backend POS specs live under `backend/docs/v2/pos_integration/`.
