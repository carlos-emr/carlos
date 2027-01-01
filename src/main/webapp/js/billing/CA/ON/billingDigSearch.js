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
 * Modifications by CARLOS Contributors, 2026: derived from billingDigSearch.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    var config = {
        hasTargetElement: false,
        targetFormIdx: 0,
        targetElement: '',
        name2ParseError: false
    };

    function CodeAttach(File2) {
        // The parent callback exists before this document's single-result auto-selection runs.
        if (self.parent !== self && typeof self.parent.selectDefaultDiagnosticCode === 'function') {
            self.parent.selectDefaultDiagnosticCode(File2);
            return;
        }
        if (!self.opener || self.opener.closed) {
            alert('Unable to transfer diagnostic code: the calling window is unavailable.');
            return;
        }
        if (typeof self.opener.callChangeCodeDesc === 'function') {
            self.opener.callChangeCodeDesc();
        }

        if (config.hasTargetElement) {
            var targetForm = self.opener.document.forms[config.targetFormIdx];
            if (targetForm && targetForm.elements[config.targetElement]) {
                targetForm.elements[config.targetElement].value = File2.substring(0, 3);
            } else {
                alert('Error: Unable to transfer diagnostic code to the billing form. Please close this window and try again.');
                return;
            }
        } else if (config.name2ParseError) {
            alert('Error: Unable to transfer diagnostic code to the billing form. Please close this window and try again.');
            return;
        } else {
            self.opener.document.forms[1].xml_diagnostic_detail.value = File2;
        }
        window.setTimeout(function () {
            self.close();
        }, 100);
    }

    function setfocus() {
        window.focus();
        var field = document.forms[0] && document.forms[0].codedesc;
        if (field) {
            field.focus();
            field.select();
        }
    }

    carlosPage.start('billing.digSearch', function (el) {
        config.hasTargetElement = el.dataset.hasTarget === 'true';
        config.targetFormIdx = Number(el.dataset.targetFormIdx || '0');
        config.targetElement = el.dataset.targetElement || '';
        config.name2ParseError = el.dataset.name2ParseError === 'true';

        setfocus();

        if (config.name2ParseError) {
            alert('Warning: The diagnostic code field reference could not be parsed. Selecting a code may not work correctly. Please close this window and try again from the billing form.');
        }

        if (el.dataset.autoSelect === 'true') {
            CodeAttach((el.dataset.autoSelectCode || '') + '|' + (el.dataset.autoSelectDesc || ''));
        }
    });

    carlosPage.on('click', {
        'billing.digSearch.attach': function (link, event) {
            event.preventDefault();
            CodeAttach((link.dataset.code || '') + '|' + (link.dataset.description || ''));
        }
    });
}());
