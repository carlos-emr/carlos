/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const test = require('node:test');
const assert = require('node:assert/strict');
const crypto = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const WEBAPP = path.join(__dirname, '..', 'src', 'main', 'webapp');
const REDIRECT_HTML_PATH = path.join(WEBAPP, 'encounter', 'calculators', 'GeneralCalculators.htm');
const REDIRECT_JS_PATH = path.join(WEBAPP, 'js', 'encounter', 'carlosCalculatorRedirect.js');
const CALC_JSP_PATH = path.join(WEBAPP, 'WEB-INF', 'jsp', 'encounter', 'calculators', 'GeneralCalculators.jsp');
const CALC_JS_PATH = path.join(WEBAPP, 'js', 'encounter', 'carlosGeneralCalculators.js');

function expectedSri(content) {
  return 'sha384-' + crypto.createHash('sha384').update(content).digest('base64');
}

function parseLinkAttributes(html) {
  const match = html.match(/<a\b([^>]*\bid="calculatorLink"[^>]*)>/i);
  assert.ok(match, 'calculatorLink anchor exists');
  const attrs = {};
  for (const attr of match[1].matchAll(/([a-zA-Z-]+)="([^"]*)"/g)) {
    attrs[attr[1].toLowerCase()] = attr[2];
  }
  return attrs;
}

function assertRedirectScript(html, redirectJs) {
  const scripts = [...html.matchAll(/<script\b([^>]*?)>([\s\S]*?)<\/script\b[^>]*>/gi)];
  assert.equal(scripts.length, 1, 'redirect page loads exactly one script');
  assert.equal(scripts[0][2].trim(), '', 'redirect page contains no inline script');
  assert.match(scripts[0][1], /\bdefer\b/i);
  assert.match(scripts[0][1], /\bsrc="\.\.\/\.\.\/js\/encounter\/carlosCalculatorRedirect\.js"/);
  const integrity = /\bintegrity="([^"]+)"/.exec(scripts[0][1]);
  assert.ok(integrity, 'redirect script carries an SRI integrity attribute');
  assert.equal(integrity[1], expectedSri(redirectJs));
}

for (const fragment of ['', '#weight', '#temps']) {
  test(`legacy calculator redirect and fallback preserve fragment ${fragment || '(empty)'}`, () => {
    const source = fs.readFileSync(REDIRECT_HTML_PATH, 'utf8');
    const redirectJs = fs.readFileSync(REDIRECT_JS_PATH, 'utf8');
    assertRedirectScript(source, redirectJs);
    const attrs = parseLinkAttributes(source);
    assert.equal(attrs.href, 'ViewGeneralCalculators');
    assert.equal(attrs['data-target'], 'ViewGeneralCalculators');
    assert.equal(attrs['data-include-search'], 'false');
    const link = {
      href: attrs.href,
      getAttribute: name => (Object.hasOwn(attrs, name) ? attrs[name] : null),
    };
    let destination;
    // Executes only the checked-in redirect script in a mock VM; no external input or HTML output.
    vm.runInNewContext(redirectJs, {
      URL,
      document: { getElementById: id => (id === 'calculatorLink' ? link : null) },
      window: {
        location: {
          href: 'https://carlos.example/carlos/encounter/calculators/GeneralCalculators.htm',
          origin: 'https://carlos.example',
          search: '?ignored=1',
          hash: fragment,
          replace: value => { destination = value; },
        },
      },
    });
    assert.equal(destination, `ViewGeneralCalculators${fragment}`);
    assert.equal(link.href, destination);
  });
}

