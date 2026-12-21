// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// #7277. Identical operator actions on the two isolated Ontario demos.
'use strict';
const jobs = [];
const invoice = (name, lines, extra = {}) => jobs.push({ name, lines, ...extra });
const hospital = (name, days, lines, extra = {}) => jobs.push({ name, days, lines, ...extra });
const single = [['X731A', 1]],
  mixed = [
    ['X731A', 2],
    ['X732A', 3],
  ],
  change = [['X729A', 2]];
const dx = ['250', '401', '493'];
const ref = { ref: '234567', manual: true, dx, sli: 'OTN' };

// Test the shipped catalogues, then remove that variable using matching dated fees.
invoice('office-native', [['A007A', 1]]);
invoice('office-native-consult', [['A005A', 1]], ref);
invoice(
  'office-native-combined',
  [
    ['A007A', 1],
    ['G700A', 1],
  ],
  { dx }
);
invoice('office-one', single);
invoice('office-multiple-units', [['X731A', 3]], { dx });
invoice('office-two-lines', mixed, { dx });
invoice('office-lines-reversed', [...mixed].reverse(), { dx });
invoice('office-three-lines', [...mixed, ['X729A', 1]], ref);
invoice('office-repeat-code', [
  ['X731A', 1],
  ['X731A', 2],
]);
invoice('office-wcb', mixed, { ...ref, wcb: true, sli: 'HED' });
invoice('office-manual-review', single, ref);
invoice('office-edit-units', single, { ...ref, edit: 2 });
invoice('office-edit-checked', single, { ...ref, edit: 2, checked: true });
invoice('office-edit-multiple', mixed, { ...ref, edit: 3 });
invoice('office-edit-wcb', single, { ...ref, edit: 2, wcb: true, sli: 'HED' });
invoice('office-back-no-save', mixed, { ...ref, cancel: true });
invoice('office-missing-dx', [['A007A', 1]], { dx: [], cancel: true });
invoice('office-zero-units', [['X731A', 0]]);
invoice('office-cents', [
  ['X733A', 3],
  ['X732A', 2],
]);
invoice('office-unknown', [['X734A', 1]]);
invoice('office-unknown-and-valid', [...single, ['X734A', 1]]);
hospital('hospital-native', [2], [['A007A', 1]]);
hospital('hospital-one', [2], single);
hospital('hospital-two-lines', [2], mixed);
hospital('hospital-same-rate', [2, 5], change);
hospital('hospital-after-rate', [9, 12], change);
hospital('hospital-cross-rate', [2, 8], change);
hospital('hospital-reverse-rate', [8, 2], change);
hospital('hospital-boundary', [6, 7], change);
hospital('hospital-reverse-boundary', [7, 6], change);
hospital('hospital-three-dates', [8, 2, 7], change);
hospital('hospital-two-codes', [2, 8], [...change, ...single], { ref: '234567' });
hospital('hospital-reverse-codes', [8, 2], [...single, ...change], { ref: '234567' });
hospital('hospital-new-code', [7, 10], [['X730A', 2]]);
hospital('hospital-missing-first', [4, 10], [['X730A', 2]]);
hospital('hospital-missing-last', [10, 4], [['X730A', 2]]);
hospital('hospital-partial', [10, 4], [...single, ['X730A', 2]]);
hospital('hospital-partial-reverse', [4, 10], [['X730A', 2], ...single]);
hospital('hospital-back-change-units', [2, 8], change, { edit: 3 });
hospital('hospital-back-reopen', [2, 8], change, { edit: 2, reopen: true });
hospital('hospital-back-no-save', [2, 8], change, { cancel: true });
hospital(
  'hospital-cents',
  [2, 8],
  [
    ['X733A', 3],
    ['X732A', 2],
  ]
);
// Percentage controls put the premium between and after fixed fees.
const p10 = ['X735A', 1],
  p20 = ['X736A', 1];
