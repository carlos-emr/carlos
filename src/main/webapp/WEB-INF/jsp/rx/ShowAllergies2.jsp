<%--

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
<%@page import="io.github.carlos_emr.carlos.utility.WebUtils" %>


<%@ page language="java" import="io.github.carlos_emr.CarlosProperties" %>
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
    CarlosProperties props = CarlosProperties.getInstance();
    RxSessionBean bean = null;
    PartialDateDao partialDateDao = (PartialDateDao) SpringUtils.getBean(PartialDateDao.class);
%>

<%-- Rx state is per patient (#3875): expose this request's bean where the page's EL expects it. --%>
<%-- No bean for the request's patient (none named and none open, a patient whose Rx is not open,
     or a malformed/conflicting demographicNo): redirect and stop here, before any scriptlet below
     dereferences the bean (#3908). --%>
<% { RxSessionBean rxResolvedBean = RxRequestedPatientAccess.resolveAuthorised(request, "_allergy", "r"); if (rxResolvedBean != null) { pageContext.setAttribute("RxSessionBean", rxResolvedBean); } else { response.sendRedirect("error.html"); return; } } %>
<c:if test="${empty RxSessionBean}">
    <% response.sendRedirect("error.html"); %>
</c:if>
<c:if test="${not empty pageScope.RxSessionBean}">
    <%
        // Directly access the RxSessionBean from the session
        bean = RxRequestedPatientAccess.resolveAuthorised(request, "_allergy", "r");
        if (bean != null && !bean.isValid()) {
            response.sendRedirect("error.html");
            return; // Ensure no further JSP processing
        }
    %>
</c:if>
<%
    RxPatientData.Patient patient = RxSessionBeanResolver.resolvePatient(request);
    request.setAttribute("patient", patient);
    LoggedInInfo allergyLoggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    // Inactivate, Reactivate and Modify post to RxDeleteAllergyController, which requires _allergy
    // update for this patient; the buttons follow that rule. The legacy _allergies object can
    // still withhold them: only when a row names this login's role or provider number does it
    // need delete, as the former SecurityManager.hasDeleteAccess check required.
    SecurityInfoManager allergySecurity = SpringUtils.getBean(SecurityInfoManager.class);
    boolean canChangeAllergyStatus = patient != null && allergyLoggedInInfo != null
            && allergySecurity.hasPrivilege(allergyLoggedInInfo, "_allergy", SecurityInfoManager.UPDATE,
                    patient.getDemographicNo())
            && (OscarRoleObjectPrivilege.rowsAppliedToCaller(OscarRoleObjectPrivilege.getPrivilegeRows("_allergies"),
                    OscarRoleObjectPrivilege.resolveCallerTokens(allergySecurity, allergyLoggedInInfo)).isEmpty()
                || allergySecurity.hasPrivilege(allergyLoggedInInfo, "_allergies", SecurityInfoManager.DELETE, null));
%>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="EditAllergies.title"/></title>

        <script type="text/javascript" src="<%=request.getContextPath()%>/library/jquery/jquery-3.7.1.min.js"></script>
        <script src="<%=request.getContextPath()%>/library/jquery/jquery-compat.js"></script>
        <%-- Tags every Rx request from this page with its patient (per-patient Rx state, #3875). --%>
        <script type="text/javascript" src="<%= request.getContextPath() %>/share/javascript/rx-patient-context.js" data-demographic-no="<%= patient == null ? "" : String.valueOf(patient.getDemographicNo()) %>"
                data-chart-context="<carlos:encode value='<%= io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.token(request) %>' context="htmlAttribute"/>"></script>
        <%-- Shows failed dialogue requests and saves in the page, keeping the entered values (#3355, #3488). --%>
        <script type="text/javascript" src="<%= request.getContextPath() %>/share/javascript/rx-allergy-dialog.js"></script>
        <%@ include file="allergyDialog.jspf" %>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <link rel="stylesheet" type="text/css" href="<%= request.getContextPath() %>/css/allergies.css">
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
                        var ids = this.id.split("_");
                        var action = ids[0].split(":")[1];
                        var param = ids[1].trim();
                        var allergyId = param.split("&")[0];
                        allergyId = allergyId.split("=")[1].trim()
                        $("#allergy_" + allergyId).addClass("highLightRow");

                        var path = "${ pageContext.servletContext.contextPath }/rx/deleteAllergy2";

                        if (confirm(action + " this Allergy?")) {
                            sendSearchRequest(path, param, ".Step1Text");
                        }
                    });

                    //--> modify allergy.
                    $(".modifyAllergyLink").on("click", function (event) {
                        event.preventDefault();
                        sendSearchRequest("${ pageContext.servletContext.contextPath }/rx/addReaction2",
                            this.dataset.params, "#addAllergyDialogue");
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
                    document.forms.searchAllergy2.type4.checked = true;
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
                $("#cancelAddReactionButton").click(function (event) {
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
                // The fragment's anchors still point at the legacy /rx/addReaction route; this page
                // has always driven the addReaction2 dialogue, so normalize onto it.
                var path = (actionUrl || "").replace(/\/rx\/addReaction$/, "/rx/addReaction2");
                if (path.indexOf("/rx/addReaction2") < 0) {
                    path = "${ pageContext.servletContext.contextPath }/rx/addReaction2";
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

            // Only the latest search owns the results. Dialogue and inactivation requests are independent.
            let latestAllergySearch = 0;

            //--> AJAX the data to the server.
            function sendSearchRequest(path, param, target) {
                if (param === undefined || param === null) {
                    return;
                }
                var iNKDA = document.forms.searchAllergy2.iNKDA.value;
                if (paramHasNKDA(param)) {
                    var hasDrugAllergy = document.forms.searchAllergy2.hasDrugAllergy.value;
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
                const isSearch = target === "#searchResultsContainer";
                const searchId = isSearch ? ++latestAllergySearch : null;
                $.ajax({
                    url: path,
                    type: 'POST',
                    data: param,
                    dataType: 'html',
                    success: function (data) {
                        if (isSearch && searchId !== latestAllergySearch) return;
                        if (!renderSearchResults(data, target, path)) {
                            if (isSearch) {
                                $(target).empty();
                            }
                            return;
                        }
                        if (path.indexOf("deleteAllergy") >= 0) location.reload();
                    },
                    <%-- A refused request (#3355: a 403 from CSRFGuard) used to leave the spinner
                         turning with nothing said. Say which step failed instead. --%>
                    error: function (xhr) {
                        if (isSearch && searchId !== latestAllergySearch) return;
                        if (isSearch) {
                            $(target).empty();
                        }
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
                return true;
            }

            <%-- The Penicillin and Sulfa shortcuts record an ATC class allergen (#4576): type 8 (ATC
                 Class), no DrugRef id, and the class code, which RxAddReactionController carries onto the
                 dialogue form. They used to post fixed DrugRef ids, which name other products in
                 current DrugRef data. ID is sent empty, never 0: sendSearchRequest() reads ID=0 as a
                 free-text allergen and would not archive an active NKDA entry for it. --%>
            function addAtcClassAllergy(name, atc, buttonValue) {
                $(".highLightButton").removeClass("highLightButton");
                var param = "ID=&type=8&name=" + encodeURIComponent(name) + "&atc=" + encodeURIComponent(atc);

                sendSearchRequest("${ pageContext.servletContext.contextPath }/rx/addReaction2",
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
                        sendSearchRequest("${ pageContext.servletContext.contextPath }/rx/addReaction2",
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
                sendSearchRequest("${ pageContext.servletContext.contextPath }/rx/addReaction2",
                    "ID=0&type=0&" + paramNKDA, "#addAllergyDialogue");
                $("input[value='NKDA']").addClass("highLightButton");
            }

        </script>

    </head>
    <body>
    <div><source:cdsSourceFields demographicNo="${pageScope.RxSessionBean.demographicNo}" category="AllergiesAndAdverseReactions"/></div>
    <%=WebUtils.popErrorAndInfoMessagesAsHtml(session)%>

    <table id="AutoNumber1">
        <tr id="allergiesRowOne">
            <td colspan="2">
                <jsp:include page="TopLinks.jsp">
                    <jsp:param value="Allergies" name="title"/>
                    <jsp:param value="${ patient.getSurname() }, ${ patient.getFirstName() }" name="patientName"/>
                    <jsp:param value="${ patient.getSex() }" name="sex"/>
                    <jsp:param value="${ patient.getAge() }" name="age"/>
                    <jsp:param value="${ patient.getDemographicNo() }" name="demographicNo"/>
                    <jsp:param value="<%= roleName2$ %>" name="security"/>
                </jsp:include>
            </td>
        </tr>
        <tr>
            <td id="allergiesColumnOneRowTwo">
                <%@ include file="SideLinksEditFavorites2.jsp" %><!-- <td></td>Side Bar File --->
            </td>
            <td id="allergiesColumnTwoRowTwo"><!--Column Two Row Two-->
                <table>
                    <tr class="DivCCBreadCrumbs">
                        <td>
                            <a href="${pageContext.request.contextPath}/rx/searchDrug?demographicNo=<%= bean == null ? "" : String.valueOf(bean.getDemographicNo()) %>"><fmt:message key="SearchDrug.title"/></a>
                            &nbsp;&gt;&nbsp;
                            <b><fmt:message key="EditAllergies.title"/></b>
                        </td>
                    </tr>
                    <!----Start new rows here-->

                    <tr class="DivContentSectionHead">
                        <td>
                            <fmt:message key="EditAllergies.section1Title"/>
                        </td>
                    </tr>
                    <tr id="patientDataRow">
                        <td>
                            <table>
                                <tr>
                                    <td>
                                        <b><fmt:message key="SearchDrug.nameText"/></b>
                                        <c:out value="${patient.getSurname()}"/>, <c:out value="${patient.getFirstName()}"/><br/>
                                    </td>
                                    <td>&nbsp;</td>
                                    <td><b>Age:</b>
                                        ${patient.getAge() }<br/>
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                    <tr>
                        <td class="DivContentSectionHead">
                            <fmt:message key="EditAllergies.section2Title"/>
                            <span class="view_menu">View:
<%

    // The patient whose allergies this page shows: the bean authorised for this request above.
    // It used to come from the parameter or, when absent, from session "demographicNo" (the patient
    // of the last waiting-list, registry or allergy page in any window), and this page wrote that
    // session value too, so the view links and Inactivate/Reactivate could name another patient
    // (issue #4673).
    String demoNo = bean == null ? "" : String.valueOf(bean.getDemographicNo());

    String strView = request.getParameter("view");
    if (strView == null) {strView = "Active";}

    String[] navArray = {"Active", "All", "Inactive"};

    int i = 0;
    for (i = 0; i < navArray.length; i++) {
        if (strView.equals(navArray[i])) {
            out.print(" <span class='view_selected'>" + navArray[i] + "</span>");
        } else {
            out.print("<span class='view_menu'><a href='" + request.getContextPath() + "/rx/showAllergy?demographicNo=" + SafeEncode.forUriComponent(demoNo) + "&view=" + SafeEncode.forUriComponent(navArray[i]) + "'>");
            out.print(navArray[i]);
            out.print("</a></span>");
         }
					 }
					 //1 mild 2 moderate 3 severe 4 unknown

    String[] ColourCodesArray = new String[6];
					 ColourCodesArray[1]="#F5F5F5"; // Mild Was set to yellow (#FFFF33) SJHH requested not to flag mild
					 ColourCodesArray[2]="#FF6600"; // Moderate
					 ColourCodesArray[3]="#CC0000"; // Severe
					 ColourCodesArray[4]="#E0E0E0"; // unknown
    ColourCodesArray[5] = "#FFFFFF"; // no reaction

					 String allergy_colour_codes = "<table class='allergy_legend' cellspacing='0'><tr><td><b>Legend:</b></td> <td > <table class='colour_codes' bgcolor='"+ColourCodesArray[1]+"'><td> </td></table></td> <td >Mild</td> <td > <table class='colour_codes' bgcolor='"+ColourCodesArray[2]+"'><td> </td></table></td> <td >Moderate</td><td > <table class='colour_codes' bgcolor='"+ColourCodesArray[3]+"'><td> </td></table></td> <td >Severe</td> </tr></table>";
				%>

				</span>

			</td>
		</tr>

		<tr>
			<td>
				<table border="0">
				<tr>
					<td class="Step1Text">
						<%=allergy_colour_codes%>
			
                                        <table class="allergy_table">
						<tr>
							<td><b>Status</b></td>
							<td><b>Entry Date</b></td>
                                                <td><b>Last Updated Date</b></td>
							<td><b>Description</b></td>
							<td><b>Allergy Type</b></td>
							
							<td><b>Non-Drug</b></td>
							<td><b>Severity</b></td>
							<td><b>Onset of Reaction</b></td>
							<td><b>Reaction</b></td>
							<td><b>Start Date</b></td>
							<td><b>Life Stage</b></td>
							<td><b>Age Of Onset</b></td>
							<td><b>Action</b></td>
						</tr>
                                            <%
                                                String strArchived;
                                                int intArchived = 0;
                                                String labelStatus;
                                                String labelAction;
                                                String actionPath;
                                                String trColour;
                                                String strSOR;
                                                int intSOR;
                                                Allergy[] records = io.github.carlos_emr.carlos.carlosrx.CarlosRxAllergyWrite.history(
                                                        allergyLoggedInInfo, patient.getDemographicNo(), patient.getAllergies(allergyLoggedInInfo));
                                                io.github.carlos_emr.carlos.carlosrx.CarlosRxAllergyStatus status = io.github.carlos_emr.carlos.carlosrx.CarlosRxAllergyStatus.from(records);
                                                boolean hasDrugAllergy = status.hasDrugAllergy();
                                                int iNKDA = hasDrugAllergy ? 0 : status.nkdaId();

                                                for (Allergy allergy : records) {
                                                    String title = "";
                                                    if (allergy.getRegionalIdentifier() != null && !allergy.getRegionalIdentifier().trim().equalsIgnoreCase("null") && !allergy.getRegionalIdentifier().trim().equals("")) {
                                                        title = " title=\"Din: " + SafeEncode.forHtmlAttribute(allergy.getRegionalIdentifier()) + "\" ";
                                                    }

                                                    boolean filterOut = false;
                                                    strArchived = allergy.getArchived() ? "1" : "0";

                                                    try {
                                                        intArchived = Integer.parseInt(strArchived);

                                                        if (strView.equals("Active") && intArchived == 1) {
                                                            filterOut = true;
                                                        }

                                                        if (strView.equals("Inactive") && intArchived == 0) {
                                                            filterOut = true;
                                                        }
                                                    } catch (Exception e) {
                                                        // that's okay , most likely the value is not set so we don't know, leave blank
                                                    }

                                                    strSOR = allergy.getSeverityOfReaction();
                                                    // An allergy entered or imported elsewhere can carry no severity, a letter or a
                                                    // number outside 1-5. It is shown as Unknown, as its description already reads,
                                                    // instead of failing the whole allergy page (#6915).
                                                    intSOR = strSOR != null && strSOR.matches("[1-5]") ? Integer.parseInt(strSOR) : 4;
                                                    String sevColour;

                                                    if (intArchived == 1) {
                                                        //if allergy is set as archived
                                                        labelStatus = "Inactive";
                                                        labelAction = "Reactivate";
                                                        actionPath = "activate";
                                                        trColour = "#C0C0C0";

                                                        sevColour = "#C0C0C0"; //clearing severity bgcolor
                                                    } else {
                                                        labelStatus = "Active";
                                                        labelAction = "Inactivate";
                                                        actionPath = "delete";

                                                        trColour = "#E0E0E0";
                                                        sevColour = ColourCodesArray[intSOR];
                                                    }


                                                    if (!filterOut) {
                                                        String entryDate = partialDateDao.getDatePartial(allergy.getEntryDate(), PartialDate.ALLERGIES, allergy.getAllergyId(), PartialDate.ALLERGIES_ENTRYDATE);
                                                        String startDate = partialDateDao.getDatePartial(allergy.getStartDate(), PartialDate.ALLERGIES, allergy.getAllergyId(), PartialDate.ALLERGIES_STARTDATE);
                                            %>
                                            <tr bgcolor="<%=trColour%>" id="allergy_<%= allergy.getAllergyId() %>">
                                                <td><%=labelStatus%>
                                                </td>
                                                <td><%=entryDate == null ? "" : SafeEncode.forHtml(entryDate) %>
                                                </td>
                                                <td><%=allergy.getLastUpdateDate() != null ? SafeEncode.forHtml(DateUtils.formatDate(allergy.getLastUpdateDate(), request.getLocale())) : "" %>
                                                </td>
                                                <td <%=title%> ><carlos:encode value='<%= allergy.getDescription() %>' context="html"/>
                                                </td>
                                                <td><carlos:encode value='<%= allergy.getTypeCode() == null ? "" : allergy.getTypeDesc() %>' context="html"/>
                                                </td>

                                                <td><%=Integer.valueOf(0).equals(allergy.getTypeCode()) && allergy.isNonDrug() == null ? "<i>&lt;Not Set&gt;</i>" : ""%><%=Integer.valueOf(0).equals(allergy.getTypeCode()) && allergy.isNonDrug() != null && allergy.isNonDrug() ? "*" : "" %>
                                                </td>
                                                <td bgcolor="<%=sevColour%>"<% if (intArchived == 0 && intSOR == 3) { %> style="color:white;font-weight:bold"<% } %>><carlos:encode value='<%= allergy.getSeverityOfReactionDesc() %>' context="html"/>
                                                </td>
                                                <td><carlos:encode value='<%= allergy.getOnSetOfReactionDesc() %>' context="html"/>
                                                </td>
                                                <td><%=allergy.getReaction() != null ? SafeEncode.forHtml(allergy.getReaction()) : "" %>
                                                </td>
                                                <td><%=startDate == null ? "" : SafeEncode.forHtml(startDate) %>
                                                </td>
                                                <td><carlos:encode value='<%= allergy.getLifeStageDesc() %>' context="html"/>
                                                </td>
                                                <td><%=allergy.getAgeOfOnset() == null ? "" : SafeEncode.forHtml(String.valueOf(allergy.getAgeOfOnset()))%>
                                                </td>
                                                <td>
                                                    <%
                                                        if (allergy.getDemographicNo() != patient.getDemographicNo()) { %>
                                                        <a target="_blank" rel="noopener" href="${pageContext.request.contextPath}/rx/showAllergy?demographicNo=<carlos:encode value='<%= String.valueOf(allergy.getDemographicNo()) %>' context="uriComponent"/>&amp;view=All"><fmt:message key="carlosrx.reviewOwner"/></a>
                                                    <% } else if (canChangeAllergyStatus) {
                                                    %>
                                                    <%-- Inactivate for an active row, Reactivate (action=activate) for an inactive
                                                         one. Reactivate must not be the amendment dialogue: an amendment of an
                                                         archived allergy is refused as stale (#4410). --%>
                                                    <a href="#" class="deleteAllergyLink"
                                                       id="deleteAllergy:<%= labelAction %>_ID=<%=allergy.getAllergyId() %>&demographicNo=<carlos:encode value='<%= demoNo %>' context="htmlAttribute"/>&action=<%=actionPath %>">
                                                        <%=labelAction%>
                                                    </a>
                                                    <% if (intArchived == 0) { %>
                                                    |
                                                    <% if (allergy.getTypeCode() == null) { %>
                                                    <fmt:message key="carlosrx.allergyTypeMissing"/>
                                                    <% } else { %>
                                                    <a href="#" class="modifyAllergyLink"
                                                       data-params="ID=<%= SafeEncode.forUriComponent(allergy.getDrugrefId()) %>&amp;name=<%= SafeEncode.forUriComponent(allergy.getDescription()) %>&amp;type=<%= allergy.getTypeCode() %>&amp;allergyToArchive=<%= allergy.getId() %>">
                                                        Modify
                                                    </a>
                                                    <% } %>
                                                    <% } %>
                                                    <% } %>
                                                </td>
                                            </tr>
                                            <% }
                                            } //end of iterate
                                            %>
					</table>

                                        <%=allergy_colour_codes%>
				</td>
			</tr>
                            </table>
                        </td>
			</tr>

                    <tr id="addAllergyInterface">
                        <td>
                            <form action="<%=request.getContextPath()%>/rx/searchAllergy2" focus="searchString" id="searchAllergy2"
                                  onSubmit="return submitSearchForm()">

                                <input type="hidden" name="iNKDA" value="<%=iNKDA%>"/>
                                <input type="hidden" name="hasDrugAllergy" value="<%=hasDrugAllergy%>"/>

                                <table>
                                    <tr>
                                        <th>Add an Allergy</th>
                                    </tr>
                                    <tr id="allergyQuickButtonRow">
                                        <td>
                                            <input type=button class="ControlPushButton"
                                                   onclick="addCustomNKDA();" value="NKDA"/>
                                            <input type=button class="ControlPushButton"
                                                   onclick="addPenicillinAllergy();" value="Penicillin"/>
                                            <input type=button class="ControlPushButton"
                                                   onclick="addSulfonamideAllergy();" value="Sulfa"/>
                                        </td>
                                    </tr>
                                    <%-- Set by RxAddAllergyController when a brand allergen was saved without its DrugRef
                                         identifiers (#4435). Only the literal "true" shows it; no request text is echoed. --%>
                                    <c:if test="${param.identifiersUnresolved eq 'true'}">
                                    <tr>
                                        <td><div id="allergyIdentifiersNotice" class="allergyRequestStatus" role="alert">
                                            <fmt:message key="rx.showAllergies.identifiersUnresolved"/></div></td>
                                    </tr>
                                    </c:if>
                                    <tr>
                                        <%-- Filled by rx-allergy-dialog.js when a dialogue request fails;
                                             present from load so the alert is announced reliably. --%>
                                        <td><div id="allergyRequestStatus" class="allergyRequestStatus" role="alert"
                                                 aria-live="assertive" style="display:none"></div></td>
                                    </tr>
                                    <tr>
                                        <td id="addAllergyDialogue"></td>
                                    </tr>
                                    <tr id="allergySearchCriteraRow">
                                        <td>
                                            <div id="allergySearchSelectors">
                                                <input type="checkbox" name="type4"
                                                       id="type4" ${ type4 ? 'checked' : '' } />
                                                <label for="type4">Drug Classes</label>
                                                <input type="checkbox" name="type3"
                                                       id="type3" ${ type3 ? 'checked' : '' } />
                                                <label for="type3">Ingredients</label>
                                                <input type="checkbox" name="type2"
                                                       id="type2" ${ type2 ? 'checked' : '' } />
                                                <label for="type2">Generic Names</label>
                                                <input type="checkbox" name="type1"
                                                       id="type1" ${ type1 ? 'checked' : '' } />
                                                <label for="type1">Brand Names</label>
                                                <input type="checkbox" name="typeSelectAll" id="typeSelectAll"/>
                                                <label for="typeSelectAll">All</label>
                                            </div>
                                            <input type="text" name="searchString" value="${ searchString }" size="16"
                                                   id="searchString" maxlength="16"/>
                                            <input type="button" value="Search" id="searchStringButton"
                                                   class="ControlPushButton"/>
                                            OR
                                            <input type=button class="ControlPushButton"
                                                   onclick="addCustomAllergy();" value="Custom Allergy"/>
                                        </td>
                                    </tr>
                                </table>
                            </form>
                        </td>
                    </tr>
                    <tr>
                        <td id="searchResultsContainer"></td>
                    </tr>
                </table>
            </td>
        </tr>
    </table>

    </body>
</html>
