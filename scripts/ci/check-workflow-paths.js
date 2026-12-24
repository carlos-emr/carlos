// Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
'use strict';

const fs = require('node:fs');
const {execFileSync} = require('node:child_process');
const path = require('node:path');
const yaml = require('js-yaml');

const root = path.resolve(__dirname, '../..');
const workflows = path.join(root, '.github/workflows');
const tracked = new Set(execFileSync('git', ['ls-files', '-z'], {
  cwd: root, encoding: 'utf8', maxBuffer: 32 * 1024 * 1024,
}).split('\0'));
for (const filename of fs.readdirSync(workflows).filter(name => /\.ya?ml$/.test(name))) {
  const workflow = yaml.load(fs.readFileSync(path.join(workflows, filename), 'utf8'));
  for (const [event, options] of Object.entries(workflow.on || {})) {
    for (const pattern of options?.paths || []) {
      // GitHub also accepts exclusions and wildcard patterns for future files.
      if (pattern.startsWith('!') || /[*?+\[{}\\]/.test(pattern)) continue;
      if (!pattern || !tracked.has(pattern)) {
        console.error(`${filename} (${event}) references an untracked path: ${pattern}`);
        process.exitCode = 1;
      }
    }
  }
}
