/*
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
/**
 * Unobtrusive behaviour for the Consultant Letterhead form (formConsultant.jsp).
 */
(function () {
    'use strict';

    function setStyle(id, styleProp, value) {
        const el = document.getElementById(id);
        if (el) {
            el.style[styleProp] = value;
        }
    }

    function setVisibility(id, visibility) {
        setStyle(id, 'visibility', visibility);
    }

    function countLines(text, cols) {
        let hardLines = 1;
        let last = 0;
        while (true) {
            last = text.indexOf('\n', last + 1);
            hardLines++;
            if (last === -1) {
                break;
            }
        }
        const effectiveCols = cols > 1 ? cols - 1 : 1;
        const softLines = Math.round(text.length / effectiveCols);
        return hardLines > softLines ? hardLines : softLines;
    }

    function cleanForm(form) {
        if (!form) {
            return;
        }
        const areas = form.querySelectorAll('textarea');
        for (const area of areas) {
            area.rows = countLines(area.value, area.cols) + 1;
        }
        window.setTimeout(cleanForm, 300, form);
    }

    function formOf(control) {
        return control.closest('form') || document.forms[0];
    }

    function openRefDocSearch(form, baseUrl) {
        if (!form || !baseUrl) {
            return;
        }
        const t0 = encodeURIComponent("document.forms[0].elements['billingreferral_no'].value");
        const t2 = encodeURIComponent("document.forms[0].elements['t_name'].value");
        const t3 = encodeURIComponent("document.forms[0].elements['t_address1'].value");
        const t5 = encodeURIComponent("document.forms[0].elements['t_phone'].value");
        const t6 = encodeURIComponent("document.forms[0].elements['t_fax'].value");
        const keyword = form.elements.t_name ? encodeURIComponent(form.elements.t_name.value) : '';
        const url = baseUrl + '?param=' + t0 + '&toname=' + t2 + '&toaddress1=' + t3
            + '&tophone=' + t5 + '&tofax=' + t6 + '&keyword=' + keyword;
        window.open(url, 'att', 'width=600,height=600,resizable=yes,scrollbars=yes,status=0,top=60,left=30');
    }

    carlosPage.start('consultant-form', (form) => {
        cleanForm(form);
        if (window.Calendar && document.getElementById('consultTime') && document.getElementById('hlSDate')) {
            window.Calendar.setup({
                inputField: 'consultTime',
                ifFormat: '%Y/%m/%d',
                showsTime: false,
                button: 'hlSDate',
                singleClick: true,
                step: 1
            });
        }
    });

    carlosPage.on('click', {
        'consultant.noop': (control, event) => {
            event.preventDefault();
        },
        'consultant.search-ref-doc': (control, event) => {
            event.preventDefault();
            openRefDocSearch(formOf(control), control.dataset.searchUrl);
        },
        'consultant.save': (button, event) => {
            const form = formOf(button);
            if (!form) {
                return;
            }
            if (form.elements.submit) {
                form.elements.submit.value = 'save';
            }
            form.action = "form/SaveForm";
            const msg = form.dataset.msgWannaSave;
            if (msg && !window.confirm(msg)) {
                event.preventDefault();
            }
        },
        'consultant.save-exit': (button, event) => {
            const form = formOf(button);
            if (!form) {
                return;
            }
            if (form.elements.submit) {
                form.elements.submit.value = 'exit';
            }
            form.action = "form/SaveFormAndClose";
            const msg = form.dataset.msgSaveExit;
            if (msg && !window.confirm(msg)) {
                event.preventDefault();
            }
        },
        'consultant.exit': (button, event) => {
            event.preventDefault();
            const form = formOf(button);
            const msg = (form && form.dataset.msgNotSave)
                || 'Are you sure you wish to exit without saving your changes?';
            if (window.confirm(msg)) {
                window.close();
            }
        },
        // Print never saves: it shows the print view, prints, then asks whether to go back to editing (issue #4370).
        'consultant.print': (button, event) => {
            event.preventDefault();
            const form = formOf(button);
            setVisibility('buttons', 'hidden');
            setVisibility('textareaDiv', 'hidden');
            setVisibility('textDiv', 'visible');
            setVisibility('searching', 'hidden');
            setVisibility('dating', 'hidden');

            const textDiv = document.getElementById('textDiv');
            const comments = document.getElementById('comments');
            if (textDiv && comments) {
                textDiv.replaceChildren();
                const lines = comments.value.split('\n');
                lines.forEach((line, index) => {
                    textDiv.appendChild(document.createTextNode(line));
                    if (index < lines.length - 1) {
                        textDiv.appendChild(document.createElement('br'));
                    }
                });
            }

            setStyle('textDiv', 'position', 'absolute');
            setStyle('textareaDiv', 'position', 'relative');
            window.print();

            const msg = (form && form.dataset.msgMakeChanges) || 'Do you wish to make changes?';
            if (window.confirm(msg)) {
                setStyle('textareaDiv', 'position', 'absolute');
                setStyle('textDiv', 'position', 'absolute');
                setVisibility('textDiv', 'hidden');
                setVisibility('textareaDiv', 'visible');
                setVisibility('buttons', 'visible');
                setVisibility('dating', 'visible');
                setVisibility('searching', 'visible');
            } else {
                setVisibility('buttons', 'visible');
            }
        }
    });
}());
