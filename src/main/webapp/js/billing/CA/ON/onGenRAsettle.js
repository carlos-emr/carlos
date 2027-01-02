/**
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
 *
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
 * Modifications by CARLOS Contributors, 2026: derived from billing/CA/ON/onGenRAsettle.jsp
 * and billing/CA/ON/onGenRAsettle35.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    carlosPage.start('billing.raSettle', function (element) {
        const raList = element.dataset.raList;
        try {
            const opener = carlosPage.opener();
            if (opener && !opener.closed && typeof opener.refresh === 'function') {
                opener.refresh();
                window.close();
                return;
            }
        } catch (e) {
            // A closed, cross-origin or failing opener: fall through to the RA list.
        }
        if (raList) {
            window.location.replace(raList);
        }
    });
}());
