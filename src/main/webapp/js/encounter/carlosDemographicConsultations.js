/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: extracted from DisplayDemographicConsultationRequests.jsp.
 * https://github.com/carlos-emr/carlos
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let consultPopupOpen = false;

    function popupConsultation(height, width, targetUrl) {
        const windowprops = 'height=' + height + ',width=' + width
            + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0';
        const popup = window.open(targetUrl, 'consultPopup', windowprops);
        if (popup) {
            consultPopupOpen = true;
        }
    }

    function goBack() {
        try {
            if (window.opener && !window.opener.closed) {
                window.opener.location.reload();
                window.close();
            } else if (window.history.length > 1) {
                window.history.back();
            } else {
                window.close();
            }
        } catch (ignored) {
            window.history.back();
        }
    }

    function initDataTable(root) {
        const table = document.getElementById('consultTable');
        if (!table || !window.jQuery || !window.jQuery.fn.DataTable) {
            return;
        }
        if (window.jQuery.fn.DataTable.isDataTable(table)) {
            return;
        }
        const options = {
            order: [[7, 'desc']]
        };
        const langUrl = root.dataset.datatablesLangUrl || '';
        if (langUrl) {
            options.language = {url: langUrl};
        }
        window.jQuery(table).DataTable(options);
    }

    window.addEventListener('focus', function () {
        if (consultPopupOpen) {
            consultPopupOpen = false;
            window.location.reload();
        }
    });

    carlosPage.on('click', {
        'encounter.demographicConsultations.open': function (link, event) {
            if (event.defaultPrevented || event.button || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) {
                return;
            }
            event.preventDefault();
            popupConsultation(700, 960, link.href);
        },
        'encounter.demographicConsultations.goBack': function () {
            goBack();
        }
    });

    carlosPage.start('encounter.demographicConsultations', function (root) {
        window.focus();
        initDataTable(root);
    });
}());
