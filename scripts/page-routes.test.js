/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { spawnSync } = require('node:child_process');
const test = require('node:test');
const { FEWEST_ROUTES, pageRoute, pageRoutes } = require('./lib/page-routes');

const NAMES_CHECKED_BY_CI = {
  routes: path.join(__dirname, 'validate_struts_actions.sh'),
  struts: path.join(__dirname, 'lint', 'check-struts-dtd.sh'),
};

function tree(t, files) {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-page-routes-'));
  t.after(() => fs.rmSync(root, { recursive: true, force: true }));
  for (const [name, text] of Object.entries(files)) {
    fs.mkdirSync(path.dirname(path.join(root, name)), { recursive: true });
    fs.writeFileSync(path.join(root, name), text);
  }
  return root;
}

function run(script, ...args) {
  const result = spawnSync('bash', [script, ...args], { encoding: 'utf8' });
  assert.ifError(result.error);
  return result;
}

test('the table gives every address with its controller, methods and answers', () => {
  const routes = pageRoutes();
  assert.ok(routes.length > FEWEST_ROUTES);
  assert.equal(new Set(routes.map((route) => route.address)).size, routes.length);
  assert.ok(routes.every((route) => route.address.startsWith('/') && route.controller.startsWith('io.github.carlos_emr.')
    && /^\w+$/.test(route.handler) && route.methods.includes('POST')));

  const login = pageRoute('/login', routes);
  assert.equal(login.outcomes.provider, 'redirect:/provider/providercontrol');
  assert.ok(login.pages.length > 0 && login.pages.every((page) => page.startsWith('/WEB-INF/jsp/')));
  assert.throws(() => pageRoute('/no/such/page', routes), /no controller answers \/no\/such\/page/);
});

test('a table that was cut off is refused, not read as fewer addresses', () => {
  assert.throws(() => pageRoutes('/login\tGET\ta.B#execute\t-\t-\n'), /holds only 1 addresses/);
});

test('the check that CI runs accepts the routes of this checkout', () => {
  const result = run(NAMES_CHECKED_BY_CI.routes);
  assert.equal(result.status, 0, result.stderr);
  assert.match(result.stdout, new RegExp(`Page addresses checked: ${pageRoutes().length}, mistakes: 0`));
});

const SHOW = {
  'java/a/Show.java': 'package a; public class Show { @RequestMapping("/show") public String show() { return "x"; } }',
  'web/WEB-INF/show.jsp': '',
};
for (const [mistake, row, expected] of [
  ['nothing wrong', '/show\tGET\ta.Show#show\t-\tx=view:/WEB-INF/show.jsp y=redirect:/show z=status:204', null],
  ['a controller that is gone', '/show\tGET\ta.Gone#show\t-\t-', /\/show: no source file for a\.Gone/],
  ['an address the controller does not declare', '/other\tGET\ta.Show#show\t-\t-', /\/other: does not stand in Show\.java/],
  ['a handler that is gone', '/show\tGET\ta.Show#gone\t-\t-', /Show\.java has no public method gone/],
  ['a page that does not exist', '/show\tGET\ta.Show#show\t-\tx=view:/WEB-INF/gone.jsp', /no such page \/WEB-INF\/gone\.jsp/],
  ['an answer nobody can read', '/show\tGET\ta.Show#show\t-\tx=jump:/show', /cannot read the outcome x=jump:\/show/],
  ['an address listed twice', '/show\tGET\ta.Show#show\t-\t-\n/show\tGET\ta.Show#show\t-\t-', /\/show: listed twice/],
  ['a broken row', '/show GET', /routes\.tsv:1: not a row/],
]) {
  test(`the check of the table reports ${mistake}`, (t) => {
    const root = tree(t, { ...SHOW, 'routes.tsv': `${row}\n` });
    const args = ['--table', path.join(root, 'routes.tsv'), '--java-source', path.join(root, 'java'),
      '--web-source', path.join(root, 'web'), '--fewest', '1'];
    const result = run(NAMES_CHECKED_BY_CI.routes, ...args);
    assert.equal(result.status, expected ? 1 : 0, result.stdout + result.stderr);
    if (expected) assert.match(result.stderr, expected);
  });
}

test('the check of the table refuses a table with too few addresses and one it cannot find', (t) => {
  const root = tree(t, { ...SHOW, 'routes.tsv': '/show\tGET\ta.Show#show\t-\t-\n' });
  const few = run(NAMES_CHECKED_BY_CI.routes, '--table', path.join(root, 'routes.tsv'),
    '--java-source', path.join(root, 'java'), '--web-source', path.join(root, 'web'));
  assert.equal(few.status, 1);
  assert.match(few.stderr, /holds only 1 addresses/);
  assert.equal(run(NAMES_CHECKED_BY_CI.routes, '--table', path.join(root, 'gone.tsv')).status, 1);
});

const CHECKOUT = { 'pom.xml': '<project/>', 'src/main/java/a/Show.java': 'class Show {}' };
for (const [what, files] of [
  ['its configuration', { 'src/main/webapp/WEB-INF/classes/struts-admin.xml': '<struts/>' }],
  ['one of its classes', { 'src/main/java/a/B.java': 'package a;\nimport org.apache.struts2.ActionSupport;\n' }],
  ['a static import', { 'src/test/java/a/B.java': 'import static org.apache.struts2.ServletActionContext.getRequest;\n' }],
  ['OGNL', { 'src/main/java/a/B.java': 'import ognl.Ognl;\n' }],
  ['its tag library', { 'src/main/webapp/a.jsp': '<%@ taglib prefix="s" uri="/struts-tags" %>' }],
  ['its filter', { 'src/main/webapp/WEB-INF/web.xml': '<filter-class>org.apache.struts2.dispatcher.F</filter-class>' }],
  ['its library', { 'pom.xml': '<project>\n<groupId>org.apache.struts</groupId>\n</project>' }],
]) {
  test(`the check that CI runs refuses Struts by ${what}`, (t) => {
    const result = run(NAMES_CHECKED_BY_CI.struts, tree(t, { ...CHECKOUT, ...files }));
    assert.equal(result.status, 1, result.stdout + result.stderr);
    assert.match(result.stdout, /FAIL: .*Struts/);
  });
}

test('the check for Struts passes without it and refuses to check nothing', (t) => {
  assert.equal(run(NAMES_CHECKED_BY_CI.struts).status, 0);
  const notice = { 'src/main/java/a/B.java': '/* Derived from org.apache.struts.util.LabelValueBean. */ class B {}' };
  assert.equal(run(NAMES_CHECKED_BY_CI.struts, tree(t, { ...CHECKOUT, ...notice })).status, 0);
  assert.equal(run(NAMES_CHECKED_BY_CI.struts, tree(t, { 'README.md': '' })).status, 2);
});
