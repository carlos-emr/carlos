/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * SPDX-FileCopyrightText: 2001-2002 Department of Family Medicine, McMaster University
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 *
 * Jay Gallagher extracted the prescription helpers from SearchDrug.jsp in 2009.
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
 */
function popupDrugOfChoice(vheight, vwidth, varpage) { //open a new popup window
    var page = varpage;
    windowprops = "height=" + vheight + ",width=" + vwidth + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=40,screenY=10,top=10,left=60";
    var popup = window.open(varpage, "oscarDoc", windowprops);
    if (popup != null) {
        if (popup.opener == null) {
            popup.opener = self;
        }
    }
}

function goDOC() {
    if ((document.getElementById('searchString') || document.RxSearchDrugForm.searchString).value.length == 0) {
        popupDrugOfChoice(720, 700, 'http://doc.oscartools.org/')
    } else {
        var docURL = "http://doc.oscartools.org/search?SearchableText=" + encodeURIComponent((document.getElementById('searchString') || document.RxSearchDrugForm.searchString).value);
        popupDrugOfChoice(720, 700, docURL);
    }
}


function goOMD() {
    var docURL = "../common/OntarioMDRedirect?keyword=eCPS&params=" + encodeURIComponent((document.getElementById('searchString') || document.RxSearchDrugForm.searchString).value);
    popupDrugOfChoice(743, 817, docURL);
}


function popupWindow(vheight, vwidth, varpage, varPageName) { //open a new popup window
    var page = varpage;
    windowprops = "height=" + vheight + ",width=" + vwidth + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=40,screenY=10,top=10,left=60";
    var popup = window.open(varpage, varPageName, windowprops);
    if (popup != null) {
        if (popup.opener == null) {
            popup.opener = self;
        }
    }
}

function customWarning() {
    if (confirm('This feature will allow you to manually enter a drug.'
        + '\nWarning: Only use this feature if absolutely necessary, as you will lose the following functionality:'
        + '\n  *  Known Dosage Forms / Routes'
        + '\n  *  Drug Allergy Information'
        + '\n  *  Drug-Drug Interaction Information'
        + '\n  *  Drug Information'
        + '\n\nAre you sure you wish to use this feature?') == true) {
        window.location.href = 'chooseDrug?demographicNo=<%=response.encodeURL(Integer.toString(bean.getDemographicNo()))%>';
    }
}

function populatePharmacy(data) {

    var json = JSON.parse(data);

    document.getElementById("pharmacyName").textContent = json["name"];
    document.getElementById("pharmacyAddress").textContent = json["address"];
    document.getElementById("pharmacyCity").textContent = json["city"];
    document.getElementById("pharmacyPostalCode").textContent = json["postalCode"];
    document.getElementById("pharmacyProvince").textContent = json["province"];
    document.getElementById("pharmacyPhone1").textContent = json["phone1"];
    document.getElementById("pharmacyPhone2").textContent = json["phone2"];
    document.getElementById("pharmacyFax").textContent = json["fax"];
    document.getElementById("pharmacyNotes").textContent = json["notes"];
}

function showpic(picture) {
    if (document.getElementById) { // Netscape 6 and IE 5+
        var targetElement = document.getElementById(picture);
        var bal = document.getElementById("Calcs");

        var offsetTrail = document.getElementById("Calcs");
        var offsetLeft = 0;
        var offsetTop = 0;
        while (offsetTrail) {
            offsetLeft += offsetTrail.offsetLeft;
            offsetTop += offsetTrail.offsetTop;
            offsetTrail = offsetTrail.offsetParent;
        }
        if (navigator.userAgent.indexOf("Mac") != -1 &&
            typeof document.body.leftMargin != "undefined") {
            offsetLeft += document.body.leftMargin;
            offsetTop += document.body.topMargin;
        }

        targetElement.style.left = offsetLeft + bal.offsetWidth;
        targetElement.style.top = offsetTop;
        targetElement.style.visibility = 'visible';
    }
}

function hidepic(picture) {
    if (document.getElementById) { // Netscape 6 and IE 5+
        var targetElement = document.getElementById(picture);
        targetElement.style.visibility = 'hidden';
    }
}

function isEmpty() {
    if ((document.getElementById('searchString') || document.RxSearchDrugForm.searchString).value.length == 0) {
        alert("Search Field is Empty in prescript.js");
        (document.getElementById('searchString') || document.RxSearchDrugForm.searchString).focus();
        return false;
    }
    return true;
}


function processData() {

    if (isEmpty())
        buildRoute();
    else
        return false;

    return true;
}

//make sure form is in viewport
function load() {
    window.scrollTo(0, 0);
}

function submitPending(stashId, action) {
    var frm = document.forms.RxStashForm;
    frm.stashId.value = stashId;
    frm.action.value = action;
    frm.submit();
}


function ShowDrugInfo(GN) {
    window.open("drugInfo?GN=" + escape(GN), "_blank",
        "location=no, menubar=no, toolbar=no, scrollbars=yes, status=yes, resizable=yes");
}


function reprint(drug) {
    document.forms[0].drugList.value = drug;
    document.forms[0].method.value = "reprint";
    document.forms[0].submit();

}

function RePrescribe() {

    if (document.getElementsByName('chkRePrescribe') != null) {
        var checks = document.getElementsByName('chkRePrescribe');
        var s = '';
        var i;

        for (i = 0; i < checks.length; i++) {
            if (checks[i].checked == true) {
                s += checks[i].getAttribute("drugId") + ',';
            }
        }

        if (s.length > 1) {
            s = s.substring(0, s.length - 1);

            document.forms[0].drugList.value = s;
            document.forms[0].method.value = "represcribe";
            document.forms[0].submit();
        }
    }
}

function Delete() {
    if (document.getElementsByName('chkDelete') != null) {
        var checks = document.getElementsByName('chkDelete');
        var s = '';
        var i;

        for (i = 0; i < checks.length; i++) {
            if (checks[i].checked == true) {
                s += checks[i].getAttribute("drugId") + ',';
            }
        }

        if (s.length > 1) {
            if (confirm('Are you sure you wish to delete the selected prescriptions?') == true) {
                s = s.substring(0, s.length - 1);

                document.forms[1].drugList.value = s;
                document.forms[1].submit();
            }
        }
    }
}
