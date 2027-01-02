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
 * Modifications by CARLOS Contributors, 2026: extracted from WEB-INF/jsp/admin/admin.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function openPopup(url, name, height, width, scrollbars, resizable) {
        const features = 'height=' + height + ',width=' + width
            + ',location=no,scrollbars=' + (scrollbars ? 'yes' : 'no')
            + ',menubars=no,toolbars=no,resizable=' + (resizable ? 'yes' : 'no')
            + ',screenX=0,screenY=0,top=0,left=0';
        const popup = window.open(url, name, features);
        if (popup !== null) {
            if (popup.opener === null) {
                popup.opener = window;
            }
            popup.focus();
        }
    }

    function allowDefaultNavigation(event) {
        return event.defaultPrevented || event.button || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey;
    }

    carlosPage.on('click', {
        'admin.openFullWidthWindow': (link, event) => {
            if (allowDefaultNavigation(event)) {
                return;
            }
            event.preventDefault();
            openPopup(link.href, link.dataset.window || 'groupno', link.dataset.windowHeight || '500', screen.width, true, true);
        },
        'admin.openBillStatus': (link, event) => {
            if (allowDefaultNavigation(event)) {
                return;
            }
            event.preventDefault();
            openPopup(link.href, link.dataset.window || 'groupno', link.dataset.windowHeight || '375',
                link.dataset.windowWidth || '425', false, false);
        },
        'admin.postToPopup': (link, event) => {
            event.preventDefault();
            const form = document.getElementById(link.dataset.formId || '');
            if (!form) {
                return;
            }
            const [width, height] = (link.dataset.windowSize || '900x600').split('x');
            openPopup('', form.target || 'groupno', height, width, true, true);
            form.submit();
        }
    });
}());
