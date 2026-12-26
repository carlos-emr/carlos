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
<%--
    Displays saved medication history for the authorized patient, with re-prescribing, favourites and drug information.
    The action supplies patient context; regionalIdentifier, cn, bn and atc filter the medication history.
    Info passes the saved generic description (GN) and optional product DIN to the local DrugRef view.
    @since 2026-07-07
--%>
<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver" %><%@ page import="io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>

<%@ taglib uri="jakarta.tags.core" prefix="c" %>


<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>

<%@page import="io.github.carlos_emr.carlos.commn.dao.PartialDateDao" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.PartialDate" %>

<%@page import="io.github.carlos_emr.carlos.commn.model.Drug" %>
<%@page import="io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData" %>

<%@page import="io.github.carlos_emr.carlos.rx.StaticScriptBean" %>



<%@page import="java.util.ArrayList" %>
<%@ page import="io.github.carlos_emr.carlos.managers.SecurityInfoManager" %>
<%@ page import="io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%
    String roleName2$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName2$%>" objectName="_rx" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_rx");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%=request.getContextPath()%>/js/global.js"></script>
        <title><fmt:message key="StaticScript.title"/></title>

        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">

        <%
            LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
            RxSessionBean rxBean = null;
        %>
        <%
            // This page lists a patient's saved drugs and offers to re-prescribe them, so it must be
            // opened for an explicitly named patient. It never falls back to the most recently
            // opened Rx patient: a link without demographicNo (the eChart Prescriptions tab, the
            // drug profile) would otherwise show, and re-prescribe, another patient's medication
            // (#3875). Reuse the named patient's bean so a stash staged for them survives.
            // The gate (ViewStaticScript2) authorises the named patient, but this page is also the
            // result of carlosrx/addFavoriteStaticScript, which only authorises the favourited drug's
            // patient; so the page authorises the patient it opens itself (#3908).
            int staticScriptDemographicNo = RxSessionBeanResolver.requestedDemographicNo(request);
            if (staticScriptDemographicNo > 0) {
                rxBean = RxRequestedPatientAccess.activateAuthorised(request, staticScriptDemographicNo,
                        (String) session.getAttribute("user"), "_rx", "r");
                pageContext.setAttribute("RxSessionBean", rxBean);
            }
        %>
        <c:if test="${pageScope.RxSessionBean == null}">
            <c:redirect url="error.html"/>
        </c:if>

        <c:if test="${not empty pageScope.RxSessionBean}">
            <c:set var="bean" value="${pageScope.RxSessionBean}" scope="page"/>
            <c:if test="${bean.valid == false}">
                <c:redirect url="error.html"/>
            </c:if>
        </c:if>
        <c:set var="ctx" value="${pageContext.request.contextPath}"/>
        <%
            if (rxBean == null) {
                rxBean = (RxSessionBean) pageContext.findAttribute("bean");
            }
            String rxDemoNo = (rxBean != null && rxBean.getDemographicNo() > 0)
                    ? String.valueOf(rxBean.getDemographicNo()) : null;
            boolean hasRxWriteAccess = OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                    loggedInInfo, roleName2$, "_rx", null, SecurityInfoManager.WRITE, rxDemoNo);
        %>


        <link rel="stylesheet" type="text/css" href="<%= request.getContextPath() %>/carlosrx/styles.css">

        <script type="text/javascript">
            function ShowDrugInfo(gn, din) {
                window.open("<%= request.getContextPath() %>/carlosrx/drugInfo?GN=" + encodeURIComponent(gn)
                    + (din && din !== "null" && din !== "0" ? "&DIN=" + encodeURIComponent(din) : ""), "_blank",
                    "location=no, menubar=no, toolbar=no, scrollbars=yes, status=yes, resizable=yes");
            }
        </script>

        <%
            if (session.getAttribute("user") == null)
                response.sendRedirect(request.getContextPath() + "/logoutPage");
            String curUser_no = (String) session.getAttribute("user");
            String regionalIdentifier = request.getParameter("regionalIdentifier");
            String cn = request.getParameter("cn");
            String bn = request.getParameter("bn");
            Integer currentDemographicNo = rxBean.getDemographicNo();
            String atc = request.getParameter("atc");

            ArrayList<StaticScriptBean.DrugDisplayData> drugs = StaticScriptBean.getDrugList(loggedInInfo, currentDemographicNo, regionalIdentifier, cn, bn, atc);

            RxPatientData.Patient patient = RxPatientData.getPatient(loggedInInfo, currentDemographicNo);
        %>
        <script type="text/javascript" src="<%= request.getContextPath() %>/share/javascript/carlos-ajax.js"></script>
        <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/share/javascript/Oscar.js"></script>

        <fmt:message key="oscarRx.favoriteNameLength" var="favoriteNameLength"/>
        <fmt:message var="staticScriptRequestError" key="global.msgSomethingWrong"/>
        <fmt:message key="StaticScript.js.reRxRefused" var="msg_reRxRefused"/>
        <fmt:message key="SearchDrug.js.doseRangeInvalid" var="msg_staticDoseRange"/>
        <fmt:message key="SearchDrug.js.dispensingReviewRequired" var="msg_dispensingReviewRequired"/>
        <script language="javascript">
            /**
             * The CSRF token, read when a request is sent. Reading it while <head> parses (as this
             * page used to) always got '' because the token input is only filled in after the body
             * renders, so every re-prescribe POST was refused (#3908). csrf-token.jspf in the body
             * fetches the token; wait for it when the input is still empty.
             */
            async function staticScriptCsrfToken() {
                var el = document.querySelector('input[name="CSRF-TOKEN"]');
                if ((!el || !el.value) && window.csrfTokenReady) {
                    try {
                        await window.csrfTokenReady;
                    } catch (e) {
                        // Fall through: the POST is sent without a token and refused visibly.
                    }
                    el = document.querySelector('input[name="CSRF-TOKEN"]');
                }
                return el ? el.value : '';
            }
            // Every Rx request from this page names its patient; staging refuses a request that
            // does not (per-patient Rx state, #3875).
            var staticScriptReRxRefused = '<carlos:encode value="${msg_reRxRefused}" context="javaScriptBlock"/>';
            var staticScriptDoseRange = '<carlos:encode value="${msg_staticDoseRange}" context="javaScriptBlock"/>';
            var staticScriptDispensingReview = '<carlos:encode value="${msg_dispensingReviewRequired}" context="javaScriptBlock"/>';
            var staticScriptDemographicNo = encodeURIComponent('<carlos:encode value='<%= String.valueOf(currentDemographicNo) %>' context="javaScriptBlock"/>');

            async function addFavorite2(drugId, brandName) {
                const suggested = Array.from(brandName || '').slice(0, 50).join('');
                var favoriteName = window.prompt('Please enter a name for the Favorite:', suggested);
                if (favoriteName != null && Array.from(favoriteName).length > 50) {
                    window.alert('${carlos:forJavaScript(favoriteNameLength)}');
                    return;
                }
                if (favoriteName != null && favoriteName.trim()) {
                    var url = '<%=request.getContextPath()%>' + "/carlosrx/addFavorite2?parameterValue=addFav2";
                    oscarLog(url);
                    favoriteName = encodeURIComponent(favoriteName);
                    var data = "drugId=" + encodeURIComponent(drugId) + "&favoriteName=" + favoriteName;
                    return staticScriptCsrfToken().then(function (csrfToken) {
                        return fetch(url, {
                            method: 'POST',
                            headers: {'Content-Type': 'application/x-www-form-urlencoded', 'X-Requested-With': 'XMLHttpRequest', 'CSRF-TOKEN': csrfToken},
                            credentials: 'same-origin',
                            body: data
                        });
                    }).then(function(response) {
                        if (!response.ok || response.redirected) throw new Error('Favourite was not saved');
                        return response.text();
                    }).then(function() {
                        <c:set var="__enc_1"><carlos:encode value='<%= io.github.carlos_emr.carlos.util.StringUtils.noNull(regionalIdentifier) %>' context="uriComponent"/></c:set>
                        <c:set var="__enc_2"><carlos:encode value='<%= io.github.carlos_emr.carlos.util.StringUtils.noNull(cn) %>' context="uriComponent"/></c:set>
                        window.location.href = RxPatientContext.withPatient("${carlos:forJavaScript(ctx)}" + "/carlosrx/ViewStaticScript2?regionalIdentifier=" + '<carlos:encode value='${__enc_1}' context="javaScriptBlock"/>' + "&cn=" + '<carlos:encode value='${__enc_2}' context="javaScriptBlock"/>' + "&demographicNo=" + staticScriptDemographicNo);
                    }).catch(function() {
                        alert('${carlos:forJavaScript(staticScriptRequestError)}');
                    });
                }
            }

            //represcribe a drug
            async function reRxDrugSearch3(reRxDrugId) {
                // One request: saveReRxDrugIdToStash stages the copy and records the source for
                // ReRx archival together, after its ownership check. A separate, un-awaited
                // addToReRxDrugIdList request could lose the race (or fail), leaving the old
                // medication active after the replacement was saved (#3908).

                var data = "drugId=" + encodeURIComponent(reRxDrugId) + "&demographicNo=" + staticScriptDemographicNo;
                var url = "${carlos:forJavaScript(ctx)}" + "/carlosrx/rePrescribe2?method=saveReRxDrugIdToStash";
                var response = null;
                try {
                    var csrfToken = await staticScriptCsrfToken();
                    response = await fetch(url, {
                        method: 'POST',
                        headers: {'Content-Type': 'application/x-www-form-urlencoded', 'X-Requested-With': 'XMLHttpRequest', 'CSRF-TOKEN': csrfToken},
                        credentials: 'same-origin',
                        body: data
                    });
                } catch (e) {
                    response = null;
                }
                // A refused stage (403 not this patient's drug, 409 no open Rx for the patient, or a
                // CSRF/HTML error page) must not look like success by opening the drug search.
                // A followed redirect (to the login or error page) is not a staged drug either.
                if (!response || !response.ok || response.redirected) {
                    // Finish an error response too: after dismissing the refusal the user may
                    // navigate away, which otherwise aborts the unread fetch response.
                    if (response) {
                        try {
                            await response.text();
                        } catch (e) {
                            // A truncated error page is still a refusal; report it and stay here.
                        }
                    }
                    var review = response && response.status === 409 && response.headers && response.headers.get('X-Carlos-Rx-Review');
                    alert(review === 'dose-range' ? staticScriptDoseRange : review === 'dispensing' ? staticScriptDispensingReview
                        : staticScriptReRxRefused + ' (HTTP ' + (response ? response.status : '?') + ')');
                    return;
                }
                // fetch resolves on headers; read the body to completion before leaving the page,
                // otherwise the navigation aborts the still-open response (net::ERR_ABORTED).
                try {
                    await response.text();
                } catch (e) {
                    // The stage was accepted (2xx); a truncated body changes nothing.
                }
                // Open the prescribing pad so the staged card and safety warnings are visible.
                location.href = RxPatientContext.withPatient("${carlos:forJavaScript(ctx)}" + "/carlosrx/prescribe?demographicNo=" + staticScriptDemographicNo);
            }

        </script>


    <link rel="stylesheet" href="<%= request.getContextPath() %>/carlosrx/forms.css">
