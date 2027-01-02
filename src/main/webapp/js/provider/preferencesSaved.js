/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modified by the CARLOS EMR Project (2026+): moved out of provider/providerupdatepreference.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
/** The Preferences page after a save: every open schedule learns how its links open, the one behind it is drawn again. */
(function () {
    'use strict';

    // Each schedule listens to this channel and to this entry of the storage, see provider/schedulePage.js.jsp.
    const NAVIGATION_MODE = 'carlos_schedule_navigation_mode';

    /** One way that a browser refuses must not stop the others, nor the end of the save. */
    function attempt(way) {
        try {
            way();
        } catch (refused) {
            console.warn('A schedule was not told how its links open', refused);
        }
    }

    function tellNavigationMode(mode, schedule) {
        const change = {mode, source: 'provider-preference', timestamp: Date.now()};
        attempt(() => schedule?.applyScheduleNavigationPreference?.(mode));
        attempt(() => {
            const channel = new BroadcastChannel(NAVIGATION_MODE);
            channel.postMessage(change);
            channel.close();
        });
        attempt(() => localStorage.setItem(NAVIGATION_MODE, JSON.stringify(change)));
    }

    carlosPage.start('provider.preferencesSaved', (saved) => {
        const schedule = carlosPage.opener();
        const mode = saved.dataset.navigationMode;
        if (mode) tellNavigationMode(mode, schedule);
        schedule?.refresh1?.();
        window.close();
    });
})();
