#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
// Disease Registry status transitions and the registry report.
// User path: Schedule ▸ Search ▸ Master Record ▸ E-Chart ▸ Disease Registry
// popup ▸ Code Search / Add / start-date Update / Resolve / Delete; then
// Schedule ▸ Administration ▸ Reports ▸ Disease Registry (iframe) ▸ code
// autocomplete ▸ Add ▸ status filter ▸ Search ▸ Clear.
// Asserts: a multi-code search adds every selected code once; a partial start
// date persists as YYYY-MM-01 plus its partial-date format and redisplays as
// entered, also after Resolve; a date that does not exist is refused with a
// message and changes nothing; an unknown code is refused visibly, and the error page's Resolve
// posts through the oscarDxResearch alias; re-adding a resolved code
// reactivates the same row; Delete from active archives it (status D); the
// report's Active/Resolved/Deleted/All filters list exactly the owned rows
// with DB-identical code, status and start date; Clear empties the code list;
// a quick list chosen in the report adds its codes; a quick list the patient
// registry marks as its default is never preselected in the report, so a
// single-code Add adds only that code, and a list created while the report is
// open appears on its next render (issue #4547).
// Fixtures: owned FAKE- patient, its dxresearch/partial_date rows, a seeded
// quick list FAKE-<hex>; cleanup deletes only those and asserts they are gone.
// Coverage plan: §2.5 dx-registry-status-update.
const { assert, sqlString, withExpectedDialogs } = require('./lib/playwright-harness');
const { clickAndAwaitReload, clickOpensPopupOrNavigates, typeAutocomplete } = require('./lib/playwright-ui');
const { revealAuditLink } = require('./lib/playwright-link-audit');
const { runWorkflow, expectValue } = require('./lib/workflow-session');

const CODES = { '401': 'ESSENTIAL HYPERTENSION', '272': 'DIS OF LIPOID METABOLISM', '496': 'CHR AIRWAY OBSTRUCT' };
// PartialDate.DXRESEARCH / PartialDate.DXRESEARCH_STARTDATE
const PARTIAL = 'table_name=3 AND field_name=4';

/** Wait for the POST the registry's hidden action form sends, by route suffix. */
function awaitUpdate(page, route) {
  return page.waitForRequest(r => r.method() === 'POST' && new URL(r.url()).pathname.endsWith(route));
}

