// Writes dist/frontend/browser/runtime-config.js after `ng build`.
//
// The browser reads window.__PIMIENTA_CONFIG__ from /runtime-config.js
// (see src/index.html and src/app/core/config/api.config.ts). With static
// output there is no Express server to serve it, so it is generated here.
//
// - API_BASE_URL set: writes the file.
// - API_BASE_URL missing on Amplify (AWS_BRANCH is set by Amplify builds):
//   fails the build so we never ship a bundle pointing at localhost.
// - API_BASE_URL missing elsewhere (local builds, GitHub Actions tests):
//   warns and skips.

import { writeFileSync, existsSync } from 'node:fs';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

const webDir = join(dirname(fileURLToPath(import.meta.url)), '..');
const browserDir = join(webDir, 'dist', 'frontend', 'browser');
const outFile = join(browserDir, 'runtime-config.js');

const apiBaseUrl = (process.env.API_BASE_URL ?? '').trim();
const release = (process.env.WEB_RELEASE ?? '').trim() || '2.3.0';

if (!existsSync(browserDir)) {
  console.error(`write-runtime-config: missing build output at ${browserDir}. Run "ng build" first.`);
  process.exit(1);
}

if (!apiBaseUrl) {
  if (process.env.AWS_BRANCH) {
    console.error('write-runtime-config: API_BASE_URL is required in Amplify builds.');
    process.exit(1);
  }
  console.warn('write-runtime-config: API_BASE_URL not set; runtime-config.js was not generated.');
  process.exit(0);
}

const content = `window.__PIMIENTA_CONFIG__=${JSON.stringify({ apiBaseUrl, release })};\n`;
writeFileSync(outFile, content, 'utf8');
console.log(`write-runtime-config: wrote ${outFile}`);
