#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
// prevention-partial-date: preventions whose date is known only to the year, or the year and month,
// as older CDS imports stored them (PreventionData.setPreventionDate: preventions.prevention_date is the
// first day of the period, and partial_date table 4 / field 7 holds YYYY or YYYY-MM).
// CARLOS does not take year-only prevention dates from the web form: its Date is a required
// <input type="date"> (AddPreventionData.jsp), which cannot hold "2019", so a year-only record must be
// given a full date before it can be saved again. The form shows the recorded date beside the box and
// starts the comments with a note that the exact day is unknown, which the user can take out.
// User path: E-Chart ▸ Preventions ▸
//   1. the year-only and year-and-month preventions are listed with "Date: 2019" and "Date: 2019-05";
//   2. a prevention with a full date still opens with a date picker holding that date;
//   3. the year-and-month prevention ▸ type the full date 2019-05-20 ▸ Save: it is saved as that day,
//      with the note in its comments;
//   4. the year-only prevention ▸ change only its comment ▸ Save: the empty, required Date box refuses
//      the save and nothing changes; then type the full date 2019-03-12 in the same editor ▸ Save: it is
//      saved as that day with the comment, and no active prevention keeps a year-only date.
//   5. a new CDS year-only import opens with January 1 and saves a comment-only edit.
// echart-prevention-row-links posts the edit form's fields directly; prevention-lifecycle covers edits
// with full dates.
// Fixtures: the owned FAKE- patient, two Inf preventions seeded by SQL with their partial_date rows and
// two with full dates (including a CDS placeholder). Cleanup deletes the patient's preventions,
// their ext rows and their partial_date rows, and asserts none remain.
const { assert, sqlString } = require('./lib/playwright-harness');
const { runWorkflow, expectValue } = require('./lib/workflow-session');

const PREVENTION = 4;
const PREVENTION_DATE = 7;

