/**
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * You may redistribute it and/or modify it under version 2 of the License,
 * or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

/**
 * Tells the user's other CARLOS windows that the ONE ID organisation is about to change.
 *
 * Loaded by the organisation picker (WEB-INF/jsp/provider/oneIdUaoSelect.jsp) for a signed-in
 * user. A provincial viewlet opened for one organisation must be closed and started again when
 * the user switches to another, and the window showing it has no other way to learn of the
 * switch: it happens in this window, by an ordinary form post.
 *
 * What is sent is one fixed word on a same-origin BroadcastChannel. It carries no organisation,
 * user or patient, so a listener learns only that a switch was submitted. The channel name ends
 * with the context path, because two CARLOS applications can share one origin.
 *
 * The picker does not depend on this script. Where the browser has no BroadcastChannel, or the
 * channel throws, the form is submitted exactly as it would be without it.
 *
 * @since 2026-12-08
 */
(function () {
    'use strict';

    /** Channel prefix and message, shared with the pages that listen. */
    var CHANNEL_PREFIX = 'carlos_oneid_organisation_';
    var MESSAGE = 'organisation-switch';

    var form = document.getElementById('oneIdUaoSelectForm');
    if (!form || typeof BroadcastChannel === 'undefined') {
        return;
    }

    form.addEventListener('submit', function () {
        try {
            var channel = new BroadcastChannel(CHANNEL_PREFIX + (form.getAttribute('data-carlos-context') || ''));
            channel.postMessage(MESSAGE);
            channel.close();
        } catch (e) {
            // Announcing is a courtesy to other windows; the switch itself must go ahead.
        }
    });
})();