async function workflow(s) {
  const { sql, patient, provider, marker } = s;
  const quickList = `F${marker.slice(-7)}"&`; // Ten-character name with HTML-sensitive characters.
  const alphabeticCode = `P${marker.replace(/[^a-z0-9]/gi, '').slice(-8).toUpperCase()}`;
  const alphabeticDescription = `${marker} mixed-case code`;
  assert(sql.value(`SELECT COUNT(*) FROM ichppccode WHERE ichppccode=${sqlString(alphabeticCode)}`) === '0',
    'The owned alphabetic code already exists');
  const ids = {};
  const status = code => `SELECT status FROM dxresearch WHERE dxresearch_no=${ids[code]} AND demographic_no=${patient}`;
  s.cleanup(() => {
    const owned = sql.rows(`SELECT dxresearch_no FROM dxresearch WHERE demographic_no=${patient}`).map(r => Number(r[0]));
    const list = owned.length ? owned.join(',') : '0';
    sql.execute(`DELETE FROM partial_date WHERE ${PARTIAL} AND table_id IN (${list});
      DELETE FROM dxresearch WHERE demographic_no=${patient};
      DELETE FROM quickList WHERE quickListName=${sqlString(quickList)};
      DELETE FROM quickListUser WHERE quickListName=${sqlString(quickList)};
      DELETE FROM ichppccode WHERE ichppccode=${sqlString(alphabeticCode)} AND description=${sqlString(alphabeticDescription)}`);
    assert(sql.value(`SELECT (SELECT COUNT(*) FROM partial_date WHERE ${PARTIAL} AND table_id IN (${list}))
      + (SELECT COUNT(*) FROM dxresearch WHERE demographic_no=${patient})
      + (SELECT COUNT(*) FROM quickList WHERE quickListName=${sqlString(quickList)})
      + (SELECT COUNT(*) FROM ichppccode WHERE ichppccode=${sqlString(alphabeticCode)})`) === '0', 'Owned registry fixtures were not removed');
  });
  sql.execute(`INSERT INTO ichppccode (ichppccode, description)
    VALUES (${sqlString(alphabeticCode)}, ${sqlString(alphabeticDescription)});
    INSERT INTO quickList (quickListName, createdByProvider, dxResearchCode, codingSystem)
    VALUES (${sqlString(quickList)}, ${sqlString(provider)}, '401', 'icd9'),
      (${sqlString(quickList)}, ${sqlString(provider)}, '250', 'icd9')`);

  const chart = await s.chart();
  const registry = await s.popup(chart, chart.locator('a[onclick*="setupDxResearch"]').first(), 'dx-status-registry');
  const rowOf = code => registry.locator(`#startdate1st${ids[code]}`).locator('xpath=ancestor::tr[1]');

  await s.step('a multi-code search adds every selected code exactly once', async () => {
    await registry.locator('[name="selectedCodingSystem"]').selectOption('icd9');
    for (const [i, code] of Object.keys(CODES).entries()) await registry.locator(`[name="xml_research${i + 1}"]`).fill(code);
    const search = await s.popup(registry, registry.locator('[name="codeSearch"]'), 'dx-status-code-search');
    for (const code of Object.keys(CODES)) {
      assert(await search.locator(`input[name="searchCodes"][value="${code}"]`).isChecked(), `Code search did not preselect ${code}`);
    }
    const closed = search.waitForEvent('close');
    await search.locator('[name="confirm"]').click();
    await closed;
    await clickAndAwaitReload(registry, registry.locator('[name="codeAdd"]'));
    for (const code of Object.keys(CODES)) {
      const rows = sql.rows(`SELECT dxresearch_no, status, providerNo, start_date=CURDATE() FROM dxresearch
        WHERE demographic_no=${patient} AND dxresearch_code='${code}' AND coding_system='icd9'`);
      assert(rows.length === 1 && rows[0][1] === 'A' && rows[0][2] === provider && rows[0][3] === '1',
        `Code ${code} was not added once as an active diagnosis started today by the login`);
      ids[code] = rows[0][0];
      await rowOf(code).waitFor({ state: 'visible' });
    }
  });

  await s.step('a partial start date persists with its format and redisplays as entered', async () => {
    await registry.locator(`#startdate1st${ids['401']}`).click();
    await registry.locator(`#startdatenew${ids['401']}`).fill('2019-03');
    const posted = awaitUpdate(registry, '/oscarResearch/dxresearch/dxResearchUpdate');
    await clickAndAwaitReload(registry, rowOf('401').getByRole('link', { name: 'Update', exact: true }));
    await posted;
    await expectValue(sql, `SELECT CONCAT(start_date, status) FROM dxresearch WHERE dxresearch_no=${ids['401']}`, '2019-03-01A',
      'Start-date update did not persist the first of the month on the still-active row');
    assert(sql.value(`SELECT format FROM partial_date WHERE ${PARTIAL} AND table_id=${ids['401']}`) === 'YYYY-MM',
      'Start-date update did not record the year-month precision');
    assert((await registry.locator(`#startdate1st${ids['401']}`).innerText()).trim() === '2019-03',
      'The registry does not redisplay the partial start date as entered');
  });

  await s.step('a start date that does not exist is refused visibly and changes nothing', async () => {
    await registry.locator(`#startdate1st${ids['401']}`).click();
    await registry.locator(`#startdatenew${ids['401']}`).fill('2019-02-30');
    await clickAndAwaitReload(registry, rowOf('401').getByRole('link', { name: 'Update', exact: true }));
    assert((await registry.locator('.action-errors').innerText()).includes('2019-02-30'), 'The refused start date produced no visible error');
    assert(sql.value(`SELECT CONCAT(d.start_date, d.status, p.format) FROM dxresearch d JOIN partial_date p ON p.table_id=d.dxresearch_no
      WHERE d.dxresearch_no=${ids['401']} AND p.table_name=3 AND p.field_name=4`) === '2019-03-01AYYYY-MM',
      'The refused start date changed the stored date or its precision');
    assert((await registry.locator(`#startdate1st${ids['401']}`).innerText()).trim() === '2019-03',
      'The page with the message does not show the stored start date');
  });

  await s.step('an unknown code is refused visibly and the error page resolves through its own route', async () => {
    await registry.locator('[name="xml_research1"]').fill('Z9Z9');
    for (const i of [2, 3, 4, 5]) await registry.locator(`[name="xml_research${i}"]`).fill('');
    await clickAndAwaitReload(registry, registry.locator('[name="codeAdd"]'));
    assert((await registry.locator('.action-errors').innerText()).includes('Z9Z9'), 'Unknown code produced no visible error');
    assert(sql.value(`SELECT COUNT(*) FROM dxresearch WHERE demographic_no=${patient}`) === '3', 'An unknown code changed the registry');
    const posted = awaitUpdate(registry, '/oscarResearch/oscarDxResearch/dxResearchUpdate');
    await clickAndAwaitReload(registry, rowOf('272').getByRole('link', { name: 'Resolve', exact: true }));
    await posted;
    await expectValue(sql, `SELECT status FROM dxresearch WHERE dxresearch_no=${ids['272']}`, 'C', 'Resolve from the error page did not persist');
    assert(await rowOf('272').getByRole('link', { name: 'Resolve', exact: true }).count() === 0, 'A resolved diagnosis still offers Resolve');
  });

  await s.step('re-adding a resolved code reactivates the same row instead of duplicating it', async () => {
    await registry.locator('[name="xml_research1"]').fill('272');
    await clickAndAwaitReload(registry, registry.locator('[name="codeAdd"]'));
    await expectValue(sql, status('272'), 'A', 'Re-adding a resolved code did not reactivate it');
    assert(sql.value(`SELECT COUNT(*) FROM dxresearch WHERE demographic_no=${patient} AND dxresearch_code='272'`) === '1',
      'Re-adding a resolved code created a duplicate row');
    await rowOf('272').getByRole('link', { name: 'Resolve', exact: true }).waitFor({ state: 'visible' });
  });

  await s.step('Resolve keeps an approximate start date approximate', async () => {
    await clickAndAwaitReload(registry, rowOf('401').getByRole('link', { name: 'Resolve', exact: true }));
    await expectValue(sql, `SELECT CONCAT(start_date, status) FROM dxresearch WHERE dxresearch_no=${ids['401']}`, '2019-03-01C',
      'Resolve did not persist or changed the start date');
    assert(sql.value(`SELECT format FROM partial_date WHERE ${PARTIAL} AND table_id=${ids['401']}`) === 'YYYY-MM',
      'Resolve turned a year-and-month start date into an exact one');
    const resolved = await registry.locator('#displayDxCodeTable tr').filter({ has: registry.locator('td', { hasText: /^401$/ }) }).innerText();
    assert(resolved.includes('2019-03') && !resolved.includes('2019-03-01'), 'The resolved diagnosis does not show its approximate start date');
    await registry.locator('[name="xml_research1"]').fill('401');
    await clickAndAwaitReload(registry, registry.locator('[name="codeAdd"]'));
    await expectValue(sql, status('401'), 'A', 'Re-adding the resolved code did not reactivate it');
  });

  await s.step('Delete from active archives directly and Resolve changes only its own row', async () => {
    const remove = registry.locator(`a[onclick*="'D','','${ids['272']}'"]`);
    const asked = await withExpectedDialogs(registry, () => clickAndAwaitReload(registry, remove));
    assert(asked.length === 1 && asked[0].type === 'confirm', 'Delete from active did not ask for confirmation');
    await expectValue(sql, status('272'), 'D', 'Delete from active did not archive the diagnosis');
    assert(await registry.locator(`#startdate1st${ids['272']}`).count() === 0, 'Deleted diagnosis is still listed');
    await clickAndAwaitReload(registry, rowOf('496').getByRole('link', { name: 'Resolve', exact: true }));
    await expectValue(sql, status('496'), 'C', 'Resolve did not persist');
    assert(['401', '272', '496'].map(c => sql.value(status(c))).join('') === 'ADC', 'A status change touched another diagnosis');
    await registry.close();
  });

  const { page: admin } = await clickOpensPopupOrNavigates(s.schedule, s.schedule.locator('#admin-panel,#admin2').first(),
    { context: s.context, recorder: s.recorder, label: 'dx-report-administration', timeout: 20000 });
  const link = admin.getByRole('link', { name: 'Disease Registry', exact: true, includeHidden: true });
  await revealAuditLink(admin, link, 20000);
  await link.click();
  const iframe = admin.locator('#dynamic-content iframe').first();
  await iframe.waitFor();
  const report = await (await iframe.elementHandle()).contentFrame();
  assert(report, 'Disease Registry report iframe did not load');
  async function submit(control) {
    const navigated = admin.waitForEvent('framenavigated', { predicate: f => f === report });
    await control.click();
    await navigated;
    await report.waitForLoadState('networkidle').catch(() => {});
  }
  const codeRows = () => report.locator('table#codeSearch tbody tr').filter({ has: report.locator('td') });

  await s.step('code autocomplete (dxCodeSearchICD9JSON) adds each owned code to the search', async () => {
    await report.locator('#codesearch').waitFor({ state: 'visible' });
    for (const [code, description] of Object.entries(CODES)) {
      await report.locator('#codingSystem').selectOption('icd9');
      await typeAutocomplete(report, '#codesearch', description, { option: new RegExp(`^${code}: `) });
      assert(await report.locator('#codesearch').inputValue() === code, `Autocomplete did not fill code ${code}`);
      await submit(report.getByRole('button', { name: 'Add', exact: true }));
      const row = codeRows().filter({ has: report.locator('td', { hasText: new RegExp(`^${code}$`) }) });
      await row.waitFor({ state: 'visible' });
      assert((await row.innerText()).includes(description), `Search list lost the description of ${code}`);
    }
    assert(await codeRows().count() === 3, 'The search list does not hold exactly the three added codes');
  });

  await s.step('status filters list exactly the owned rows with database-identical fields', async () => {
    await report.locator('#provider_no').selectOption(provider);
    const expected = { Active: ['401'], Resolved: ['496'], Deleted: ['272'], ALL: ['272', '401', '496'] };
    for (const [radio, codes] of Object.entries(expected)) {
      await report.getByLabel(radio, { exact: true }).check();
      await submit(report.getByRole('button', { name: 'Search', exact: true }));
      await report.locator('#listview_filter input').fill(marker);
      const rows = await report.locator('#listview tbody tr').evaluateAll(trs => trs
        .map(tr => [...tr.querySelectorAll('td')].map(td => td.textContent.trim())).filter(cells => cells.length >= 11));
      const seen = rows.map(c => `${c[7]}|${c[6]}|${c[10]}|${c[8]}`).sort();
      const db = sql.rows(`SELECT dxresearch_code, coding_system, status, start_date FROM dxresearch
        WHERE demographic_no=${patient} AND dxresearch_code IN (${codes.map(sqlString).join(',')}) ORDER BY dxresearch_code`)
        .map(r => r.join('|'));
      assert(JSON.stringify(seen) === JSON.stringify(db.sort()), `The ${radio} filter does not list exactly the owned rows as stored`);
    }
  });

  await s.step('Clear empties the code search list', async () => {
    await submit(report.getByRole('button', { name: 'Clear', exact: true }));
    assert(await codeRows().count() === 0, 'Clear left codes in the search list');
  });

  await s.step('a named quick list adds every code once even when it overlaps existing criteria', async () => {
    const diagnosesBefore = sql.rows(`SELECT dxresearch_no,dxresearch_code,status FROM dxresearch
      WHERE demographic_no=${patient} ORDER BY dxresearch_no`);
    await report.locator('#codingSystem').selectOption('icd9');
    await typeAutocomplete(report, '#codesearch', CODES['401'], { option: /^401: / });
    await submit(report.getByRole('button', { name: 'Add', exact: true }));
    assert(await codeRows().count() === 1, 'Individual code was not retained before applying a quick list');
    for (let attempt = 0; attempt < 2; attempt++) {
      await report.locator('select[name="quickListName"]').selectOption(quickList);
      assert((await report.locator('select[name="quickListName"] option:checked').innerText()).trim() === quickList,
        'Report changed the literal quick-list label');
      await submit(report.getByRole('button', { name: 'Add', exact: true }));
      assert(await codeRows().count() === 2, 'Applying the quick list lost codes or duplicated criteria');
      for (const code of ['250', '401']) {
        const row = codeRows().filter({ has: report.locator('td', { hasText: new RegExp(`^${code}$`) }) });
        assert(await row.count() === 1, `Quick-list code ${code} was not added exactly once`);
      }
    }
    assert(JSON.stringify(sql.rows(`SELECT dxresearch_no,dxresearch_code,status FROM dxresearch
      WHERE demographic_no=${patient} ORDER BY dxresearch_no`)) === JSON.stringify(diagnosesBefore),
      'Changing report criteria modified the patient registry');
    await submit(report.getByRole('button', { name: 'Clear', exact: true }));
    assert(await codeRows().count() === 0, 'Clear left quick-list criteria behind');
  });
  await s.step('manual alphabetic codes and stored quick-list codes merge without case duplicates', async () => {
    const diagnosesBefore = sql.rows(`SELECT dxresearch_no,dxresearch_code,status FROM dxresearch
      WHERE demographic_no=${patient} ORDER BY dxresearch_no`);
    sql.execute(`INSERT INTO quickList (quickListName,createdByProvider,dxResearchCode,codingSystem)
      VALUES (${sqlString(quickList)},${sqlString(provider)},${sqlString(alphabeticCode)},'ichppccode')`);
    await report.locator('#codingSystem').selectOption('ichppccode');
    await report.locator('#codesearch').fill(alphabeticCode.toLowerCase());
    await submit(report.getByRole('button', { name: 'Add', exact: true }));
    assert(await codeRows().count() === 1 && (await codeRows().innerText()).includes(alphabeticDescription),
      'The lowercase manual code was not accepted by the database lookup');
    for (let attempt = 0; attempt < 2; attempt++) {
      await report.locator('select[name="quickListName"]').selectOption(quickList);
      await submit(report.getByRole('button', { name: 'Add', exact: true }));
      assert(await codeRows().count() === 3, 'Mixed-case list/manual codes produced duplicate report criteria');
      // alphabeticCode is built from the run marker with every non-[a-z0-9] character removed, so the
      // pattern is a literal alphanumeric anchor with no regex metacharacters to backtrack on.
      const matching = codeRows().filter({ has: report.locator('td', { hasText: new RegExp(`^${alphabeticCode}$`, 'i') }) }); // nosemgrep: javascript.lang.security.audit.detect-non-literal-regexp.detect-non-literal-regexp -- alphabeticCode is alphanumeric only (line 36), so no ReDoS is possible
      assert(await matching.count() === 1, 'The alphabetic code appears more than once');
    }
    assert(JSON.stringify(sql.rows(`SELECT dxresearch_no,dxresearch_code,status FROM dxresearch
      WHERE demographic_no=${patient} ORDER BY dxresearch_no`)) === JSON.stringify(diagnosesBefore),
      'Case-insensitive report criteria changed patient diagnoses');
    await submit(report.getByRole('button', { name: 'Clear', exact: true }));
    assert(await codeRows().count() === 0, 'Clear left alphabetic criteria behind');
  });
  // Issue #4547: the patient registry stores a quick-list handler that marks a default list
  // selected. Opened while the report is up, it must not preselect that list in the report,
  // or the next single-code Add posts the whole list with it.
  await s.step('a quick list the patient registry marks is never preselected in the report', async () => {
    const echart = await s.chart();
    const again = await s.popup(echart, echart.locator('a[onclick*="setupDxResearch"]').first(), 'dx-status-registry-reopen');
    const markedOption = again.locator('#dxCodeQuicklist select[name="quickList"] option[selected]');
    assert(await markedOption.count() >= 1, 'Precondition: the patient registry did not mark a default quick list');
    const marked = await markedOption.first().getAttribute('value');
    await again.close();
    // The report rebuilds its lists for every render, so one created while it is open appears
    // on its next Add. The name is the run marker's hex tail, safe in a CSS attribute selector.
    const created = `F${marker.slice(-7)}N`;
    s.cleanup(() => {
      sql.execute(`DELETE FROM quickList WHERE quickListName=${sqlString(created)}`);
      assert(sql.value(`SELECT COUNT(*) FROM quickList WHERE quickListName=${sqlString(created)}`) === '0',
        'The quick list created while the report was open was not removed');
    });
    sql.execute(`INSERT INTO quickList (quickListName, createdByProvider, dxResearchCode, codingSystem)
      VALUES (${sqlString(created)}, ${sqlString(provider)}, '496', 'icd9')`);
    const createdOption = report.locator(`select[name="quickListName"] option[value="${created}"]`);
    // The registry may mark more than one list; the report's own value is what an Add posts.
    const preselected = () => report.locator('select[name="quickListName"]').inputValue();
    const added = [];
    for (const code of ['401', '272']) {
      await report.locator('#codingSystem').selectOption('icd9');
      await typeAutocomplete(report, '#codesearch', CODES[code], { option: new RegExp(`^${code}: `) });
      const before = await preselected();
      assert(before === '', `Before adding ${code} the report preselected quick list "${before}" (registry marked "${marked}")`);
      await submit(report.getByRole('button', { name: 'Add', exact: true }));
      added.push(code);
      const shown = await codeRows().evaluateAll(trs => trs.map(tr => tr.querySelectorAll('td')[1].textContent.trim()));
      assert(JSON.stringify(shown.sort()) === JSON.stringify([...added].sort()),
        `A single-code Add of ${code} added other criteria: ${shown.join(',')}`);
      const after = await preselected();
      assert(after === '', `After adding ${code} the report preselected quick list "${after}" (registry marked "${marked}")`);
      assert(await createdOption.count() === 1, `After adding ${code} the report does not offer the quick list created while it was open`);
    }
    await submit(report.getByRole('button', { name: 'Clear', exact: true }));
    assert(await codeRows().count() === 0, 'Clear left single-code criteria behind');
  });
}

if (require.main === module) runWorkflow('dx-registry-status-update', workflow);
module.exports = { workflow };
