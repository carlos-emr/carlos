#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// #7691. Read-only GETs on the Ontario demo installation, signed in as doctor + admin.
const h = require('./lib/playwright-harness');
const { authenticatedProbe } = require('./lib/authenticated-probe');

const missingInput = [
  '/appointment/appointmentviewrecordcard',
  '/calendar/oscarCalendarPopup',
  '/casemgmt/ViewDisplayNote',
  '/demographic/ViewDemographicPrintDemographic',
  '/demographic/ViewDisplayFirstNationsModule',
  '/demographic/ViewManageFirstNationsModule',
  '/documentManager/ManageDocument',
  '/eform/efmpatientformlistsingle',
  '/encounter/EditDepartments',
  '/encounter/EditInstitutions',
  '/encounter/EditSpecialists',
  '/encounter/ViewLeftNavBarDisplay',
  '/encounter/ViewViewAttachment',
  '/encounter/immunization/ViewScheduleEdit',
  '/encounter/immunization/config/ImmunizationSetDisplay',
  '/encounter/oscarConsultationRequest/ViewDisplayDemographicConsultationRequests',
  '/encounter/oscarConsultationRequest/config/ViewDisplayService',
  '/encounter/oscarMeasurements/ViewDisplayHistory',
  '/encounter/oscarMeasurements/ViewTemplateFlowSheetPrint',
  '/lab/CA/BC/ViewSearchReports',
  '/oscarMDS/ViewSegmentDisplay',
  '/oscarReport/reportByTemplate/ViewResultReport',
  '/oscarResearch/oscarDxResearch/dxResearchLoadQuickListItems',
  '/report/ViewReportResult',
  '/rx/ViewShowPreviousPrints',
];

const landingPages = [
  ['/casemgmt/ViewTicklers', /\b0\s+ticklers found/],
  ['/decision/antenatal/obarchecklistedit_99_12', /<textarea\s+name="checklist"/],
  ['/form/cdsExport', /<form id="exportForm"/],
  ['/provider/SearchProvider', /^\s*\{"results":\[\]\}\s*$/],
];

async function run({ throwIfCancelled }) {
  const config = h.readConfig();
  const recorder = h.createRecorder();
  const browser = await h.launchBrowser(config);
  try {
    const context = await h.newContext(browser, config);
    await h.login(context, config, recorder);
    for (const [path, expected] of [...missingInput.map(path => [path]), ...landingPages]) {
      throwIfCancelled();
      const response = await authenticatedProbe({ context, config }, h.appUrl(config.baseUrl, path));
      try {
        const status = expected ? 200 : 400;
        h.assert(response.status() === status, `${path} expected HTTP ${status}, got ${response.status()}`);
        if (expected) {
          h.assert(expected.test(await response.text()), `${path} did not render its expected state`);
        } else {
          h.assert(/^text\/plain\b/i.test(response.headers()['content-type']) && (await response.text()).trim(),
            `${path} did not explain the missing input in plain text`);
        }
      } finally {
        await response.dispose();
      }
    }
    h.assertStrictPage(recorder);
  } finally {
    await browser.close();
  }
}

if (require.main === module) h.runCheck({ name: 'missing-screen-inputs', run });
