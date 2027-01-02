/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const path = require('node:path');

const {
  CONTRACT_SOURCE, mutatorRoutes, readingHandlers, routesForClass, unconditionalMutatorClasses,
} = require('./lib/mutator-routes');
const { pageRoutes } = require('./lib/page-routes');
const {
  BC_ONLY_ROUTE, EXPECTED_STATUS, PROBED_METHODS, diagnose, orderedRoutes, refusedByProvince,
} = require('./mutator-get-rejection-live-playwright-checks');

const SOURCE = fs.readFileSync(
  path.join(__dirname, 'mutator-get-rejection-live-playwright-checks.js'), 'utf8',
);
const CONTRACT = fs.readFileSync(CONTRACT_SOURCE, 'utf8');

/*
 * The live check's value rests entirely on covering the same actions the unit
 * contract does. If the derivation silently returns fewer routes -- a renamed
 * block, a table format it does not parse -- the check still reports green
 * while testing less, which is precisely the drift CLAUDE.md made the unit
 * contract a build requirement to prevent.
 */

test('the route list is derived from the contract, not written out by hand', () => {
  assert.ok(!/appointment\/AddRecord|admin\/SecurityUpdate/.test(SOURCE),
    'a hard-coded route in the check would fall behind the contract the first time a page was added');
  assert.match(SOURCE, /require\('\.\/lib\/mutator-routes'\)/);
});

test('every class the contract registers resolves to at least one route', () => {
  const { routes, unmapped } = mutatorRoutes();
  assert.deepEqual(unmapped, [],
    `these contract-registered controllers have no address: ${unmapped.join(', ')}`);
  const classes = unconditionalMutatorClasses();
  assert.ok(classes.length >= 30, `expected the contract to register many mutators, found ${classes.length}`);
  assert.ok(routes.length >= classes.length,
    'a controller with two addresses should contribute both, so routes cannot be fewer than classes');
});

test('a controller resolves to its own addresses', () => {
  assert.deepEqual(routesForClass('io.github.carlos_emr.carlos.admin.web.LoginRecordController#delete'),
    ['admin/SecurityDelete']);
  assert.deepEqual(routesForClass('io.github.carlos_emr.carlos.admin.web.ClinicNumberController#add'),
    ['admin/clinicNbrManageAdd']);
  assert.deepEqual(routesForClass('io.github.carlos_emr.carlos.admin.web.NoSuchController'), []);
});

test('an entry can name one handler of a controller that also shows pages', () => {
  const synthetic = [
    'static Stream<Arguments> unconditionalMutators() { return Stream.of(',
    '  Arguments.of("io.example.LoginController#save", "_admin", "w"));',
    '}',
    'private static final Set<String> CONDITIONAL_MUTATORS = Set.of();',
  ].join('\n');
  const routes = [
    { controller: 'io.example.LoginController', handler: 'show', address: '/login/show' },
    { controller: 'io.example.LoginController', handler: 'save', address: '/login/save' },
  ];
  const [entry] = unconditionalMutatorClasses(synthetic);
  assert.deepEqual(routesForClass(entry, routes), ['login/save']);
  assert.deepEqual(routesForClass('io.example.LoginController', routes), ['login/show', 'login/save']);
});

test('the parser fails loudly if the contract block is renamed', () => {
  // Returning an empty list would leave the check passing while driving nothing.
  assert.throws(
    () => unconditionalMutatorClasses('class Something { /* no such block */ }'),
    /no longer has the unconditionalMutators\(\) block/,
  );
});

test('a mutator registered through a String constant is driven like a quoted one', () => {
  // The contract names the schedule's status controller once, as a constant. Reading only
  // quoted names dropped its route while the count assertions above still passed.
  const classes = unconditionalMutatorClasses();
  assert.ok(classes.includes('io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceStatusController'));
  const routes = mutatorRoutes().routes.map((entry) => entry.route);
  assert.ok(routes.includes('schedule/workspace/status'));

  const synthetic = [
    'private static final String SAVE = "io.example.SaveController";',
    'static Stream<Arguments> unconditionalMutators() { return Stream.of(',
    '  Arguments.of(SAVE, "_pref", "w"),',
    '  Arguments.of("io.example.DropController", "_admin", "w"));',
    '}',
    'private static final Set<String> CONDITIONAL_MUTATORS = Set.of(SAVE);',
  ].join('\n');
  assert.deepEqual(unconditionalMutatorClasses(synthetic), ['io.example.SaveController', 'io.example.DropController']);
});