hospital('premium-one', [2], [...single, p10]);
hospital('premium-two', [2], [...single, p10, p20]);
hospital('premium-reversed', [2], [...single, p20, p10]);
hospital('premium-two-dates', [2, 5], [...single, p10, p20]);
hospital('premium-cross-rate', [2, 8], [...change, p10, p20]);
hospital('premium-reverse-rate', [8, 2], [...change, p10, p20]);
hospital('premium-between', [2], [mixed[0], p10, mixed[1]]);
hospital('premium-all', [2], [mixed[0], p10, mixed[1]], { all: true });
hospital('premium-unit-count', [2], [...single, ['X735A', 2]]);
hospital('premium-round-half', [2], [['X733A', 1], p10]);
hospital('premium-after-boundary', [7, 10], [['X730A', 1], p10, p20]);
hospital('hospital-zero-units', [2, 8], [['X731A', 0]]);
hospital('hospital-second-zero', [2, 8], [...single, ['X732A', 0]]);

// Follow the saved claim into Billing History. Check sibling lines and dates.
invoice('correct-second-line', mixed, { ...ref, post: { units: 4, line: 1 } });
invoice('correct-primary-dx', mixed, { ...ref, post: { diagnosis: '493' } });
invoice('correct-retain-referral', single, { ...ref, post: { units: 3 } });
hospital('correct-before-rate', [2, 8], change, { post: { units: 3 } });
hospital('correct-after-rate', [2, 8], change, { post: { units: 3, last: true } });
hospital('correct-sibling-lines', [2, 8], [...change, ...single], { post: { units: 3, line: 1 } });
hospital('unbill-cancel', [2, 8], change, { post: { unbill: 'dismiss' } });
hospital('unbill-one-date', [2, 8], change, { post: { unbill: 'accept' } });
// Separate the effect of Back itself from unit changes and calendar edits.
for (const sli of ['HIP', 'HOP', 'HED']) {
  const input = { ref: '234567', sli };
  hospital('return-' + sli + '-direct', [2], single, input);
  hospital('return-' + sli + '-unchanged', [2], single, { ...input, back: true });
  hospital('return-' + sli + '-reselect', [2], single, { ...input, back: true, reselect: true });
}
invoice('return-office-unchanged', single, { ...ref, back: true });
invoice('return-office-checked', single, { ...ref, back: true, checked: true });
// Switch payer using the UI before entering the services.
for (const payer of ['PAT', 'IFH', 'NOT', 'OCF', 'ODS', 'CPP', 'STD', 'BON']) {
  invoice('payer-' + payer, single, { payer });
  invoice('payer-' + payer + '-mixed', mixed, { payer, ...ref });
}
for (const payer of ['ODP', 'WCB', 'PAT']) {
  const amend = (label, lines, price) => invoice('price-' + payer + '-' + label, lines, { payer, price });
  amend('single', single, { line: 0, value: '15.23' });
  amend('multiple', mixed, { line: 1, value: '8.79' });
  amend('total', mixed, { total: '25.55' });
  amend('zero', single, { line: 0, value: '0.00' });
  amend('precision', single, { line: 0, value: '1.999' });
  amend('total-equal', mixed, { total: '32.93' });
}
for (const payer of ['ODP', 'WCB']) {
  for (const units of ['', '01', '09', '99', '100', '1.5', '-1']) {
    invoice('units-' + payer + '-' + (units || 'blank'), [['X732A', units]], { payer });
  }
}
for (const times of ['2', '3', '0', '1.5']) {
  invoice('at-' + times, [['X731A', 2]], { times });
}
// 10% with a dated floor and ceiling. X738A only has the later limit.
const limited = ['X737A', 1];
for (const [tag, units] of [
  ['low', 1],
  ['inside', 2],
  ['high', 6],
]) {
  for (const [label, days] of [
    ['early', [6]],
    ['late', [7]],
    ['spanning', [6, 7]],
    ['reverse', [7, 6]],
  ])
    hospital('limit-' + tag + '-' + label, days, [['X731A', units], limited]);
}
hospital('limit-before-start', [6], [...single, ['X738A', 1]]);
hospital('limit-after-start', [7], [...single, ['X738A', 1]]);
hospital('limit-two-premiums', [6, 7], [...single, limited, p20]);
hospital('limit-swap-premiums', [6, 7], [...single, p20, limited]);
hospital('limit-all', [6, 7], [mixed[0], limited, mixed[1]], { all: true });
hospital('limit-above', [6, 7], [mixed[0], limited, mixed[1]]);
hospital('limit-rounding', [6, 7], [['X733A', 1], limited]);
hospital('limit-rate-boundary', [6, 7], [...change, limited]);
hospital('limit-mid-year-repeat', [2, 4, 6, 7, 9], [...change, limited]);
hospital('limit-premium-first', [2], [limited, ...single]);
hospital('limit-premium-alone', [2], [limited]);
hospital('limit-no-price', [2, 8], [['X730A', 1], limited]);
for (const payer of ['ODP', 'WCB', 'PAT']) {
  for (const total of ['0.00', '32.92', '32.94', '50.00'])
    invoice('override-' + payer + '-' + total, mixed, { payer, price: { total } });
}
invoice('override-reopen-change-dx', mixed, { price: { total: '25.55' }, post: { diagnosis: '401' } });
invoice('override-reopen-change-units', mixed, { price: { total: '25.55' }, post: { units: 4, line: 1 } });
invoice('override-reopen-private', mixed, { payer: 'PAT', price: { total: '25.55' }, post: { diagnosis: '401' } });
invoice('override-reopen-line', mixed, { price: { value: '8.79', line: 1 }, post: { units: 4, line: 1 } });
// Payment amounts apply by service code, not displayed row order.
// Each event is [action, first amount, second amount, first discount, settle].
const pay = (name, events, opts = {}) =>
  invoice('money-' + name, mixed, { payer: 'PAT', post: { events }, ...opts });
