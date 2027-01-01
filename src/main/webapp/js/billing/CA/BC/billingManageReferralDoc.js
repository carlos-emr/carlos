/**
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
 * Modifications by CARLOS Contributors, 2026: extracted from billingManageReferralDoc.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    carlosPage.start('billing.bc.manageReferralDoc', function (container) {
        // The Administration panel this page opens in defines registerFormSubmit and jQuery; opened on its own, the
        // search form and the links work as plain page loads.
        if (typeof window.registerFormSubmit === 'function') {
            window.registerFormSubmit('referralDocform', 'dynamic-content');

            if (typeof window.jQuery === 'function') {
                const $ = window.jQuery;
                $(container).find('a.contentLink').on('click', function (e) {
                    e.preventDefault();
                    $('#dynamic-content').load($(this).attr('href'),
                        function (_response, status, xhr) {
                            if (status === 'error') {
                                $('#dynamic-content').text('Sorry but there was an error: ' + xhr.status + ' ' + xhr.statusText);
                            }
                        }
                    );
                });
            }
        }
    });
}());