test('a registration the parser cannot resolve fails instead of being skipped', () => {
  const synthetic = [
    'static Stream<Arguments> unconditionalMutators() { return Stream.of(',
    '  Arguments.of(UNDECLARED, "_pref", "w"));',
    '}',
    'private static final Set<String> CONDITIONAL_MUTATORS = Set.of();',
  ].join('\n');
  assert.throws(() => unconditionalMutatorClasses(synthetic), /registers UNDECLARED/);
});

test('the conditional list is read to its end, past comments that contain ");"', () => {
  const { conditionalMutatorClasses } = require('./lib/mutator-routes');
  const synthetic = [
    'private static final String LATER = "io.example.LaterController";',
    'private static final Set<String> CONDITIONAL_MUTATORS = Set.of(',
    '    "io.example.FirstController",',
    '    // GET renders the editor (view); only a POST saves -- see LaterController.',
    '    /* a block comment ); too */',
    '    "io.example.SecondController",',
    '    LATER);',
  ].join('\n');
  assert.deepEqual(conditionalMutatorClasses(synthetic),
    ['io.example.FirstController', 'io.example.SecondController', 'io.example.LaterController']);

  // The real list: every quoted entry between the declaration and the next set.
  const block = CONTRACT.slice(
    CONTRACT.indexOf('private static final Set<String> CONDITIONAL_MUTATORS'),
    CONTRACT.indexOf('private static final Set<String> NON_MUTATOR_GATES'),
  ).replace(/\/\/[^\n]*/g, '');
  const quoted = [...block.matchAll(/"([a-zA-Z0-9_.]+(?:Controller|Action))"/g)].map((found) => found[1]);
  assert.deepEqual(conditionalMutatorClasses().slice().sort(), quoted.slice().sort());
});

test('only unconditional mutators are driven', () => {
  // A CONDITIONAL_MUTATOR rejects GET only when a mutation-intent parameter is
  // present, and this check deliberately sends none -- so including them would
  // produce failures that are correct behaviour.
  const classes = unconditionalMutatorClasses();
  // The DECLARATIONS, not the first mention: both names appear in the class
  // javadoc above them, and slicing from there gives an empty block that would
  // make this test pass while checking nothing.
  const conditionalBlock = CONTRACT.slice(
    CONTRACT.indexOf('private static final Set<String> CONDITIONAL_MUTATORS'),
    CONTRACT.indexOf('private static final Set<String> NON_MUTATOR_GATES'),
  );
  const conditional = [...conditionalBlock.matchAll(/"([a-zA-Z0-9_.]+(?:Controller|Action))"/g)].map((found) => found[1]);
  assert.ok(conditional.length > 0, 'the contract must still have a conditional list for this to mean anything');
  for (const name of conditional) {
    assert.ok(!classes.includes(name), `${name} is conditional and must not be driven without mutation intent`);
  }
});

test('a route that ends the session is driven last', () => {
  // logout is on the list and is supposed to answer 405. If it does not, the GET
  // ends the session and every route after it reports 401/403 -- one real
  // finding turning into thirty misleading ones.
  const ordered = orderedRoutes(mutatorRoutes().routes);
  const last = ordered[ordered.length - 1];
  assert.match(last.route, /logout/i);
  assert.equal(ordered.filter((entry) => /logout/i.test(entry.route)).length, 1);
  // And nothing was lost by the reordering.
  assert.equal(ordered.length, mutatorRoutes().routes.length);
});

test('405 is what the contract actually does, not a guess', () => {
  assert.equal(EXPECTED_STATUS, 405);
  assert.match(CONTRACT, /SC_METHOD_NOT_ALLOWED|405/);
  // And the addresses really answer that way rather than throwing: the page servlet refuses a method that an
  // address does not declare. No address of these classes declares GET, but for the pages that the contract names.
  const mutators = new Set(unconditionalMutatorClasses());
  const reading = readingHandlers();
  const alsoGet = pageRoutes()
    .filter(({ controller, handler, methods }) => mutators.has(controller)
      && !reading.has(`${controller}#${handler}`) && methods.join() !== 'POST')
    .map(({ address }) => address);
  assert.deepEqual(alsoGet, []);
});

