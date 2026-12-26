<%--
    SPDX-License-Identifier: GPL-3.0-or-later
    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 3
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program; if not, write to the Free Software
    Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

    This software was written for the
    Department of Family Medicine
    McMaster University
    Hamilton
    Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>

<%@ taglib prefix="source" tagdir="/WEB-INF/tags" %>
<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver" %><%@ page import="io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess" %>
<%@page import="io.github.carlos_emr.carlos.utility.WebUtils" %>



<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>

<%@ taglib uri="carlos" prefix="carlos" %>

<%@page import="java.util.List" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="org.owasp.encoder.Encode" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.PartialDateDao" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.PartialDate" %>
<%@ page import="io.github.carlos_emr.carlos.managers.SecurityInfoManager" %>
<%@ page import="io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxPatientData" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.AllergyAtcClass" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Allergy" %>
<%@ page import="io.github.carlos_emr.carlos.util.DateUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>

<%
    String roleName2$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName2$%>" objectName="_allergy" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_allergy");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%
    RxSessionBean bean = RxRequestedPatientAccess.resolveAuthorised(request, "_allergy", "r");
    if (bean == null || !bean.isValid()) {
        response.sendError(403);
        return;
    }
    pageContext.setAttribute("RxSessionBean", bean);
    PartialDateDao partialDateDao = SpringUtils.getBean(PartialDateDao.class);
    RxPatientData.Patient patient = RxSessionBeanResolver.resolvePatient(request);
    if (patient == null) {
        response.sendError(403);
        return;
    }
    request.setAttribute("patient", patient);
    LoggedInInfo allergyLoggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    // Inactivate, Reactivate and Modify post to RxDeleteAllergy2Action, which requires _allergy
    // update for this patient; the buttons follow that rule. The legacy _allergies object can
    // still withhold them: only when a row names this login's role or provider number does it
    // need delete, as the former SecurityManager.hasDeleteAccess check required.
    SecurityInfoManager allergySecurity = SpringUtils.getBean(SecurityInfoManager.class);
    boolean canAddAllergy = allergySecurity.hasPrivilege(allergyLoggedInInfo, "_allergy", "w", patient.getDemographicNo());
    boolean canChangeAllergyStatus = allergyLoggedInInfo != null
            && allergySecurity.hasPrivilege(allergyLoggedInInfo, "_allergy", SecurityInfoManager.UPDATE,
                    patient.getDemographicNo())
            && (OscarRoleObjectPrivilege.rowsAppliedToCaller(OscarRoleObjectPrivilege.getPrivilegeRows("_allergies"),
                    OscarRoleObjectPrivilege.resolveCallerTokens(allergySecurity, allergyLoggedInInfo)).isEmpty()
                || allergySecurity.hasPrivilege(allergyLoggedInInfo, "_allergies", SecurityInfoManager.DELETE, null));
