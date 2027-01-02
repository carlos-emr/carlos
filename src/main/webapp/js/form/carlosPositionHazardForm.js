/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 */
/**
 * Client behavior for formPositionHazard.jsp. Keeps global onPrintPDF() so PDF print
 * posts form values in the request body instead of placing answers in a query string.
 */
function onPrintPDF() {
    var form = document.forms[0];
    var action = form.action;
    var target = form.target;
    form.action = "form/createpdf?__title=Position+Hazard&__cfgfile=PositionHazardPrint_pg1&__cfgfile=PositionHazardPrint_pg2&__template=PositionHazardForm";
    form.target = "_blank";
    // The hidden input named "submit" shadows the form's own submit() method.
    HTMLFormElement.prototype.submit.call(form);
    // Leave the form as Save expects to find it.
    form.action = action;
    form.target = target;
    return false;
}

(function () {
    'use strict';

    function formOf(control) {
        return (control && control.closest && control.closest('form')) || document.forms[0] || null;
    }

    if (typeof window !== 'undefined' && window.carlosPage) {
        window.carlosPage.on('click', {
            'positionHazard.save': function (control) {
                var form = formOf(control);
                if (!form) {
                    return;
                }
                form.action = "form/SaveForm";
                form.target = "_self";
                if (form.elements.submit) {
                    form.elements.submit.value = "save";
                }
            },
            'positionHazard.saveExit': function (control, event) {
                var form = formOf(control);
                if (!form) {
                    return;
                }
                form.action = "form/SaveFormAndClose";
                form.target = "_self";
                if (form.elements.submit) {
                    form.elements.submit.value = "exit";
                }
                var message = form.dataset.msgSaveExit || 'Are you sure you wish to save and close this window?';
                if (!window.confirm(message)) {
                    event.preventDefault();
                }
            },
            'positionHazard.exit': function (control, event) {
                event.preventDefault();
                var form = formOf(control);
                var message = (form && form.dataset.msgNotSave)
                    || 'Are you sure you wish to exit without saving your changes?';
                if (window.confirm(message)) {
                    window.close();
                }
            },
            'positionHazard.printPdf': function (control, event) {
                event.preventDefault();
                onPrintPDF();
            }
        });
    }
}());