test('general calculators JSP wires external scripts and declarative event handlers', () => {
  const jsp = fs.readFileSync(CALC_JSP_PATH, 'utf8');
  assert.doesNotMatch(jsp, /<script\b/i, 'JSP contains no inline or raw script tags');
  assert.match(jsp, /<carlos:scriptPolicy\s*\/>/);
  assert.match(jsp, /<carlos:script\s+src="\/js\/carlosPage\.js"\s+defer="defer"\s*\/>/);
  assert.match(jsp, /<carlos:script\s+src="\/js\/encounter\/carlosGeneralCalculators\.js"\s+defer="defer"\s*\/>/);
  assert.match(jsp, /<body\b[^>]*\bdata-start="encounter\.generalCalculators"/);
  assert.equal((jsp.match(/data-on-click="encounter\.generalCalculators\.reset"/g) || []).length, 3);
  assert.equal((jsp.match(/data-on-click="encounter\.generalCalculators\.convert"/g) || []).length, 3);
  assert.equal((jsp.match(/data-on-input="encounter\.generalCalculators\.clearOthers"/g) || []).length, 18);
  assert.equal((jsp.match(/data-on-change="encounter\.generalCalculators\.convertTemp"/g) || []).length, 2);
  assert.match(jsp, /name="F"[^>]*data-on-change="encounter\.generalCalculators\.convertTemp"[^>]*data-output="C"[^>]*data-to-celsius="true"/);
  assert.match(jsp, /name="C"[^>]*data-on-change="encounter\.generalCalculators\.convertTemp"[^>]*data-output="F"[^>]*data-to-celsius="false"/);
});

function calculator() {
  const script = fs.readFileSync(CALC_JS_PATH, 'utf8');
  const forms = [6, 7, 5].map(count => {
    const form = { elements: [{}] };
    for (let i = 1; i <= count; i++) {
      let value = '';
      const field = { get value() { return value; }, set value(next) { value = String(next); },
        form,
        message: '', setCustomValidity(message) { this.message = message; },
        reportValidity() { return !this.message; } };
      form.elements.push(field);
      form[`val${i}`] = field;
    }
    return form;
  });
  const starts = {};
  const handlers = { click: {}, input: {}, change: {} };
  const carlosPage = {
    start(name, fn) { starts[name] = fn; },
    on(event, map) { handlers[event] = { ...handlers[event], ...map }; },
  };
  const moduleContext = vm.createContext({ document: { forms }, carlosPage });
  vm.runInContext(script, moduleContext);
  assert.equal(typeof starts['encounter.generalCalculators'], 'function');
  starts['encounter.generalCalculators']();
  assert.equal(typeof handlers.click['encounter.generalCalculators.reset'], 'function');
  assert.equal(typeof handlers.click['encounter.generalCalculators.convert'], 'function');
  assert.equal(typeof handlers.input['encounter.generalCalculators.clearOthers'], 'function');
  assert.equal(typeof handlers.change['encounter.generalCalculators.convertTemp'], 'function');

  // Also load the helper functions from the same file so convertform's boolean return value is verified.
  const fnStart = script.indexOf('    function convertform(');
  const fnEnd = script.indexOf('    carlosPage.start(', fnStart);
  assert.ok(fnStart >= 0 && fnEnd > fnStart);
  const context = vm.createContext({ document: { forms } });
  vm.runInContext(script.slice(fnStart, fnEnd), context);
  return { forms, context, handlers };
}

// NIST SP 811 unit identities, independent of the implementation's SI-to-unit factors.
for (const [group, field, value, expected, tolerance] of [
  [0, 'val2', '12', 0.3048, 1e-7],
  [0, 'val6', '1', 1852, 1e-3],
  [1, 'val3', '1', 0.45359237, 1e-6],
  [1, 'val4', '1', 0.3732417216, 1e-6],
  [1, 'val5', '1', 6.35029318, 1e-5],
  [1, 'val6', '1', 907.18474, 1e-3],
  [1, 'val7', '1', 1016.0469088, 1e-2],
  [2, 'val2', '1', 0.0295735295625, 1e-7],
  [2, 'val3', '1', 0.946352946, 1e-6],
  [2, 'val4', '1', 3.785411784, 1e-5],
  [2, 'val5', '1', 4.54609, 1e-5],
]) {
  test(`calculator initializes and converts ${group}/${field} to its SI base unit`, () => {
    const { forms, context } = calculator();
    forms[group][field].value = value;
    assert.equal(context.convertform(forms[group]), true);
    assert.ok(Math.abs(Number(forms[group].val1.value) - expected) <= tolerance);
  });
}

test('zero, tiny and large finite values remain meaningful', () => {
  for (const input of ['0', '1e-20', '1e20']) {
    const { forms, context } = calculator();
    forms[0].val1.value = input;
    assert.equal(context.convertform(forms[0]), true);
    assert.equal(Number(forms[0].val1.value), Number(input));
    assert.notEqual(forms[0].val2.value, '');
    assert.ok(Math.abs(Number(forms[0].val2.value) * 0.0254 - Number(input)) <= Math.abs(Number(input)) * 1e-6);
  }
});

