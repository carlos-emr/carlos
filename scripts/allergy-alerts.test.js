/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const test = require('node:test');
const assert = require('node:assert/strict');
const {readFileSync} = require('node:fs');
const {runInNewContext} = require('node:vm');
const {render} = require('../src/main/webapp/share/javascript/allergy-alerts');
function fixture() {
  function element() {
    return {style: {}, dataset: {}, childNodes: [], set textContent(value) {this.text = value; this.childNodes = [];},
      get textContent() {return this.text || '';}, appendChild(child) {this.childNodes.push(child);}};
  }
  const cell = element(); const table = element();
  const document = {createElement: element, getElementById: id => id === 'alleg_7' ? cell : id === 'alleg_tbl_7' ? table : null};
  return {document, cell, table, text: () => cell.childNodes.map(child => child.textContent).join('\n')};
}
test('shows confirmed matches and every unresolved allergy without interpreting clinical text as HTML', () => {
  const f = fixture();
  render(f.document, 7, {results: [{DESCRIPTION:'PENICILLINS', reaction:'rash'}],
    unchecked:[{DESCRIPTION:'<img onerror=attack()>', reaction:'swelling'}], checkComplete:false});
  assert.match(f.text(), /Allergy: PENICILLINS Reaction: rash/);
  assert.match(f.text(), /Not checked: <img onerror=attack\(\)> Reaction: swelling/);
  assert.equal(f.cell.childNodes.length, 2);
  assert.equal(f.table.style.display, 'block');
});
for (const result of [null, {}, {results:[]}, {results:[null],unchecked:[],checkComplete:true}, {results:[],unchecked:[],checkFailed:true,checkComplete:false}]) {
  test(`keeps an unavailable or incomplete check visible: ${JSON.stringify(result)}`, () => {
    const f = fixture(); render(f.document, 7, result);
    assert.match(f.text(), /Allergy check (unavailable|incomplete)/);
    assert.equal(f.table.style.display, 'block');
  });
}
test('reports pending, review and checked on the allergy table', () => {
  const f = fixture();
  for (const [result, status] of [[{pending:true}, 'pending'], [null, 'review'],
    [{disabled:true}, 'review'], [{results:[], unchecked:[], checkComplete:true}, 'checked']]) {
    render(f.document, 7, result);
    assert.equal(f.table.dataset.checkStatus, status);
  }
});
test('clears a prior warning only after a complete negative result', () => {
  const f=fixture(); render(f.document, 7, null);
  render(f.document, 7, {results:[],unchecked:[],checkComplete:true});
  assert.equal(f.table.style.display,'none'); assert.equal(f.text(),'');
});
test('shows pending and deliberately disabled checks distinctly', () => {
  const f=fixture(); render(f.document,7,{pending:true}); assert.match(f.text(),/Checking allergies/);
  render(f.document,7,{disabled:true}); assert.match(f.text(),/checking is disabled/);
});
test('ignores results after their prescription was removed', () => {
  assert.doesNotThrow(() => render({getElementById:()=>null},7,null));
});

function allergyRequests() {
  const js = readFileSync(require.resolve('../src/main/webapp/js/rx/searchDrug.js'), 'utf8');
  const start = js.indexOf('function checkAllergy(');
  const end = js.indexOf('function checkIfInactive(', start);
  assert.ok(start >= 0 && end > start, 'checkAllergy not found in js/rx/searchDrug.js');
  const script = js.slice(start, end);
  const document = fixture().document;
  let probe;
  const context = {
    ctx: '', demoNo: '42', document, CarlosAllergyAlert: {render},
    CarlosAjax: {request(url, options) { probe = options; return probe; }}
  };
  context.window = context;
  runInNewContext(script, context);
  return (card, atc, din) => {
    document.getElementById = card.document.getElementById;
    context.checkAllergy('7', atc, din);
    return probe;
  };
}

for (const outcome of ['onSuccess', 'onFailure', 'ontimeout']) {
  test(outcome + ' from a replaced drug cannot settle the custom card with the same ID', () => {
    const check = allergyRequests();
    const original = check(fixture(), 'A01', '123');
    const custom = fixture();
    const current = check(custom, '', '');
    original[outcome]({responseText: JSON.stringify({results: [], unchecked: [], checkComplete: true})});
    assert.equal(custom.table.dataset.checkStatus, 'pending');
    current.onSuccess({responseText: JSON.stringify({results: [], unchecked: [
      {DESCRIPTION: 'Synthetic allergen', reaction: 'rash', severity: 'Severe'}
    ], checkComplete: false})});
    assert.equal(custom.table.dataset.checkStatus, 'review');
    assert.match(custom.text(), /Not checked: Synthetic allergen/);
  });
}

test('a superseded check on the same card cannot clear a newer warning', () => {
  const check = allergyRequests();
  const card = fixture();
  const earlier = check(card, 'A01', '123');
  const latest = check(card, 'A01', '123');
  latest.onFailure();
  earlier.onSuccess({responseText: JSON.stringify({results: [], unchecked: [], checkComplete: true})});
  assert.equal(card.table.dataset.checkStatus, 'review');
  assert.match(card.text(), /Allergy check unavailable/);
});

for (const severity of ['Severe', 'Moderate', 'Mild', 'Unknown', 'No Reaction']) {
  test('names ' + severity + ' and identifies a blank reaction', () => {
    const f = fixture();
    render(f.document, 7, {results:[{DESCRIPTION:'AMOXICILLIN', reaction:'  ', severity}], unchecked:[], checkComplete:true});
    assert.equal(f.text(), 'Allergy: AMOXICILLIN Reaction: not recorded Severity: ' + severity);
    assert.equal(f.cell.childNodes[0].style.fontWeight === 'bold', severity === 'Severe');
  });
}
test('reports suppressed matches alongside unresolved allergies', () => {
  const f = fixture();
  render(f.document, 7, {results:[{DESCRIPTION:'A', reaction:'hives', severity:'Severe'}],
    additionalMatches:2, unchecked:[{DESCRIPTION:'B', reaction:'', severity:'Mild'}], checkComplete:false});
  assert.match(f.text(), /Additional matches: 2/);
  assert.match(f.text(), /Not checked: B Reaction: not recorded Severity: Mild/);
});
