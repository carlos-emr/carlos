/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const assert = require('node:assert/strict');

const ROOT = path.join(__dirname, '..');
const read = relPath => fs.readFileSync(path.join(ROOT, relPath), 'utf8');

test('#2766 providerSignature.jsp encodes stored provider signature and returns on null session', () => {
  const source = read('src/main/webapp/WEB-INF/jsp/provider/providerSignature.jsp');
  assert.match(source, /<%@\s*taglib\s+uri="carlos"\s+prefix="carlos"\s*%>/);
  assert.match(source, /response\.sendRedirect\(request\.getContextPath\(\)\s*\+\s*"\/logout\.htm"\);\s*return;/);
  assert.match(source, /<carlos:encode\s+value='<%=\s*sig\.getSignature\(curUser_no\)\s*%>'\s+context="html"\s*\/>/);
  assert.doesNotMatch(
    source.replace(/<carlos:encode[^]*?\/>/g, ''),
    /<%=\s*sig\.getSignature\(curUser_no\)\s*%>/
  );
});

test('#2775 providerAddress.jsp encodes all address inputs and completion summary', () => {
  const source = read('src/main/webapp/WEB-INF/jsp/provider/providerAddress.jsp');
  assert.match(source, /<%@\s*taglib\s+uri="carlos"\s+prefix="carlos"\s*%>/);
  assert.match(source, /response\.sendRedirect\(request\.getContextPath\(\)\s*\+\s*"\/logout\.htm"\);\s*return;/);
  for (const field of ['address', 'city', 'province', 'postal']) {
    assert.match(source, new RegExp(`name="${field}"\\s+value="<carlos:encode\\s+value='<%=\\s*${field}\\s*%>'\\s+context="htmlAttribute"\\s*/>"`));
    assert.match(source, new RegExp(`<carlos:encode\\s+value='<%=\\s*${field}\\s*%>'\\s+context="html"\\s*/>`));
  }
});

test('#2773 HelpHtmlSanitizer and clinic help surfaces strip unsafe HTML and keep safe rich text', () => {
  const sanitizer = read('src/main/java/io/github/carlos_emr/carlos/utility/HelpHtmlSanitizer.java');
  assert.match(sanitizer, /Safelist\.basic\(\)/);
  assert.match(sanitizer, /\.removeProtocols\("a",\s*"href",\s*"ftp"\)/);
  assert.match(sanitizer, /\.removeEnforcedAttribute\("a",\s*"rel"\)/);
  assert.match(sanitizer, /\.addEnforcedAttribute\("a",\s*"rel",\s*"noopener noreferrer"\)/);
  assert.match(sanitizer, /new Document\.OutputSettings\(\)\.prettyPrint\(false\)/);

  const mainMenu = read('src/main/webapp/WEB-INF/jsp/provider/mainMenu.jsp');
  assert.match(mainMenu, /HelpHtmlSanitizer\.sanitize\(rbuHtml\.getValue\(\)\)/);

  const resourceBaseUrl = read('src/main/webapp/WEB-INF/jsp/admin/resourcebaseurl.jsp');
  assert.match(resourceBaseUrl, /HelpHtmlSanitizer\.sanitizeForStorage\(upHtml\.getValue\(\)\)/);
  assert.match(resourceBaseUrl, /String sanitizedHelpHtml = saveDetails\s*\? HelpHtmlSanitizer\.sanitizeForStorage\(request\.getParameter\(detailsProperty\)\)/);
  assert.match(resourceBaseUrl, /boolean helpHtmlTooLong = saveDetails && !HelpHtmlSanitizer\.fitsInStorage\(sanitizedHelpHtml\);\s*if \(helpHtmlTooLong\) \{\s*response\.setStatus\(HttpServletResponse\.SC_BAD_REQUEST\);\s*\} else if \(saveWebsite \|\| saveDetails\)/);
  assert.match(resourceBaseUrl, /synchronized \(HELP_SETTING_WRITE_LOCK\) \{\s*updateHelp\.executeWithoutResult\(status -> \{[^]*propertyDao\.saveProp\(selectedProperty, selectedValue\);[^]*propertyDao\.delete\(propertyDao\.getProp\(otherProperty\)\);\s*\}\);\s*\}/);

  const month = read('src/main/webapp/WEB-INF/jsp/provider/appointmentprovideradminmonth.jsp');
  assert.doesNotMatch(month, /resourcehelpHtml|resource_helpHtml/);
});

