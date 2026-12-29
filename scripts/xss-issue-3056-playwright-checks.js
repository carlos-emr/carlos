#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Targeted live regression checks for application XSS and hardening fixes tracked under #3056:
 *   - #2766 providerSignature.jsp: literal encoding of stored provider signature via EnterSignature
 *   - #2775 providerAddress.jsp: htmlAttribute & html encoding via EditAddress
 *   - #2773 HelpHtmlSanitizer + mainMenu.jsp + resourcebaseurl.jsp: stripping active HTML/JS while keeping rich formatting
 *   - #2778 ProviderViewController (/saveWorkView): GET 405, invalid view_name 400, allowlisted tickler persistence only
 *   - #2776 preference_action.jsp (/provider/ViewPreferenceAction): POST without provider_no returns 400
 *   - #2426 demographicswipe.jsp (/demographic/ValidateSwipeCard): encoding parsed track fields & the values Confirm passes to Attach()
 *   - #5837 formGrowth0_36.jsp: htmlAttribute encoding across saved form fields & clean Save/reopen round-trip
 *   - #5962 antenatalplanner.jsp & antenatalplannerprint.jsp: safe JSON checkbox restoration without XML-in-JS/HTML
 */
'use strict';

const { randomInt } = require('node:crypto');
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const { revealAuditLink } = require('./lib/playwright-link-audit');
const { csrfToken } = require('./lib/front-door-checks');
const { runWorkflow } = require('./lib/workflow-session');
const { throwawayLoginFixture } = require('./lib/throwaway-login-fixture');

const TIMEOUT = 20000;
const HELP_PROPERTY_NAMES = ['resource_baseurl', 'resource_helpHtml'];

function luhnHin() {
  const body = Array.from({ length: 9 }, (_, i) => (i === 0 ? 9 : randomInt(10))).join('');
  let sum = 0;
  for (let i = 0; i < 9; i++) {
    let digit = Number(body[i]);
    if (i % 2 === 0) {
      digit *= 2;
      if (digit > 9) digit -= 9;
    }
    sum += digit;
  }
  return body + String((10 - (sum % 10)) % 10);
}

function buildTrack({ hin, last, first, sex = '2', dob = '19800102', version = 'AB', expiry = '3012', issued = '250115' }) {
  const name = `${last}/${first}`.padEnd(26, ' ');
  h.assert(name.length === 26, `Synthetic magnetic stripe name must be 26 chars, got ${name.length}`);
  const stripe = `%b610054${hin}^${name}^${expiry}000${sex}${dob}${version}00000${issued}000?`;
  h.assert(stripe.length === 79, `Synthetic stripe must be 79 chars, got ${stripe.length}`);
  return stripe;
}

function snapshotPropertyRows(sql) {
  const inList = `(${HELP_PROPERTY_NAMES.map(h.sqlString).join(',')})`;
  const cols = ['name', 'value', 'provider_no']
    .map(col => `IF(${col} IS NULL,'N',CONCAT('X',HEX(${col})))`)
    .join(',');
  return sql.rows(`SELECT id,${cols} FROM property WHERE name IN ${inList} ORDER BY id`);
}

function restorePropertyRows(sql, rows) {
  const inList = `(${HELP_PROPERTY_NAMES.map(h.sqlString).join(',')})`;
  const literal = cell => (cell === 'N' ? 'NULL' : `UNHEX('${cell.slice(1)}')`);
  const inserts = rows.map(([id, ...cells]) =>
    `INSERT INTO property(id,name,value,provider_no) VALUES(${Number(id)},${cells.map(literal).join(',')})`
  );
  sql.execute([`DELETE FROM property WHERE name IN ${inList}`, ...inserts].join(';'));
}

async function saveShot(page, baseName) {
  const dir = process.env.ISSUE_3056_SCREENSHOT_DIR;
  if (!dir) return;
  await page.setViewportSize({ width: 1280, height: 800 }).catch(() => {});
  await page.screenshot({ path: h.buildArtifactPath(dir, baseName, '.png'), fullPage: false });
}

