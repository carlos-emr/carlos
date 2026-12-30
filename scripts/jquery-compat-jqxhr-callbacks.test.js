/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/*
 * The jqXHR .success()/.error()/.complete() methods jquery-compat.js restores, run from the
 * shipped source.
 *
 * jQuery 3.0 removed them; legacy eForms written for jQuery 1.x still chain them on $.post/$.get
 * (the OSCAR 19 Rourke Baby Record's Sign & Save). The stand-in jqXHR below settles the way
 * jQuery's does: done handlers get (data, textStatus, jqXHR), fail handlers get
 * (jqXHR, textStatus, errorThrown), both with the request's context as `this`.
 */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const compatPath = path.join(__dirname, '../src/main/webapp/library/jquery/jquery-compat.js');
const source = fs.readFileSync(compatPath, 'utf8');

function fakeJqXHR(context) {
  const done = [];
  const fail = [];
  const jqXHR = {
    status: 0,
    state() { return jqXHR.status === 0 ? 'pending' : 'settled'; },
    done(...handlers) { done.push(...handlers.flat()); return jqXHR; },
    fail(...handlers) { fail.push(...handlers.flat()); return jqXHR; },
    always(...handlers) { return jqXHR.done(...handlers).fail(...handlers); },
    succeed(data) {
      jqXHR.status = 200;
      for (const handler of done) handler.call(context, data, 'success', jqXHR);
      jqXHR.finish('success');
    },
    failWith(status, errorThrown) {
      jqXHR.status = status;
      for (const handler of fail) handler.call(context, jqXHR, 'error', errorThrown);
      jqXHR.finish('error');
    },
    finish(status) {
      for (const handler of [jqXHR.settings.complete].flat(Infinity)) {
        if (typeof handler === 'function') handler.call(context, jqXHR, status);
      }
    },
  };
  return jqXHR;
}

/** A jQuery stand-in with just what the compat file reads, plus a recording $.ajax. */
function fakeJquery(ajax) {
  const $ = { fn: { addBack() {}, on() {}, off() {} } };
  $.Callbacks = flags => {
    assert.equal(flags, 'once memory');
    const pending = [];
    let settled;
    const callbacks = {
      fire(...args) { callbacks.fireWith(this, args); },
      add(...handlers) {
        for (const handler of handlers.flat(Infinity)) {
          if (typeof handler !== 'function') continue;
          if (settled) handler.apply(settled.context, settled.args);
          else pending.push(handler);
        }
      },
      fireWith(context, args) {
        if (settled) return;
        settled = { context, args };
        for (const handler of pending) handler.apply(context, args);
      },
    };
    return callbacks;
  };
  $.each = (collection, callback) => {
    Array.prototype.forEach.call(collection, (value, index) => callback.call(value, index, value));
    return collection;
  };
  const prefilters = [];
  $.ajaxPrefilter = filter => prefilters.push(filter);
  if (ajax) $.ajax = function (settings) {
    const xhr = ajax.apply(this, arguments);
    if (xhr) {
      xhr.settings = { ...settings };
      for (const filter of prefilters) filter(xhr.settings, settings, xhr);
    }
    return xhr;
  };
  return $;
}

function loadCompat($) {
  const sandbox = { navigator: { userAgent: 'node' }, console: { warn() {} }, jQuery: $ };
  sandbox.window = sandbox;
  vm.createContext(sandbox);
  vm.runInContext(source, sandbox, { filename: compatPath });
  return sandbox;
}

function request() {
  const context = { url: '/eform/addEForm' };
  const jqXHR = fakeJqXHR(context);
  const $ = fakeJquery(() => jqXHR);
  const sandbox = loadCompat($);
  return { $, context, jqXHR, sandbox, returned: $.ajax({ url: context.url }) };
}

test('.success() and .error() are .done() and .fail()', () => {
  const { jqXHR, returned } = request();

  assert.equal(returned, jqXHR);
  assert.equal(jqXHR.success, jqXHR.done);
  assert.equal(jqXHR.error, jqXHR.fail);
});

test('.success().error() chains and only the matching handler runs', () => {
  const { jqXHR } = request();
  const calls = [];

  jqXHR.success(data => calls.push(['success', data])).error(() => calls.push(['error']));
  jqXHR.succeed('saved');

  assert.deepEqual(calls, [['success', 'saved']]);
});

