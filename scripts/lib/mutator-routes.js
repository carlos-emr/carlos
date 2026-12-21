#!/usr/bin/env node
/**
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * You may redistribute it and/or modify it under version 3 of the License,
 * or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

/*
 * The routes of every action the GET/HEAD rejection contract covers, read from
 * the contract itself.
 *
 * WHY DERIVED AND NOT LISTED. CLAUDE.md makes registering a new mutator in
 * MutatorActionGetRejectionContractUnitTest a build requirement: the discovery
 * scan fails until it is classified. A hand-written list here would fall behind
 * that the first time somebody added an action, and the live check would quietly
 * stop covering it -- the failure mode the unit contract was built to prevent,
 * reintroduced one layer up. Reading the Java manifest means the live check
 * cannot cover less than the UNCONDITIONAL half of the unit contract.
 *
 * THAT IS THE WHOLE CLAIM, deliberately. Only `unconditionalMutators()` is read.
 * NON_MUTATOR_GATES are supposed to permit GET, so there is nothing to drive.
 * CONDITIONAL_MUTATORS reject GET only when a mutation-intent parameter is
 * present -- and supplying one against a LIVE deployment is not a probe worth
 * running: if the guard under test is broken, the request it takes to prove that
 * is the request that performs the mutation. Those actions are covered by the
 * focused *2ActionTest CLAUDE.md requires alongside the manifest entry, where
 * the dependency is mocked and a failure costs nothing. Do not widen this to
 * them without solving that first.
 */

const fs = require('node:fs');
const path = require('node:path');

const REPO_ROOT = path.join(__dirname, '..', '..');
const CONTRACT_SOURCE = path.join(
  REPO_ROOT, 'src', 'test', 'java', 'io', 'github', 'carlos_emr', 'carlos', 'app', 'contract',
  'MutatorActionGetRejectionContractUnitTest.java',
);
const STRUTS_DIR = path.join(REPO_ROOT, 'src', 'main', 'webapp', 'WEB-INF', 'classes');

/*
 * A class is registered either as a quoted name or through one of the contract's
 * `private static final String NAME = "...";` constants: the ChartSpace actions
 * are named once that way because three lists repeat them. Reading only quoted
 * names, as this did, dropped both ChartSpace mutators from the live check while
 * every assertion here still passed -- so constants are resolved, and a constant
 * the file does not declare is an error rather than a skipped entry.
 *
 * Mutators are named `*2Action` by convention; the ChartSpace actions, which own
 * their package, are `*Action`. Both are accepted.
 */
const REGISTERED_CLASS = /(?:"([a-zA-Z0-9_.]+Action)"|\b([A-Z][A-Z0-9_]*)\b(?=\s*[,)]|\s*$))/g;

function stringConstants(source) {
  const constants = new Map();
  for (const found of source.matchAll(/\bstatic\s+final\s+String\s+([A-Z][A-Z0-9_]*)\s*=\s*"([^"]*)"\s*;/g)) {
    constants.set(found[1], found[2]);
  }
  return constants;
}

/** Class names in one registration block: quoted `...Action` names and constants that hold one. */
function registeredClasses(block, source, pattern) {
  const constants = stringConstants(source);
  const classes = [];
  for (const found of block.matchAll(pattern)) {
    if (found[1]) {
      classes.push(found[1]);
      continue;
    }
    if (!constants.has(found[2])) {
      throw new Error(
        `MutatorActionGetRejectionContractUnitTest registers ${found[2]}, which is not a String constant this `
        + 'parser can resolve. Declare it as `private static final String NAME = "fully.qualified.Class";`, or '
        + 'the live check would silently stop covering that action.',
      );
    }
    classes.push(constants.get(found[2]));
  }
  return classes;
}

