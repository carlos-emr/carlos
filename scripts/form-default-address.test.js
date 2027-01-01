/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

/*
 * A browser can send a form without a button: Firefox does it for Enter on a ticked box when the form has no
 * submit button and one text box, which may be the search box that a script adds above a table. The request goes to
 * the form's own address. So a form whose buttons all send it by script must not have a write as that address, or
 * must stop such a send itself. `form.submit()` in a script does not ask `onsubmit`.
 */

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const { pageRoutes } = require('./lib/page-routes');

const WEBAPP = path.join(__dirname, '..', 'src', 'main', 'webapp');
const PAGES = path.join(WEBAPP, 'WEB-INF', 'jsp');
const DIRECTORIES = ['carlosrx', 'messenger', 'prevention', 'rx', 'tickler'];

/** Forms that may be sent without a button, with the reason. */
const ALLOWED = {
  'tickler/ticklerAdd.jsp serviceform': 'the page has no other purpose than to save this task',
  'tickler/ticklerEdit.jsp serviceform': 'the page has no other purpose than to save this task',
};

const EXPRESSION = '<%[\\s\\S]*?%>';
const QUOTED = `"((?:${EXPRESSION}|[^"])*)"|'((?:${EXPRESSION}|[^'])*)'`;
const TAG = new RegExp(`<(/?form|input|button|select|textarea)\\b((?:${EXPRESSION}|${QUOTED}|[^<>"'])*)>`, 'gi');
const SCRIPT_TAG = /<(?:carlos:)?script\b[^>]*\bsrc\s*=\s*["']([^"']+)["'][^>]*>/gi;

function attribute(tag, name) {
  const found = new RegExp(`(?<![\\w-])${name}\\s*=\\s*(?:${QUOTED}|([^\\s"'<>]+))`, 'i').exec(tag);
  return found ? found[1] ?? found[2] ?? found[3] : null;
}

/** A space takes the place of a comment, so that the text on both sides of it never grows together to a new tag. */
function withoutComments(jsp) {
  // The start of an HTML comment is written -{2}: Semgrep takes it for a comment of the script and stops reading the file.
  return jsp.replace(/<%--[\s\S]*?--%>/g, ' ').replace(/<!-{2}[\s\S]*?-->/g, ' ');
}

function loadedScripts(jsp) {
  return [...withoutComments(jsp).matchAll(SCRIPT_TAG)].map((match) => match[1]);
}

function submitHandlerPreventsDefault(scripts, actionName) {
  if (!actionName || !scripts.some((src) => src.endsWith('/js/carlosPage.js'))) {
    return false;
  }
  for (const src of scripts) {
    if (!src.startsWith('/js/') || src.endsWith('/js/carlosPage.js')) continue;
    const scriptPath = path.join(WEBAPP, src.slice(1));
    if (!fs.existsSync(scriptPath)) continue;
    const source = fs.readFileSync(scriptPath, 'utf8');
    let handler;
    try {
      vm.runInNewContext(source, {
        carlosPage: {
          start() {},
          on(type, handlers) {
            if (type === 'submit' && handlers && Object.hasOwn(handlers, actionName)) {
              handler = handlers[actionName];
            }
          },
        },
        window: {},
        document: {},
        jQuery: {},
      });
    } catch {
      continue;
    }
    if (typeof handler === 'function') {
      let prevented = false;
      try {
        handler({}, { preventDefault() { prevented = true; } });
        return prevented;
      } catch {
        return false;
      }
    }
  }
  return false;
}

/** The forms of a page: what the browser would do without a script (or with its delegated submit guard). */
function forms(jsp) {
  const found = [];
  const scripts = loadedScripts(jsp);
  let form = null;
  for (const [, name, attributes] of withoutComments(jsp).matchAll(TAG)) {
    const tag = name.toLowerCase();
    if (tag === 'form') {
      const inlineStopped = /^\s*return false;?\s*$/.test(attribute(attributes, 'onsubmit') || '');
      const delegatedAction = attribute(attributes, 'data-on-submit');
      form = {
        name: attribute(attributes, 'name') || attribute(attributes, 'id') || '',
        post: (attribute(attributes, 'method') || '').toLowerCase() === 'post',
        action: attribute(attributes, 'action') || '',
        stopped: inlineStopped || submitHandlerPreventsDefault(scripts, delegatedAction),
        submitButton: false,
        control: false,
      };
      found.push(form);
    } else if (tag === '/form') {
      form = null;
    } else if (form) {
      const type = (attribute(attributes, 'type') || (tag === 'button' ? 'submit' : 'text')).toLowerCase();
      if (['input', 'button'].includes(tag) && ['submit', 'image'].includes(type)) form.submitButton = true;
      if (tag !== 'input' || type !== 'hidden') form.control = true;
    }
  }
  return found;
}

