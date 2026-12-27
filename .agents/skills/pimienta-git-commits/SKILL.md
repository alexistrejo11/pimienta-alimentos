---
name: pimienta-git-commits
description: >-
  Atomic conventional commits for the Pimienta Alimentos monorepo. Use when the
  user asks to commit, write a commit message, split changes into commits, or
  prepare a merge/cherry-pick/release onto main from version2, develop, or any
  non-main branch.
---

# Pimienta git commits

Follow this skill whenever creating git commits in this repo. Still obey the
user’s git safety rules (only commit when asked; no force push; no amending
unless their rules allow it).

## Branch rules

Detect the current branch with `git rev-parse --abbrev-ref HEAD`.

### Non-main (`version2`, `develop`, feature branches, etc.)

- Commit **only atomic** units of work (one concern per commit).
- Prefer several small commits over one mixed dump.
- Message format:

```text
type(scope): short description
```

- Subject: imperative, lowercase after the colon, **short** (aim ≤72 chars).
- No space between `type` and `(scope)` — use `feat(web):`, not `feat (web):`.
- Body: omit by default. Add a short body only when one atomic commit truly
  needs context (multi-step change, migration note, version bump details).
- Do **not** invent release `version X.Y.Z:` messages on these branches.

### `main`

- Do **not** land everyday `feat` / `fix` / `chore` work by committing directly
  on `main`.
- `main` receives **releases** from `version*` (e.g. `version2`) or `develop`
  after atomic commits have already landed there.
- To release `version*` or `develop` onto `main` as a single clean snapshot
  (exact file tree match, including deletions, without pulling atomic commits
  or risking squash/merge drift), use `git read-tree`:

```bash
git checkout main
git read-tree -u --reset <source-branch>   # e.g. version2 or develop
git diff --cached --stat                   # verify expected changes
git commit -m "version X.Y.Z: short release summary"
git diff main <source-branch> --stat       # must be empty
```

- Release-style subjects summarizing the batch:

```text
version X.Y.Z: short release summary
```

- Or merge subjects when syncing branches:

```text
merge version2 into main
merge main with short reason
```

- A release commit may summarize many prior atomic commits; keep the subject
  short and put detail in the body only if needed.

## Types

| Type | Use for |
|------|---------|
| `feat` | New user-facing capability or meaningful product change |
| `fix` | Bug fix |
| `chore` | Cleanup, polish, non-functional tweaks (UI copy, theme toggle, deps hygiene) |
| `refactor` | Restructure without changing behavior |
| `docs` | Documentation only |
| `test` | Tests only |
| `ci` | CI / pipelines |
| `style` | Formatting only (rare) |

Pick the type that matches the **intent** of that atomic commit, not the size
of the diff.

## Scopes (which project)

Scope = top-level area touched. Prefer these:

| Scope | Path / area |
|-------|-------------|
| `web` | `web/` |
| `backend` | `backend/` (prefer `backend`, not `back`) |
| `pos` | `pos/` |
| `docker` | Docker / compose / entrypoints |
| `ci` | GitHub Actions / CI config |
| `observability` | logging, metrics, Grafana/Alloy, actuator |

Rules:

- One area → one scope: `chore(web): …`
- Several areas in the **same** atomic change → comma-separated:
  `feat(web, backend): …` or `fix(pos, web, backend): …`
- Repo-root-only / cross-cutting with no clear app → omit scope:
  `chore: …` or `docs: …`
- Never invent scopes like `auth` or `login` for folder names; use the app
  (`web`) even if the files are under `pages/auth`.

## Atomic split guide

Before committing, inspect `git status` and `git diff`. If the working tree
mixes unrelated concerns, **split** into separate commits, for example:

1. `chore(web): clean up auth login and register pages`
2. `docs: add pimienta-git-commits skill`

Do not combine unrelated apps in one commit unless the change is inherently
cross-cutting (shared contract, coordinated migration).

## Message examples (from this repo’s style)

**Good**

```text
feat(web): Playwright E2E for remaining ERP, POS, auth, and mobile
fix(docker): strip CRLF from entrypoint scripts on Windows checkouts
feat(pos): send the device timezone on API calls
chore(web, backend): improve sale section filters
refactor(pos): split UI files and extract session coordinator
version 2.2.30: image processor to web and sanitize
```

**Avoid**

```text
feat (web): …          # space before (
feat(back): …          # use backend
update stuff           # missing type(scope)
feat(web): clean auth UI, add theme toggle, remove Contacte a TI, bump image opacity, rewrite footer, and adjust CSS tokens across login register and pending approval
# ↑ too long / multi-concern — split or shorten
```

## Commit workflow

When the user asks to commit:

1. Read this skill.
2. Run in parallel: `git status`, `git diff` (staged + unstaged), `git log -15 --oneline` (match tone).
3. Confirm branch:
   - If `main` and the user wants a normal feature commit → stop and propose
     committing on `version2` / `develop` (or a merge/release instead).
   - Otherwise proceed with atomic conventional commits.
4. Group files by atomic concern; stage only the files for the current commit.
5. Draft a short `type(scope): subject` (and optional body).
6. Commit with a HEREDOC (PowerShell-safe alternative is fine on Windows if
   HEREDOC is awkward — keep the same message text).
7. Run `git status` after and report what was committed.
8. Do **not** push unless the user asks.

## English subjects

Match existing history: commit subjects are **English**, even though UI copy is
Spanish.
