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
 * Modifications by CARLOS Contributors, 2026: derived from billingON.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    var billingContextPath = '';
    var config = {};
    var _billingForms = [];
    var _providers = {};
    var remote = null;
    var awnd = null;

    function upCaseCtrl(ctrl) {
        var n = document.forms[0].xml_billtype.selectedIndex;
        var val = document.forms[0].xml_billtype[n].value;
        if (val.substring(0, 3) == 'ODP' || val.substring(0, 3) == 'WCB' || val.substring(0, 3) == 'BON') {
            ctrl.value = ctrl.value.toUpperCase();
        }
    }

    function gotoBillingOB() {
        var a = '';
        if (self.location.href.lastIndexOf('?') > 0) {
            a = self.location.href.substring(self.location.href.lastIndexOf('?'));
        }
        self.location.href = billingContextPath + '/billing' + a;
    }

    function findObj(n, d) {
        var p, i, x;
        if (!d) d = document;
        if ((p = n.indexOf('?')) > 0 && parent.frames.length) {
            d = parent.frames[n.substring(p + 1)].document;
            n = n.substring(0, p);
        }
        if (!(x = d[n]) && d.all) x = d.all[n];
        for (i = 0; !x && i < d.forms.length; i++) x = d.forms[i][n];
        for (i = 0; !x && d.layers && i < d.layers.length; i++) x = findObj(n, d.layers[i].document);
        if (!x && document.getElementById) x = document.getElementById(n);
        return x;
    }

    function showHideLayers() {
        var i, v, obj, args = showHideLayers.arguments;
        for (i = 0; i < (args.length - 2); i += 3) {
            if ((obj = findObj(args[i])) != null) {
                v = args[i + 2];
                if (obj.style) {
                    obj = obj.style;
                    v = (v == 'show') ? 'visible' : (v == 'hide') ? 'hidden' : v;
                }
                obj.visibility = v;
            }
        }
    }

    function onNext() {
        var codeToAddStr = config.patientDxAddCode || '';
        var codeToMatchStr = config.patientDxMatchCode || '';

        var codeToAdd = codeToAddStr.split(',');
        var codeToMatch = {};
        if (codeToMatchStr != '') {
            var codeToMatchArr = codeToMatchStr.split(',');
            for (var i = 0; i < codeToMatchArr.length; i++) {
                var codeMatchPair = codeToMatchArr[i].split(':');
                codeToMatch[codeMatchPair[0]] = codeMatchPair[1];
            }
        }

        var dxCode = document.titlesearch.dxCode.value;
        var codeMatch = codeToMatch[dxCode];
        if (codeToAdd.indexOf(dxCode) >= 0 || codeMatch != null) {
            var dxCodeMatch = codeMatch == null ? dxCode : codeMatch;
            var existingDx = config.patientDx || [];
            for (var j = 0; j < existingDx.length; j++) {
                if (dxCodeMatch === existingDx[j]) dxCode = -1;
            }
            if (dxCode != -1 && codeMatch != null) {
                document.titlesearch.codeMatchToPatientDx.value = codeMatch;
            }
        } else {
            dxCode = -1;
        }

        var ret = true;
        if (!checkAllDates()) {
            ret = false;
        } else if (!checkServicePercent()) {
            ret = false;
            alert('Please enter a decimal number in the service code percent textbox!');
        } else if (!existServiceCode() && document.forms[0].services_checked.value <= 0) {
            ret = false;
            alert("You haven't selected any billing item yet!");
        } else if (!checkSli()) {
            ret = false;
            alert('You have selected billing codes that require an SLI code but have not provided an SLI code.');
        } else if (document.forms[0].dxCode.value == '') {
            ret = confirm("You didn't enter a diagnostic code in the Dx box. Continue?");
            if (!ret) document.forms[0].dxCode.focus();
        } else if (dxCode != -1) {
            var descEl = document.getElementById('code_desc');
            var codeDesc = descEl ? (descEl.textContent || '').trim() : '';
            var yes = confirm('Add "' + codeDesc + '"(' + dxCode + ") to patient's disease registry?\n(OK=Yes, Cancel=No)");
            if (yes) document.titlesearch.addToPatientDx.value = 'yes';
        }
        return ret;
    }

    function checkServicePercent() {
        var ret = true;
        var regInt = /^-?\d+(\.\d+)?$/;
        jQuery("input[name^='serviceAt']").each(function () {
            var val = this.value.trim();
            if (val.length > 4 || (val.length > 0 && !regInt.test(val))) {
                ret = false;
                return false;
            }
        });
        return ret;
    }

    function checkSli() {
        var needsSli = false;
        jQuery('input[name^=xml_]:checked').each(function () {
            needsSli = needsSli || jQuery("input[name='sli_xml_" + this.name.substring(4) + "']").val() === 'true';
        });
        jQuery("input[name^=serviceCode][value!='']").each(function () {
            if (this.value) {
                needsSli = needsSli || jQuery("input[name='sli_xml_" + this.value + "']").val() === 'true';
            }
        });
        return !needsSli || jQuery("select[name='xml_slicode']").get(0).selectedIndex != 0;
    }

    function checkAllDates() {
        var f = document.forms[0];

        if (f.xml_provider.value == '000000') {
            alert('Please select a provider.');
            return false;
        }
        if (!config.rmaEnabled) {
            if (f.xml_visittype.options[2].selected && (f.xml_vdate.value == '' || f.xml_vdate.value == '0000-00-00')) {
                alert('Need an admission date.');
                return false;
            }
        }
        // Each check runs independently: an admission date no longer hides a bad service date or referral code.
        if (f.xml_vdate.value.length > 0 && !checkServiceDate(f.xml_vdate.value)) {
            return false;
        }
        if (f.service_date.value.length > 0 && !checkServiceDate(f.service_date.value)) {
            return false;
        }
        if (f.referralCode.value.length > 0 && (f.referralCode.value.length != 6 || !isInteger(f.referralCode.value))) {
            alert('Wrong referral code!');
            return false;
        }
        return true;
    }

    function updateDate() {
        var visitType = document.forms[0].xml_visittype.value.split('|')[0].trim();
        if (config.rmaEnabled || (visitType !== '02' && visitType !== '04')) {
            document.getElementById('xml_vdate').value = '';
        }
    }

    function checkServiceDate(s) {
        var calDate = new Date();
        var varYear = calDate.getFullYear();
        var varMonth = calDate.getMonth() + 1;
        var varDate = calDate.getDate();
        var str_date = s;
        var yyyy = str_date.substring(0, str_date.indexOf('-'));
        var mm = str_date.substring(str_date.indexOf('-') + 1, str_date.lastIndexOf('-'));
        var dd = str_date.substring(str_date.lastIndexOf('-') + 1);
        var bWrongDate = false;
        var sMsg = '';
        if (yyyy > varYear) {
            sMsg = 'year';
            bWrongDate = true;
        } else if (yyyy == varYear && mm > varMonth) {
            sMsg = 'month';
            bWrongDate = true;
        } else if (yyyy == varYear && mm == varMonth && dd > varDate) {
            sMsg = 'date';
            bWrongDate = true;
        }
        if (bWrongDate) {
            alert('You may have a wrong Service/admission Date!' + ' Wrong ' + sMsg);
            return false;
        } else {
            return true;
        }
    }

    function existServiceCode() {
        for (var i = 0; i <= 11; i++) {
            if (document.forms[0]['serviceCode' + i].value != '') return true;
        }
        return false;
    }

    function isInteger(s) {
        for (var i = 0; i < s.length; i++) {
            var c = s.charAt(i);
            if ((c < '0') || (c > '9')) return false;
        }
        return true;
    }

    function isServiceCode(s) {
        if (s.length == 0) return true;
        if (s.length != 5) return false;
        if ((s.charAt(0) < 'A') || (s.charAt(0) > 'Z')) return false;
        if ((s.charAt(4) < 'A') || (s.charAt(4) > 'Z')) return false;
        for (var i = 1; i < s.length - 1; i++) {
            var c = s.charAt(i);
            if ((c < '0') || (c > '9')) return false;
        }
        return true;
    }

    function isChecked(s) {
        for (var i = 0; i < document.forms[0].elements.length; i++) {
            if (document.forms[0].elements[i].name.indexOf(s) == 0 && document.forms[0].elements[i].name.length == 14) {
                if (document.forms[0].elements[i].checked) {
                    return true;
                }
            }
        }
        return false;
    }

    function rs(n, u, w, h) {
        var args = 'width=' + w + ',height=' + h + ',resizable=yes,scrollbars=yes,status=0,top=60,left=30';
        remote = window.open(u, n, args);
    }

    function referralScriptAttach(elementName) {
        var t0 = encodeURIComponent("document.forms[0].elements['" + elementName + "'].value");
        awnd = rs('att', billingContextPath + '/billing/CA/ON/ViewSearchRefDoc?param=' + t0, 1000, 800, 1);
    }

    function referralScriptAttach2(elementName, name2) {
        var t0 = encodeURIComponent("document.forms[0].elements['" + elementName + "'].value");
        var t1 = encodeURIComponent("document.forms[0].elements['" + name2 + "'].value");
        var keyword = encodeURIComponent(document.forms[0].elements[name2].value);
        awnd = rs('att', billingContextPath + '/billing/CA/ON/ViewSearchRefDoc?param=' + t0 + '&param2=' + t1 + '&keyword=' + keyword, 1000, 800, 1);
    }

    function dxScriptAttach(name2) {
        var ff = document.forms[0].elements[name2];
        var f0 = encodeURIComponent(ff ? ff.value : '');
        var f1 = encodeURIComponent("document.forms[0].elements['" + name2 + "'].value");
        awnd = rs('att', billingContextPath + '/billing/CA/ON/ViewBillingDigSearch?name=' + f0 + '&search=&name2=' + f1, 800, 800, 1);
    }

    function scScriptAttach(nameF) {
        var f0 = encodeURIComponent(nameF.value);
        var f1 = encodeURIComponent("document.forms[0].elements['" + nameF.name + "'].value");
        awnd = rs('att', billingContextPath + '/billing/CA/ON/ViewBillingCodeSearch?name=' + f0 + '&search=&name1=&name2=&nameF=' + f1, 600, 600, 1);
    }

    function addGridServiceCode(form, code) {
        for (var index = 0; index < 12; index++) {
            var field = form.elements['serviceCode' + index];
            if (field.value === '') {
                field.value = code;
                return;
            }
        }
    }

    function isRepeatedGridClick(event, control) {
        if (event.detail === 0) return false;
        // A rapid tap on a nearby, different control can also carry detail greater than one.
        var repeated = event.detail > 1 && isRepeatedGridClick.previousControl === control;
        isRepeatedGridClick.previousControl = control;
        return repeated;
    }

    function activateGridCheckbox(event, checkbox) {
        var singleClick = checkbox.form.dataset.singleClick === 'true';
        // Cancel the second native toggle before it changes the checked count.
        if (singleClick && isRepeatedGridClick(event, checkbox)) return false;
        refreshServicesChecked(checkbox);
        if (singleClick && checkbox.checked) {
            addGridServiceCode(checkbox.form, checkbox.name.substring(4));
        }
    }

    function activateGridButton(event, button) {
        var singleClick = button.form.dataset.singleClick === 'true';
        var touch = event.pointerType === 'touch';
        if ((singleClick || touch) && isRepeatedGridClick(event, button)) return;

        // A keyboard activation or tap on the code provides the same insertion as a double click.
        if (!singleClick && button.dataset.serviceCode && (event.detail === 0 || touch)) {
            addGridServiceCode(button.form, button.dataset.serviceCode);
            return;
        }
        button.closest('tr').querySelector('input[type="checkbox"]').click();
    }

    function doubleClickGridCode(event, button) {
        if (!event.sourceCapabilities || !event.sourceCapabilities.firesTouchEvents) {
            addGridServiceCode(button.form, button.dataset.serviceCode);
        }
    }

    function changeCut(dropdown) {
        var fields = dropdown.form.elements;
        var tokens = dropdown.value.split('|');
        var next = 0;
        // BillingFavourite.toStoredText() writes code/unit/percentage triples, then up to three diagnoses.
        for (var i = 0; i < 12; ++i) {
            var hasService = next + 2 < tokens.length && tokens[next].length === 5;
            fields['serviceCode' + i].value = hasService ? tokens[next] : '';
            fields['serviceUnit' + i].value = hasService ? tokens[next + 1] : '';
            fields['serviceAt' + i].value = hasService ? tokens[next + 2] : '';
            if (hasService) next += 3;
        }

        var diagnoses = [fields.dxCode, fields.dxCode1, fields.dxCode2];
        var saved = [];
        while (saved.length < diagnoses.length && next < tokens.length && tokens[next].length === 3) {
            saved.push(tokens[next++]);
        }
        diagnoses.forEach(function (field, index) {
            field.value = saved.length ? (saved[index] || '') : field.defaultValue;
        });
    }

    function popupPage(vheight, vwidth, varpage) {
        var page = '' + varpage;
        var windowprops = 'height=' + vheight + ',width=' + vwidth + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0';
        var popup = window.open(page, 'billingfavourite', windowprops);
        if (popup != null) {
            if (popup.opener == null) popup.opener = self;
            popup.focus();
        }
    }

    function onClickRefDoc() {
        if (!document.forms[0].rfcheck.checked) {
            document.forms[0].referralCode.value = '';
            document.forms[0].referralDocName.value = '';
        } else {
            document.forms[0].referralCode.value = config.referralOhip || '';
            document.forms[0].referralDocName.value = config.referralName || '';
        }
    }

    function onChangePrivate() {
        var n = document.forms[0].xml_billtype.selectedIndex;
        var val = document.forms[0].xml_billtype[n].value;
        var physicianQuery = '&providerview=' + encodeURIComponent(document.forms[0].xml_provider.value.split('|')[0]);
        var echoes = config.requestParamEchoes || {};
        // billRegion=ON must stay on every self-navigation out of this Ontario bill-entry form.
        var commonQs = '&billRegion=ON'
            + '&appointment_no=' + encodeURIComponent(echoes.appointment_no || '')
            + '&demographic_no=' + encodeURIComponent(echoes.demographic_no || '');
        var commonTail = '&apptProvider_no=' + encodeURIComponent(echoes.apptProvider_no || '')
            + '&appointment_date=' + encodeURIComponent(echoes.appointment_date || '')
            + '&status=' + encodeURIComponent(echoes.status || '')
            + '&start_time=' + encodeURIComponent(echoes.start_time || '')
            + '&bNewForm=1';
        var billType = val.substring(0, 3);
        if (billType == 'PAT' || billType == 'OCF' || billType == 'ODS' || billType == 'CPP' || billType == 'STD') {
            self.location.href = billingContextPath + '/billing?curBillForm=PRI&hotclick=' + commonQs + '&xml_billtype=' + encodeURIComponent(billType) + commonTail + physicianQuery;
        } else if (billType == 'BON') {
            self.location.href = billingContextPath + '/billing?curBillForm=' + encodeURIComponent(config.primaryCareIncentive || '') + '&hotclick=' + commonQs + '&xml_billtype=' + encodeURIComponent(billType) + commonTail + physicianQuery;
        } else if (config.ctlBillForm === 'PRI') {
            self.location.href = billingContextPath + '/billing?curBillForm=' + encodeURIComponent(config.defaultView || '') + '&hotclick=' + commonQs + '&xml_billtype=' + encodeURIComponent(billType) + commonTail + physicianQuery;
        }
    }

    function showHideBox(layerName, iState) {
        if (document.layers) {
            document.layers[layerName].visibility = iState ? 'show' : 'hide';
        } else if (document.getElementById) {
            var obj = document.getElementById(layerName);
            if (obj) obj.style.visibility = iState ? 'visible' : 'hidden';
        } else if (document.all) {
            document.all[layerName].style.visibility = iState ? 'visible' : 'hidden';
        }
    }

    function onHistory() {
        var dd = document.forms[0].day.value;
        popupPage('800', '1000', billingContextPath + '/billing/CA/ON/ViewBillingONHistorySpec?demographic_no='
            + encodeURIComponent(config.demographicNo || '') + '&orderby=appointment_date&day=' + encodeURIComponent(dd));
    }

    function prepareBack() {
        document.forms[0].services_checked.value = config.servicesChecked || '';
        if (document.forms[0].services_checked.value == '') document.forms[0].services_checked.value = 0;
        // Relative URL only: server rejects absolute URLs on url_back.
        document.forms[0].url_back.value = location.pathname + location.search;

        showBillFormDiv('group1_', config.ctlBillForm || '');
        showBillFormDiv('group2_', config.ctlBillForm || '');
        showBillFormDiv('group3_', config.ctlBillForm || '');
        showBillFormDiv('dxCodeSearchDiv_', config.ctlBillForm || '');
    }

    function showBillFormDiv(group, selectedForm) {
        var thisDiv = document.getElementById(group + selectedForm);
        if (thisDiv && thisDiv.style.display == 'none') {
            thisDiv.style.display = 'block';
        }
    }

    function hideBillFormDiv(group, selectedForm) {
        var thisDiv = document.getElementById(group + selectedForm);
        if (thisDiv && thisDiv.style.display == 'block') {
            thisDiv.style.display = 'none';
        }
    }

    function refreshServicesChecked(chkd) {
        var name_id = chkd.name;
        var matching = document.forms[0][name_id];
        if (chkd.checked) {
            document.forms[0].services_checked.value++;
            if (matching && typeof matching.length === 'number') {
                for (var i = 0; i < matching.length; i++) matching[i].checked = true;
            }
        } else {
            document.forms[0].services_checked.value--;
            if (matching && typeof matching.length === 'number') {
                for (var j = 0; j < matching.length; j++) matching[j].checked = false;
            }
        }
    }

    function callChangeCodeDesc() {
        window.setTimeout(changeCodeDesc, 10);
    }

    function decodeHtmlEntities(encoded) {
        if (!encoded) return '';
        var parsed = new DOMParser().parseFromString(encoded, 'text/html');
        return parsed.documentElement.textContent || '';
    }

    function changeCodeDesc() {
        var url = billingContextPath + '/billing/CA/ON/ViewBillingONDxDesc';
        var pars = 'diagnostic_code=' + encodeURIComponent(document.forms[0].dxCode.value);
        jQuery.ajax({
            url: url,
            type: 'get',
            dataType: 'html',
            data: pars,
            success: function (returnData) {
                var text = decodeHtmlEntities((returnData || '').toString().trim());
                var desc = document.getElementById('code_desc');
                if (desc) {
                    desc.textContent = text;
                    desc.setAttribute('title', text);
                }
            },
            error: function (e) {
                alert(e);
            }
        });
    }

    function toggleDiv(selectedBillForm, selectedBillFormName, billType) {
        document.getElementById('billForm').value = selectedBillForm;
        document.getElementById('billFormName').value = selectedBillFormName;

        if (billType != '') {
            for (var i = 0; i < document.forms[0].xml_billtype.options.length; i++) {
                if (document.forms[0].xml_billtype.options[i].value.substring(0, 3) == billType) {
                    document.forms[0].xml_billtype.options[i].selected = true;
                }
            }
        }

        showBillFormDiv('dxCodeSearchDiv_', selectedBillForm);
        showBillFormDiv('group1_', selectedBillForm);
        showBillFormDiv('group2_', selectedBillForm);
        showBillFormDiv('group3_', selectedBillForm);

        var serviceTypes = config.serviceTypes || [];
        for (var j = 0; j < serviceTypes.length; j++) {
            var st = serviceTypes[j];
            if (selectedBillForm != st) {
                hideBillFormDiv('group1_', st);
                hideBillFormDiv('group2_', st);
                hideBillFormDiv('group3_', st);
                hideBillFormDiv('dxCodeSearchDiv_', st);
            }
        }
    }

    function changeSite(sel) {
        var providerSelect = sel.form.xml_provider;
        providerSelect.innerHTML = '';
        providerSelect.appendChild(new Option(config.selectProviderLabel || '', '000000'));
        if (sel.value != 'none') {
            (_providers[sel.value] || []).forEach(function (provider) {
                var option = document.createElement('option');
                option.value = provider.value;
                option.textContent = provider.text;
                providerSelect.appendChild(option);
            });
        }
        sel.style.backgroundColor = sel.options[sel.selectedIndex].style.backgroundColor;
    }

    function getDays() {
        var vdateEl = document.getElementById('xml_vdate');
        var sdateEl = document.getElementById('service_date');
        if (!vdateEl || !sdateEl) return;
        if (vdateEl.value == '' || sdateEl.value == '') return;

        var date_xml_vdate = new Date(vdateEl.value);
        var date_service_date = new Date(sdateEl.value);

        var utc1 = Date.UTC(date_xml_vdate.getFullYear(), date_xml_vdate.getMonth(), date_xml_vdate.getDate());
        var utc2 = Date.UTC(date_service_date.getFullYear(), date_service_date.getMonth(), date_service_date.getDate());

        var timeDiff = Math.abs(utc2 - utc1);
        var daysDiff = Math.ceil(timeDiff / (1000 * 60 * 60 * 24));
        var display = ' ' + daysDiff + 'd';

        if (daysDiff > 34) {
            var weeksDiff = Math.floor(daysDiff / 7);
            var remainder = daysDiff - (weeksDiff * 7);
            display = ' ' + weeksDiff + 'w ' + remainder + 'd';
        }

        document.getElementById('duration_display').textContent = display;
    }

    function renderCodeItem(ul, item) {
        var li = jQuery('<li>').addClass('ui-menu-item');
        var inner = jQuery('<div>').addClass('billing-ac-item');
        inner.append(jQuery('<strong>').text(item.code || ''));
        inner.append(document.createTextNode(' \u2013 ' + (item.description || '')));
        li.append(inner).appendTo(ul);
        return li;
    }

    function renderRefDocItem(ul, item) {
        var li = jQuery('<li>').addClass('ui-menu-item');
        var row1 = jQuery('<div>').addClass('billing-ac-ref-row1');
        var nameText = (item.lastName || '') + (item.firstName ? ', ' + item.firstName : '');
        row1.append(jQuery('<strong>').text(nameText));
        if (item.specialtyType) {
            row1.append(document.createTextNode(' '));
            row1.append(jQuery('<span>')
                .addClass('badge rounded-pill border border-secondary text-secondary py-0')
                .css('font-size', '0.78em')
                .text(item.specialtyType));
        }
        var row2 = jQuery('<div>').addClass('billing-ac-ref-row2');
        var info = [];
        if (item.streetAddress) info.push(item.streetAddress);
        if (item.phoneNumber) info.push(item.phoneNumber);
        row2.text(info.join(' | ') || '\u00a0');
        li.append(row1).append(row2).appendTo(ul);
        return li;
    }

    function initCodeAutocomplete($inputs, ajaxUrl, maxCodeLength, searchLabel) {
        $inputs.each(function () {
            var $input = jQuery(this);
            $input.attr('placeholder', searchLabel);
            var inst = $input.autocomplete({
                source: function (request, response) {
                    jQuery.getJSON(billingContextPath + ajaxUrl, {term: request.term}, response);
                },
                minLength: 2,
                delay: 250,
                select: function (event, ui) {
                    this.value = ui.item.code;
                    window.setTimeout(changeCodeDesc, 10);
                    return false;
                },
                change: function (event, ui) {
                    if (maxCodeLength && !ui.item && this.value.length > maxCodeLength) {
                        this.value = '';
                        window.setTimeout(changeCodeDesc, 10);
                    }
                }
            }).data('ui-autocomplete');
            if (inst) inst._renderItem = renderCodeItem;
        });
    }

    function initRefDocAutocomplete(inputEl) {
        var inst = jQuery(inputEl).autocomplete({
            source: function (request, response) {
                jQuery.getJSON(billingContextPath + '/billing/CA/ON/ViewSearchRefDocAjax', {term: request.term}, response);
            },
            minLength: 2,
            delay: 300,
            select: function (event, ui) {
                var form = document.forms[0];
                if (form.referralCode) form.referralCode.value = ui.item.referralNo || '';
                if (form.referralDocName) {
                    form.referralDocName.value = (ui.item.lastName || '') + (ui.item.firstName ? ', ' + ui.item.firstName : '');
                }
                return false;
            }
        }).data('ui-autocomplete');
        if (inst) inst._renderItem = renderRefDocItem;
    }

    function initAutocomplete() {
        var searchLabel = config.searchLabel || '';
        initCodeAutocomplete(jQuery("input[name^='dxCode']"), '/billing/CA/ON/ViewBillingDigSearchAjax', 5, searchLabel);
        initCodeAutocomplete(jQuery("input[name^='serviceCode']"), '/billing/CA/ON/ViewBillingCodeSearchAjax', null, searchLabel);

        var form = document.forms[0];
        if (form) {
            if (form.referralCode) initRefDocAutocomplete(form.referralCode);
            if (form.referralDocName) initRefDocAutocomplete(form.referralDocName);
        }

        var $bf = jQuery('#billFormName');
        $bf.prop('readonly', false);
        if ($bf.length && _billingForms.length) {
            $bf.autocomplete({
                source: function (request, response) {
                    var term = request.term.toLowerCase();
                    response(jQuery.grep(_billingForms, function (item) {
                        return item.name.toLowerCase().indexOf(term) >= 0 ||
                               item.code.toLowerCase().indexOf(term) >= 0;
                    }));
                },
                minLength: 1,
                select: function (event, ui) {
                    this.value = ui.item.name;
                    toggleDiv(ui.item.code, ui.item.name, ui.item.billType);
                    showHideLayers('Layer1', '', 'hide');
                    return false;
                }
            });
            var bfInst = $bf.data('ui-autocomplete');
            if (bfInst) {
                bfInst._renderItem = function (ul, item) {
                    var div = jQuery('<div>').addClass('billing-ac-item');
                    div.append(jQuery('<strong>').text(item.code || ''));
                    div.append(document.createTextNode(' \u2013 ' + (item.name || '')));
                    return jQuery('<li>').addClass('ui-menu-item').append(div).appendTo(ul);
                };
            }
        }
    }

    // Exported for popup windows (e.g. billingDigSearch.js) that call opener.callChangeCodeDesc().
    window.callChangeCodeDesc = callChangeCodeDesc;

    carlosPage.start('billing.on.form', function (configEl) {
        config = JSON.parse(configEl.dataset.config || '{}');
        config.contextPath = configEl.dataset.contextPath || '';
        config.searchLabel = configEl.dataset.searchLabel || '';
        config.selectProviderLabel = configEl.dataset.selectProviderLabel || '';
        billingContextPath = config.contextPath;
        _billingForms = config.billingForms || [];
        _providers = config.multisiteProviders || {};

        if (config.multisiteEnabled) {
            var siteEl = document.getElementById('site');
            if (siteEl) {
                changeSite(siteEl);
            }
            var providerEl = document.getElementById('xml_provider');
            if (providerEl) {
                providerEl.value = config.selectedXmlProvider || '';
            }
        }

        prepareBack();
        changeCodeDesc();
        getDays();
        if (document.forms[0] && document.forms[0].xml_billtype && document.forms[0].xml_billtype.value) {
            toggleDiv(config.ctlBillForm || '', config.defaultFormName || '', document.forms[0].xml_billtype.value.substring(0, 3));
        }

        if (typeof Calendar === 'object' && Calendar && typeof Calendar.setup === 'function') {
            Calendar.setup({
                inputField: 'xml_vdate',
                ifFormat: '%Y-%m-%d',
                showsTime: false,
                button: 'xml_vdate_cal',
                singleClick: true,
                step: 1
            });
            if (config.appointmentNo === '0' && document.getElementById('service_date_cal')) {
                Calendar.setup({
                    inputField: 'service_date',
                    ifFormat: '%Y-%m-%d',
                    showsTime: false,
                    button: 'service_date_cal',
                    singleClick: true,
                    step: 1
                });
            }
        }

        initAutocomplete();
    });

    carlosPage.on('click', {
        'billing.on.hideBox': function (control, event) {
            event.preventDefault();
            showHideBox(control.dataset.layer, 0);
        },
        'billing.on.hideLayer': function (control, event) {
            event.preventDefault();
            showHideLayers(control.dataset.layer, '', 'hide');
        },
        'billing.on.showLayer': function (control, event) {
            event.preventDefault();
            showHideLayers(control.dataset.layer, '', 'show');
        },
        'billing.on.selectForm': function (control, event) {
            event.preventDefault();
            toggleDiv(control.dataset.code || '', control.dataset.name || '', control.dataset.billType || '');
            showHideLayers('Layer1', '', 'hide');
        },
        'billing.on.referralSearch': function (control, event) {
            event.preventDefault();
            referralScriptAttach2(control.dataset.codeField, control.dataset.nameField);
        },
        'billing.on.clickRefDoc': function () {
            onClickRefDoc();
        },
        'billing.on.history': function (control, event) {
            event.preventDefault();
            onHistory();
        },
        'billing.on.gridCheckbox': function (control, event) {
            if (activateGridCheckbox(event, control) === false) {
                event.preventDefault();
            }
        },
        'billing.on.gridButton': function (control, event) {
            activateGridButton(event, control);
        }
    });

    carlosPage.on('dblclick', {
        'billing.on.gridCodeDblClick': function (control, event) {
            doubleClickGridCode(event, control);
        }
    });

    carlosPage.on('change', {
        'billing.on.changeCut': function (control) {
            changeCut(control);
        },
        'billing.on.changeDx': function () {
            changeCodeDesc();
        },
        'billing.on.changeSite': function (control) {
            changeSite(control);
        },
        'billing.on.updateDate': function () {
            updateDate();
        },
        'billing.on.changePrivate': function () {
            onChangePrivate();
        },
        'billing.on.getDays': function () {
            getDays();
        }
    });

    carlosPage.on('blur', {
        'billing.on.upCaseCtrl': function (control) {
            upCaseCtrl(control);
        }
    });

    carlosPage.on('submit', {
        'billing.on.submit': function (form, event) {
            if (!onNext()) {
                event.preventDefault();
            }
        }
    });
}());