/** The address of a form as in the route table, for example `/tickler/AddTickler`. */
function address(directory, action) {
  const written = action.replace(/^(?:<%=\s*request\.getContextPath\(\)\s*%>|\$\{pageContext\.request\.contextPath\})/, '')
    .split(/[?#]/)[0].trim();
  return /^\w/.test(written) ? `/${directory}/${written}` : written;
}

const reads = new Set(pageRoutes().filter((route) => route.methods.includes('GET')).map((route) => route.address));
const writes = new Set(pageRoutes().filter((route) => !route.methods.includes('GET')).map((route) => route.address)
  .filter((route) => !reads.has(route)));

/** Forms that change something when the browser sends them although nobody pressed a button. */
function unguarded(directory, page, jsp) {
  return forms(jsp)
    // Without a control nobody can be in the form when Enter is pressed; only a script sends it.
    .filter((form) => form.post && form.control && !form.submitButton && !form.stopped)
    .filter((form) => writes.has(address(directory, form.action)))
    .map((form) => `${directory}/${page} ${form.name}`.trim());
}

test('a form that only scripts send changes nothing when the browser sends it by itself', () => {
  const found = DIRECTORIES.flatMap((directory) => fs.readdirSync(path.join(PAGES, directory), { recursive: true })
    .filter((page) => /\.jspf?$/.test(page))
    .flatMap((page) => unguarded(directory, page, fs.readFileSync(path.join(PAGES, directory, page), 'utf8'))));
  assert.deepEqual(found.sort(), Object.keys(ALLOWED).sort());
});

test('the task lists have a read as the address of the form and stop a send without a button', () => {
  for (const page of ['ticklerMain.jsp', 'ticklerDemoMain.jsp']) {
    const list = forms(fs.readFileSync(path.join(PAGES, 'tickler', page), 'utf8'))
      .find((form) => form.name === 'ticklerform');
    assert.ok(reads.has(address('tickler', list.action)), `${page} has ${list.action} as the address of its form`);
    assert.ok(list.stopped, `${page} lets the browser send its form`);
  }
});

test('the search finds a write that no button asks for', () => {
  const box = '<input type="checkbox" name="checkbox">';
  const send = '<input type="button" onclick="this.form.submit()">';
  const form = (attributes, content) => unguarded('tickler', 'page.jsp', `<form ${attributes}>${content}</form>`);
  assert.deepEqual(form('name="f" method="post" action="CompleteTicklers"', box + send), ['tickler/page.jsp f']);
  assert.deepEqual(form('name="f" method="post" action="<%= request.getContextPath() %>/tickler/CompleteTicklers?a=b"', send),
    ['tickler/page.jsp f']);
  assert.deepEqual(form('method="post" action="CompleteTicklers" onsubmit="return false"', box + send), []);
  assert.deepEqual(form('method="post" action="CompleteTicklers" data-on-submit="tickler.blockImplicitSubmit"', box + send),
    ['tickler/page.jsp']);
  assert.deepEqual(
    unguarded('tickler', 'page.jsp',
      '<carlos:script src="/js/carlosPage.js"/><carlos:script src="/js/tickler/ticklerMain.js"/>'
      + `<form method="post" action="CompleteTicklers" data-on-submit="tickler.blockImplicitSubmit">${box}${send}</form>`),
    [],
  );
  assert.deepEqual(form('method="post" action="CompleteTicklers"', `${box}<button>Complete</button>`), []);
  assert.deepEqual(form('method="post" action="CompleteTicklers"', `${box}<input type=submit>`), []);
  assert.deepEqual(form('method="post" action="CompleteTicklers"', '<input type="hidden" name="a">'), []);
  assert.deepEqual(form('method="post" action="ViewTicklerMain"', box + send), []);
});
