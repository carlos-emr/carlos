/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const test=require('node:test'),assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const source=require('./lib/read-rx-card-page')(require('node:path').join(__dirname,'../src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp'),'utf8');
const refresh=source.slice(source.indexOf('function getRenalDosingInformation(divId,atcCode)'),source.indexOf('function getLUC(',source.indexOf('function getRenalDosingInformation(divId,atcCode)')));
function makeElement(tag) {
  return {
    tagName: tag.toUpperCase(),
    attributes: {},
    children: [],
    listeners: {},
    textContent: '',
    innerHTML: '',
    type: '',
    className: '',
    open: false,
    setAttribute(name, value) { this.attributes[name] = String(value); },
    getAttribute(name) { return Object.prototype.hasOwnProperty.call(this.attributes, name) ? this.attributes[name] : null; },
    appendChild(child) { this.children.push(child); return child; },
    addEventListener(event, handler) { this.listeners[event] = handler; },
    click() { if (this.listeners.click) this.listeners.click(); },
    find(predicate) {
      if (predicate(this)) return this;
      for (const child of this.children) {
        const hit = child.find && child.find(predicate);
        if (hit) return hit;
      }
      return null;
    },
    text() {
      return this.textContent + this.children.map(child => child.text ? child.text() : '').join(' ');
    },
  };
}
function harness(initial='previous calculation') {
  const panel={
    innerHTML:initial,
    children:[],
    replaceChildren(...nodes) { this.children = nodes; this.innerHTML = ''; },
    querySelector(selector) {
      if (selector === 'button') {
        return this.children.map(child => child.find(node => node.tagName === 'BUTTON')).find(Boolean) || null;
      }
      if (selector === '[data-renal-dosing-unavailable]') {
        return this.children.map(child => child.find(node => node.getAttribute('data-renal-dosing-unavailable') !== null)).find(Boolean) || null;
      }
      return null;
    },
    renderedText() {
      return this.innerHTML + this.children.map(child => child.text ? child.text() : '').join(' ');
    },
  },requests=[];
  let current=panel;
  const context={
    ctx:'/carlos',
    rxCardActionPath:'rx',
    rxCardMsgRenalUnavailable:'Renal dosing unavailable',
    window:{RxPatientContext:{demographicNo:'42'}},
    document:{
      getElementById:id=>id==='renalDosing_7'?current:null,
      querySelector:()=>null,
      createElement:tag=>{
        if(tag==='template'){
          const fragment={innerHTML:''};
          fragment.content={querySelector:selector=>{
            assert.equal(selector,'[data-renal-dosing-panel]');
            return /<div\b[^>]*\sdata-renal-dosing-panel(?:\s|=|>)/.test(fragment.innerHTML)?{}:null;
          }};
          return fragment;
        }
        return makeElement(tag);
      },
    },
    CarlosAjax:{request:(url,options)=>requests.push({url,...options})},
    Math,
    encodeURIComponent,
  };
  vm.runInNewContext(refresh,context);
  return {panel,requests,context,replace:value=>{current=value;}};
}
for(const status of [200,400])test(`only the latest renal refresh can replace a panel, including HTTP ${status}`,()=>{
  const {panel,requests,context}=harness();
  context.getRenalDosingInformation('renalDosing_7','J01MA02,S01AX13');
  context.getRenalDosingInformation('renalDosing_7','J01MA02,S01AX13');
  const parameters=new URLSearchParams(requests[1].parameters);
  assert.equal(parameters.get('divId'),'renalDosing_7');
  assert.equal(parameters.get('atcCode'),'J01MA02,S01AX13');
  const body=`<div data-renal-dosing-panel>newest ${status===400?'refusal':'calculation'}</div>`;
  requests[1].onComplete({status,responseText:body});
  requests[0].onComplete({status:200,responseText:'<div data-renal-dosing-panel>stale recommendation</div>'});
  assert.equal(panel.innerHTML,body);
});
for(const replacement of [null,{innerHTML:'replacement'}])test(`a ${replacement?'replaced':'removed'} drug card cannot receive a late renal response`,()=>{
  const h=harness('original');
  h.context.getRenalDosingInformation('renalDosing_7','J01MA02');
  h.replace(replacement);
  h.requests[0].onComplete({status:200,responseText:'<div data-renal-dosing-panel>late calculation</div>'});
  assert.equal(h.panel.innerHTML,'original');
  if(replacement)assert.equal(replacement.innerHTML,'replacement');
});
test('an unknown panel ID cannot start a renal request',()=>{
  const h=harness();
  h.context.getRenalDosingInformation('missing-panel','J01MA02');
  assert.equal(h.requests.length,0);
  assert.equal(h.panel.innerHTML,'previous calculation');
});
test('an older network failure cannot erase newer renal guidance',()=>{
  const h=harness();
  h.context.getRenalDosingInformation('renalDosing_7','J01MA02');
  h.context.getRenalDosingInformation('renalDosing_7','J01MA02');
  const body='<div data-renal-dosing-panel>newest calculation</div>';
  h.requests[1].onComplete({status:200,responseText:body});
  h.requests[0].onComplete({status:0,responseText:'Network error'});
  assert.equal(h.panel.innerHTML,body);
});
for(const initial of ['', '<table><tr class="selected">old dose</tr></table>'])for(const {status,body} of [
  ...[0,400,401,403,404,500,503].map(status=>({status,body:'<h1>Unexpected backend error body</h1>'})),
  {status:200,body:''},
  {status:200,body:'<h1>Sign in</h1>'},
  {status:200,body:'data-renal-dosing-panel'},
]) {
  test(`renal HTTP ${status} with ${JSON.stringify(body)} remains retryable from ${initial?'an existing dose':'an initial load'}`,()=>{
    const h=harness(initial);
    h.context.getRenalDosingInformation('renalDosing_7','J01MA02,S01AX13');
    h.requests[0].onComplete({status,responseText:body});
    const text = h.panel.renderedText();
    assert.ok(h.panel.querySelector('[data-renal-dosing-unavailable]'));
    assert.ok(text.includes('N/A')&&text.includes('Refresh')&&text.includes('oscarRx.renal.unavailable'));
    assert.ok(!text.includes('old dose'));
    if(body)assert.ok(!text.includes(body));
    const button = h.panel.querySelector('button');
    assert.ok(button);
    assert.equal(button.type, 'button');
    button.click();
    assert.equal(h.requests.length,2);
    const parameters=new URLSearchParams(h.requests[1].parameters);
    assert.equal(parameters.get('divId'),'renalDosing_7');
    assert.equal(parameters.get('atcCode'),'J01MA02,S01AX13');
    const recovered='<div data-renal-dosing-panel>recovered calculation</div>';
    h.requests[1].onComplete({status:200,responseText:recovered});
    assert.equal(h.panel.innerHTML,recovered);
  });
}

