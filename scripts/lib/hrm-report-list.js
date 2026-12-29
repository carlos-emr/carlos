/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

/** Locate one owned report in ViewDocList, keeping the ID parameter boundary exact. */
function hrmReportLink(list, reportId) {
  if (!/^[1-9]\d*$/.test(String(reportId))) throw new Error('Invalid HRM report ID');
  // displayHRMDocList.jsp carries demographicNo after id. Its onclick writes "&" as "\x26", so read the address itself.
  return list.locator(`#tblHRM a[href*="/hospitalReportManager/Display?id=${reportId}&"]`);
}

module.exports = { hrmReportLink };
