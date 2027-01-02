#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/*
 * Appends the Flyway migrations a release tag ships to scripts/flyway-released-migrations.txt.
 *
 *   node scripts/flyway-record-release.js 2026.08.0-alpha20
 *   node scripts/flyway-record-release.js --check 2026.08.0-alpha20
 *
 * --check compares every tagged migration with the ledger without writing it. Earlier
 * tags can own a path. Only the path and normalized content must match.
 *
 * Run it once per published tag, on the tag's own line and on every newer line (develop at its next
 * forward merge). It refuses a tag that is not in the current branch's history, and only adds
 * migrations not already listed; running it twice changes nothing.
 */
const { execFileSync } = require('node:child_process');
const fs = require('node:fs');
const path = require('node:path');
const { contentHash, readLedger, versionOf } = require('./lib/flyway-ledger');

const LEDGER = path.join(__dirname, 'flyway-released-migrations.txt');
const PREFIXES = ['database/mysql/migration/', 'src/main/java/db/migration/'];

function git(args, options = {}) {
  return execFileSync('git', args, { cwd: path.join(__dirname, '..'), maxBuffer: 1 << 28, ...options });
}

function main(args) {
  const check = args[0] === '--check';
  const [tag, ...extra] = check ? args.slice(1) : args;
  if (!tag || tag.startsWith('-') || extra.length || /[\s#]/.test(tag)) {
    throw new Error('usage: node scripts/flyway-record-release.js [--check] <tag>');
  }
  const ref = `refs/tags/${tag}`;
  git(['check-ref-format', ref]);
  const commit = git(['rev-parse', '--verify', `${ref}^{commit}`]).toString().trim();
  try {
    git(['merge-base', '--is-ancestor', commit, 'HEAD']);
  } catch {
    // A newer line's tag recorded on an older branch would fail there as "missing" for good.
    throw new Error(`${tag} is not in this branch's history; record it on its own line and on newer lines only`);
  }
  const listed = new Map();
  for (const [release, file, hash] of readLedger(LEDGER)) {
    if (release === 'floor') continue;
    if (listed.has(file) && listed.get(file) !== hash) {
      throw new Error(`${file} has conflicting checksums in the ledger`);
    }
    listed.set(file, hash);
  }
  const added = [];
  const errors = [];
  let count = 0;
  for (const line of git(['ls-tree', '-rz', commit, '--', ...PREFIXES]).toString().split('\0')) {
    if (!line) continue;
    const separator = line.indexOf('\t');
    const meta = line.slice(0, separator);
    const full = line.slice(separator + 1);
    const file = full.slice(PREFIXES.find(prefix => full.startsWith(prefix)).length);
    if (!/^(common|on|bc)\//.test(file) || !versionOf(file)) continue;
    if (/[\s#]/.test(file)) throw new Error(`Cannot represent migration path in ledger: ${file}`);
    count++;
    if (!check && listed.has(file)) continue;
    const hash = contentHash(git(['cat-file', 'blob', meta.split(' ')[2]]));
    if (!check) added.push(`${tag} ${file} ${hash}`);
    else if (!listed.has(file)) errors.push(`${file} is missing from the ledger`);
    else if (listed.get(file) !== hash) errors.push(`${file} differs from the recorded checksum`);
  }
  if (check) {
    if (!count) errors.push('no Flyway migrations found in tag');
    if (errors.length) throw new Error(`${tag}: ${errors.join('\n')}`);
    console.log(`${tag}: ${count} migration(s) verified`);
    return;
  }
  if (added.length) fs.appendFileSync(LEDGER, added.join('\n') + '\n');
  console.log(`${tag}: ${added.length} migration(s) added`);
}

main(process.argv.slice(2));
