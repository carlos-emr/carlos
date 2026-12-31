/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
// scripts/lib/page-look.js: which attributes become which classes and styles, what stays, and that a browser draws the same.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const {test} = require('node:test');
const {look} = require('./lib/page-look');
const {launchTestChromium} = require('./lib/test-chromium');

const STYLES = fs.readFileSync(path.join(__dirname, '../src/main/webapp/css/carlosPage.css'), 'utf8');
const written = (source) => look(source).page;

test('attributes for the look become classes and styles', () => {
  for (const [old, now] of [
    ['<td align="CENTER" valign=top nowrap>', '<td class="align-center valign-top no-wrap">'],
    ['<td width="40" height="10%" bgcolor="#FFFFFF">', '<td class="bg-white" style="width: 40px; height: 10%">'],
    ['<tr bgcolor=\'#eeeeff\'>', '<tr style="background-color: #eeeeff">'],
    ['<table border="0" cellspacing="0" cellpadding="3" width=100%>', '<table class="cell-spacing-0 cell-padding-3" style="width: 100%">'],
    ['<table border="1" align="center">', '<table class="cell-borders" style="margin-left: auto; margin-right: auto">'],
    ['<body topmargin="0" leftmargin="0" bgproperties="fixed">', '<body style="margin: 0">'],
    ['<br clear="all"/>', '<br style="clear: both"/>'],
    ['<font size="-1" color="red">a</font>', '<span style="font-size: small; color: red">a</span>'],
    ['<center><b>a</b></center>', '<div class="align-center"><b>a</b></div>'],
  ]) {
    assert.equal(written(old), now);
  }
});

test('what the element says itself stays and comes last', () => {
  assert.equal(written('<td class="a" style="width: 1em" width="5" align="left">'), '<td class="align-left a" style="width: 5px; width: 1em">');
  assert.equal(written("<td class='${x ? \"a\" : \"b\"}' align=\"left\">"), "<td class='align-left ${x ? \"a\" : \"b\"}'>");
});

test('an element stays as it is where the tool does not know what it means', () => {
  for (const same of [
    '<td width="${page.width}">', '<td align="<%= a %>">', '<td width="5*">', '<td align="char">', '<table cellpadding="12">', '<td ${a} align="left">',
    '<img width="5" height="5">', '<input size="5">', '<canvas width="5">',
    '<%-- <td align="left"> --%>', '<!-- <td align="left"> -->', '<script>a = \'<td align="left">\';</script>',
    '<font size="${s}">a</font><font color="red">b</font>', '<c:if test="${a}"><center></c:if>',
    // Each of the other three changes what border means: border="0" is what keeps this table without a line.
    '<table border="1" bordercolor="#666">', '<table border="0" bordercolor="#ccc">', '<table border="1" rules="rows">', '<table border="1" frame="box">',
  ]) {
    assert.equal(written(same), same);
  }
  assert.equal(written('<td width="${w}" align="left">'), '<td width="${w}" class="align-left">');
});

test('the tags with an old look are counted, also those that stay', () => {
  assert.equal(look('<td align="left"><td ${a} align="left"><td ${a} id="b"><td width="${w}"><center></center><p class="a">').old, 4);
  assert.equal(look(written('<td align="left"><td width="${w}">')).old, 1);
  assert.equal(look('<table bordercolor="#ccc"><tr bordercolor="#ccc"><td bordercolor="#ccc">').old, 3);
});

test('a browser draws the same', async () => {
  const table = (text) => `<table width="300" cellpadding="4" cellspacing="2" border="1" bgcolor="#ffeeee"><tr bgcolor="white" height="40"><td align="right"
    valign="bottom" width="50%">${text}</td><th nowrap align="left">a b c d e f g h i j k l</th></tr><tr align="center"><td>a</td><td><font face="Arial"
    size="5" color="#00f">b</font></td></tr></table>`;
  const body = `${table('a')}<center><form>${table(table('b'))}</form><p align="right">c</p></center>
    <div align="right"><div>${table('d')}</div></div><h2 align="center">e</h2><table align="center" border="0"><tr><td>f</td></tr></table>`;
  const browser = await launchTestChromium();
  try {
    const page = await browser.newPage();
    for (const start of ['', '<!DOCTYPE html>']) {
      const pictures = [];
      for (const html of [body, `<style>${STYLES}</style>${written(body)}`]) {
        await page.setContent(start + html);
        pictures.push(await page.screenshot({fullPage: true}));
      }
      assert.ok(pictures[0].equals(pictures[1]), `with "${start}"`);
    }
    // Like the attribute, the class is weaker than every style sheet of the page.
    await page.setContent(`<style>${STYLES} td { text-align: left }</style><table><tr><td class="align-right">a</td></tr></table>`);
    assert.equal(await page.locator('td').evaluate((cell) => getComputedStyle(cell).textAlign), 'left');
  } finally {
    await browser.close();
  }
});
