/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');

const root = path.resolve(__dirname, '..');
const read = (name) => fs.readFileSync(path.join(root, name), 'utf8');
const jspRoot = 'src/main/webapp/WEB-INF/jsp/encounter/oscarConsultationRequest/config/';
const forms = [
  ['AddService', 'AddService'], ['DeleteServices', 'DelService'],
  ['EnableRequestResponse', 'EnableConRequestResponse'],
  ['DisplayService', 'UpdateServiceSpecialists'], ['DisplayInstitution', 'UpdateInstitutionDepartment'],
  ['AddSpecialist', 'AddSpecialist'], ['AddSpecialist', 'UpdateSpecialist'],
  ['AddInstitution', 'AddInstitution'], ['AddInstitution', 'UpdateInstitution'],
  ['AddDepartment', 'AddDepartment'], ['AddDepartment', 'UpdateDepartment'],
  ['EditSpecialists', 'DeleteSpecialists'], ['EditInstitutions', 'DeleteInstitutions'], ['EditDepartments', 'DeleteDepartments'],
];

// These are the actual native forms, rather than synthetic request builders. No GET write caller needs migration.
for (const [jsp, action] of forms) {
  test(`${jsp}'s configuration write uses a native POST to ${action}`, () => {
    const source = read(`${jspRoot}${jsp}.jsp`);
    const matching = [...source.matchAll(/<form\b[^>]*>/gi)]
      .map(([form]) => form)
      .filter((form) => new RegExp(`/encounter/${action}["']`).test(form));
    assert.equal(matching.length, 1, `${jsp} must have exactly one native ${action} form`);
    assert.match(matching[0], /\bmethod\s*=\s*"post"/i);
  });
}

const configJavaRoot = 'src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/config/pageUtil/';
const writePrivilege = /@RequiresPrivilege\(value\s*=\s*\{"_admin",\s*"_admin\.consult"\},\s*level\s*=\s*SecurityInfoManager\.WRITE\)/;
for (const [editor, parameter, rowVar, editController, classLevelPrivilege] of [
  ['Specialists', 'specId', 'specialist', 'ConsultationSpecialistController', true],
  ['Institutions', 'id', 'institution', 'ConsultationInstitutionController', false],
  ['Departments', 'id', 'department', 'ConsultationInstitutionController', false],
]) {
  test(`the ${editor} editor keeps its native GET prefill link`, () => {
    const source = read(`${jspRoot}Edit${editor}.jsp`);
    assert.match(source, new RegExp(`<a\\s+href="\\$\\{carlos:forHtmlAttribute\\(${rowVar}\\.editUrl\\)\\}">`));
    const assembler = read(`${configJavaRoot}CarlosConsultationConfigViewModelAssembler.java`);
    assert.match(assembler, new RegExp(`LocalAddress\\.of\\(contextPath \\+ "/encounter/Edit${editor}"\\)\\s*\\.with\\("${parameter}",`));
    const directory = read(`${configJavaRoot}ConsultationDirectoryController.java`);
    assert.match(directory, new RegExp(`@GetMapping\\("/encounter/oscarConsultationRequest/config/ViewEdit${editor}"\\)\\s*${writePrivilege.source}`));
    const controller = read(`${configJavaRoot}${editController}.java`);
    if (classLevelPrivilege) {
      assert.match(controller, new RegExp(`${writePrivilege.source}\\s*public class ${editController}\\b`));
      assert.match(controller, new RegExp(`@GetMapping\\(path = "/encounter/Edit${editor}", params = "!delete"\\)`));
    } else {
      assert.match(controller, new RegExp(`@GetMapping\\(path = "/encounter/Edit${editor}", params = "!delete"\\)\\s*${writePrivilege.source}`));
    }
  });
}

test('native configuration POSTs remain behind CSRFGuard', () => {
  const webXml = read('src/main/webapp/WEB-INF/web.xml');
  const mappings = [...webXml.matchAll(/<filter-mapping>([\s\S]*?)<\/filter-mapping>/g)]
    .map(([, text]) => text);
  const csrf = mappings.findIndex((text) => /<filter-name>CSRFGuard<\/filter-name>/.test(text));
  assert.ok(csrf >= 0);
  assert.match(mappings[csrf], /<url-pattern>\/\*<\/url-pattern>/);
  assert.doesNotMatch(mappings[csrf], /<dispatcher>/, 'default REQUEST validation must still apply');
  const injection = mappings.find((text) => /<filter-name>CsrfGuardScriptInjectionFilter<\/filter-name>/.test(text));
  assert.match(injection, /<dispatcher>FORWARD<\/dispatcher>/);
});

test('configuration privilege refusals show the HTTP 403 page', () => {
  const failures = read('src/main/java/io/github/carlos_emr/carlos/app/mvc/PageExceptionResolver.java');
  assert.ok(failures.includes('/WEB-INF/jsp/error/securityError.jsp'));
  assert.match(read('src/main/webapp/WEB-INF/jsp/error/securityError.jsp'), /response\.setStatus\(jakarta\.servlet\.http\.HttpServletResponse\.SC_FORBIDDEN\)/);
});

test('the ten repaired configuration findings are ordinary assertions with unchanged claim partitions', () => {
  const suite = require('./playwright-suite.json');
  const sweep = require('./get-reject-consult-config-playwright-checks');
  const checks = suite.checks.filter((entry) => entry.script === 'scripts/get-reject-consult-config-playwright-checks.js');
  assert.equal(checks.length, 11);
  assert.ok(checks.every((entry) => entry.expectedFailure === undefined));
  assert.deepEqual(sweep.PINNED, {});
  const claimed = checks.flatMap((entry) => sweep.validatePin(entry.envSet || {}));
  const universe = sweep.ACTIONS.flatMap(({ key }) => ['page', 'get', 'restricted', 'doctor'].map((concern) => `${key}.${concern}`));
  assert.deepEqual([...claimed].sort(), [...universe].sort());
});