async function workflow(s) {
  const { sql, patient, provider, marker } = s;
  const owned = `SELECT id FROM preventions WHERE demographic_no=${patient}`;
  s.cleanup(() => {
    sql.execute(`DELETE FROM partial_date WHERE table_name=${PREVENTION} AND table_id IN (${owned});
      DELETE x FROM preventionsExt x JOIN preventions p ON p.id=x.prevention_id WHERE p.demographic_no=${patient};
      DELETE FROM preventions WHERE demographic_no=${patient}`);
    assert(sql.value(`SELECT COUNT(*) FROM preventions WHERE demographic_no=${patient}`) === '0', 'Owned preventions were not removed');
  });
  const seed = (date, format, clinician = provider) => {
    const id = sql.value(`INSERT INTO preventions(demographic_no,creation_date,prevention_date,provider_no,prevention_type,
        deleted,refused,never,creator,lastUpdateDate)
      VALUES(${patient},NOW(),${sqlString(`${date} 00:00:00`)},${sqlString(clinician)},'Inf','0','0','0',${sqlString(provider)},NOW());
      SELECT LAST_INSERT_ID()`);
    assert(/^[1-9]\d*$/.test(id || ''), `The ${format} prevention fixture was not created`);
    if (format) sql.execute(`INSERT INTO partial_date (table_name,table_id,field_name,format)
      VALUES (${PREVENTION},${id},${PREVENTION_DATE},${sqlString(format)})`);
    return id;
  };
  const yearOnly = seed('2019-01-01', 'YYYY');
  const yearMonth = seed('2019-05-01', 'YYYY-MM');
  const fullDate = seed('2019-06-15', null);
  /** The active preventions of the patient, as `date|format|comments`. */
  const active = () => sql.rows(`SELECT CONCAT(DATE(p.prevention_date),'|',IFNULL(pd.format,'full'),'|',IFNULL(x.val,''))
    FROM preventions p
    LEFT JOIN partial_date pd ON pd.table_name=${PREVENTION} AND pd.field_name=${PREVENTION_DATE} AND pd.table_id=p.id
    LEFT JOIN preventionsExt x ON x.prevention_id=p.id AND x.keyval='comments'
    WHERE p.demographic_no=${patient} AND p.deleted='0' ORDER BY p.prevention_date`).map(([row]) => row);

  const chart = await s.chart();
  const index = await s.popup(chart, chart.locator('a[onclick*="ViewPreventionIndex"]').first(), 'prevention-index');
  const link = id => index.locator(`[onclick*="ViewAddPreventionData"][onclick*="id=${id}"]`).first();
  /** Opens a prevention's edit form. A save reloads the Preventions page by itself, so wait for the
   *  prevention's link there, and reload only if it has not appeared. */
  const edit = async (id, label) => {
    await index.waitForLoadState('load');
    if (!(await link(id).waitFor({ state: 'visible', timeout: 10000 }).then(() => true, () => false))) {
      await index.reload({ waitUntil: 'load' });
      await link(id).waitFor({ state: 'visible', timeout: 10000 });
    }
    return s.popup(index, link(id), label);
  };
  /** Clicks Save; resolves true when the editor closed (saved), false when the form kept it open. */
  const save = async editor => {
    await editor.locator('input[type="submit"][name="action"]').first().click();
    if (!editor.isClosed()) await editor.waitForEvent('close', { timeout: 5000 }).catch(() => {});
    return editor.isClosed();
  };
  const note = recorded => `Recorded date was ${recorded.length === 4 ? 'year-only' : 'year and month only'}: ${recorded}; the exact day is unknown.`;
  /** The editor shows the recorded partial date beside the Date box and a note about it in the comments. */
  const expectRecorded = async (editor, recorded) => {
    const found = { hint: await editor.locator('[id^="recordedDate"]').innerText(), comments: await editor.locator('[name="comments"]').inputValue() };
    assert(found.hint.includes(`Recorded date: ${recorded}.`) && found.comments === note(recorded),
      `The editor of a ${recorded} prevention shows ${JSON.stringify(found)}`);
  };
  const activeCount = () => sql.value(`SELECT COUNT(*) FROM preventions WHERE demographic_no=${patient} AND deleted='0'`);

  await s.step('year-only and year-and-month preventions are listed with their partial dates', async () => {
    for (const [id, expected] of [[yearOnly, '2019'], [yearMonth, '2019-05']]) {
      const text = (await link(id).innerText()).replace(/\s+/g, ' ');
      assert(new RegExp(`Date: ${expected}(\\s|$)`).test(text), `The Preventions page lists a ${expected} prevention as ${JSON.stringify(text.trim())}`);
    }
  });

  await s.step('a prevention with a full date still opens with a date picker holding that date', async () => {
    const editor = await edit(fullDate, 'prevention-editor-full');
    const box = editor.locator('#prevDate');
    const found = { type: await box.getAttribute('type'), value: await box.inputValue() };
    assert(found.type === 'date' && found.value === '2019-06-15', `The full-date prevention's Date box is ${JSON.stringify(found)}`);
    await editor.close();
  });

  await s.step('typing a full date over a year-and-month prevention saves that day', async () => {
    const editor = await edit(yearMonth, 'prevention-editor-month');
    await expectRecorded(editor, '2019-05');
    await editor.locator('#prevDate').fill('2019-05-20');
    assert(await save(editor), 'The edit with a full date was not saved');
    await expectValue(sql, `SELECT COUNT(*) FROM preventions WHERE id=${yearMonth} AND deleted='1'`, '1', 'The edit did not replace the prevention');
    const rows = active();
    assert(rows.includes(`2019-05-20|full|${note('2019-05')}`), `After the edit the active preventions are ${JSON.stringify(rows)}`);
  });

  await s.step('a year-only prevention cannot be saved year-only; typing a full date saves that day', async () => {
    const editor = await edit(yearOnly, 'prevention-editor');
    const comment = `${marker} FAKE A &amp; B`;
    const box = editor.locator('#prevDate');
    const found = { type: await box.getAttribute('type'), required: await box.evaluate(el => el.required), value: await box.inputValue() };
    assert(found.type === 'date' && found.required && found.value === '',
      `The year-only prevention's Date box is ${JSON.stringify(found)}, not an empty required date picker`);
    await expectRecorded(editor, '2019');
    const before = active();
    // Typing over the comments takes the note out, as a user who knows the exact day would.
    await editor.locator('[name="comments"]').fill(comment);
    const saved = await save(editor);
    const why = saved ? '' : await box.evaluate(el => el.validationMessage || '');
    assert(!saved && why !== '', `Saving the year-only prevention without a full date was ${saved ? 'accepted' : 'refused with no message'}`);
    assert(sql.value(`SELECT deleted FROM preventions WHERE id=${yearOnly}`) === '0'
      && JSON.stringify(active()) === JSON.stringify(before),
      `The refused save changed the preventions: ${JSON.stringify(before)} became ${JSON.stringify(active())}`);
    // The same editor, with a full date: the refusal must not block the next submit. An edit replaces
    // the prevention: the old row is marked deleted and a new one is added without a partial_date row.
    await box.fill('2019-03-12');
    assert(await save(editor), 'The edit with a full date was not saved');
    await expectValue(sql, `SELECT COUNT(*) FROM preventions WHERE id=${yearOnly} AND deleted='1'`, '1', 'The edit did not replace the prevention');
    const rows = active();
    assert(rows.includes(`2019-03-12|full|${comment}`) && !rows.some(row => row.includes('|YYYY|')),
      `After the edit the active preventions are ${JSON.stringify(rows)}`);

    // The default install shows a footnote instead of inline comments. Read
    // the rendered text, including the literal entity, on the surface in use.
    const replacement = sql.value(`SELECT id FROM preventions WHERE demographic_no=${patient}
      AND deleted='0' AND prevention_type='Inf' AND DATE(prevention_date)='2019-03-12'`);
    assert(/^[1-9]\d*$/.test(replacement), 'The full-date replacement is missing');
    const procedure = index.locator(`.preventionProcedure[onclick*="id=${replacement}&"]`);
    await procedure.waitFor({ state: 'visible' });
    await index.waitForLoadState('load');
    const inline = procedure.locator('.comments');
    if (await inline.isVisible()) {
      assert((await inline.innerText()).trim() === comment, 'The inline comment changed the saved text');
    } else {
      const footnote = procedure.locator('.footnote').filter({ hasText: /^1$/ });
      await footnote.waitFor({ state: 'visible' });
      // Scrolling dismisses the tooltip. Finish the reload and scroll before
      // entering the marker so the application sees a fresh mouseover.
      await footnote.scrollIntoViewIfNeeded();
      await index.mouse.move(0, 0);
      await footnote.hover();
      const tooltip = index.locator('#carlos-tooltip .carlos-tooltip-body');
      await tooltip.waitFor({ state: 'visible' });
      assert((await tooltip.innerText()).split('\n').includes(comment), 'The tooltip changed the saved comment');
    }
  });

  await s.step('a CDS first-day placeholder accepts a comment-only edit', async () => {
    // Match the importer, including an empty administering provider and no partial_date.
    const id = seed('2019-01-01', null, '');
    const comments = 'Source notes\nImported date was year-only: 2019. January 1 is a placeholder; the exact date is unknown.';
    sql.execute(`INSERT INTO preventionsExt (prevention_id,keyval,val) VALUES
      (${id},'cdsName','FAKE vaccine'),(${id},'cdsDatePrecision','YEAR'),
      (${id},'cdsDateOriginal','2019'),(${id},'comments',${sqlString(comments)})`);
    await index.reload({ waitUntil: 'load' });
    const editor = await edit(id, 'prevention-editor-import');
    assert(await editor.locator('#prevDate').inputValue() === '2019-01-01', 'The imported January 1 date is missing');
    const field = editor.locator('[name="comments"]');
    assert(await field.inputValue() === comments, 'The original notes and the date note should appear once');
    const changed = `${comments}\n${marker}`;
    await field.fill(changed);
    assert(await save(editor), 'The comment-only edit was refused');
    await expectValue(sql, `SELECT COUNT(*) FROM preventions WHERE id=${id} AND deleted='1'`, '1', 'The imported row was not replaced');
    assert(active().some(row => row.replace(/\r\n/g, '\n') === `2019-01-01|full|${changed}`),
      'The replacement did not preserve the date and edited comments');
  });
}

if (require.main === module) runWorkflow('prevention-partial-date', workflow, { openPatient: true });
module.exports = { workflow };
