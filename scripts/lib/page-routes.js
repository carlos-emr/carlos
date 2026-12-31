/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

/*
 * The addresses of CARLOS's pages, for scripts that cannot ask the running application.
 *
 * Every address is declared on its controller in Java. PageRouteTableUnitTest writes them all into
 * page-routes.tsv and fails when the file and the controllers differ, so a script can rely on it
 * without reading Java.
 */

const fs = require('node:fs');
const path = require('node:path');

const ROUTE_TABLE = path.join(__dirname, '..', '..', 'src', 'test', 'resources', 'mvc', 'page-routes.tsv');

/** CARLOS has far more pages. Fewer rows mean that the table was cut off, and a check would pass for want of rows. */
const FEWEST_ROUTES = 1000;

/**
 * Every page address, in the order of the table. An address with one handler for showing and one for saving
 * has two entries.
 *
 * @returns {{address: string, methods: string[], controller: string, handler: string, flags: string[],
 *   outcomes: Object<string, string>, answers: string[], pages: string[]}[]} `address` starts with a slash.
 *   `flags` say who may use it (`right:<object>,<object>:<level>`, `sign-in` or `public`), and more. An answer is
 *   `view:<page>`, `forward:<address>`, `redirect:<address>`, `status:<code>` or `error:<code>`; `outcomes` has
 *   those with a name, `answers` those without.
 */
function pageRoutes(table = fs.readFileSync(ROUTE_TABLE, 'utf8')) {
  const routes = table.split('\n').filter((line) => line && !line.startsWith('#')).map((line) => {
    const [address, methods, handler, flags, outcomes] = line.split('\t');
    const [controller, method] = handler.split('#');
    const named = {};
    const answers = [];
    for (const outcome of outcomes === '-' ? [] : outcomes.split(' ')) {
      const [, name, answer] = /^(?:([^:=]+)=)?(.*)$/.exec(outcome);
      if (name === undefined) {
        answers.push(answer);
      } else {
        named[name] = answer;
      }
    }
    return {
      address,
      methods: methods.split(','),
      controller,
      handler: method,
      flags: flags === '-' ? [] : flags.split(' '),
      outcomes: named,
      answers,
      pages: [...Object.values(named), ...answers].filter((target) => target.startsWith('view:'))
        .map((target) => target.slice('view:'.length).split('?')[0]),
    };
  });
  if (routes.length < FEWEST_ROUTES) {
    throw new Error(`page-routes.tsv holds only ${routes.length} addresses; restore it with PageRouteTableUnitTest`);
  }
  return routes;
}

/**
 * The route of an address, for example `/tickler/AddTickler`; fails when CARLOS has no such page.
 *
 * @param {string} [method] needed for an address with two handlers. GET also answers HEAD unless flagged no-head.
 */
function pageRoute(address, routes = pageRoutes(), method = undefined) {
  const found = routes.filter((route) => route.address === address
    && (method === undefined || route.methods.includes(method)
      || (method === 'HEAD' && route.methods.includes('GET') && !route.flags.includes('no-head'))));
  if (found.length === 0) {
    throw new Error(`no controller answers ${address}`);
  }
  if (found.length > 1) {
    throw new Error(`${address} has a handler for ${found.map((route) => route.methods).join(' and one for ')}`);
  }
  return found[0];
}

module.exports = { FEWEST_ROUTES, ROUTE_TABLE, pageRoute, pageRoutes };