test('#2778 ProviderView2Action isolates request state, enforces auth and POST in save(), and allowlists view params', () => {
  const action = read('src/main/java/io/github/carlos_emr/carlos/provider/web/ProviderView2Action.java');
  assert.doesNotMatch(action, /\bprivate\s+HttpServlet(?:Request|Response)\b/);
  assert.match(action, /public String execute\(\)[^}]*\{\s*return save\(\);\s*\}/);
  assert.match(action, /public String save\(\)[\s\S]*securityInfoManager\.hasPrivilege\(loggedInInfo,\s*"_pref",\s*"w",\s*null\)/);
  assert.match(action, /!"POST"\.equals\(request\.getMethod\(\)\)/);
  assert.match(action, /response\.setHeader\("Allow",\s*"POST"\)/);
  assert.match(action, /SC_METHOD_NOT_ALLOWED/);
  assert.match(action, /View\.TICKLER_VIEW,\s*Set\.of\("ticklerview",\s*"providerview",\s*"assignedTo",\s*"mrpview"\)/);
  assert.match(action, /return NONE;/);
  assert.doesNotMatch(action, /return null;/);
});

test('#2776 preference_action.jsp guards missing provider_no with 400 and URI-encodes redirect', () => {
  const source = read('src/main/webapp/WEB-INF/jsp/provider/preference_action.jsp');
  assert.match(source, /if\s*\(providerNo == null \|\| providerNo\.isBlank\(\)\)\s*\{\s*response\.sendError\(HttpServletResponse\.SC_BAD_REQUEST\);\s*return;\s*\}/);
  assert.match(source, /SafeEncode\.forUriComponent\(providerNo\)/);
  assert.doesNotMatch(source, /parameters\.get\("provider_no"\)\[0\]/);
});

test('#2771 providerPreferenceQuickLinksAction.jsp sanitizes action parameter before logging', () => {
  const source = read('src/main/webapp/WEB-INF/jsp/provider/providerPreferenceQuickLinksAction.jsp');
  assert.match(source, /import="io\.github\.carlos_emr\.carlos\.utility\.LogSafe"/);
  assert.match(source, /error\("Missing action case\. action=\{\}",\s*LogSafe\.sanitize\(action\)\)/);
});

