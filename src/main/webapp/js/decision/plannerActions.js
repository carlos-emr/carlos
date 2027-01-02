/*
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 * Modifications by CARLOS Contributors, 2026: derived from inline scripts in
 * WEB-INF/jsp/decision/annualreview/*.jsp and WEB-INF/jsp/decision/antenatal/*.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
(function () {
    'use strict';

    carlosPage.start('decision.focus-window', () => {
        window.focus();
    });

    carlosPage.on('click', {
        'decision.confirm-exit': (control) => {
            const message = control.dataset.confirmText
                || 'Are you sure you wish to exit without saving your changes?';
            if (window.confirm(message)) {
                window.close();
            }
        },
        'decision.open-popup': (control) => {
            const url = control.dataset.popupUrl;
            if (!url) {
                return;
            }
            const [width, height] = (control.dataset.windowSize || '800x700').split('x');
            const windowName = control.dataset.window || 'editxml';
            const windowProps = 'height=' + height + ',width=' + width
                + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,top=5,left=5';
            window.open(url, windowName, windowProps);
        }
    });
}());
