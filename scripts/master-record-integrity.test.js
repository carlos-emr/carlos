// Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
'use strict';

const assert = require('node:assert/strict');
const test = require('node:test');
const { checkView, synchronize } = require('./sync-master-record-integrity');

test('Master Record links pin the SHA-384 of every static script, including shared fragments and logout', () => {
  assert.deepEqual(synchronize(), [], 'Run node scripts/sync-master-record-integrity.js --write');
});

test('Master Record views reject executable markup, unknown scripts and stale integrity values', () => {
  for (const markup of ['<script>start()</script>', '<button onclick="save()">',
    '<form onsubmit="return check()">', '<a href="javascript:popup()">', '<script src="missing.js"></script>']) {
    assert.throws(() => checkView('sample', markup));
  }
  const link = '<script src="js/demographic/record-actions.js" integrity="sha384-stale"></script>';
  assert.throws(() => checkView('sample', link.replace('</script>', '')), /unclosed/);
  assert.throws(() => checkView('sample', link.replace('</script>', 'start()</script>')), /inline/);
  assert.throws(() => checkView('sample', link.replace('</script>', '</script other>')), /unclosed/);
  assert.throws(() => checkView('sample', '<script src="<%='), /incomplete/);
  const fixed = checkView('sample', link);
  assert.match(fixed, /integrity="sha384-[A-Za-z0-9+/]{64}"/);
  assert.equal(checkView('sample', fixed), fixed);
});
