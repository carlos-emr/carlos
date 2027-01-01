// Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
'use strict';
const fs = require('node:fs');
const path = require('node:path');

// Expand the extracted card runtime script tag for source-based tests. Take the route from
// the calling page so a cross-workspace action is visible to the request assertions.
module.exports = function readRxCardPage(file, encoding = 'utf8') {
    const source = fs.readFileSync(file, encoding);
    const action = source.match(/<c:set var="rxActionPath" value="(rx|carlosrx)"\/>/);
    if (!action) throw new Error('Missing workspace action path in ' + file);
    return source.replace(/<carlos:script\s+src="\/share\/javascript\/(rx-card-[\w-]+\.js)"[^>]*\/>/g, (_, script) => {
        const content = fs.readFileSync(path.join(__dirname, '../../src/main/webapp/share/javascript', script), 'utf8');
        return content
            .replace(/const rxCardActionPath = [^;]+;/, '')
            .replace(/\brxCardActionPath\b/g, () => JSON.stringify(action[1]))
            .replace(/const rxCardMsgRenalUnavailable = [^;]+;/, '')
            .replace(/\brxCardMsgRenalUnavailable\b/g, () => JSON.stringify('oscarRx.renal.unavailable'))
            .replace(/const rxCardMsgDraftReviewRequired = [^;]+;/, '')
            .replace(/\brxCardMsgDraftReviewRequired\b/g, () => JSON.stringify('oscarRx.draftReviewRequired'));
    });
};