test('a page that the contract excepts is not driven, and the writes beside it are', () => {
  const table = [
    { address: '/x/Editor', methods: ['GET'], controller: 'io.example.FlowSheetController', handler: 'showEditor' },
    { address: '/x/Save', methods: ['POST'], controller: 'io.example.FlowSheetController', handler: 'save' },
  ];
  assert.deepEqual(routesForClass('io.example.FlowSheetController', table), ['x/Editor', 'x/Save']);

  const custom = 'io.github.carlos_emr.carlos.commn.web.FlowSheetCustomController';
  assert.ok(readingHandlers().has(`${custom}#showEditor`));
  const driven = routesForClass(custom);
  assert.ok(driven.length > 3 && !driven.some((route) => route.endsWith('/FlowSheetCustomEditor')), driven.join());
});

test('each wrong status is explained as what it means, not just as "not 405"', () => {
  // A 200 and a 404 are different findings and want different follow-up; a run
  // that says only "expected 405" makes the reader re-derive that every time.
  assert.match(diagnose(200), /one-click CSRF/);
  assert.match(diagnose(302), /redirected instead of refusing/);
  assert.match(diagnose(404), /route did not resolve/);
  assert.match(diagnose(403), /authentication rather than method/);
  assert.match(diagnose(500), /past the point the contract requires/);
});

test('the probes carry no parameters, so a hole is found without being fed', () => {
  // If the contract does NOT hold for some route, the request reaches the controller
  // body. Sending no demographic_no, appointment_no or form data means it finds
  // nothing to act on.
  assert.match(SOURCE, /authenticatedProbe\(\{context, config\}, url, \{ method, timeout, maxRedirects: 0 \}\)/);
  assert.ok(!/demographic_no=|appointment_no=|params:/.test(SOURCE),
    'the check must not supply the data a real mutation would need');
});

test('HEAD is probed as well as GET, and first', () => {
  // A container answers HEAD by running doGet() and discarding the body, so an
  // action that tests `"GET".equals(method)` refuses the GET and performs the
  // mutation on the HEAD. A GET-only check reports that hole as clean.
  assert.deepEqual(PROBED_METHODS, ['HEAD', 'GET']);
  // First, so that ordering still holds for the session-ending route: see
  // orderedRoutes.
  assert.match(SOURCE, /for \(const method of PROBED_METHODS\)/);
});

test('the login page this check renders is read back', () => {
  // The session is established through the UI on a strictly wired page. Without
  // the assertion the recorder collects a broken login page and nobody looks.
  assert.match(SOURCE, /assertStrictPage\(recorder\)/);
});

test('redirects are observed, not followed', () => {
  // Following a 302 would report the status of wherever it landed, turning "it
  // redirected instead of refusing" into a 200 or a 404 about another page.
  assert.match(SOURCE, /maxRedirects: 0/);
});

test('the session is a real logged-in provider', () => {
  // An anonymous request is refused before it reaches the controller, so it would
  // prove nothing about the method check.
  assert.match(SOURCE, /await login\(context, config, recorder\)/);
});

test('each mutator route is derived once, not twice', () => {
  // `\s+` already matches a newline, so the same-line pattern covered the
  // multiline form too and the "multiline" pattern matched every one of them a
  // SECOND time. The live check then probed those mutators twice and reported
  // an inflated route count -- the number a reader uses to judge whether
  // coverage shrank.
  const { routes } = mutatorRoutes();
  const seen = routes.map((entry) => `${entry.route}|${entry.simpleName}`);
  assert.deepEqual([...new Set(seen)].sort(), [...seen].sort(),
    `duplicate route entries: ${seen.filter((x, i) => seen.indexOf(x) !== i).join(', ')}`);
});

test('the derivation still resolves every registered mutator', () => {
  // The duplicate-removal above must not have been achieved by dropping the
  // multiline declarations, which is the other way to make the list unique.
  const { routes, unmapped } = mutatorRoutes();
  assert.deepEqual(unmapped, [], 'every contract class must resolve to a route');
  assert.ok(routes.length >= 20,
    `only ${routes.length} routes derived; the contract registers far more than that`);
});

