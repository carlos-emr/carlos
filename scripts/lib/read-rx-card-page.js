// Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
'use strict';
const fs = require('node:fs');
const path = require('node:path');

// Expand the static card includes just as Jasper does. Take the route from the
// calling page so a cross-workspace action is visible to the request assertions.
module.exports = function readRxCardPage(file, encoding = 'utf8') {
    const source = fs.readFileSync(file, encoding);
    const action = source.match(/<c:set var="rxActionPath" value="(rx|carlosrx)"\/>/);
    if (!action) throw new Error('Missing workspace action path in ' + file);
    return source.replace(/<%@ include file="\/WEB-INF\/jspf\/(rx-card-[\w-]+\.jspf)" %>/g, (_, fragment) => {
        const content = fs.readFileSync(path.join(__dirname, '../../src/main/webapp/WEB-INF/jspf', fragment), 'utf8');
        return content.replace(/<%--[\s\S]*?--%>/g, '').replaceAll('${carlos:forJavaScript(rxActionPath)}', action[1]);
    });
};
