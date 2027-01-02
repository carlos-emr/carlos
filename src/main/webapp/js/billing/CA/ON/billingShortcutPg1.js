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
 * Modifications by CARLOS Contributors, 2026: derived from billingShortcutPg1.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    var billingContextPath = "";
    var rmaEnabled = false;
    var MA = [];
    var remote = null;
    var awnd = null;

    function checkSli() {
        var needsSli = false;
        jQuery("input[name^=code_xml_]:checked").each(function () {
            needsSli = needsSli || (jQuery("input[name='sli_xml_" + this.name.substring(9) + "']").val() === 'true');
        });
        jQuery("input[name^=serviceDate][value!='']").each(function () {
            needsSli = needsSli || (jQuery("input[name='sli_xml_" + this.value + "']").val() === 'true');
        });
        return !needsSli || jQuery("select[name='xml_slicode']").get(0).selectedIndex != 0;
    }

    function gotoBillingOB() {
        var a = "";
        if (self.location.href.lastIndexOf("?") > 0) {
            a = self.location.href.substring(self.location.href.lastIndexOf("?"));
        }
        self.location.href = billingContextPath + "/billing" + a;
    }

    function findObj(n, d) {
        var p, i, x;
        if (!d) d = document;
        if ((p = n.indexOf("?")) > 0 && parent.frames.length) {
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
        for (i = 0; i < (args.length - 2); i += 3) if ((obj = findObj(args[i])) != null) {
            v = args[i + 2];
            if (obj.style) {
                obj = obj.style;
                v = (v == 'show') ? 'visible' : (v == 'hide') ? 'hidden' : v;
            }
            obj.visibility = v;
        }
    }

    function onNext() {
        var ret = checkAllDates();
        if (!checkSli()) {
            alert("You have selected billing codes that require an SLI code but have not provided an SLI code.");
            return false;
        }
        return ret;
    }

    function checkAllDates() {
        // Every row is read in capitals, as the service code check below expects: rows 4 and 5
        // were not, so a code typed in lower case there was refused as a wrong code.
        for (var row = 0; row < 5; row++) {
            var code = document.forms[0]["serviceDate" + row];
            code.value = code.value.toUpperCase();
        }
        if (document.forms[0].billDate.value.length < 1) {
            alert("No billing date!");
            return false;
        } else if (!isChecked("code_xml_") && document.forms[0].serviceDate0.value.length != 5 || !isServiceCode(document.forms[0].serviceDate0.value)) {
            alert("Need service code!");
            return false;
        } else if (document.forms[0].serviceDate1.value.length > 0 && document.forms[0].serviceDate1.value.length != 5 || !isServiceCode(document.forms[0].serviceDate1.value)) {
            alert("Wrong service code 2!");
            return false;
        } else if (document.forms[0].serviceDate2.value.length > 0 && document.forms[0].serviceDate2.value.length != 5 || !isServiceCode(document.forms[0].serviceDate2.value)) {
            alert("Wrong service code 3!");
            return false;
        } else if (document.forms[0].serviceDate3.value.length > 0 && document.forms[0].serviceDate3.value.length != 5 || !isServiceCode(document.forms[0].serviceDate3.value)) {
            alert("Wrong service code 4!");
            return false;
        } else if (document.forms[0].serviceDate4.value.length > 0 && document.forms[0].serviceDate4.value.length != 5 || !isServiceCode(document.forms[0].serviceDate4.value)) {
            alert("Wrong service code 5!");
            return false;
        } else if (document.forms[0].dxCode.value.length != 3) {
            alert("Wrong dx code!");
            return false;
        } else if (document.forms[0].xml_provider.value == "000000") {
            alert("Please select a provider.");
            return false;
        } else if ((typeof rmaEnabled === 'undefined' || !rmaEnabled)
                && document.forms[0].xml_visittype.options[2].selected
                && (document.forms[0].xml_vdate.value == "" || document.forms[0].xml_vdate.value == "0000-00-00")) {
            alert("Need an admission date.");
            return false;
        }

        // The admission date and every service date must not be in the future. Each check runs on
        // its own, as the main billing page's checkAllDates has since #7154.
        if (document.forms[0].xml_vdate.value.length > 0 && !checkServiceDate(document.forms[0].xml_vdate.value)) {
            return false;
        }
        var billDateA = document.forms[0].billDate.value.split("\n");
        for (var i = 0; i < billDateA.length; i++) {
            var v = billDateA[i].trim();
            if (v && !checkServiceDate(v)) {
                return false;
            }
        }

        if (!isInteger(document.forms[0].dxCode.value)) {
            alert("Wrong dx code!");
            return false;
        }
        if (document.forms[0].referralCode.value.length > 0) {
            if (document.forms[0].referralCode.value.length != 6 || !isInteger(document.forms[0].referralCode.value)) {
                alert("Wrong referral code!");
                return false;
            }
        }

        return true;
    }

    function checkServiceDate(s) {
        var calDate = new Date();
        var varYear = calDate.getFullYear();
        var varMonth = calDate.getMonth() + 1;
        var varDate = calDate.getDate();
        var str_date = s;
        var yyyy = str_date.substring(0, str_date.indexOf("-"));
        var mm = str_date.substring(str_date.indexOf("-") + 1, str_date.lastIndexOf("-"));
        var dd = str_date.substring(str_date.lastIndexOf("-") + 1);
        var bWrongDate = false;
        if (yyyy > varYear) {
            bWrongDate = true;
        } else if (yyyy == varYear && mm > varMonth) {
            bWrongDate = true;
        } else if (yyyy == varYear && mm == varMonth && dd > varDate) {
            bWrongDate = true;
        }
        if (bWrongDate) {
            alert("Warning - Service/Admission Date is future dated!");
            return false;
        } else {
            return true;
        }
    }

    function isInteger(s) {
        var i;
        for (i = 0; i < s.length; i++) {
            var c = s.charAt(i);
            if (((c < "0") || (c > "9"))) return false;
        }
        return true;
    }

    function isServiceCode(s) {
        if (s.length == 0) return true;
        if (s.length != 5) return false;
        if ((s.charAt(0) < "A") || (s.charAt(0) > "Z")) return false;
        if ((s.charAt(4) < "A") || (s.charAt(4) > "Z")) return false;

        var i;
        for (i = 1; i < s.length - 1; i++) {
            var c = s.charAt(i);
            if (((c < "0") || (c > "9"))) return false;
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
        var args = "width=" + w + ",height=" + h + ",resizable=yes,scrollbars=yes,status=0,top=60,left=30";
        remote = window.open(u, n, args);
        return remote;
    }

    function referralScriptAttach2(elementName, name2) {
        var t0 = encodeURIComponent("document.forms[0].elements['" + elementName + "'].value");
        var t1 = encodeURIComponent("document.forms[0].elements['" + name2 + "'].value");
        awnd = rs('att', (billingContextPath + '/billing/CA/ON/ViewSearchRefDoc?param=' + t0 + '&param2=' + t1), 600, 600);
        if (awnd) awnd.focus();
    }

    function dxScriptAttach(name2) {
        var f0 = encodeURIComponent(document.forms[0].dxCode.value);
        var f1 = encodeURIComponent("document.forms[0].elements['" + name2 + "'].value");
        awnd = rs('att', billingContextPath + '/billing/CA/ON/ViewBillingDigSearch?name=' + f0 + '&search=&name2=' + f1, 600, 600);
        if (awnd) awnd.focus();
    }

    function onDblClickServiceCode(item) {
        if (document.forms[0].serviceDate0.value == "") {
            document.forms[0].serviceDate0.value = item.id.substring(3);
        } else if (document.forms[0].serviceDate1.value == "") {
            document.forms[0].serviceDate1.value = item.id.substring(3);
        } else if (document.forms[0].serviceDate2.value == "") {
            document.forms[0].serviceDate2.value = item.id.substring(3);
        }
    }

    function setupServiceDates() {
        var el = document.titlesearch.billDate.value;
        var dates = el.split('\n');
        MA.length = 0;
        for (var i = 0; i < dates.length; i++) {
            if (dates[i]) {
                MA[MA.length] = serviceDateFromText(dates[i]);
            }
        }
    }

    // A selected service date is a calendar day, written as YYYY-MM-DD. new Date() reads that form as
    // midnight UTC, which is the evening before west of Greenwich, so every return from review moved
    // each date back one day when the calendar was next closed (#7299). Build the day in local time.
    function serviceDateFromText(text) {
        var day = /^(\d{4})-(\d{1,2})-(\d{1,2})$/.exec(String(text).trim());
        if (!day) {
            return new Date(text);
        }
        return new Date(Number(day[1]), Number(day[2]) - 1, Number(day[3]));
    }

    function closed(cal) {
        var el = document.titlesearch.billDate;
        el.value = "";
        MA.length = 0;
        for (var i in cal.multiple) {
            var d = cal.multiple[i];
            if (d) {
                el.value += d.print("%Y-%m-%d") + "\n";
                MA[MA.length] = d;
            }
        }
        cal.hide();
        return true;
    }

    if (typeof carlosPage !== 'undefined') {
        carlosPage.on('click', {
            'billing.shortcut.layers': function (control, event) {
                event.preventDefault();
                if (control.dataset.show) {
                    showHideLayers(control.dataset.show, '', 'show');
                }
                if (control.dataset.hide) {
                    showHideLayers(control.dataset.hide, '', 'hide');
                }
            },
            'billing.shortcut.hideLayer': function (control) {
                if (control.dataset.layer) {
                    showHideLayers(control.dataset.layer, '', 'hide');
                }
            },
            'billing.shortcut.pickDxCode': function (control, event) {
                event.preventDefault();
                document.forms[0].dxCode.value = control.dataset.dxCode || '';
                showHideLayers('Layer2', '', 'hide');
            },
            'billing.shortcut.referralAttach2': function (control, event) {
                event.preventDefault();
                referralScriptAttach2(control.dataset.field || 'referralCode', control.dataset.nameField || 'referralDocName');
            }
        });

        carlosPage.on('dblclick', {
            'billing.shortcut.dxAttach': function (control) {
                dxScriptAttach(control.dataset.field || 'dxCode');
            },
            'billing.shortcut.pickServiceCode': function (control) {
                onDblClickServiceCode(control);
            }
        });

        carlosPage.on('submit', {
            'billing.shortcut.next': function (_control, event) {
                if (!onNext()) {
                    event.preventDefault();
                }
            }
        });

        carlosPage.start('billing.shortcut.pg1', function (config) {
            billingContextPath = config.dataset.contextPath || '';
            rmaEnabled = config.dataset.rmaEnabled === 'true';
            window.focus();
            setupServiceDates();
            Calendar.setup({
                align: "BR",
                showOthers: true,
                multiple: MA,
                onClose: closed,
                button: "trigger",
                inputField: "billDate"
            });
            Calendar.setup({
                inputField: "xml_vdate",
                ifFormat: "%Y-%m-%d",
                showsTime: false,
                button: "xml_vdate_cal",
                singleClick: true,
                step: 1
            });
        });
    }
}());
