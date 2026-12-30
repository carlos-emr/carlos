// Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');

function percentile(values, p) {
  const sorted = values.toSorted((a, b) => a - b);
  return sorted[Math.ceil(sorted.length * p / 100) - 1];
}

function summarize({epochMs, elapsedMs, size, spacingMs, limit, rows, reverse, block}, samples) {
  const window = samples.filter(([at]) => at >= epochMs && at <= epochMs + elapsedMs);
  assert.ok(window.length >= 2 && samples[0][0] <= epochMs && samples.at(-1)[0] >= epochMs + elapsedMs,
    'Probe must span the entire trial');
  const first = window[0];
  const last = window.at(-1);
  const active = window.map(sample => sample[4]);
  const ok = rows.filter(row => row.outcome === 'ok');
  const result = {
    order: reverse ? 'reverse' : 'forward', block, size, spacingMs, limit,
    errors: rows.length - ok.length, elapsedMs, requestsPerSec: ok.length * 1000 / elapsedMs,
    lag95: percentile(rows.map(row => row.lag), 95),
    cpuSec: (last[1] - first[1]) / 1e9, collections: last[2] - first[2], gcMs: last[3] - first[3],
    meanActive: active.reduce((a, b) => a + b) / active.length,
    peakActive: Math.max(...active), peakWaiting: Math.max(...window.map(sample => sample[5])),
    sampleGapMs: Math.max(epochMs + elapsedMs - last[0],
      ...window.map(([time], i) => time - (i ? window[i - 1][0] : epochMs))),
  };
  for (const kind of ['first', 'next', 'all']) {
    const successes = ok.filter(row => row.kind === kind);
    result[kind + 'Ok'] = successes.length;
    for (const metric of ['wait', 'service', 'total']) {
      for (const p of [50, 95]) {
        result[kind + '_' + metric + p] = percentile(successes.map(row => row[metric]), p) ?? '';
      }
    }
  }
  return result;
}

if (require.main === module) {
  const lines = file => fs.readFileSync(file, 'utf8').trim().split('\n');
  const [header, ...probe] = lines(process.argv[3]);
  assert.equal(header, 'epochMs,cpuNs,collections,gcMs,active,waiting');
  const samples = probe.map(line => {
    const values = line.split(',');
    assert.ok(values.length === 6 && values.every(value => /^\d+$/.test(value)), 'Invalid probe row');
    return values.map(Number);
  });
  for (const [i, line] of lines(process.argv[2]).entries()) {
    const result = summarize(JSON.parse(line), samples);
    if (i === 0) console.log(Object.keys(result).join(','));
    console.log(Object.values(result).map(x => typeof x === 'number' ? Math.round(x * 100) / 100 : x).join(','));
  }
}
module.exports = {summarize};