test('invalid and overflowing input is rejected without publishing partial results', () => {
  for (const input of ['invalid', 'Infinity', '1e309', '1e308']) {
    const { forms, context, handlers } = calculator();
    forms[0].val1.value = input;
    assert.equal(context.convertform(forms[0]), false);
    assert.notEqual(forms[0].val1.message, '');
    assert.equal(forms[0].val2.value, '');
    handlers.click['encounter.generalCalculators.reset']({ form: forms[0] });
    assert.equal(forms[0].val1.message, '');
    assert.equal(forms[0].val1.value, '1');
    assert.ok(Number(forms[0].val2.value) > 0);
  }
});

test('editing a converted field selects that unit and clears stale outputs and errors', () => {
  const { forms, context, handlers } = calculator();
  const form = forms[0];
  handlers.click['encounter.generalCalculators.reset']({ form });
  form.val1.setCustomValidity('Previous error');
  form.val2.value = '12';
  handlers.input['encounter.generalCalculators.clearOthers'](form.val2);
  assert.equal(form.val1.value, '');
  assert.equal(form.val1.message, '');
  assert.equal(form.val2.value, '12');
  assert.equal(context.convertform(form), true);
  assert.equal(Number(form.val3.value), 1);
});

test('carlosPage convert click handler converts using initialized factors', () => {
  const { forms, handlers } = calculator();
  const form = forms[0];
  form.val2.value = '12';
  handlers.click['encounter.generalCalculators.convert']({ form });
  assert.ok(Math.abs(Number(form.val1.value) - 0.3048) <= 1e-7);
  assert.equal(Number(form.val3.value), 1);
});

test('temperature conversions preserve freezing, boiling and the shared negative point', () => {
  const { forms, handlers } = calculator();
  const input = forms[0].val1;
  const output = forms[0].val2;
  forms[0].elements.temperatureOutput = output;
  for (const [value, toCelsius, expected] of [
    ['32', true, 0], ['212', true, 100], ['-40', true, -40],
    ['0', false, 32], ['100', false, 212], ['-40', false, -40],
  ]) {
    input.value = value;
    input.dataset = { output: 'temperatureOutput', toCelsius: String(toCelsius) };
    handlers.change['encounter.generalCalculators.convertTemp'](input);
    assert.equal(Number(output.value), expected);
    assert.equal(input.message, '');
  }
});

test('invalid temperatures clear output and an empty field clears the error without calculating', () => {
  const { forms, handlers } = calculator();
  const input = forms[0].val1;
  const output = forms[0].val2;
  forms[0].elements.temperatureOutput = output;
  input.dataset = { output: 'temperatureOutput', toCelsius: 'true' };
  for (const value of ['invalid', 'Infinity', '1e309']) {
    input.value = value;
    output.value = '100';
    handlers.change['encounter.generalCalculators.convertTemp'](input);
    assert.notEqual(input.message, '');
    assert.equal(output.value, '');
  }
  input.value = '  ';
  handlers.change['encounter.generalCalculators.convertTemp'](input);
  assert.equal(input.message, '');
  assert.equal(output.value, '');
});

test('correcting temperature through the opposite field clears its stale validation error', () => {
  const { forms, handlers } = calculator();
  const fahrenheit = forms[0].val1;
  const celsius = forms[0].val2;
  forms[0].elements.F = fahrenheit;
  forms[0].elements.C = celsius;
  fahrenheit.dataset = { output: 'C', toCelsius: 'true' };
  celsius.dataset = { output: 'F', toCelsius: 'false' };
  fahrenheit.value = 'invalid';
  handlers.change['encounter.generalCalculators.convertTemp'](fahrenheit);
  assert.notEqual(fahrenheit.message, '');
  celsius.value = '20';
  handlers.change['encounter.generalCalculators.convertTemp'](celsius);
  assert.equal(fahrenheit.value, '68');
  assert.equal(fahrenheit.message, '');
  fahrenheit.value = 'invalid';
  handlers.change['encounter.generalCalculators.convertTemp'](fahrenheit);
  celsius.value = '';
  handlers.change['encounter.generalCalculators.convertTemp'](celsius);
  assert.equal(fahrenheit.value, '');
  assert.equal(fahrenheit.message, '');
});