test('#2426 demographicswipe.jsp encodes card fields once for the linked confirmation handler', () => {
  const source = read('src/main/webapp/WEB-INF/jsp/demographic/demographicswipe.jsp');
  assert.match(source, /<%@\s*taglib\s+uri="carlos"\s+prefix="carlos"\s*%>/);
  assert.match(source, /<carlos:encode\s+value='<%=\s*responseDescription\s*%>'\s+context="html"\s*\/>/);
  assert.match(source, /<carlos:encode\s+value='<%=\s*responseCode\s*%>'\s+context="html"\s*\/>/);
  assert.match(source, /<carlos:encode\s+value='<%=\s*responseAction\s*%>'\s+context="html"\s*\/>/);
  for (const attr of [
    'lastName', 'firstName', 'dobyear', 'dobmonth', 'dobdate', 'gender',
    'healthNumber', 'cardVersion', 'effyear', 'effmonth', 'effdate',
    'endyear', 'endmonth', 'enddate',
  ]) {
    assert.match(source, new RegExp(`<carlos:encode\\s+value='<%=\\s*${attr}\\s*%>'\\s+context="htmlAttribute"\\s*/>`));
  }
  assert.doesNotMatch(source, /onclick=|javascript:|javaScriptAttribute/i);
  const confirmation = read('src/main/webapp/js/demographic/card-confirm.js');
  assert.match(confirmation, /Attach\(\.\.\.fields\.map/);
  assert.ok(confirmation.includes('input[readonly][name='));
  assert.match(source, /hcMagneticStripe\.getCardVersion\(\)\s*!=\s*null/);
});

test('#4185 finding 122 surfaces encode all provider, role, clinic, fax, and export values', () => {
  const ageSex = read('src/main/webapp/WEB-INF/jsp/oscarReport/oscarReportAgeSex.jsp');
  assert.match(ageSex, /<option\s+value="<carlos:encode\s+value='<%=\s*proOHIP\s*%>'\s+context="htmlAttribute"\s*\/>"/);
  assert.match(ageSex, /<carlos:encode\s+value='<%=\s*proLast\s*%>'\s+context="html"\s*\/>,<carlos:encode\s+value='<%=\s*proFirst\s*%>'\s+context="html"\s*\/>/);
  assert.match(ageSex, /<carlos:encode\s+value='<%=\s*clinic\s*%>'\s+context="html"\s*\/>/);

  const dxReg = read('src/main/webapp/WEB-INF/jsp/oscarReport/oscarReportDxReg.jsp');
  assert.match(dxReg, /SafeEncode\.forUriComponent\(radiostatus\)/);
  assert.match(dxReg, /\$\{carlos:forHtmlAttribute\(codingSys\)\}">\$\{carlos:forHtml\(codingSys\)\}/);
  assert.match(dxReg, /<form\s+action="<carlos:encode\s+value='<%=\s*formAction\s*%>'\s+context="htmlAttribute"\s*\/>"/);
  assert.match(dxReg, /<carlos:encode\s+value='<%=\s*p\.getProviderNo\(\)\s*%>'\s+context="htmlAttribute"\s*\/>/);
  assert.match(dxReg, /<carlos:encode\s+value='<%=\s*p\.getFormattedName\(\)\s*%>'\s+context="html"\s*\/>/);
  assert.match(dxReg, /<carlos:encode\s+value='<%=\s*"_grp_"\s*\+\s*g\.getId\(\)\.getMyGroupNo\(\)\s*%>'\s+context="htmlAttribute"\s*\/>/);
  assert.match(dxReg, /<carlos:encode\s+value='<%=\s*g\.getId\(\)\.getMyGroupNo\(\)\s*%>'\s+context="html"\s*\/>/);

  const manageFaxes = read('src/main/webapp/WEB-INF/jsp/admin/manageFaxes.jsp');
  assert.match(manageFaxes, /<option\s+value="<carlos:encode\s+value='<%=\s*providerData\.getId\(\)\s*%>'\s+context="htmlAttribute"\s*\/>"/);
  assert.match(manageFaxes, /<option\s+value="<carlos:encode\s+value='<%=\s*faxConfig\.getFaxUser\(\)\s*%>'\s+context="htmlAttribute"\s*\/>"><carlos:encode\s+value='<%=\s*faxConfig\.getFaxUser\(\)\s*%>'\s+context="html"\s*\/>/);
  assert.match(manageFaxes, /<option\s+value="<carlos:encode\s+value='<%=\s*status\.name\(\)\s*%>'\s+context="htmlAttribute"\s*\/>"><carlos:encode\s+value='<%=\s*statusLabel\s*%>'\s+context="html"\s*\/>/);

  const demoExport = read('src/main/webapp/WEB-INF/jsp/demographic/demographicCdsExport.jsp');
  assert.match(demoExport, /<option value="\${carlos:forHtmlAttribute\(patientGroup\)}"><carlos:encode value="\${patientGroup}"\/>/);
  assert.match(demoExport, /id="providerNo"[^>]*value="\${carlos:forHtmlAttribute\(model\.providerNo\)}"/);
  assert.match(demoExport, /data-owner="\${carlos:forHtmlAttribute\(model\.operatorKey\)}" data-can-resume="\${carlos:forHtmlAttribute\(model\.enabled\)}"/);
  assert.match(demoExport, /<carlos:encode value="\${recipientName}"\/>/);
  const forms = read('src/main/webapp/WEB-INF/jsp/form/engine/export-forms.jsp');
  assert.match(forms, /<option value="\${carlos:forHtmlAttribute\(group\)}"><carlos:encode value="\${group}"\/>/);
  assert.match(forms, /<optgroup label="\${carlos:forHtmlAttribute\(plan\.title\)} \${carlos:forHtmlAttribute\(plan\.edition\)}"/);
  assert.match(forms, /value="\${carlos:forHtmlAttribute\(plan\.id\)}\/xml-\${carlos:forHtmlAttribute\(format\.key\)}"><carlos:encode value="\${plan\.title}"\/> · <carlos:encode value="\${format\.title}"\/>/);

  const reportHome = read('src/main/webapp/WEB-INF/jsp/oscarReport/reportByTemplate/homePage.jsp');
  assert.match(reportHome, /<option\s+value="<%=\s*SafeEncode\.forHtmlAttribute\(value\)\s*%>"><%=\s*SafeEncode\.forHtmlContent\(templateGroups\.get\(i\)\)\s*%>/);

  const fixRoles = read('src/main/webapp/WEB-INF/jsp/admin/fixRolesOnNotes.jsp');
  assert.match(fixRoles, /<option\s+value="<carlos:encode\s+value='<%=\s*String\.valueOf\(role\.getId\(\)\)\s*%>'\s+context="htmlAttribute"\s*\/>"><carlos:encode\s+value='<%=\s*role\.getName\(\)\s*%>'\s*\/>/);

  const groupAcl = read('src/main/webapp/WEB-INF/jsp/admin/groupnoacl.jsp');
  assert.match(groupAcl, /<carlos:encode\s+value='<%=\s*provider\.getLastName\(\)\s*%>'\s*\/>,\s*<carlos:encode\s+value='<%=\s*provider\.getFirstName\(\)\s*%>'\s*\/>/);
});

test('#5837 formGrowth0_36.jsp encodes JS dateOfBirth and all persisted form inputs', () => {
  const source = read('src/main/webapp/WEB-INF/jsp/form/formGrowth0_36.jsp');
  assert.doesNotMatch(source, /\bproject_home\b/);
  assert.match(source, /document\.forms\[0\]\.action\s*=\s*"<%=\s*request\.getContextPath\(\)\s*%>\/form\/formname";/);
  assert.match(source, /str_date\s*=\s*"<carlos:encode\s+value='<%=\s*props\.getProperty\("dateOfBirth",\s*""\)\s*%>'\s+context="javaScriptBlock"\s*\/>";/);

  const unencodedProps = source.replace(
    /<carlos:encode\s+value='<%=\s*props\.getProperty\([^)]+\)\s*%>'\s+context="(?:htmlAttribute|javaScriptBlock)"\s*\/>/g,
    ''
  );
  assert.doesNotMatch(
    unencodedProps,
    /<%=\s*props\.getProperty\((?!"patientSex")/,
    'No persisted growth form property (except internal patientSex boolean check) may render unencoded'
  );
});

test('#5962 antenatalplanner JSPs replace raw XML-in-JS/HTML with hardened JSON checkbox state', () => {
  const helper = read('src/main/java/io/github/carlos_emr/carlos/decision/AntenatalPlannerCheckedFields.java');
  assert.match(helper, /XmlUtils\.createSecureDocumentBuilderFactory\(\)/);
  assert.match(helper, /Pattern\.compile\("\^\[a-zA-Z0-9_-\]\+\$"\)/);
  assert.match(helper, /OBJECT_MAPPER/);

  for (const relPath of [
    'src/main/webapp/WEB-INF/jsp/decision/antenatal/antenatalplanner.jsp',
    'src/main/webapp/WEB-INF/jsp/decision/antenatal/antenatalplannerprint.jsp',
  ]) {
    const jsp = read(relPath);
    assert.doesNotMatch(jsp, /xmlText\s*=\s*"<xml>/);
    assert.doesNotMatch(jsp, /<xml\s+id="xml_list">/);
    assert.match(jsp, /AntenatalPlannerCheckedFields\.toJsonArray\(risk_content,\s*checklist_content\)/);
    assert.match(jsp, /id="checked_fields"\s+data-checked-fields="<carlos:encode\s+value='<%=\s*checkedFieldsJson\s*%>'\s+context="htmlAttribute"\s*\/>"\s+hidden/);
    assert.match(jsp, /JSON\.parse\(dataEl\.dataset\.checkedFields\)/);
    assert.match(jsp, /ele\.type\s*===\s*"checkbox"/);
  }

  const planner = read('src/main/webapp/WEB-INF/jsp/decision/antenatal/antenatalplanner.jsp');
  assert.match(planner, /SafeEncode\.forUriComponent\(demographic_no\)/);
  assert.match(planner, /SafeEncode\.forUriComponent\(form_no\)/);
});

test('Already-fixed #3056 sub-issues (#2769, #2768, #5838, #5833, #5855) keep OWASP/DOM protections', () => {
  const userPref = read('src/main/java/io/github/carlos_emr/carlos/provider/web/UserPreference2Action.java');
  assert.match(userPref, /SafeEncode\.forHtmlAttribute/);
  assert.match(userPref, /SafeEncode\.forHtmlContent/);

  const findProvider = read('src/main/webapp/WEB-INF/jsp/provider/receptionistfindprovider.jsp');
  assert.match(findProvider, /<carlos:encode\s+value='<%=\s*sp\s*%>'\s+context="javaScriptAttribute"\s*\/>/);
  assert.match(findProvider, /<carlos:encode\s+value='<%=\s*spnl\s*%>'\s+context="html"\s*\/>/);

  const noteIssueList = read('src/main/webapp/WEB-INF/jsp/casemgmt/noteIssueList.jsp');
  assert.match(noteIssueList, /\$\{carlos:forHtmlAttribute\(param\.newNoteIdx\)\}/);

  const formSelect = read('src/main/webapp/WEB-INF/jsp/form/formselect.jsp');
  assert.match(formSelect, /\$\{carlos:forHtmlAttribute\(param\.savedAddSelection\)\}/);
  assert.match(formSelect, /\$\{carlos:forHtmlAttribute\(param\.savedDeleteSelection\)\}/);

  const prescribe = read('src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp');
  assert.match(prescribe, /<carlos:encode\s+value='<%=\s*rx\.getAtcCode\(\)\s*%>'\s+context="javaScriptBlock"\s*\/>/);

  const writeScript = read('src/main/webapp/WEB-INF/jsp/rx/WriteScript.jsp');
  assert.match(writeScript, /<carlos:encode\s+value='<%=\s*thisForm\.getAtcCode\(\)\s*%>'\s+context="htmlAttribute"\s*\/>/);

  const referralChecklist = read('src/main/webapp/js/referral-label-checklist.js');
  assert.match(referralChecklist, /textContent\s*=\s*row\.formattedName/);
});