test('.complete() hands a successful request\'s handler the jqXHR, not the response body', () => {
  const { context, jqXHR } = request();
  const calls = [];

  const chained = jqXHR.complete(function (xhr, textStatus, extra) {
    calls.push({ self: this, xhr, textStatus, extra, status: xhr.status });
  });
  jqXHR.succeed('saved');

  assert.equal(chained, jqXHR);
  assert.deepEqual(calls, [{ self: context, xhr: jqXHR, textStatus: 'success', extra: undefined, status: 200 }]);
});

test('.complete() hands a failed request\'s handler the jqXHR and status text', () => {
  const { context, jqXHR } = request();
  const calls = [];

  jqXHR.complete(function (xhr, textStatus) { calls.push({ self: this, xhr, textStatus, status: xhr.status }); });
  jqXHR.failWith(500, 'Internal Server Error');

  assert.deepEqual(calls, [{ self: context, xhr: jqXHR, textStatus: 'error', status: 500 }]);
});

test('.complete() runs every handler it is given once, singly or in an array', () => {
  const { jqXHR } = request();
  const calls = [];
  const handler = name => xhr => calls.push([name, xhr === jqXHR]);

  jqXHR.complete(handler('a'), [handler('b'), handler('c')], 'not a handler', null);
  jqXHR.succeed('saved');

  assert.deepEqual(calls, [['a', true], ['b', true], ['c', true]]);
});

for (const outcome of ['success', 'error']) {
  test(`.complete() survives a later prefilter replacing the ${outcome} completion option`, async () => {
    const calls = [];
    const context = {};
    const jqXHR = fakeJqXHR(context);
    const $ = fakeJquery(() => jqXHR);
    loadCompat($);
    $.ajaxPrefilter(settings => { settings.complete = () => calls.push('replacement'); });
    $.ajax({ complete: () => calls.push('original') })
      .complete(function (xhr, status) { calls.push([this === context, xhr === jqXHR, status]); })
      .always(() => calls.push('always'));

    if (outcome === 'success') jqXHR.succeed('saved');
    else jqXHR.failWith(500, 'error');
    await Promise.resolve();
    jqXHR.complete(() => calls.push('late'));

    assert.deepEqual(calls, ['always', 'replacement', [true, true, outcome], 'late']);
  });

  test(`.complete() runs after ${outcome} handlers even when registered first`, () => {
    const { jqXHR } = request();
    const calls = [];
    jqXHR.complete(() => calls.push('first'))
      .success(() => calls.push('success'))
      .complete(() => calls.push('second'))
      .error(() => calls.push('error'))
      .always(() => {
        calls.push('always');
        jqXHR.always(() => calls.push('nested'));
      });
    if (outcome === 'success') jqXHR.succeed('saved');
    else jqXHR.failWith(500, 'error');
    jqXHR.complete(() => calls.push('late'));

    assert.deepEqual(calls, [outcome, 'always', 'nested', 'first', 'second', 'late']);
  });
}

test('the original complete option runs before chained completion handlers', () => {
  const calls = [];
  const jqXHR = fakeJqXHR({});
  const $ = fakeJquery(() => jqXHR);
  loadCompat($);
  $.ajax({ complete: () => calls.push('option') }).complete(() => calls.push('chain'));

  jqXHR.succeed('saved');

  assert.deepEqual(calls, ['option', 'chain']);
});

test('a jqXHR that already has the methods keeps its own', () => {
  const own = { success() {}, error() {}, complete() {} };
  const jqXHR = Object.assign(fakeJqXHR({}), own);
  const $ = fakeJquery(() => jqXHR);
  loadCompat($);

  $.ajax({});

  assert.equal(jqXHR.success, own.success);
  assert.equal(jqXHR.error, own.error);
  assert.equal(jqXHR.complete, own.complete);
});

test('$.ajax keeps its arguments, its receiver and a result that is not a jqXHR', () => {
  const seen = [];
  const $ = fakeJquery(function (...args) { seen.push({ self: this, args }); return undefined; });
  loadCompat($);
  const settings = { url: '/eform/addEForm', type: 'POST' };

  assert.equal($.ajax(settings), undefined);
  assert.deepEqual(seen, [{ self: $, args: [settings] }]);
});

test('loading the compat file twice wraps $.ajax once', () => {
  const { $, sandbox } = request();
  const wrapped = $.ajax;

  vm.runInContext(source, sandbox, { filename: compatPath });

  assert.equal($.ajax, wrapped);
});

test('a jQuery build without $.ajax still gets the other polyfills', () => {
  const $ = fakeJquery();

  assert.doesNotThrow(() => loadCompat($));
  assert.equal($.ajax, undefined);
  assert.equal(typeof $.fn.size, 'function');
});
