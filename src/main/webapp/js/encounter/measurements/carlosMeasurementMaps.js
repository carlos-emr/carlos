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
 * Modifications by CARLOS Contributors, 2026: derived from encounter/oscarMeasurements mapping JSPs.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function openPopup(url, windowName, height, width) {
        const popup = window.open(
            url,
            windowName,
            'height=' + height + ',width=' + width
                + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes'
        );
        if (popup) {
            popup.focus();
        }
    }

    function showOutcomeMessage(kind, outcome) {
        if (!outcome) {
            return;
        }
        if (kind === 'add') {
            if (outcome === 'success') {
                window.alert('Successfully updated the measurement mappings');
            } else if (outcome === 'failedcheck') {
                window.alert('Unable to update measurement mappings: A measurement is already mapped to the specified code for that measurement type');
            } else {
                window.alert('Failed to update the measurement mappings');
            }
        } else if (kind === 'remove') {
            if (outcome === 'success') {
                window.alert('Successfully deleted the mapping');
            } else {
                window.alert('Failed to delete the mapping');
            }
        }
    }

    carlosPage.start('measurement.map.outcome', (element) => {
        const notify = () => showOutcomeMessage(element.dataset.outcomeKind, element.dataset.outcome);
        if (document.readyState === 'complete') {
            notify();
        } else {
            window.addEventListener('load', notify, {once: true});
        }
    });

    carlosPage.on('click', {
        'measurement.map.searchAdd': (control, event) => {
            // Search only reads: navigate by GET with search fields only so CSRF tokens never appear in URLs.
            event.preventDefault();
            const form = control.form;
            const url = new URL(form.dataset.searchUrl, window.location.href);
            if (url.origin !== window.location.origin
                    || (url.protocol !== 'http:' && url.protocol !== 'https:')) {
                return;
            }
            url.searchParams.set('searchstring', form.elements.searchstring.value);
            url.searchParams.set('identifier', form.elements.identifier.value);
            window.location.assign(url);
        },
        'measurement.map.searchRemove': (control, event) => {
            // Search only reads: navigate by GET with the search field only so CSRF tokens never appear in URLs.
            event.preventDefault();
            const form = control.form;
            const url = new URL(form.dataset.searchUrl, window.location.href);
            if (url.origin !== window.location.origin
                    || (url.protocol !== 'http:' && url.protocol !== 'https:')) {
                return;
            }
            url.searchParams.set('searchstring', form.elements.searchstring.value);
            window.location.assign(url);
        },
        'measurement.map.openNewLoinc': (control) => {
            openPopup(control.dataset.popupUrl, 'Add_New_Loinc_Code', 300, 600);
        },
        'measurement.map.confirmDelete': (control, event) => {
            if (window.confirm('Are you sure you want to delete the mapping?')) {
                control.form.elements.id.value = control.dataset.mappingId;
            } else {
                event.preventDefault();
            }
        },
        'measurement.map.remap': (control) => {
            openPopup(control.dataset.remapUrl, 'Remap Measurement', 300, 1000);
        }
    });
}());
