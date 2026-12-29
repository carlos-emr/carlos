// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// The #7277 replay depends on specific editions. See docs/billing/README.md.
'use strict';

const { execFileSync } = require('node:child_process');
const { createHash } = require('node:crypto');
const { readFileSync } = require('node:fs');
const { resolve } = require('node:path');

function pages(name, sha256) {
  const dir = process.env.OHIP_REFERENCE_DIR;
  if (!dir) {
    throw new Error('Set OHIP_REFERENCE_DIR to the folder containing the historical PDFs listed in docs/billing/README.md');
  }
  const file = resolve(dir, name);
  if (createHash('sha256').update(readFileSync(file)).digest('hex') !== sha256) {
    throw new Error(`Unexpected SHA-256 for ${name}. Check the edition in docs/billing/README.md`);
  }
  return execFileSync('pdftotext', ['-layout', file, '-'], { encoding: 'utf8', timeout: 30000 }).split('\f');
}

exports.manual = () => pages('moh-tech-spec-health-care-systems-manual-en-2023-06-12.pdf',
  '549033700d20e3a5c083d5652fc4fe87580371bac8646f8617d9a355bb73f8a7');
exports.diagnosticCodes = () => pages('diagnostic_codes.pdf',
  'f59c6f03e10f4684d8a2c259c6d126488e426183843e01aac6017bbbca1e7e59');
