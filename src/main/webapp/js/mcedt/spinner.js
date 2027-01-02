/*
 * Copyright (c) 2014-2015. KAI Innovations Inc. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/mcedt/mailbox/spinner.jsp.
 */
(function () {
    'use strict';

    let hideTimer = null;

    function hideSpin() {
        const screen = document.getElementById('screen');
        const spinner = document.getElementById('spinner');
        if (!screen || !spinner) {
            return;
        }
        screen.classList.remove('active-spinner');
        spinner.style.opacity = '0';
        if (hideTimer !== null) {
            window.clearTimeout(hideTimer);
        }
        hideTimer = window.setTimeout(() => {
            spinner.classList.remove('active-spinner');
            spinner.style.opacity = '1';
            hideTimer = null;
        }, 300);
    }

    function showSpin(locked) {
        const screen = document.getElementById('screen');
        const spinner = document.getElementById('spinner');
        if (!screen || !spinner) {
            return;
        }
        if (hideTimer !== null) {
            window.clearTimeout(hideTimer);
            hideTimer = null;
        }
        spinner.style.opacity = '1';
        screen.classList.add('active-spinner');
        spinner.classList.add('active-spinner');
        if (locked) {
            screen.removeEventListener('click', hideSpin);
        } else {
            screen.addEventListener('click', hideSpin);
        }
    }

    document.addEventListener('mcedt:show-spin', (event) => {
        showSpin(Boolean(event.detail && event.detail.locked));
    });

    document.addEventListener('mcedt:hide-spin', hideSpin);
}());
