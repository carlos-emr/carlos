/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const assert = require('node:assert/strict');

const ROOT = path.join(__dirname, '..');
const read = relPath => fs.readFileSync(path.join(ROOT, relPath), 'utf8');

test('#2766 providerSignature.jsp and editSignature.jsp encode the text signature of the provider', () => {
  const shown = read('src/main/webapp/WEB-INF/jsp/provider/providerSignature.jsp');
  assert.match(shown, /<%@\s*taglib\s+uri="carlos"\s+prefix="carlos"\s*%>/);
  assert.match(shown, /<carlos:encode\s+value="\$\{signature\}"\s*\/>/);
  const form = read('src/main/webapp/WEB-INF/jsp/provider/editSignature.jsp');
  assert.match(form, /<carlos:encode\s+value="\$\{signature\}"\s+context="htmlAttribute"\s*\/>/);
  for (const page of [shown, form]) {
    assert.doesNotMatch(page.replace(/<carlos:encode[^]*?\/>/g, ''), /<%=|\$\{signature\}/);
  }
  assert.match(read('src/main/java/io/github/carlos_emr/carlos/provider/web/ProviderSignatureController.java'),
    /@Controller\s*@RequiresPrivilege\(value = "_pref", level = SecurityInfoManager\.WRITE\)\s*public class/);
});

test('#2773 HelpHtmlSanitizer and clinic help surfaces strip unsafe HTML and keep safe rich text', () => {
  const sanitizer = read('src/main/java/io/github/carlos_emr/carlos/utility/HelpHtmlSanitizer.java');
  assert.match(sanitizer, /Safelist\.basic\(\)/);
  assert.match(sanitizer, /\.removeProtocols\("a",\s*"href",\s*"ftp"\)/);
  assert.match(sanitizer, /\.removeEnforcedAttribute\("a",\s*"rel"\)/);
  assert.match(sanitizer, /\.addEnforcedAttribute\("a",\s*"rel",\s*"noopener noreferrer"\)/);
  assert.match(sanitizer, /new Document\.OutputSettings\(\)\.prettyPrint\(false\)/);

  const mainMenu = read('src/main/java/io/github/carlos_emr/carlos/provider/web/MainMenuViewModelAssembler.java');
  assert.match(mainMenu, /HelpHtmlSanitizer\.sanitize\(saved\.getValue\(\)\)/);

  const helpLink = read('src/main/webapp/WEB-INF/jsp/admin/helpLink.jsp');
  assert.doesNotMatch(helpLink, /<%=/);
  const controller = read('src/main/java/io/github/carlos_emr/carlos/admin/web/HelpLinkController.java');
  assert.match(controller, /String details = HelpHtmlSanitizer\.sanitizeForStorage\(html\);\s*if \(!HelpHtmlSanitizer\.fitsInStorage\(details\)\)/);
  const service = read('src/main/java/io/github/carlos_emr/carlos/admin/service/HelpLinkService.java');
  assert.match(service, /HelpHtmlSanitizer\.sanitizeForStorage\(stored\.getValue\(\)\)/);

  const month = read('src/main/webapp/WEB-INF/jsp/provider/appointmentprovideradminmonth.jsp');
  assert.doesNotMatch(month, /resourcehelpHtml|resource_helpHtml/);
});

