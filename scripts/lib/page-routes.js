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
 * Every page address, in the order of the table.
 *
 * @returns {{address: string, methods: string[], controller: string, handler: string, flags: string[],
 *   outcomes: Object<string, string>, pages: string[]}[]} `address` starts with a slash; an outcome is
 *   `view:<page>`, `forward:<address>`, `redirect:<address>`, `status:<code>` or `error:<code>`
 */
function pageRoutes(table = fs.readFileSync(ROUTE_TABLE, 'utf8')) {
  const routes = table.split('\n').filter((line) => line && !line.startsWith('#')).map((line) => {
    const [address, methods, handler, flags, outcomes] = line.split('\t');
    const [controller, method] = handler.split('#');
    const named = Object.fromEntries((outcomes === '-' ? [] : outcomes.split(' ')).map((outcome) => {
      const equals = outcome.indexOf('=');
      return [outcome.slice(0, equals), outcome.slice(equals + 1)];
    }));
    return {
      address,
      methods: methods.split(','),
      controller,
      handler: method,
      flags: flags === '-' ? [] : flags.split(' '),
      outcomes: named,
      pages: Object.values(named).filter((target) => target.startsWith('view:'))
        .map((target) => target.slice('view:'.length).split('?')[0]),
    };
  });
  if (routes.length < FEWEST_ROUTES) {
    throw new Error(`page-routes.tsv holds only ${routes.length} addresses; restore it with PageRouteTableUnitTest`);
  }
  return routes;
}

/** The route of an address, for example `/tickler/AddTickler`; fails when CARLOS has no such page. */
function pageRoute(address, routes = pageRoutes()) {
  const found = routes.find((route) => route.address === address);
  if (!found) {
    throw new Error(`no controller answers ${address}`);
  }
  return found;
}

module.exports = { FEWEST_ROUTES, ROUTE_TABLE, pageRoute, pageRoutes };