</head>

    <body topmargin="0" leftmargin="0" vlink="#0000FF">
    <%-- The page may have no POST form (local drugs only), so CSRFGuard would inject no token. --%>
    <%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>
    <table border="0" cellpadding="0" cellspacing="0" style="border-collapse: collapse" bordercolor="#111111"
           width="100%" id="AutoNumber1" height="100%">
        <%@ include file="TopLinks.jsp"%><!-- Row One included here-->
        <tr>
            <%@ include file="SideLinksNoEditFavorites2.jsp"%><!-- <td></td>Side Bar File --->
            <td width="100%" style="border-left: 2px solid #A9A9A9;" height="100%" valign="top">
                <table cellpadding="0" cellspacing="2" style="border-collapse: collapse" bordercolor="#111111"
                       width="100%" height="100%">
                    <tr>
                        <td width="0%" valign="top">
                            <div class="DivCCBreadCrumbs"><a href="<%= request.getContextPath() %>/carlosrx/searchDrug?demographicNo=<carlos:encode value='<%= String.valueOf(currentDemographicNo) %>' context="uriComponent"/>"> <fmt:message key="SearchDrug.title"/></a> &gt; <b><fmt:message key="StaticScript.title"/></b>
                            </div>
                        </td>
                    </tr>
                    <!----Start new rows here-->

                    <tr>
                        <td style="font-size: small;"><br/>
                            <br/>
                            <b>Patient Name:</b> <carlos:encode value='<%= patient.getFirstName() %>' context="html"/> <carlos:encode value='<%= patient.getSurname() %>' context="html"/> <br/>
                            <br/>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <table cellspacing="10" cellpadding="0">
                                <tr style="height: 20px">
                                    <th align="left"><b>Provider</b></th>
                                    <th align="left"><b>Start Date</b></th>
                                    <th align="left"><b>End Date</b></th>
                                    <th align="left"><b>Written Date</b></th>
                                    <th align="left"><b>Medication Details</b></th>
                                    <th colspan="2"></th>
                                </tr>
                                        <%
                        PartialDateDao partialDateDao = (PartialDateDao)SpringUtils.getBean(PartialDateDao.class);
                        for (StaticScriptBean.DrugDisplayData drug : drugs)
                            {
                                String arch="";
                                if (drug.isArchived)
                                {
                                    arch="text-decoration: line-through;";
                                }
                    %>
                                <tr style="height:20px;<%=arch%>">
                                    <td><carlos:encode value='<%= drug.providerName %>' context="html"/>
                                    </td>
                                    <td><%
                                        if (!drug.startDate.equals("0001/01/01")) {
                                            out.print(SafeEncode.forHtml(partialDateDao.getDatePartial(drug.startDate, PartialDate.DRUGS, drug.localDrugId, PartialDate.DRUGS_STARTDATE)));
                            /*
                            String startDate = drug.startDate;
                            PartialDate pd = partialDateDao.getPartialDate(PartialDate.DRUGS , drug.localDrugId, PartialDate.DRUGS_STARTDATE);
                            if(pd != null) {
                                startDate = startDate.substring(0,pd.getFormat().length());
                            }

                            out.print(startDate);
                            */
                                        }
                                    %></td>
                                    <td><%
                                        if (!drug.startDate.equals("0001/01/01")) {
                                            out.print(SafeEncode.forHtml(drug.endDate));
                                        }
                                    %></td>
                                    <td><%
                                        if (!drug.writtenDate.equals("0001/01/01")) {
                                            out.print(SafeEncode.forHtml(partialDateDao.getDatePartial(drug.writtenDate, PartialDate.DRUGS, drug.localDrugId, PartialDate.DRUGS_WRITTENDATE)));
                                        }
                                    %></td>
                                    <td>
                                        <%if (drug.localDrugId != null) { %>
                                        <a href="javascript:void(0);"
                                           onclick="popup(600, 425,'<%= request.getContextPath() %>/carlosrx/ViewDisplayRxRecord?id=<carlos:encode value='<%= String.valueOf(drug.localDrugId) %>' context="uriComponent"/>','displayRxWindow')">
                                            <%}%>
                                            <carlos:encode value='<%= drug.prescriptionDetails %>' context="html"/>
                                            <%if (drug.localDrugId != null) { %>
                                        </a>
                                        <%}%>

                                        <% if (drug.cdsCurrentness != null) { %>
                                        <br/>Imported medication state: <carlos:encode value='<%= drug.cdsCurrentness %>' context="html"/>
                                        <br/>Source non-authoritative indicator: <carlos:encode value='<%= drug.cdsNonAuthoritative == null ? "Unknown" : drug.cdsNonAuthoritative.toString() %>' context="html"/>
                                        <br/>Source substitution not allowed: <carlos:encode value='<%= drug.cdsSubstitutionNotAllowed == null ? "Unknown" : drug.cdsSubstitutionNotAllowed.toString() %>' context="html"/>
                                        <% if (!Boolean.FALSE.equals(drug.cdsProjectionIncomplete)) { %>
                                        <br/>Clinical reconciliation required before renewal; review complete imported medication details.
                                        <% } %>
                                        <% } else if (drug.nonAuthoritative) { %>
                                        &nbsp;
                                        <fmt:message key="WriteScript.msgNonAuthoritative"/>
                                        <% } %>

                                        <%
                                            if (drug.pickupDate != null && !drug.pickupDate.equals("") && !drug.pickupDate.equals("0000-00-00")) {
                                        %><br/><fmt:message
                                            key="WriteScript.msgPickUpDate"/>&nbsp;<carlos:encode value='<%= drug.pickupDate %>' context="html"/>&nbsp;
                                        <%
                                            if (!((drug.pickupTime).equals(""))) {
                                        %> &nbsp;<carlos:encode value='<%= drug.pickupTime %>' context="html"/>&nbsp;
                                        <% }
                                        } %>
                                        <%if (drug.eTreatmentType != null && !drug.eTreatmentType.equals("null")) { %>
                                        &nbsp;<fmt:message key="WriteScript.msgETreatmentType"/>:

                                        <%if (drug.eTreatmentType.equals("CHRON")) {%>
                                        <fmt:message key="WriteScript.msgETreatment.Continuous"/>
                                        <%} else if (drug.eTreatmentType.equals("ACU")) {%>
                                        <fmt:message key="WriteScript.msgETreatment.Acute"/>
                                        <%} else if (drug.eTreatmentType.equals("ONET")) {%>
                                        <fmt:message key="WriteScript.msgETreatment.OneTime"/>
                                        <%} else if (drug.eTreatmentType.equals("PRNL")) {%>
                                        <fmt:message key="WriteScript.msgETreatment.LongTermPRN"/>
                                        <%} else if (drug.eTreatmentType.equals("PRNS")) {%>
                                        <fmt:message key="WriteScript.msgETreatment.ShortTermPRN"/>
                                        <%
                                                }
                                            }
                                        %>
                                        <%if (drug.rxStatus != null && !drug.rxStatus.equals("null")) { %>
                                        &nbsp;<fmt:message key="WriteScript.msgRxStatus"/>: <carlos:encode value='<%= drug.rxStatus %>' context="html"/>
                                        <%}%>

                                    </td>
                                            <%
                            if (drug.customName==null)
                                    {
                        %> <a href="${pageContext.request.contextPath}/carlosrx/drugInfo?GN=<carlos:encode value='<%= drug.genericName %>' context="uriComponent"/><% if (drug.regionalIdentifier != null && !drug.regionalIdentifier.isEmpty() && !"null".equals(drug.regionalIdentifier) && !"0".equals(drug.regionalIdentifier)) { %>&amp;DIN=<carlos:encode value='<%= drug.regionalIdentifier %>' context="uriComponent"/><% } %>" onclick="ShowDrugInfo('<carlos:encode value='<%= drug.genericName %>' context="javaScriptAttribute"/>', '<carlos:encode value='<%= drug.regionalIdentifier %>' context="javaScriptAttribute"/>'); return false;">Info</a> <%
                            }
                        %>
                        </td>
                        <%if (hasRxWriteAccess) {%>
                        <td>
                            <%
                                if (drug.isLocal) {
                            %>
                            <input type="button" align="top" value="Represcribe" style="width: 100px"
                                   class="ControlPushButton"
                                   onclick="javascript:reRxDrugSearch3('<carlos:encode value='<%= String.valueOf(drug.localDrugId) %>' context="javaScriptAttribute"/>');"/>
                            <input type="button" align="top" value="Add to Favorites" style="width: 100px"
                                   class="ControlPushButton"
                                   onclick="javascript:addFavorite2(<carlos:encode value='<%= String.valueOf(drug.localDrugId) %>' context="javaScriptAttribute"/>, '<carlos:encode value='<%= java.util.stream.Stream.of(drug.customName, drug.brandName, drug.genericName).filter(io.github.carlos_emr.carlos.util.StringUtils::filled).findFirst().orElse("") %>' context="javaScriptAttribute"/>');"/>


                            <%
                            } else {
                            %>
                            <form action="<%=request.getContextPath()%>/carlosrx/searchDrug" method="post">
                                <input type="hidden" name="demographicNo" value="<carlos:encode value='<%= String.valueOf(currentDemographicNo) %>' context="htmlAttribute"/>"/>
                                <%
                                    String searchString = drug.brandName;
                                    if (searchString == null) searchString = drug.customName;
                                    if (searchString == null) searchString = drug.genericName;
                                    if (searchString == null) searchString = drug.prescriptionDetails;
                                %>
                                <input type="hidden" name="searchString" value="<carlos:encode value='<%= searchString %>' context="htmlAttribute"/>"/>
                                <input type="submit" class="ControlPushButton" value="Search to Re-prescribe"/>
                            </form>
                            <%
                                }
                            %>
                        </td>
                        <% } %>
                    </tr>
                    <%
                        }
                    %>
                </table>
            </td>
        </tr>
        <tr>
            <td><br/>
                <br/>
                <input type="button" value="Back To Search Drug" class="ControlPushButton"
                       onclick="javascript:window.location.href=RxPatientContext.withPatient('<%= request.getContextPath() %>/carlosrx/searchDrug?demographicNo=<carlos:encode value='<%= String.valueOf(currentDemographicNo) %>' context="javaScriptAttribute"/>');"/></td>
        </tr>
        <!----End new rows here-->
        <tr height="100%">
            <td></td>
        </tr>
    </table>
    </td>
    </tr>
    <tr>
        <td height="0%" style="border-bottom: 2px solid #A9A9A9; border-top: 2px solid #A9A9A9;"></td>
        <td height="0%" style="border-bottom: 2px solid #A9A9A9; border-top: 2px solid #A9A9A9;"></td>
    </tr>
    <tr>
        <td width="100%" height="0%" colspan="2">&nbsp;</td>
    </tr>
    <tr>
        <td width="100%" height="0%" style="padding: 5" bgcolor="#DCDCDC" colspan="2"></td>
    </tr>
    </table>

    </body>
</html>
