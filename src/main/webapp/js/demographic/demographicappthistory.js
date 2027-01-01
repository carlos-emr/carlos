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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026.
 * Derived from WEB-INF/jsp/demographic/demographicappthistory.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let toggleDeletedUrl = '';
    let toggleNotDeletedUrl = '';

    function popupPageNew(vheight, vwidth, url) {
        const props = 'height=' + vheight + ',width=' + vwidth
            + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes';
        const popup = window.open(url, 'demographicprofile', props);
        if (popup != null && popup.opener == null) {
            popup.opener = self;
        }
    }

    window.carlosPage.start('demographic.appt-history', function (container) {
        toggleDeletedUrl = container.dataset.deletedUrl || '';
        toggleNotDeletedUrl = container.dataset.activeUrl || '';
        const showDeleted = container.dataset.showDeleted === 'true';
        const checkbox = document.getElementById('showDeleted');
        if (checkbox) {
            checkbox.checked = showDeleted;
        }
        if (window.jQuery && window.jQuery.fn && window.jQuery.fn.DataTable) {
            const langUrl = container.dataset.datatablesLangUrl || '';
            const options = {
                searching: true,
                paging: true,
                pageLength: 10,
                order: [[0, 'desc'], [1, 'desc']]
            };
            if (langUrl) {
                options.language = { url: langUrl };
            }
            window.jQuery('#apptHistoryTbl').DataTable(options);
        }
    });

    window.carlosPage.on('change', {
        'appt-history.toggle-deleted': function (control) {
            const target = control.checked ? toggleDeletedUrl : toggleNotDeletedUrl;
            if (target) {
                window.location.href = target;
            }
        }
    });

    window.carlosPage.on('click', {
        'appt-history.open': function (control, event) {
            event.preventDefault();
            popupPageNew(
                Number(control.dataset.height || 535),
                Number(control.dataset.width || 860),
                control.dataset.url || ''
            );
        },
        'appt-history.dismiss-alert': function (control) {
            const alertBox = control.closest('.alert');
            if (alertBox) {
                alertBox.style.display = 'none';
            }
        }
    });
})();
