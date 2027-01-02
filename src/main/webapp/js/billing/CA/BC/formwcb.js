/**
 * Copyright (c) 2001-2002. Andromedia. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2027: derived from billing/CA/BC/formwcb.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let contextPath = '';

    const CONDITIONAL_SECTIONS = [
        'secondSection1', 'secondSection2', 'secondSection3', 'secondSection4',
        'thirdSection1', 'thirdSection8', 'thirdSection9', 'thirdSection10',
        'forthSectionTitle', 'forthSection1', 'forthSection2', 'forthSection3',
        'forthSection4', 'forthSection5', 'forthSection6', 'forthSection7',
        'forthSection8', 'secondSectionHeader', 'thirdSectionHeader',
        'employerSectionTitle', 'employerSection', 'reportTypeSection',
        'workersAddressSection'
    ];

    const LOOKUPS = {
        fee: {path: '/billing/CA/BC/support/BillingFeeItem', width: 575, height: 400},
        icd9: {path: '/billing/CA/BC/support/Icd9', width: 575, height: 400},
        bodyPart: {path: '/billing/CA/BC/support/BodyPart', width: 650, height: 400},
        noi: {path: '/billing/CA/BC/support/NatureInjury', width: 800, height: 400}
    };

    function hideElementById(id) {
        const el = document.getElementById(id);
        if (el) {
            el.style.display = 'none';
        }
    }

    function showElementById(id) {
        const el = document.getElementById(id);
        if (el) {
            el.style.display = '';
        }
    }

    function validChar(ch) {
        if (ch === 13 || ch === 10) {
            // Let new lines pass; the server removes them.
            return true;
        }
        return ch >= 32 && ch <= 126;
    }

    function checkAsciiData(textEle) {
        if (!textEle) {
            return true;
        }
        const textStr = textEle.value;
        for (let i = 0; i < textStr.length; i++) {
            const charCode = textStr.charCodeAt(i);
            if (!validChar(charCode)) {
                window.alert('Text Field Contains an extend Askii Character that is not permitted.  Please remove '
                    + textStr.charAt(i) + ' character');
                const caretPos = i;
                if (textEle.createTextRange) {
                    const range = textEle.createTextRange();
                    range.move('character', caretPos);
                    range.select();
                } else if (typeof textEle.selectionStart === 'number') {
                    textEle.focus();
                    textEle.setSelectionRange(caretPos, caretPos + 1);
                } else {
                    textEle.focus();
                }
                return false;
            }
        }
        return true;
    }

    function setStateOfConditionalElements() {
        const form = document.WCBForm;
        if (!form) {
            return;
        }
        if (form.w_rphysician && form.w_rphysician[0].checked) {
            showElementById('secondSection2');
        } else {
            hideElementById('secondSection2');
        }
        if (form.w_work && form.w_work[0].checked) {
            showElementById('thirdSection9');
        } else {
            hideElementById('thirdSection9');
        }
        if (form.w_capability && form.w_capability[1].checked) {
            showElementById('forthSection2');
        } else {
            hideElementById('forthSection2');
        }
        if (form.w_rehab && form.w_rehab[0].checked) {
            showElementById('forthSection5');
        } else {
            hideElementById('forthSection5');
        }
    }

    function isFormNeeded() {
        const form = document.WCBForm;
        if (!form || !form.formNeeded) {
            return;
        }
        if (form.formNeeded.checked) {
            CONDITIONAL_SECTIONS.forEach(showElementById);
            setStateOfConditionalElements();
        } else {
            CONDITIONAL_SECTIONS.forEach(hideElementById);
            if (form.w_feeitem.value === '' && form.w_extrafeeitem.value !== '') {
                form.w_feeitem.value = form.w_extrafeeitem.value;
                form.w_extrafeeitem.value = '';
            }
        }
    }

    function showPic(layerId, anchorId) {
        const target = document.getElementById(layerId);
        const anchor = document.getElementById(anchorId);
        if (!target || !anchor) {
            return;
        }
        let offsetTrail = anchor;
        let offsetLeft = 0;
        let offsetTop = 0;
        while (offsetTrail) {
            offsetLeft += offsetTrail.offsetLeft;
            offsetTop += offsetTrail.offsetTop;
            offsetTrail = offsetTrail.offsetParent;
        }
        target.style.left = (offsetLeft + anchor.offsetWidth) + 'px';
        target.style.top = offsetTop + 'px';
        target.style.visibility = 'visible';
    }

    function hidePic(layerId) {
        const target = document.getElementById(layerId);
        if (target) {
            target.style.visibility = 'hidden';
        }
    }

    function popup(height, width, url, windowName) {
        const windowProps = 'height=' + height + ',width=' + width
            + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0';
        const opened = window.open(url, windowName, windowProps);
        if (opened != null) {
            if (opened.opener == null) {
                opened.opener = window.self;
            }
            opened.focus();
        }
        return false;
    }

    function openLookup(kind, field) {
        const spec = LOOKUPS[kind];
        const form = document.forms.WCBForm;
        if (!spec || !form || !form.elements[field]) {
            return;
        }
        const searchStr = form.elements[field].value;
        const url = contextPath + spec.path
            + '?form=' + encodeURIComponent('WCBForm')
            + '&field=' + encodeURIComponent(field)
            + '&searchStr=' + encodeURIComponent(searchStr);
        popup(spec.height, spec.width, url, field);
    }

    function checkTextLimit(textField, maximumLength) {
        if (!textField) {
            return;
        }
        if (textField.value.length > maximumLength + 1) {
            window.alert('Maximun ' + maximumLength + ' characters');
        }
        if (textField.value.length > maximumLength) {
            textField.value = textField.value.substring(0, maximumLength);
        }
    }

    function setEmployer(data) {
        const form = document.WCBForm;
        if (!form) {
            return;
        }
        form.w_empname.value = data.empName || '';
        form.w_opaddress.value = data.opAddress || '';
        form.w_opcity.value = data.opCity || '';
        form.w_emparea.value = data.empArea || '';
        form.w_empphone.value = data.empPhone || '';
    }

    function setClaim(data) {
        const form = document.WCBForm;
        if (!form) {
            return;
        }
        form.w_wcbno.value = data.wcbNo || '';
        form.w_icd9.value = data.icd9 || '';
        form.w_bp.value = data.bp || '';
        form.w_noi.value = data.noi || '';
        form.w_doi.value = data.doi || '';
        form.w_side.value = data.side || '';
        setEmployer(data);
    }

    function validateForm() {
        const form = document.WCBForm;
        if (!form) {
            return true;
        }
        const claimNum = form.w_wcbno.value;
        if (claimNum !== '' && typeof window.isNumericInt === 'function' && !window.isNumericInt(claimNum)) {
            window.alert('Claim # has to be numeric');
            form.w_wcbno.focus();
            return false;
        }
        if (!checkAsciiData(document.getElementById('w_problem'))) {
            return false;
        }
        if (!checkAsciiData(document.getElementById('w_diagnosis'))) {
            return false;
        }
        if (!checkAsciiData(document.getElementById('w_clinicinfo'))) {
            return false;
        }
        if (!checkAsciiData(document.getElementById('w_capreason'))) {
            return false;
        }
        return true;
    }

    function setupCalendars() {
        if (typeof window.Calendar !== 'object' || !window.Calendar || typeof window.Calendar.setup !== 'function') {
            return;
        }
        [
            {inputField: 'w_servicedate', button: 'hlSDate'},
            {inputField: 'w_estimatedate', button: 'hlEDate'},
            {inputField: 'w_workdate', button: 'hlWDate'},
            {inputField: 'w_doi', button: 'hlDDate'}
        ].forEach(function (spec) {
            window.Calendar.setup({
                inputField: spec.inputField,
                ifFormat: '%Y-%m-%d',
                showsTime: false,
                button: spec.button,
                singleClick: true,
                step: 1
            });
        });
    }

    carlosPage.start('billing.bc.wcb.init', function (el) {
        contextPath = el.dataset.contextPath || '';
        isFormNeeded();
        setupCalendars();
    });

    carlosPage.on('submit', {
        'billing.bc.wcb.validateForm': function (_form, event) {
            if (!validateForm()) {
                event.preventDefault();
            }
        }
    });

    carlosPage.on('click', {
        'billing.bc.wcb.toggleFormNeeded': function () {
            isFormNeeded();
        },
        'billing.bc.wcb.toggleElement': function (control) {
            const targetId = control.dataset.targetId;
            if (!targetId) {
                return;
            }
            if (control.dataset.show === 'true') {
                showElementById(targetId);
            } else {
                hideElementById(targetId);
            }
        },
        'billing.bc.wcb.showLayer': function (control, event) {
            if (control.tagName === 'A' && event.target.tagName !== 'INPUT') {
                event.preventDefault();
            }
            showPic(control.dataset.layerId, control.dataset.anchorId);
        },
        'billing.bc.wcb.hideLayer': function (control, event) {
            event.preventDefault();
            hidePic(control.dataset.layerId);
        },
        'billing.bc.wcb.quickPickCode': function (control, event) {
            event.preventDefault();
            if (document.WCBForm && document.WCBForm.w_feeitem) {
                document.WCBForm.w_feeitem.value = control.dataset.code || '';
            }
            hidePic('Layer1');
        },
        'billing.bc.wcb.lookup': function (control, event) {
            event.preventDefault();
            openLookup(control.dataset.lookup, control.dataset.field);
        },
        'billing.bc.wcb.setClaim': function (control, event) {
            event.preventDefault();
            setClaim(control.dataset);
            hidePic('claimLayer');
        },
        'billing.bc.wcb.setEmployer': function (control, event) {
            event.preventDefault();
            setEmployer(control.dataset);
            hidePic('employerLayer');
        },
        'billing.bc.wcb.clearField': function (control) {
            const field = document.getElementById(control.dataset.fieldId);
            if (field) {
                field.value = '';
            }
        },
        'billing.bc.wcb.checkAsciiDiagnosis': function () {
            checkAsciiData(document.getElementById('w_diagnosis'));
        }
    });

    carlosPage.on('keyup', {
        'billing.bc.wcb.checkTextLimit': function (control) {
            const max = Number(control.dataset.maxLength || '0');
            if (max > 0) {
                checkTextLimit(control, max);
            }
        }
    });

    carlosPage.on('keypress', {
        'billing.bc.wcb.lookupOnEnter': function (control, event) {
            if (event.key === 'Enter' || event.keyCode === 13) {
                event.preventDefault();
                openLookup(control.dataset.lookup, control.dataset.field);
            }
        }
    });
}());