for (const status of [200, 403, 500]) test(`only an explicit successful no-guidance response clears the renal panel: ${status}`, () => {
  const h = harness();
  h.context.getRenalDosingInformation('renalDosing_7', 'J01MA02');
  h.requests[0].onComplete({status, responseText: '{"renalState":"no-guidance"}', responseJSON: {renalState: 'no-guidance'}});
  if (status === 200) assert.equal(h.panel.innerHTML, '');
  else assert.ok(h.panel.querySelector('[data-renal-dosing-unavailable]'));
});


test('legacy WriteScript distinguishes no guidance and unavailable responses', () => {
  const legacy = fs.readFileSync('src/main/webapp/js/rx/writeScript.js', 'utf8');
  const start = legacy.indexOf('function getRenalDosingInformation(');
  const end = legacy.indexOf('\n    }', start) + 6;
  assert.ok(start >= 0 && end > start);
  const code = legacy.slice(start, end);
  for (const [transport, expected] of [
    [{status: 200, responseJSON: {renalState: 'no-guidance'}}, ''],
    [{status: 503, responseText: ''}, 'unavailable']
  ]) {
    const panel = makeElement('div');
    panel.innerHTML = 'old guidance';
    panel.textContent = 'old guidance';
    const context = {
      ctx: '/carlos',
      config: {demographicNo: '42', atcCode: 'TEST'},
      msgs: {msgRenalUnavailable: 'Renal dosing unavailable', msgRefresh: 'Refresh'},
      Math,
      encodeURIComponent,
      document: {
        getElementById: () => panel,
        createElement: tag => tag === 'template' ? {content: {querySelector: () => null}} : makeElement(tag),
        createTextNode: text => Object.assign(makeElement('#text'), {textContent: text}),
      },
      CarlosAjax: {request: (_url, options) => options.onComplete(transport)},
    };
    context.window = context;
    vm.runInNewContext(code, context);
    context.getRenalDosingInformation();
    if (expected === '') assert.equal(panel.innerHTML, '');
    else {
      const status = panel.find(node => node.getAttribute('role') === 'status');
      const button = panel.find(node => node.tagName === 'BUTTON');
      assert.ok(status);
      assert.ok(button);
      assert.equal(button.type, 'button');
      assert.equal(button.listeners.click, context.getRenalDosingInformation);
    }
  }
});