test('#2778 ProviderViewController isolates request state, declares its right and POST, and allowlists view params', () => {
  const controller = read('src/main/java/io/github/carlos_emr/carlos/provider/web/ProviderViewController.java');
  assert.doesNotMatch(controller, /\bprivate\s+HttpServlet(?:Request|Response)\b/);
  assert.deepEqual(controller.match(/@\w*Mapping\([^)]*\)/g), ['@PostMapping("/saveWorkView")']);
  assert.match(controller, /@PostMapping\("\/saveWorkView"\)\s*@RequiresPrivilege\(value = "_pref", level = SecurityInfoManager\.WRITE\)\s*public void save\(@ModelAttribute WorkViewForm form,/);
  assert.doesNotMatch(controller, /getParameter/);
  const form = read('src/main/java/io/github/carlos_emr/carlos/provider/web/WorkViewForm.java');
  assert.match(form, /record WorkViewForm\(@BindParam\("view_name"\) String view, String ticklerview, String providerview, String assignedTo,\s*String mrpview\)/);
  assert.match(form, /return View\.TICKLER_VIEW\.equals\(view\);/);
  assert.deepEqual([...form.matchAll(/sent\.put\("(\w+)"/g)].map(match => match[1]), ['ticklerview', 'providerview', 'assignedTo', 'mrpview']);
});

test('#2776 the default dx code guards missing provider_no with 400 and encodes it in the redirect', () => {
  const controller = read('src/main/java/io/github/carlos_emr/carlos/provider/web/ProviderPreferencesController.java');
  const save = controller.slice(controller.indexOf('@PostMapping("/provider/ViewPreferenceAction")'));
  assert.match(save, /if \(providerNo\.isBlank\(\)\) \{\s*throw new ResponseStatusException\(HttpStatus\.BAD_REQUEST\);/);
  assert.match(save, /LocalAddress\.of\([^;]*\.with\("provider_no", \w+\)/);
});

test('#2771 the quick links of the preferences log no request value and take no parameter that names the operation', () => {
  const controller = read('src/main/java/io/github/carlos_emr/carlos/provider/web/ProviderPreferencesController.java');
  // A log line is a fixed text without a value.
  assert.doesNotMatch(controller, /[Ll]ogger\(\)\.\w+\((?!"[^"{}]*"\);)/);
  assert.doesNotMatch(controller, /getParameter/);
  assert.match(controller, /@PostMapping\("\/provider\/ProviderPreferenceQuickLinkAdd"\)\s*public String addQuickLink\(@RequestParam String name, @RequestParam String url,/);
  assert.match(controller, /@PostMapping\("\/provider\/ProviderPreferenceQuickLinkRemove"\)\s*public String removeQuickLink\(@RequestParam String name,/);
});

test('#2426 demographicswipe.jsp encodes card fields once for the linked confirmation handler', () => {
  const source = read('src/main/webapp/WEB-INF/jsp/demographic/demographicswipe.jsp');
  assert.match(source, /<%@\s*taglib\s+uri="carlos"\s+prefix="carlos"\s*%>/);
  assert.match(source, /<carlos:encode\s+value="\$\{card\.responseDescription\}"\s+context="html"\s*\/>/);
  assert.match(source, /<carlos:encode\s+value="\$\{card\.responseCode\}"\s+context="html"\s*\/>/);
  assert.match(source, /<carlos:encode\s+value="\$\{card\.responseAction\}"\s+context="html"\s*\/>/);
  for (const attr of [
    'lastName', 'firstName', 'dobYear', 'dobMonth', 'dobDate', 'gender',
    'healthNumber', 'cardVersion', 'effYear', 'effMonth', 'effDate',
    'endYear', 'endMonth', 'endDate',
  ]) {
    assert.match(source, new RegExp(`\\$\\{carlos:forHtmlAttribute\\(card\\.${attr}\\)\\}`));
  }
  assert.doesNotMatch(source, /onclick=|javascript:|javaScriptAttribute/i);
  const confirmation = read('src/main/webapp/js/demographic/card-confirm.js');
  assert.match(confirmation, /Attach\(\.\.\.fields\.map/);
  assert.ok(confirmation.includes('input[readonly][name='));
  const viewModel = read('src/main/java/io/github/carlos_emr/carlos/integration/mchcv/SwipeCardViewModel.java');
  assert.match(viewModel, /stripe\.getCardVersion\(\)\s*==\s*null/);
});

test('#4185 finding 122 surfaces encode all provider, role, clinic, fax, and export values', () => {
  const ageSex = read('src/main/webapp/WEB-INF/jsp/oscarReport/oscarReportAgeSex.jsp');
  assert.match(ageSex, /<option\s+value="\$\{carlos:forHtmlAttribute\(provider\.providerNo\)\}"(?:\s|<c:if[^>]*>[^<]*<\/c:if>)*>\$\{carlos:forHtmlContent\(provider\.lastName\)\},\$\{carlos:forHtmlContent\(provider\.firstName\)\}<\/option>/);
  assert.match(ageSex, /\$\{carlos:forHtmlContent\(page\.clinic\)\}/);
  assert.match(ageSex, /\$\{carlos:forHtmlContent\(page\.providerview\)\}/);

  const dxReg = read('src/main/webapp/WEB-INF/jsp/oscarReport/oscarReportDxReg.jsp');
  assert.match(dxReg, /\$\{carlos:forHtmlAttribute\(codingSys\)\}">\$\{carlos:forHtmlContent\(codingSys\)\}/);
  assert.match(dxReg, /value="\$\{carlos:forHtmlAttribute\(dxExportToken\)\}"/);
  assert.match(dxReg, /<option\s+value="\$\{carlos:forHtmlAttribute\(option\.optionValue\)\}"(?:\s|<c:if[^>]*>[^<]*<\/c:if>)*>\$\{carlos:forHtmlContent\(option\.label\)\}<\/option>/);
  const dxRegAssembler = read('src/main/java/io/github/carlos_emr/carlos/commn/web/DxRegistryReportViewModelAssembler.java');
  assert.match(dxRegAssembler, /String optionValue = "_grp_" \+ groupNo;/);
  assert.match(dxRegAssembler, /providerOptions\.add\(new ProviderChoice\(optionValue, groupNo, selected\)\)/);
  assert.match(dxRegAssembler, /providerOptions\.add\(new ProviderChoice\(\s*providerNo, provider\.getFormattedName\(\)/);

  const manageFaxes = read('src/main/webapp/WEB-INF/jsp/admin/manageFaxes.jsp');
  assert.match(manageFaxes, /<option value="\$\{carlos:forHtmlAttribute\(provider\.number\)\}"><carlos:encode value="\$\{provider\.name\}"\/>/);
  assert.match(manageFaxes, /<option value="\$\{carlos:forHtmlAttribute\(account\)\}"><carlos:encode value="\$\{account\}"\/>/);
  assert.match(manageFaxes, /<option value="\$\{carlos:forHtmlAttribute\(status\)\}"><carlos:encode value="\$\{statusLabel\}"\/>/);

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
  assert.match(reportHome, /<option\s+value="\$\{carlos:forHtmlAttribute\(groupOption\.templateIdsCsv\)\}">\$\{carlos:forHtmlContent\(groupOption\.groupName\)\}/);

  const fixRoles = read('src/main/webapp/WEB-INF/jsp/admin/fixRolesOnNotes.jsp');
  assert.match(fixRoles, /<option\s+value="<carlos:encode\s+value='\${role\.id}'\s+context="htmlAttribute"\s*\/>"><carlos:encode\s+value='\${role\.name}'\s*\/>/);

  const groupAcl = read('src/main/webapp/WEB-INF/jsp/admin/groupnoacl.jsp');
  assert.match(groupAcl, /<carlos:encode\s+value='\${provider\.lastName}'\s*\/>,\s*<carlos:encode\s+value='\${provider\.firstName}'\s*\/>/);
});

test('#5837 formGrowth0_36.jsp encodes JS dateOfBirth and all persisted form inputs', () => {
  const source = read('src/main/webapp/WEB-INF/jsp/form/formGrowth0_36.jsp');
  assert.doesNotMatch(source, /\bproject_home\b/);
  assert.match(source, /document\.forms\[0\]\.action\s*=\s*"\$\{pageContext\.request\.contextPath\}\/form\/SaveForm";/);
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

  const assembler = read('src/main/java/io/github/carlos_emr/carlos/decision/AntenatalPlannerViewModelAssembler.java');
  assert.match(assembler, /AntenatalPlannerCheckedFields\.toJsonArray\(riskContent,\s*checklistContent\)/);

  const script = read('src/main/webapp/js/decision/antenatalplanner.js');
  assert.match(script, /JSON\.parse\(dataEl\.dataset\.checkedFields\)/);
  assert.match(script, /ele\.type\s*===\s*"checkbox"/);

  for (const relPath of [
    'src/main/webapp/WEB-INF/jsp/decision/antenatal/antenatalplanner.jsp',
    'src/main/webapp/WEB-INF/jsp/decision/antenatal/antenatalplannerprint.jsp',
  ]) {
    const jsp = read(relPath);
    assert.doesNotMatch(jsp, /xmlText\s*=\s*"<xml>/);
    assert.doesNotMatch(jsp, /<xml\s+id="xml_list">/);
    assert.doesNotMatch(jsp, /getParameter\(/);
    assert.doesNotMatch(jsp, /<%(?![@-])/);
    assert.match(jsp, /id="checked_fields"\s+data-checked-fields="\$\{carlos:forHtmlAttribute\(page\.checkedFieldsJson\)\}"\s+hidden/);
    assert.match(jsp, /<carlos:script\s+src="\/js\/decision\/antenatalplanner\.js"\s+defer="defer"\s*\/>/);
  }

  const controller = read('src/main/java/io/github/carlos_emr/carlos/decision/AntenatalPlannerController.java');
  assert.match(controller, /model\.addAttribute\("demographicNo",\s*patient\)/);
  assert.match(controller, /model\.addAttribute\("formId",\s*formId\)/);
});

test('Already-fixed #3056 sub-issues (#2769, #2768, #5838, #5833, #5855) keep OWASP/DOM protections', () => {
  const findProvider = read('src/main/webapp/WEB-INF/jsp/provider/receptionistfindprovider.jsp');
  assert.match(findProvider, /data-provider-id="\$\{carlos:forHtmlAttribute\(row\.id\)\}"/);
  assert.match(findProvider, /data-provider-name="\$\{carlos:forHtmlAttribute\(row\.displayName\)\}"/);
  assert.match(findProvider, /<carlos:encode value="\$\{row\.lastName\}"\/>/);
  assert.match(findProvider, /<carlos:encode value="\$\{row\.firstName\}"\/>/);

  const noteIssueList = read('src/main/webapp/WEB-INF/jsp/casemgmt/noteIssueList.jsp');
  assert.match(noteIssueList, /\$\{carlos:forHtmlAttribute\(issueList\.noteIndex\)\}/);
  assert.doesNotMatch(noteIssueList, /param\.newNoteIdx/);
  const noteIssueListVm = read('src/main/java/io/github/carlos_emr/carlos/casemgmt/web/NoteIssueListViewModel.java');
  assert.match(noteIssueListVm, /request\.getParameter\("newNoteIdx"\)/);

  const formSelect = read('src/main/webapp/WEB-INF/jsp/form/formselect.jsp');
  assert.match(formSelect, /\$\{carlos:forHtmlAttribute\(param\.savedAddSelection\)\}/);
  assert.match(formSelect, /\$\{carlos:forHtmlAttribute\(param\.savedDeleteSelection\)\}/);

  const prescribe = read('src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp');
  assert.match(prescribe, /name="atcCode"\s+value="\$\{carlos:forHtmlAttribute\(card\.atcCode\)\}"/);
  assert.match(prescribe, /data-atc="\$\{carlos:forHtmlAttribute\(card\.atcCode\)\}"/);

  const writeScript = read('src/main/webapp/WEB-INF/jsp/rx/WriteScript.jsp');
  assert.match(writeScript, /name="atcCode"\s+id="atcCode"\s+value="\$\{carlos:forHtmlAttribute\(writeScriptView\.atcCode\)\}"/);

  const referralChecklist = read('src/main/webapp/js/referral-label-checklist.js');
  assert.match(referralChecklist, /textContent\s*=\s*row\.formattedName/);
});
