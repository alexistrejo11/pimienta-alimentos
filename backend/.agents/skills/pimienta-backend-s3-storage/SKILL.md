---
name: pimienta-backend-s3-storage
description: >-
  Pimienta S3 object-key routing: every file the API writes (photos, evidence, receipts,
  documents, module resources) goes to app/{module}/... via shared.storage.ModuleStorageKeys,
  and reads go through the persisted key. Use when adding or changing any upload, download,
  presign, delete, or S3 key in backend/, or when touching POS APK release keys.
---

# Pimienta S3 storage routing

## Rule

Every object the API writes lives under **`{AWS_S3_APP_ROOT}/{module}/...`** (default `app/`).
Build keys **only** with `io.github.alexistrejo11.pimienta.shared.storage.ModuleStorageKeys`:

```java
storageKeys.key(STORAGE_MODULE, segment1, segment2, filename); // → app/{module}/seg1/seg2/file
```

- Inject `ModuleStorageKeys` (Spring bean, reads `aws.s3.app-root`). Do not add new `@Value` prefixes
  (`aws.s3.folder` / `aws.s3.sources-root` are retired), and do not concatenate `"app/"` by hand.
- `STORAGE_MODULE` is a private constant in the owning adapter/key helper. Use the **kebab-case module
  name** (`employees`, `operating-expenses`, `files`, `inventory`, `contracts`, `opportunities`…).
  Never put module-specific constants in `shared/`.
- Filenames: `StorageFileNaming.buildFilename(stem, originalName)` (collision-resistant) or a UUID.
- Blank/null segments are skipped, so an optional `entityId` can be passed directly.

## Current layout

| Module | Key |
|--------|-----|
| employees | `app/employees/photos/{stem}.{ext}` |
| employees (attendance) | `app/employees/attendance-evidence/{employeeId}_{kind}_{stem}.{ext}` |
| operating-expenses | `app/operating-expenses/{headquarterId}/{yyyy-MM}/{uuid}.jpg` |
| files (TEMPLATE/COMPANY/EXTRAS) | `app/files/{templates\|company\|extras}/{filename}` |
| files (RESOURCE) | `app/{module}/{entityId?}/{filename}` |

## Reads, presign, delete

- **Persist the full key** returned by the writer (`s3_key`, `photo_url`, `attachment_keys`…) and read,
  presign, or delete with that stored value. **Never rebuild a key** for an existing object: older rows
  point at legacy prefixes (`employees/…`, `app/employee-photos/…`, `mobile/sources/…`) and must keep
  working.
- Presign via `shared.storage.S3PresignService`; accept legacy URLs with `S3HttpUrlSupport.objectKeyFromUrlOrKey`.
- Moving objects in the bucket requires updating the persisted keys in the database accordingly.

## New upload checklist

1. Output port in `core/port/output` (e.g. `ThingDocumentStorage`); S3 adapter in the module's outbound
   `storage/` package.
2. Adapter injects `S3Client`, `ModuleStorageKeys`, `@Value("${aws.s3.bucket}")`.
3. Key = `storageKeys.key(STORAGE_MODULE, …)`; store the key on the aggregate / JPA column.
4. Responses expose a presigned URL, never the raw bucket URL.
5. Integration tests: stub the port (see `StubOperatingExpenseReceiptStorage`, `StubFileStoragePort`)
   and build expected keys with `new ModuleStorageKeys("app")`.

## Outside `app/` (not written by the API)

POS APK releases are published by `.github/workflows/pos-ci-cd.yml` under
**`mobile/releases/pos/android/`** (`{versionCode}/pimienta-pos-{versionName}.apk`, `latest.apk`,
`current.json`). The backend only reads them through `AWS_S3_POS_APK_KEY` /
`AWS_S3_POS_APK_MANIFEST_KEY`. Change the workflow `env` and these variables together.

POS Desktop Linux releases are published by `.github/workflows/pos-desktop-linux-ci-cd.yml`
under **`desktop/linux/`** (`{versionCode}/pimienta-pos-desktop-{versionName}-amd64.deb`,
`{versionCode}/pimienta-pos-desktop-{versionName}-linux-amd64.zip`, `latest.deb`,
`latest.zip`, `install.sh`, `current.json`). The backend reads them through
`AWS_S3_POS_DESKTOP_LINUX_KEY` / `AWS_S3_POS_DESKTOP_LINUX_INSTALLER_KEY` /
`AWS_S3_POS_DESKTOP_LINUX_MANIFEST_KEY`. In-app updates use the `.deb`; the public
home CTA uses the zip.