const full = ['payment', '22.22', '10.71'];
const first = ['payment', '22.22', '0.00'];
const second = ['payment', '0.00', '10.71'];
const partial = ['payment', '10.00', '2.55'];
pay('split', [first, second]);
pay('reverse-split', [second, first]);
pay('both-lines', [partial, ['payment', '12.22', '8.16']]);
pay('discount-only', [['payment', '0.00', '0.00', '2.22']]);
pay('discount-pay', [['payment', '20.00', '10.71', '2.22']]);
pay('credit-one', [full, ['credit', '5.55', '0.00']]);
pay('credit-repay', [full, ['credit', '0.00', '1.00'], ['payment', '0.00', '1.00']]);
pay('writeoff-one', [full, ['refund', '5.55', '0.00']]);
pay('credit-unpaid', [['credit', '1.00', '0.00']]);
pay('refund-unpaid', [['refund', '1.00', '0.00']]);
pay('settle-full', [[...full, null, true]]);
pay('settle-partial', [[...partial, null, true]]);
pay('settle-discount', [['payment', '20.00', '10.71', '2.22', true]]);
pay('zero', [['payment', '0.00', '0.00']]);
pay('one-cent-short', [['payment', '22.22', '10.70']]);
pay('one-cent-extra', [['payment', '22.22', '10.72']]);
pay('over-first-under-second', [['payment', '23.22', '9.71']]);
pay('over-discount', [['payment', '10.00', '10.71', '12.23']]);
pay('negative', [['payment', '-1.00', '0.00']]);
pay('fraction-cent', [['payment', '10.005', '0.00']]);
pay('header-override', [full], { price: { total: '25.55' } });
pay('line-override', [['payment', '22.22', '8.79']], { price: { line: 1, value: '8.79' } });
module.exports = jobs;