test('the live check names the conditional mutators it does not probe', () => {
  // The check covers the UNCONDITIONAL half of the mutator contract. Reporting
  // only "N mutator routes refused GET" invites reading that as the whole
  // contract, when ten conditional mutators are deliberately absent from it.
  const { conditionalMutatorClasses } = require('./lib/mutator-routes');
  const conditional = conditionalMutatorClasses();
  assert.ok(conditional.length > 0,
    'the contract declares conditional mutators; parsing none would report full coverage of a contract '
    + 'this check does not fully cover');
  for (const name of conditional) {
    assert.match(name, /Controller$/);
  }

  const source = require('node:fs').readFileSync(
    require.resolve('./mutator-get-rejection-live-playwright-checks'), 'utf8',
  );
  assert.match(source, /conditionalMutatorClasses\(\)/);
  assert.match(source, /NOT probed here, by design/);
  assert.match(source, /conditionalNotProbed/);
});

test('the conditional and unconditional halves of the contract do not overlap', () => {
  // A class in both lists would be probed live AND excused, which is the one
  // combination that would make the report actively misleading.
  const { conditionalMutatorClasses, unconditionalMutatorClasses } = require('./lib/mutator-routes');
  const conditional = new Set(conditionalMutatorClasses());
  const overlap = unconditionalMutatorClasses().filter((name) => conditional.has(name));
  assert.deepEqual(overlap, []);
});

test('a BC-only route refused by province is accepted only where the interceptor refuses it', () => {
  // BcBillingProvinceInterceptor answers 404 before the controller runs on an install that is not BC.
  // That is safer than the contract (no method reaches the controller), so it is not a failure there.
  assert.equal(refusedByProvince('billing/CA/BC/UpdateBilling', 404, 'ON'), true);
  assert.equal(refusedByProvince('saveQuickBillingBC', 404, 'ON'), true);
  // A BC install must still answer 405: the page is reachable there.
  assert.equal(refusedByProvince('billing/CA/BC/UpdateBilling', 404, 'BC'), false);
  // An unknown province relaxes nothing.
  assert.equal(refusedByProvince('billing/CA/BC/UpdateBilling', 404, ''), false);
  // Only 404, and only the interceptor's routes.
  assert.equal(refusedByProvince('billing/CA/BC/UpdateBilling', 200, 'ON'), false);
  assert.equal(refusedByProvince('billing/CA/BC/UpdateBilling', 302, 'ON'), false);
  assert.equal(refusedByProvince('billing/CA/ON/BillingONSave', 404, 'ON'), false);
  assert.equal(refusedByProvince('appointment/AddRecord', 404, 'ON'), false);
});

test('the province predicate is the interceptor\'s own', () => {
  // If the interceptor starts guarding another route, or stops guarding one, this check must
  // follow it deliberately rather than keep excusing a 404 the product no longer sends.
  const interceptor = fs.readFileSync(path.join(__dirname, '..',
    'src/main/java/io/github/carlos_emr/carlos/billings/ca/bc/pageUtil/BcBillingProvinceInterceptor.java'), 'utf8');
  const literals = [...interceptor.matchAll(/"([^"]+)"\.equals\(address\)|address\.startsWith\("([^"]+)"\)/g)]
    .map((match) => match[1] || match[2]);
  assert.deepEqual(literals.sort(), ['/billing/CA/BC/']);
  // The four addresses of quick billing stand in a controller with @OnlyInProvince.
  const quickBilling = fs.readFileSync(path.join(__dirname, '..',
    'src/main/java/io/github/carlos_emr/carlos/billings/ca/bc/quickbilling/QuickBillingController.java'), 'utf8');
  assert.match(quickBilling, /@OnlyInProvince\(OnlyInProvince\.Province\.BRITISH_COLUMBIA\)/);
  assert.ok(BC_ONLY_ROUTE.test('billing/CA/BC/anything') && BC_ONLY_ROUTE.test('quickBillingBC')
    && BC_ONLY_ROUTE.test('quickBillingBCAddBill') && BC_ONLY_ROUTE.test('quickBillingBCRemoveBill')
    && BC_ONLY_ROUTE.test('saveQuickBillingBC') && !BC_ONLY_ROUTE.test('billing/CA/BC'));
});

test('merging and unmerging patients resolve to their own addresses instead of the view gate', () => {
  assert.deepEqual(routesForClass('io.github.carlos_emr.carlos.demographic.pageUtil.DemographicMergeRecordController'),
    ['admin/MergePatientRecords', 'admin/UnmergePatientRecords']);
});