/** The fully-qualified class names registered as unconditional mutators. */
function unconditionalMutatorClasses(source = fs.readFileSync(CONTRACT_SOURCE, 'utf8')) {
  const start = source.indexOf('static Stream<Arguments> unconditionalMutators()');
  const end = source.indexOf('private static final Set<String> CONDITIONAL_MUTATORS');
  if (start < 0 || end < 0 || end < start) {
    throw new Error(
      'MutatorActionGetRejectionContractUnitTest no longer has the unconditionalMutators() block this reads. '
      + 'The live check derives its routes from it, so it must be updated with the contract rather than left '
      + 'to silently cover nothing.',
    );
  }
  // Only the FIRST argument of each Arguments.of(...) names a class; the rest are
  // a security object and a privilege.
  return registeredClasses(
    source.slice(start, end),
    source,
    /Arguments\.of\(\s*(?:"([a-zA-Z0-9_.]+Action)"|([A-Z][A-Z0-9_]*)\s*,)/g,
  );
}

/**
 * The classes registered as CONDITIONAL mutators, so the live check can say what
 * it is not probing instead of leaving the omission to be inferred.
 *
 * Deliberately NOT turned into probes: see the header. Naming them in the report
 * is the difference between "12 mutator routes refused GET" and a reader taking
 * that for the whole contract.
 */
function conditionalMutatorClasses(source = fs.readFileSync(CONTRACT_SOURCE, 'utf8')) {
  const start = source.indexOf('private static final Set<String> CONDITIONAL_MUTATORS');
  if (start < 0) {
    throw new Error(
      'MutatorActionGetRejectionContractUnitTest no longer declares CONDITIONAL_MUTATORS. The live check '
      + 'reports the classes it deliberately does not probe, and a silent empty list would read as full '
      + 'coverage of the contract.',
    );
  }
  // COMMENTS OUT FIRST, THEN THE END. The entries carry comments, and one of them
  // reads "(view);": finding the closing `);` in the raw text ended the list
  // there, after 53 of its 98 classes, so the report named only those as not
  // probed and the overlap check below compared against half the list.
  const rest = source.slice(start).replace(/\/\*[\s\S]*?\*\//g, '').replace(/\/\/[^\n]*/g, '');
  const open = rest.indexOf('Set.of(');
  const end = rest.indexOf(');', open);
  if (open < 0 || end < 0) {
    throw new Error('CONDITIONAL_MUTATORS is no longer a Set.of(...) this parser can read.');
  }
  return registeredClasses(rest.slice(open + 'Set.of('.length, end), source, REGISTERED_CLASS);
}

/** Every `<action name=... class=...>` pair across the modular Struts config. */
function strutsActions(directory = STRUTS_DIR) {
  const xml = fs.readdirSync(directory)
    .filter((name) => name.startsWith('struts') && name.endsWith('.xml'))
    .map((name) => fs.readFileSync(path.join(directory, name), 'utf8'))
    .join('\n');
  // THE START TAG FIRST, THEN ITS ATTRIBUTES. The old pattern required class to
  // follow name with only whitespace between them, so `<action name="x"
  // method="y" class="Z">` matched nothing and that mutator dropped silently
  // out of the live check -- a security check quietly covering less, which is
  // the failure this suite exists to report. Measured on release/2026.08: both
  // spellings find the same 1,077 actions today, so this is protection against
  // a reformat rather than a fix for a present gap, and the test pins that
  // equality so the change stays behaviour-preserving.
  //
  // ONE pass, not two. An earlier attempt added a second "multiline" pattern
  // beside the first; \s+ already matches a newline, so every multiline action
  // matched twice and the live check probed those mutators twice and reported
  // an inflated route count -- the number a reader uses to judge whether
  // coverage shrank.
  const actions = [];
  for (const tag of xml.matchAll(/<action\b[^>]*>/g)) {
    const name = tag[0].match(/\bname="([^"]+)"/);
    const declared = tag[0].match(/\bclass="([^"]+)"/);
    if (name && declared) {
      actions.push({ route: name[1], declared: declared[1] });
    }
  }
  return actions;
}

/**
 * Resolve a class to the routes that reach it.
 *
 * The config names an action either by its fully-qualified class or by its
 * Spring bean id, which is the simple name with a lowercase initial
 * (`class="securityDelete2Action"`). Both forms are live in struts-admin.xml, so
 * matching only the FQCN silently drops those routes from the check.
 */
const SPRING_BEAN_OVERRIDES = {
  'io.github.carlos_emr.carlos.demographic.pageUtil.DemographicMergeRecord2Action': 'demographicMergeMutation2Action',
};

function routesForClass(className, actions) {
  const simple = className.split('.').pop();
  const bean = SPRING_BEAN_OVERRIDES[className] || (simple.charAt(0).toLowerCase() + simple.slice(1));
  return actions
    .filter((action) => action.declared === className || action.declared === bean)
    .map((action) => action.route);
}

/**
 * Every route the live GET-rejection check should drive.
 *
 * @returns {{route: string, className: string, simpleName: string}[]}
 */
function mutatorRoutes(options = {}) {
  const classes = options.classes || unconditionalMutatorClasses();
  const actions = options.actions || strutsActions();
  const routes = [];
  const unmapped = [];
  for (const className of classes) {
    const found = routesForClass(className, actions);
    if (!found.length) {
      unmapped.push(className);
      continue;
    }
    for (const route of found) {
      routes.push({ route, className, simpleName: className.split('.').pop() });
    }
  }
  return { routes, unmapped };
}

module.exports = {
  CONTRACT_SOURCE, STRUTS_DIR, conditionalMutatorClasses, mutatorRoutes, routesForClass, strutsActions,
  unconditionalMutatorClasses,
};
