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
 * The routes of every page the GET/HEAD rejection contract covers, read from
 * the contract itself.
 *
 * WHY DERIVED AND NOT LISTED. CLAUDE.md makes registering a new mutator in
 * MutatorActionGetRejectionContractUnitTest a build requirement: the discovery
 * scan fails until it is classified. A hand-written list here would fall behind
 * that the first time somebody added a page, and the live check would quietly
 * stop covering it -- the failure mode the unit contract was built to prevent,
 * reintroduced one layer up. Reading the Java manifest means the live check
 * cannot cover less than the UNCONDITIONAL half of the unit contract.
 *
 * THAT IS THE WHOLE CLAIM, deliberately. Only `unconditionalMutators()` is read.
 * NON_MUTATOR_GATES are supposed to permit GET, so there is nothing to drive.
 * CONDITIONAL_MUTATORS reject GET only when a mutation-intent parameter is
 * present -- and supplying one against a LIVE deployment is not a probe worth
 * running: if the guard under test is broken, the request it takes to prove that
 * is the request that performs the mutation. Those pages are covered by the
 * focused test CLAUDE.md requires alongside the manifest entry, where
 * the dependency is mocked and a failure costs nothing. Do not widen this to
 * them without solving that first.
 */

const fs = require('node:fs');
const path = require('node:path');
const { pageRoutes } = require('./page-routes');

const REPO_ROOT = path.join(__dirname, '..', '..');
const CONTRACT_SOURCE = path.join(
  REPO_ROOT, 'src', 'test', 'java', 'io', 'github', 'carlos_emr', 'carlos', 'app', 'contract',
  'MutatorActionGetRejectionContractUnitTest.java',
);

/*
 * A class is registered either as a quoted name or through one of the contract's
 * `private static final String NAME = "...";` constants: the ChartSpace actions
 * are named once that way because three lists repeat them. Reading only quoted
 * names, as this did, dropped both ChartSpace mutators from the live check while
 * every assertion here still passed -- so constants are resolved, and a constant
 * the file does not declare is an error rather than a skipped entry.
 *
 * Page classes are named `*Controller`. `Login2Action` keeps its old name, because the
 * carlos-ctl tests read that file; both endings are accepted. An entry of a controller that also
 * shows pages names the one handler that is meant: `package.SaveController#save`.
 */
const REGISTERED_CLASS = /(?:"([a-zA-Z0-9_.]+(?:Controller|Action)(?:#[a-zA-Z]+)?)"|\b([A-Z][A-Z0-9_]*)\b(?=\s*[,)]|\s*$))/g;

function stringConstants(source) {
  const constants = new Map();
  for (const found of source.matchAll(/\bstatic\s+final\s+String\s+([A-Z][A-Z0-9_]*)\s*=\s*"([^"]*)"\s*;/g)) {
    constants.set(found[1], found[2]);
  }
  return constants;
}

/** Class names in one registration block: quoted class names and constants that hold one. */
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

/** The fully-qualified class names registered as unconditional mutators, some with `#handler`. */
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
    /Arguments\.of\(\s*(?:"([a-zA-Z0-9_.]+(?:Controller|Action)(?:#[a-zA-Z]+)?)"|([A-Z][A-Z0-9_]*)\s*,)/g,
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

/** The handlers, as `className#handler`, that only show a page although their controller is a registered mutator. */
function readingHandlers(source = fs.readFileSync(CONTRACT_SOURCE, 'utf8')) {
  const list = /private static final Set<String> READING_HANDLERS =\s*Set\.of\(([^;]*)\);/.exec(source);
  if (!list) {
    throw new Error(
      'MutatorActionGetRejectionContractUnitTest no longer declares READING_HANDLERS as a Set.of(...). Without it '
      + 'the live check would take the pages of a writing controller for writes that answer GET.',
    );
  }
  return new Set([...list[1].matchAll(/"([^"]+)"/g)].map((found) => found[1]));
}

/**
 * The addresses of a controller, or of its handler in `className#handler`, without the leading slash. The pages
 * that the contract excepts from a whole controller are left out.
 */
function routesForClass(className, routes = pageRoutes()) {
  const [controller, handler] = className.split('#');
  const reading = readingHandlers();
  return routes.filter((route) => route.controller === controller
      && (handler ? route.handler === handler : !reading.has(`${controller}#${route.handler}`)))
    .map((route) => route.address.slice(1));
}

/**
 * Every route the live GET-rejection check should drive.
 *
 * @returns {{route: string, className: string, simpleName: string}[]}
 */
function mutatorRoutes(options = {}) {
  const classes = options.classes || unconditionalMutatorClasses();
  const table = options.routes || pageRoutes();
  const routes = [];
  const unmapped = [];
  for (const className of classes) {
    const found = routesForClass(className, table);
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
  CONTRACT_SOURCE, conditionalMutatorClasses, mutatorRoutes, readingHandlers, routesForClass, unconditionalMutatorClasses,
};