%>
<!DOCTYPE html>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <meta name="viewport" content="width=device-width, initial-scale=1">
        <title><fmt:message key="EditAllergies.title"/></title>

        <script type="text/javascript" src="<%=request.getContextPath()%>/library/jquery/jquery-3.7.1.min.js"></script>
        <script src="<%=request.getContextPath()%>/library/jquery/jquery-compat.js"></script>
        <%-- Tags every Rx request from this page with its patient (per-patient Rx state, #3875). --%>
        <script type="text/javascript" src="<%= request.getContextPath() %>/carlosrx/js/rx-patient-context.js" data-demographic-no="<%= patient == null ? "" : String.valueOf(patient.getDemographicNo()) %>"
                data-chart-context="<carlos:encode value='<%= io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.token(request) %>' context="htmlAttribute"/>"></script>
        <%-- Shows failed dialogue requests and saves in the page, keeping the entered values (#3355, #3488). --%>
        <script type="text/javascript" src="<%= request.getContextPath() %>/carlosrx/js/rx-allergy-dialog.js"></script>
        <%@ include file="allergyDialog.jspf" %>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <link rel="stylesheet" type="text/css" href="<%= request.getContextPath() %>/carlosrx/allergies.css">
        <style type="text/css">
            .ajax-loader {
                background: url(<%= request.getContextPath() %>/images/ui-anim_basic_16x16.gif) center right no-repeat;
            }
        </style>
        <script type="text/javascript">
            <%-- CSRF tokens auto-injected by CSRFGuard (injectIntoForms=true, Ajax=true) --%>

            function submitSearchForm() {
                $("#searchStringButton").click();
                return false;
            }

            // Global toggleSection function for AJAX-loaded search results from ChooseAllergy2.jsp
            // Uses plain JS instead of Scriptaculous Effect.BlindDown/BlindUp which isn't loaded here
            function toggleSection(typecode) {
                var img = document.getElementById(typecode + "_img");
                var content = document.getElementById(typecode + "_content");
                if (img.src.indexOf('expander') != -1) {
                    img.src = '<%= request.getContextPath() %>/images/collapser.png';
                    content.style.display = 'block';
                } else {
                    img.src = '<%= request.getContextPath() %>/images/expander.png';
                    content.style.display = 'none';
                }
            }

            $(document).ready(function () {

                $.fn.bindActionEvents = function () {

                    //--> unbind first to avoid multiple binds.
                    $(".deleteAllergyLink").unbind("click");
                    $(".modifyAllergyLink").unbind("click");
                    $(".DivContentSectionHead a img").unbind("click");

                    <%-- Selecting a search result is handled by the inline onclick="submitAddReaction(...)"
                         carried on the anchors that ChooseAllergy2.jsp renders, not by a delegated handler
                         here. Those anchors are href="javascript:void(0)" with the drugref id/type/description
                         in data- attributes, so there is no query string left on this.href to parse. --%>

                    //--> delete allergy.
                    $(".deleteAllergyLink").on("click", function (event) {
                        event.preventDefault();
                        var action = this.textContent.trim();
                        var param = this.dataset.params;
                        var allergyId = param.split("&")[0];
                        allergyId = allergyId.split("=")[1].trim()
                        $("#allergy_" + allergyId).addClass("highLightRow");

                        var path = "${ pageContext.servletContext.contextPath }/carlosrx/deleteAllergy2";

                        if (confirm(action + " this Allergy?")) {
                            sendSearchRequest(path, param, ".Step1Text");
                        }
                    });

                    //--> modify allergy.
                    $(".modifyAllergyLink").on("click", function (event) {
                        event.preventDefault();
                        var param = this.dataset.params;
                        sendSearchRequest("${ pageContext.servletContext.contextPath }/carlosrx/addReaction2",
                            param, "#addAllergyDialogue");
                    });


                    //--> Toggle search results listing.
                    $.fn.toggleSection = function (typecode) {
                        var imgsrc = document.getElementById(typecode + "_img").src;
                        var content = document.getElementById(typecode + "_content");
                        if (imgsrc.indexOf('expander') != -1) {
                            document.getElementById(typecode + "_img").src = '<%= request.getContextPath() %>/images/collapser.png';
                            content.classList.remove('carlos-collapsed');
                            content.style.display = 'block';
                        } else {
                            document.getElementById(typecode + "_img").src = '<%= request.getContextPath() %>/images/expander.png';
                            content.classList.add('carlos-collapsed');
                            content.style.display = 'none';
                        }
                    }

                    //--> Toggle search results listing is now handled by global toggleSection() function
                    //--> which is called via onclick on the anchor tag in AJAX-loaded content

                } //--> end bind events function.

                //--> set default checkboxes on load
                $.fn.setDefaults = function () {
                    // default set Drug Classes checked.
                    if (document.forms.searchAllergy2) document.forms.searchAllergy2.type4.checked = true;
                }

                //--> Send allergy search to server
                $("#searchStringButton").click(function () {

                    if (isEmpty()) {
                        $(".highLightButton").removeClass("highLightButton");
                        var form = $("#searchAllergy2");
                        var url = form.attr('action');
                        var json = {};

                        // Build JSON with boolean values for checkboxes (Jackson expects boolean, not "on"/"off")
                        form.find('input:enabled[name]:not([type=submit]):not([type=button]), select:enabled[name], textare:enabled[name]')
                            .each(function () {
                                const $elem = $(this);
                                const name = $elem.attr('name');
                                const rawType = ($elem.attr('type') || '').toLowerCase();
                                const isCheckbox = rawType === 'checkbox' || $elem.is(':checkbox');
                                const isRadio = rawType === 'radio' || $elem.is(':radio');

                                // Skip unchecked radios/checkboxes (serializeArray behavior)
                                if ((isCheckbox || isRadio) && !$elem.is(':checked')) {
                                    return;
                                }

                                // Checkbox → boolean true
                                if (isCheckbox) {
                                    // Skip typeSelectAll - UI-only field
                                    if (name !== 'typeSelectAll') {
                                        json[name] = true;
                                    }
                                    return;
                                }

                                // Radio → actual value
                                if (isRadio) {
                                    json[name] = $elem.val() || '';
                                    return;
                                }

                                // Other input/select/textarea → value
                                json[name] = $elem.val() || '';
                            });

                        json.submit = 'Search';
                        // servlet looks for "jsonData" request parameter. The typed search text is
                        // inside it, so it is encoded: a bare "%", "&" or "+" would otherwise change
                        // or break the request (#6991).
                        param = "jsonData=" + encodeURIComponent(JSON.stringify(json));

                        // thinking action
                        $('#searchString').addClass('ajax-loader');

                        sendSearchRequest(url, param, "#searchResultsContainer");
                    }
                });


                //--> Toggle checkboxes all or none
                $("#typeSelectAll").change(function () {
                    if (this.checked) {
                        typeSelect();
                        //$("label[for='" + this.id + "']").text("None");
                    } else {
                        typeClear();
                        //$("label[for='" + this.id + "']").text("All");
                    }
                });

                //--> Cancel add allergy dialogue
                $(document).on("click", "#cancelAddReactionButton", function (event) {
                    event.preventDefault();
                    document.forms.RxAddAllergyForm.reactionDescription.value = '';
                    document.forms.RxAddAllergyForm.startDate.value = '';
                    document.forms.RxAddAllergyForm.ageOfOnset.value = '';
                    location.reload();
                })

                //--> Actions after allergy has been added.
                $("input[value='Add Allergy'], .ControlPushButton").click(function () {
                    $(".ControlPushButton").removeClass("highLightButton");
                })


                $().bindActionEvents();
                $().setDefaults();

            }); //--> end document ready

            <%--
                Entry point for the anchors in the AJAX-loaded search results.

                ChooseAllergy2.jsp is rendered both as a standalone page and, here, as an HTML
                fragment: renderSearchResults() lifts only its #searchResultsContainer element out
                of the response, so ChooseAllergy2's own <script> block and its hidden
                #addReactionForm never reach this DOM. The anchors' onclick therefore resolves
                against THIS page, and without a definition here every click on a search result
                died with "submitAddReaction is not defined" and the allergy could not be added.

                The full-page copy in ChooseAllergy2.jsp posts a form; this copy keeps the user on
                the allergy page and loads the reaction dialogue over AJAX instead.
            --%>
            function submitAddReaction(actionUrl, id, type, name) {
                $(".highLightButton").removeClass("highLightButton");
                // The fragment's anchors still point at the legacy /carlosrx/addReaction route; this page
                // has always driven the addReaction2 dialogue, so normalize onto it.
                var path = (actionUrl || "").replace(/\/carlosrx\/addReaction$/, "/carlosrx/addReaction2");
                if (path.indexOf("/carlosrx/addReaction2") < 0) {
                    path = "${ pageContext.servletContext.contextPath }/carlosrx/addReaction2";
                }
                var param = "ID=" + encodeURIComponent(id)
                    + "&type=" + encodeURIComponent(type)
                    + "&name=" + encodeURIComponent(name);

                sendSearchRequest(path, param, "#addAllergyDialogue");
                $("#searchResultsContainer").html("");
            }

            <%-- The NKDA guard has to see through encodeURIComponent(): submitAddReaction() and
                 addCustomAllergy() percent-encode the name, while the NKDA button passes paramNKDA
                 verbatim. Decode before matching so both spellings are caught. --%>
            function paramHasNKDA(param) {
                const raw = String(param);
                if (raw.indexOf(paramNKDA) >= 0) {
                    return true;
                }
                // Only decode when the payload actually looks URL-encoded; a payload written
                // without escapes is matched as it stands.
                if (!/%[0-9A-Fa-f]{2}|\+/.test(raw)) {
                    return false;
                }
                try {
                    return decodeURIComponent(raw.replace(/\+/g, " ")).indexOf(paramNKDA) >= 0;
                } catch (e) {
                    return false;
                }
            }

            //--> AJAX the data to the server.
            function sendSearchRequest(path, param, target) {
                if (param === undefined || param === null) {
                    return;
                }
                var iNKDA = document.getElementById("iNKDA").value;
                if (paramHasNKDA(param)) {
                    var hasDrugAllergy = document.getElementById("hasDrugAllergy").value;
                    if (hasDrugAllergy === "true") {
                        alert("Active drug allergy exists!");
                        return;
                    }
                    if (iNKDA > 0) {
                        var iAtoA = param.indexOf("allergyToArchive=");
                        if (iAtoA > 0) iAtoA = param.substring(iAtoA + "allergyToArchive=".length);
                        if (iAtoA < 0 || iNKDA > iAtoA) {
                            alert("\"No Known Drug Allergies\" already exists!");
                            return;
                        }
                    }
                } else if (param.indexOf("ID=0") < 0 && iNKDA > 0) {
                    param += "&nkdaId=" + iNKDA;
                }
                $.ajax({
                    url: path,
                    type: 'POST',
                    data: param,
                    dataType: 'html',
                    success: function (data) {
                        if (!renderSearchResults(data, target, path)) {
                            return;
                        }
                        if (path.indexOf("deleteAllergy") >= 0) location.reload();
                    },
                    <%-- A refused request (#3355: a 403 from CSRFGuard) used to leave the spinner
                         turning with nothing said. Say which step failed instead. --%>
                    error: function (xhr) {
                        reportAllergyRequestFailure(path, xhr ? xhr.status : 0);
                    }
                });
            }

            //--> Tell the clinician, in the page, that an allergy request failed.
            function reportAllergyRequestFailure(path, status) {
                $('.ajax-loader').removeClass('ajax-loader');
                if (window.CarlosAllergyDialog) {
                    CarlosAllergyDialog.reportRequestFailure(path, status);
                } else {
                    alert((window.CarlosAllergyDialogMessages || {}).msgRequestFailedReload
                        || "The allergy request did not complete. Reload this page before trying again.");
                }
            }

            //--> Render response html. Returns false, rendering nothing, when the answer lacks a
            //--> target: replaceWith() would otherwise swap the page's container for nothing (the
            //--> login page after the session ended), leaving later clicks nowhere to render.
            function renderSearchResults(html, id, path) {
                var targets = id instanceof Array ? id : [id];
                var replacements = [];
                for (var i = 0; i < targets.length; i++) {
                    var found = jQuery(targets[i], html);
                    if (found.length === 0) {
                        reportAllergyRequestFailure(path, 200);
                        return false;
                    }
                    replacements.push([targets[i], found]);
                }
                $.each(replacements, function (i, replacement) {
                    $(replacement[0]).replaceWith(replacement[1]);
                });

                $('.ajax-loader').removeClass('ajax-loader');
                if (window.CarlosAllergyDialog) {
                    CarlosAllergyDialog.clearRequestFailure();
                }
                // The injected reaction form carries its own server-rendered CSRF token; CSRFGuard's
                // MutationObserver and submit hook keep it current.
                $().bindActionEvents();
                if (targets.indexOf("#addAllergyDialogue") >= 0) {
                    document.getElementById("addAllergyDialogue").scrollIntoView({block: "nearest"});
                }
                return true;
            }

            <%-- The Penicillin and Sulfa shortcuts record an ATC class allergen (#4576): type 8 (ATC
                 Class), no DrugRef id, and the class code, which RxAddReaction2Action carries onto the
                 dialogue form. They used to post fixed DrugRef ids, which name other products in
                 current DrugRef data. ID is sent empty, never 0: sendSearchRequest() reads ID=0 as a
                 free-text allergen and would not archive an active NKDA entry for it. --%>
            function addAtcClassAllergy(name, atc, buttonValue) {
                $(".highLightButton").removeClass("highLightButton");
                var param = "ID=&type=8&name=" + encodeURIComponent(name) + "&atc=" + encodeURIComponent(atc);

                sendSearchRequest("${ pageContext.servletContext.contextPath }/carlosrx/addReaction2",
                    param, "#addAllergyDialogue");
                $("input[value='" + buttonValue + "']").addClass("highLightButton");
            }

            //--> Check if search field is empty.
            function isEmpty() {
                if (document.forms.searchAllergy2.searchString.value.length === 0) {
                    alert("Search Field is Empty");
                    document.forms.searchAllergy2.searchString.focus();
                    return false;
                }
                return true;
            }

            function show_Search_Criteria() {
                var tbl_as = document.getElementById("advancedSearch");

                if (tbl_as.style.display === '') {
                    tbl_as.style.display = 'none';
                } else {
                    tbl_as.style.display = '';
                }
            }

            //--> Checkboxes for search allergy criteria
            function typeSelect() {
                var frm = document.forms.searchAllergy2;

                frm.type1.checked = true;
                frm.type2.checked = true;
                frm.type3.checked = true;
                frm.type4.checked = true;
            }

            function typeClear() {
                var frm = document.forms.searchAllergy2;

                frm.type1.checked = false;
                frm.type2.checked = false;
                frm.type3.checked = false;
                frm.type4.checked = false;
            }


            function addCustomAllergy() {
                $(".highLightButton").removeClass("highLightButton");
                var name = document.getElementById('searchString').value;
                if (isEmpty() == true) {
                    name = name.toUpperCase();
                    if (confirm("Adding custom allergy: " + name)) {
                        sendSearchRequest("${ pageContext.servletContext.contextPath }/carlosrx/addReaction2",
                            "ID=0&type=0&name=" + encodeURIComponent(name), "#addAllergyDialogue");
                        $("input[value='Custom Allergy']").addClass("highLightButton");
                    }
                }
            }

            function addPenicillinAllergy() {
                addAtcClassAllergy('<carlos:encode value='<%= AllergyAtcClass.Shortcut.PENICILLINS.allergen() %>' context="javaScript"/>',
                    '<carlos:encode value='<%= AllergyAtcClass.Shortcut.PENICILLINS.atcClass() %>' context="javaScript"/>', 'Penicillin');
            }

            function addSulfonamideAllergy() {
                addAtcClassAllergy('<carlos:encode value='<%= AllergyAtcClass.Shortcut.SULFONAMIDES.allergen() %>' context="javaScript"/>',
                    '<carlos:encode value='<%= AllergyAtcClass.Shortcut.SULFONAMIDES.atcClass() %>' context="javaScript"/>', 'Sulfa');
            }

            var paramNKDA = "name=No Known Drug Allergies";

            function addCustomNKDA() {
                $(".highLightButton").removeClass("highLightButton");
                sendSearchRequest("${ pageContext.servletContext.contextPath }/carlosrx/addReaction2",
                    "ID=0&type=0&" + paramNKDA, "#addAllergyDialogue");
                $("input[value='NKDA']").addClass("highLightButton");
            }

        </script>

    </head>
<body>
<div><source:cdsSourceFields demographicNo="${pageScope.RxSessionBean.demographicNo}" category="AllergiesAndAdverseReactions"/></div>
<%= WebUtils.popErrorAndInfoMessagesAsHtml(session) %>
<%
    int demoNo = bean.getDemographicNo();
    Allergy[] records = patient.getAllergies(allergyLoggedInInfo);
%>
<%@ include file="allergyRecords.jspf" %>
</body>
</html>
