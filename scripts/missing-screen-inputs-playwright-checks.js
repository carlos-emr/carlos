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

// Keep malformed selections out of the lookups and the CSV forward too.
const invalidInput = [
  '/appointment/appointmentviewrecordcard?appointment_no=0',
  '/calendar/oscarCalendarPopup?type=caisi&year=2026&month=13',
  '/eform/efmpatientformlistsingle?fdid=-1',
  '/encounter/EditDepartments?id=0',
  '/encounter/EditInstitutions?id=abc',
  '/encounter/EditSpecialists?specId=2147483648',
  '/encounter/immunization/config/ImmunizationSetDisplay?setId=0',
  '/encounter/oscarConsultationRequest/ViewDisplayDemographicConsultationRequests?de=abc',
  '/report/ViewReportResult?submit=Report%20in%20CSV',
];

const landingPages = [
  ['/casemgmt/ViewTicklers', /\b0\s+ticklers found/],
  ['/decision/antenatal/obarchecklistedit_99_12', /<textarea\s+name="checklist"/],
  ['/form/cdsExport', /<form id="exportForm"/],
  ['/provider/SearchProvider?query=%20', /^\s*\{"results":\[\]\}\s*$/],
  ['/provider/SearchProvider?method=labSearch', /^\s*\[\]\s*$/],
  ['/provider/SearchProvider', /^\s*\{"results":\[\]\}\s*$/],
];

async function run({ throwIfCancelled }) {
  const config = h.readConfig();
  const recorder = h.createRecorder();
  const browser = await h.launchBrowser(config);
  try {
    const context = await h.newContext(browser, config);
    await h.login(context, config, recorder);
    const refusals = [...missingInput, ...invalidInput].map(path => [path]);
    for (const [path, expected] of [...refusals, ...landingPages]) {
      throwIfCancelled();
      const response = await authenticatedProbe({ context, config }, h.appUrl(config.baseUrl, path));
      try {
        const status = expected ? 200 : 400;
        h.assert(response.status() === status, `${path} expected HTTP ${status}, got ${response.status()}`);
        if (expected) {
          if (path.startsWith('/provider/SearchProvider')) {
            h.assert(/^application\/json\b/i.test(response.headers()['content-type']), `${path} expected JSON`);
          }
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
