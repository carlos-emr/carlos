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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/schedule/schedulecreatedate.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let shownMonthUrl = '';

    carlosPage.start('schedule.createDate', (element) => {
        shownMonthUrl = element.dataset.shownMonthUrl || '';
        window.focus();
    });

    /*
     * Shows this calendar month again without posting. After Next this page is the POST
     * result of schedule/CreateDate, so reloading it would submit the week setting again and
     * regenerate every rule-made day in the range (issue #4880).
     * Called by js/schedule/scheduledatesave.js after saving or deleting a date override.
     */
    window.showCalendarMonth = function () {
        if (shownMonthUrl) {
            window.location.href = shownMonthUrl;
        }
    };

    carlosPage.on('click', {
        'schedule.openDatePopup': (link, event) => {
            if (event.defaultPrevented || event.button || event.metaKey || event.ctrlKey
                    || event.shiftKey || event.altKey) {
                return;
            }
            event.preventDefault();
            popupPage(260, 720, link.href);
        }
    });
}());
