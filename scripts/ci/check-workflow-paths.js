// Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
'use strict';

const fs = require('node:fs');
const path = require('node:path');
const yaml = require('js-yaml');

const root = path.resolve(__dirname, '../..');
const workflows = path.join(root, '.github/workflows');
for (const filename of fs.readdirSync(workflows).filter(name => /\.ya?ml$/.test(name))) {
  const workflow = yaml.load(fs.readFileSync(path.join(workflows, filename), 'utf8'));
  for (const [event, options] of Object.entries(workflow.on || {})) {
    for (const pattern of options?.paths || []) {
      // GitHub also accepts exclusions and wildcard patterns for future files.
      if (pattern.startsWith('!') || /[*?+\[\\]/.test(pattern)) continue;
      if (!fs.statSync(path.join(root, pattern), {throwIfNoEntry: false})?.isFile()) {
        console.error(`${filename} (${event}) references missing file ${pattern}`);
        process.exitCode = 1;
      }
    }
  }
}