async function assertNoScriptTrap(page, label) {
  const trapped = await page.evaluate(() => Boolean(window.__xss3056));
  h.assert(!trapped, `${label}: injected script executed (window.__xss3056 was truthy)`);
}

async function workflow(s) {
  const { config, sql, patient, marker, recorder } = s;

  // Throwaway provider login for isolated signature/address/view/preference checks
  const fixture = throwawayLoginFixture({ sql, marker, provider: s.provider, testUser: config.testUser });
  s.cleanup(() => fixture.cleanup());
  s.cleanup(() => {
    if (!fixture.providerNo) return;
    const owner = h.sqlString(fixture.providerNo);
    sql.execute(`DELETE FROM view WHERE providerNo=${owner};
      DELETE FROM providerExt WHERE provider_no=${owner};
      DELETE FROM property WHERE provider_no=${owner};
      DELETE FROM ProviderPreferenceAppointmentScreenQuickLink WHERE providerNo=${owner};
      DELETE FROM ProviderPreference WHERE providerNo=${owner}`);
    h.assert(
      sql.value(`SELECT COUNT(*) FROM view WHERE providerNo=${owner}`) === '0',
      'Throwaway provider view rows were not removed'
    );
  });

  // Owned clinical form/planner cleanup registered before writes
  const growthRegName = `${marker} G36`;
  const growthRegValue = `../form/formGrowth0_36.jsp?fixture=${marker}&demographic_no=`;
  s.cleanup(() => {
    sql.execute(`DELETE FROM desaprisk WHERE demographic_no=${patient};
      DELETE FROM formGrowth0_36 WHERE demographic_no=${patient};
      DELETE FROM encounterForm WHERE form_name=${h.sqlString(growthRegName)} AND form_value=${h.sqlString(growthRegValue)}`);
    h.assert(
      sql.value(`SELECT (SELECT COUNT(*) FROM desaprisk WHERE demographic_no=${patient})
        + (SELECT COUNT(*) FROM formGrowth0_36 WHERE demographic_no=${patient})
        + (SELECT COUNT(*) FROM encounterForm WHERE form_value=${h.sqlString(growthRegValue)})`) === '0',
      'Owned Growth 0-36 / Antenatal Planner fixture rows were not removed'
    );
  });

  fixture.create();

  const throwawayContext = await h.newContext(s.context.browser(), config);
  throwawayContext.setDefaultTimeout(TIMEOUT);
  throwawayContext.on('page', page => h.wireStrictPage(page, 'throwaway-3056', recorder));
  try {
    const tSchedule = await h.login(throwawayContext, { ...config, testUser: fixture.username }, recorder, {
      label: 'throwaway-3056-login',
    });

    await s.step('#2766 providerSignature.jsp encodes markup in stored provider signature', async () => {
      const prefs = await ui.clickOpensPopup(
        tSchedule,
        tSchedule.getByTitle(/Edit your personal setting/i).first(),
        { context: throwawayContext, recorder, label: 'throwaway-prefs', timeout: TIMEOUT }
      );
      const editSigLink = prefs.locator('a[href$="/provider/ViewEditSignature"]');
      await revealAuditLink(prefs, editSigLink, TIMEOUT);
      const sigEditor = await ui.clickOpensPopup(prefs, editSigLink, {
        context: throwawayContext,
        recorder,
        label: 'edit-signature',
        timeout: TIMEOUT,
      });

      const sigPayload = `${marker} Dr. <i data-xp="sig">"O'Brien"</i>`;
      await sigEditor.locator('#signature').fill(sigPayload);
      await ui.clickAndAwaitReload(sigEditor, sigEditor.locator('input[type="submit"]'), {
        label: 'save signature',
      });
      h.assert(h.pathOnly(sigEditor.url()).endsWith('/EnterSignature'), 'Signature form did not land on /EnterSignature');

      const sigCheck = await sigEditor.evaluate(expected => {
        const u = document.querySelector('td.MainTableRightColumn u');
        return {
          text: u ? u.textContent.trim() : '',
          injectedCount: document.querySelectorAll('[data-xp]').length,
          matches: u ? u.textContent.trim() === expected : false,
        };
      }, sigPayload);
      h.assert(sigCheck.injectedCount === 0, 'providerSignature.jsp injected unescaped HTML into the DOM');
      h.assert(sigCheck.matches, `providerSignature.jsp altered signature text: ${sigCheck.text}`);
      await assertNoScriptTrap(sigEditor, '#2766 providerSignature');
      await saveShot(sigEditor, 'provider-signature');

      await sigEditor.close();
      await prefs.close();
    });

    await s.step('#2775 providerAddress.jsp encodes address inputs and completion summary', async () => {
      const addrPage = await throwawayContext.newPage();
      try {
        await addrPage.addInitScript(() => { window.__xss3056 = 0; });
        await h.gotoApp(addrPage, config.baseUrl, '/EditAddress');

        const vals = {
          address: `100 "Main" <i data-xp="a1">St</i>`,
          city: `North 'York' & Co`,
          province: `ON"<i data-xp="a2">`,
          postal: `M5V"<>2T6`,
        };
        for (const [field, value] of Object.entries(vals)) {
          await addrPage.locator(`input[name="${field}"]`).fill(value);
        }
        await ui.clickAndAwaitReload(addrPage, addrPage.locator('input[type="submit"]'), {
          label: 'save provider address',
        });

        const summaryCheck = await addrPage.evaluate(expected => ({
          injectedCount: document.querySelectorAll('[data-xp]').length,
          bodyText: document.body.innerText,
          hasAll: Object.values(expected).every(val => document.body.innerText.includes(val)),
        }), vals);
        h.assert(summaryCheck.injectedCount === 0, 'providerAddress.jsp injected unescaped HTML into completion summary');
        h.assert(summaryCheck.hasAll, 'providerAddress.jsp completion summary lost literal special characters');
        await assertNoScriptTrap(addrPage, '#2775 providerAddress completion');
        await saveShot(addrPage, 'provider-address');

        // Reopen GET /EditAddress to verify htmlAttribute encoding inside form inputs
        await h.gotoApp(addrPage, config.baseUrl, '/EditAddress');
        const inputCheck = await addrPage.evaluate(expected => {
          const out = {};
          for (const field of Object.keys(expected)) {
            const el = document.querySelector(`input[name="${field}"]`);
            out[field] = el ? el.value : null;
          }
          return {
            out,
            injectedCount: document.querySelectorAll('[data-xp]').length,
          };
        }, vals);
        h.assert(inputCheck.injectedCount === 0, 'providerAddress.jsp injected unescaped HTML inside attribute values');
        for (const [field, expectedVal] of Object.entries(vals)) {
          h.assert(inputCheck.out[field] === expectedVal, `providerAddress.jsp input ${field} mismatch`);
        }
        await assertNoScriptTrap(addrPage, '#2775 providerAddress reload');
      } finally {
        await addrPage.close();
      }
    });

    await s.step('#2778 ProviderViewController enforces POST, rejects invalid view_name, and allowlists keys', async () => {
      const saveWorkUrl = h.appUrl(config.baseUrl, '/saveWorkView');
      const getResp = await throwawayContext.request.get(
        `${saveWorkUrl}?view_name=tickler&ticklerview=C`,
        { maxRedirects: 0 }
      );
      h.assert(getResp.status() === 405, `GET /saveWorkView returned ${getResp.status()}, expected 405`);
      h.assert((getResp.headers()['allow'] || '').toUpperCase().includes('POST'), '405 response missing Allow: POST');

      const token = await csrfToken(tSchedule, config.baseUrl);
      const badResp = await throwawayContext.request.post(saveWorkUrl, {
        maxRedirects: 0,
        headers: { 'X-Requested-With': 'XMLHttpRequest', 'CSRF-TOKEN': token },
        form: {
          view_name: 'arbitrary_unlisted_view',
          arbitraryKey: 'should_not_save',
        },
      });
      h.assert(badResp.status() === 400, `POST /saveWorkView with invalid view_name returned ${badResp.status()}, expected 400`);

      const okResp = await throwawayContext.request.post(saveWorkUrl, {
        maxRedirects: 0,
        headers: { 'X-Requested-With': 'XMLHttpRequest', 'CSRF-TOKEN': token },
        form: {
          method: 'save',
          view_name: 'tickler',
          ticklerview: 'C',
          providerview: 'all',
          arbitraryKey: 'unlisted_param_value',
          'CSRF-TOKEN': token,
        },
      });
      h.assert(okResp.status() === 200, `POST /saveWorkView valid tickler view returned ${okResp.status()}, expected 200`);

      const owner = h.sqlString(fixture.providerNo);
      const storedNames = sql.rows(`SELECT name,value FROM view WHERE providerNo=${owner} AND view_name='tickler' ORDER BY name`);
      h.assert(
        JSON.stringify(storedNames) === JSON.stringify([['providerview', 'all'], ['ticklerview', 'C']]),
        `Unexpected view table rows stored: ${JSON.stringify(storedNames)}`
      );
    });

    await s.step('#2776 preference_action.jsp returns 400 when provider_no is missing', async () => {
      const prefActionUrl = h.appUrl(config.baseUrl, '/provider/ViewPreferenceAction');
      const token = await csrfToken(tSchedule, config.baseUrl);
      const resp = await throwawayContext.request.post(prefActionUrl, {
        maxRedirects: 0,
        headers: { 'CSRF-TOKEN': token },
        form: {
          'CSRF-TOKEN': token,
          default_dx_code: '250',
        },
      });
      h.assert(resp.status() === 400, `POST /provider/ViewPreferenceAction without provider_no returned ${resp.status()}, expected 400`);
    });
  } finally {
    await throwawayContext.close();
  }

  await s.step('#2773 HelpHtmlSanitizer strips unsafe scripts/handlers on admin save and clinic help panel', async () => {
    h.assert(
      process.env.EXCLUSIVE === '1',
      'xss-issue-3056 mutates clinic-wide help settings and requires EXCLUSIVE=1'
    );
    const helpSnapshot = snapshotPropertyRows(sql);
    try {
      const rawPoisonHelp =
        `<p><strong>${marker} Clinic Help</strong> <a href="https://example.org/guide">Guide</a></p>`
        + '<script>window.__xss3056=1;</script>'
        + '<img src="x" onerror="window.__xss3056=1">'
        + '<a href="javascript:window.__xss3056=1">BadLink</a>';

      sql.execute(`DELETE FROM property WHERE name IN ('resource_baseurl','resource_helpHtml');
        INSERT INTO property (name,value,provider_no) VALUES ('resource_helpHtml',${h.sqlString(rawPoisonHelp)},NULL)`);

      // Open Administration -> Help Link Setting and verify editor renders sanitized HTML safely
      const { page: adminPage } = await ui.clickOpensPopupOrNavigates(
        s.schedule,
        s.schedule.locator('#admin-panel, #admin2').first(),
        { context: s.context, recorder, label: 'help-admin', timeout: TIMEOUT }
      );
      try {
        await adminPage.addInitScript(() => { window.__xss3056 = 0; });
        await adminPage.evaluate(() => { window.__xss3056 = 0; });
        const link = adminPage.locator('a.xlink[rel$="/admin/ResourceBaseUrl"]').first();
        await revealAuditLink(adminPage, link, TIMEOUT);
        await link.click();
        const frame = adminPage.frameLocator('#dynamic-content iframe');
        await frame.locator('#resource_helpHtml_editor .ProseMirror.toastui-editor-contents').waitFor({ state: 'visible', timeout: TIMEOUT });
        await assertNoScriptTrap(adminPage, '#2773 resourcebaseurl.jsp');
        const iframeHandle = await adminPage.locator('#dynamic-content iframe').elementHandle({ timeout: TIMEOUT });
        const editorFrame = iframeHandle && await iframeHandle.contentFrame();
        h.assert(editorFrame, '#2773 resourcebaseurl.jsp iframe frame handle unavailable');
        await assertNoScriptTrap(editorFrame, '#2773 resourcebaseurl.jsp iframe');
      } finally {
        await adminPage.close();
      }

      // Open a schedule window whose mainMenu loads the clinic help panel and verify DOM sanitization
      const helpSchedule = await s.context.newPage();
      try {
        await helpSchedule.addInitScript(() => { window.__xss3056 = 0; });
        await helpSchedule.goto(s.scheduleUrl, { waitUntil: 'domcontentloaded' });
        const monthLink = helpSchedule.locator('a[href*="displaymode=month"]').first();
        await monthLink.waitFor({ state: 'visible', timeout: TIMEOUT });
        await ui.clickAndAwaitReload(helpSchedule, monthLink, { label: 'open month view for help panel' });
        const helpToggle = helpSchedule.locator('#help-link a').first();
        await helpToggle.waitFor({ state: 'visible', timeout: TIMEOUT });
        await helpToggle.click();
        await helpSchedule.locator('#helpHtml .help-body').waitFor({ state: 'visible', timeout: TIMEOUT });

        const domAudit = await helpSchedule.evaluate(expectedMarker => {
          const body = document.querySelector('#helpHtml .help-body');
          const guideLink = body ? [...body.querySelectorAll('a')].find(a => a.textContent.trim() === 'Guide') : null;
          return {
            text: body ? body.innerText : '',
            hasStrong: Boolean(body && body.querySelector('strong')),
            guideHref: guideLink ? guideLink.getAttribute('href') : null,
            guideRel: guideLink ? guideLink.getAttribute('rel') : null,
            scriptCount: body ? body.querySelectorAll('script').length : -1,
            imgCount: body ? body.querySelectorAll('img').length : -1,
            badHrefCount: body
              ? [...body.querySelectorAll('a')].filter(a => /^\s*javascript:/i.test(a.getAttribute('href') || '')).length
              : -1,
            trapped: Boolean(window.__xss3056),
            hasMarker: Boolean(body && body.innerText.includes(expectedMarker)),
          };
        }, marker);

        h.assert(!domAudit.trapped, 'mainMenu.jsp executed injected script inside help panel');
        h.assert(domAudit.hasMarker && domAudit.hasStrong, 'Help panel did not preserve safe rich text formatting');
        h.assert(domAudit.guideHref === 'https://example.org/guide', 'Help panel altered safe guide href');
        h.assert(domAudit.guideRel === 'noopener noreferrer', `Expected enforced rel="noopener noreferrer", got ${domAudit.guideRel}`);
        h.assert(domAudit.scriptCount === 0 && domAudit.imgCount === 0 && domAudit.badHrefCount === 0,
          `Help panel retained unsafe elements: ${JSON.stringify(domAudit)}`);
        await helpSchedule.mouse.move(10, 400);
        await saveShot(helpSchedule, 'help-link-sanitized');
      } finally {
        await helpSchedule.close();
      }
    } finally {
      restorePropertyRows(sql, helpSnapshot);
      h.assert(
        JSON.stringify(snapshotPropertyRows(sql)) === JSON.stringify(helpSnapshot),
        'Clinic help property rows were not restored to baseline snapshot'
      );
    }
  });

  await s.step('#2426 demographicswipe.jsp encodes track fields and Attach() JS arguments', async () => {
    const hin = luhnHin();
    const last = `A"B<i data-xp=s>`;
    const first = `C'D`;
    const stripe = buildTrack({ hin, last, first });

    const swipe = await s.popup(s.master, s.master.locator('#swipeButton input[type="button"]').first(), 'swipe-3056');
    await swipe.locator('input[name="magneticStripe"]').fill(stripe);
    await ui.clickAndAwaitReload(swipe, swipe.getByRole('button', { name: 'Validate' }), {
      label: 'validate swipe card',
    });
    h.assert(new URL(swipe.url()).pathname.endsWith('/demographic/ValidateSwipeCard'), 'Did not navigate to ValidateSwipeCard');

    // Since #7212 Confirm carries no inline onclick: card-confirm.js binds [data-confirm-card] and reads the
    // (encoded) read-only fields, so the JS-argument encoding this step once parsed is now plain DOM values.
    const swipeAudit = await swipe.evaluate(() => {
      const hinEl = document.querySelector('input[name="hin"]');
      const lastEl = document.querySelector('input[name="last_name"]');
      const firstEl = document.querySelector('input[name="first_name"]');
      const confirmBtn = document.querySelector('input[name="Button1"]');
      return {
        hin: hinEl ? hinEl.value : '',
        lastName: lastEl ? lastEl.value : '',
        firstName: firstEl ? firstEl.value : '',
        injectedCount: document.querySelectorAll('[data-xp]').length,
        confirmFound: Boolean(confirmBtn),
        inlineHandlers: document.querySelectorAll('[onclick]').length,
        dataConfirmCard: Boolean(confirmBtn && confirmBtn.hasAttribute('data-confirm-card')),
        cardScript: Boolean(document.querySelector('script[src$="/js/demographic/card-confirm.js"]')),
        attachDefined: typeof window.Attach === 'function',
      };
    });

    h.assert(swipeAudit.hin === hin, `Expected HIN ${hin}, got ${swipeAudit.hin}`);
    h.assert(swipeAudit.lastName === last.toUpperCase() && swipeAudit.firstName === first.toUpperCase(),
      `Encoded swipe inputs lost characters: ${JSON.stringify(swipeAudit)}`);
    h.assert(swipeAudit.injectedCount === 0, 'demographicswipe.jsp injected unescaped DOM elements');
    h.assert(swipeAudit.confirmFound && swipeAudit.dataConfirmCard, 'Confirm button does not carry data-confirm-card');
    h.assert(swipeAudit.inlineHandlers === 0, 'demographicswipe.jsp still renders an inline onclick handler');
    h.assert(swipeAudit.cardScript && swipeAudit.attachDefined, 'card-confirm.js did not load and define Attach()');

    // Confirm hands the card to a stub opener registration form (never the real Master Record), so the values it
    // copies are exactly what the card held, quotes and markup included.
    await swipe.evaluate(() => {
      const copied = {};
      const form = {
        name: 'adddemographic',
        elements: { namedItem: (name) => (copied[name] ||= { value: '', disabled: false }) },
      };
      const opener = { closed: false, demographicSwipePopup: window, document: { forms: { adddemographic: form } } };
      Object.defineProperty(window, 'opener', { configurable: true, get: () => opener, set: () => {} });
      window.close = () => { window.__cardCopied = Object.fromEntries(Object.entries(copied).map(([k, v]) => [k, v.value])); };
    });
    await swipe.locator('input[name="Button1"][data-confirm-card]').click();
    await swipe.waitForFunction(() => Boolean(window.__cardCopied), null, { timeout: 10000 });
    const copied = await swipe.evaluate(() => window.__cardCopied);
    h.assert(copied.hin === hin && copied.last_name === last.toUpperCase() && copied.first_name === first.toUpperCase(),
      `Confirm copied different card values: ${JSON.stringify({ hin: copied.hin, last: copied.last_name, first: copied.first_name })}`);
    await assertNoScriptTrap(swipe, '#2426 demographicswipe');
    await saveShot(swipe, 'demographic-swipe');
    await swipe.close();
  });

  await s.step('#5837 formGrowth0_36.jsp encodes persisted fields across Save and reopen', async () => {
    sql.execute(`INSERT INTO encounterForm (form_value,form_name,form_table,hidden)
      SELECT ${h.sqlString(growthRegValue)},${h.sqlString(growthRegName)},'formGrowth0_36',COALESCE(MAX(hidden),0)+1 FROM encounterForm`);

    const chart = await s.chart();
    await ui.openFormsMenu(chart);
    const link = chart.locator('#menu1').getByRole('link', { name: growthRegName, exact: true }).first();
    const formPage = await s.popup(chart, link, 'growth-0-36-3056');

    const motherPayload = `${marker} "M" <i data-xp=g1>`;
    const commentPayload = `Ok "A" 'B' <i data-xp=g2>`;
    h.assert(commentPayload.length <= 25, 'comment_1 payload must fit maxlength 25');

    await formPage.locator('input[name="motherStature"]').fill(motherPayload);
    await formPage.locator('input[name="comment_1"]').fill(commentPayload);
    const dialogs = await h.withExpectedDialogs(formPage, async () => {
      await ui.clickAndAwaitReload(formPage, formPage.locator('input[type="submit"][value="Save"]').first(), {
        label: 'save growth form',
      });
    });
    h.assert(dialogs.length === 1 && dialogs[0].type === 'confirm', 'Growth form Save did not trigger one confirm dialog');

    const formAudit = await formPage.evaluate(({ expectedMother, expectedComment }) => ({
      mother: document.querySelector('input[name="motherStature"]')?.value || '',
      comment: document.querySelector('input[name="comment_1"]')?.value || '',
      injectedCount: document.querySelectorAll('[data-xp]').length,
    }), { expectedMother: motherPayload, expectedComment: commentPayload });

    h.assert(formAudit.injectedCount === 0, 'formGrowth0_36.jsp injected unescaped HTML into DOM');
    h.assert(formAudit.mother === motherPayload && formAudit.comment === commentPayload,
      `formGrowth0_36.jsp altered saved attributes: ${JSON.stringify(formAudit)}`);
    await assertNoScriptTrap(formPage, '#5837 formGrowth0_36');
    await saveShot(formPage, 'growth-0-36-form');
    await formPage.close();
  });

  await s.step('#5962 antenatalplanner.jsp & print use JSON checked-fields restoration without raw XML/JS', async () => {
    const storedRiskXml =
      '<risk_risk101>checked</risk_risk101>'
      + '<risk_risk102>checked"];window.__xss3056=1;//&lt;/script&gt;</risk_risk102>';
    sql.execute(`INSERT INTO desaprisk (desaprisk_date,desaprisk_time,demographic_no,form_no,provider_no,risk_content,checklist_content)
      VALUES (CURDATE(),CURTIME(),${patient},0,${h.sqlString(s.provider)},${h.sqlString(storedRiskXml)},'')`);

    for (const [route, shotName] of [
      [`/decision/antenatal/antenatalplanner?demographic_no=${patient}&formId=0`, 'antenatal-planner'],
      [`/decision/antenatal/antenatalplannerprint?demographic_no=${patient}&formId=0`, null],
    ]) {
      const page = await s.context.newPage();
      try {
        await page.addInitScript(() => { window.__xss3056 = 0; });
        await h.gotoApp(page, config.baseUrl, route);
        await page.locator('#checked_fields').waitFor({ state: 'attached', timeout: TIMEOUT });

        const plannerAudit = await page.evaluate(() => {
          const dataEl = document.getElementById('checked_fields');
          const r101 = document.getElementById('risk_risk101');
          const r102 = document.getElementById('risk_risk102');
          const inlineXmlScripts = [...document.querySelectorAll('script:not([src])')]
            .some(sc => /xmlText\s*=/.test(sc.textContent || ''));
          return {
            rawJson: dataEl ? dataEl.getAttribute('data-checked-fields') : null,
            legacyXmlTagCount: document.querySelectorAll('xml#xml_list').length,
            inlineXmlScripts,
            r101Checked: Boolean(r101 && r101.checked),
            r102Checked: Boolean(r102 && r102.checked),
            trapped: Boolean(window.__xss3056),
          };
        });

        h.assert(!plannerAudit.trapped, `${route} executed injected JS`);
        h.assert(plannerAudit.legacyXmlTagCount === 0 && !plannerAudit.inlineXmlScripts,
          `${route} still emits legacy inline XML-in-JS/HTML: ${JSON.stringify(plannerAudit)}`);
        h.assert(plannerAudit.rawJson && JSON.parse(plannerAudit.rawJson).includes('risk_risk101'),
          `${route} missing expected checked_fields JSON: ${plannerAudit.rawJson}`);
        if (shotName) {
          h.assert(plannerAudit.r101Checked && plannerAudit.r102Checked,
            `${route} did not restore expected risk checkboxes from JSON: ${JSON.stringify(plannerAudit)}`);
          await saveShot(page, shotName);
        }
      } finally {
        await page.close();
      }
    }
  });
}

if (require.main === module) runWorkflow('xss-issue-3056', workflow);
module.exports = { workflow };
