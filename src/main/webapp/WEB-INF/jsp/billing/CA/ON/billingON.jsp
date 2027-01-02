<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.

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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
  Purpose: Enter Ontario billing claims before reviewing calculated fees.
  Features: provider and payer selection, service codes/units/percent, visit and referral details,
    input validation, and admission-date retention for hospital/nursing-home visits outside RMA.
  Parameters: formModel request attribute supplies patient, provider, visit, service, payer and
    multisite state; named form fields carry the entered claim to the review action.
  @since 2026-07-07
  Keep request setup in the controller and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<!DOCTYPE html>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp"%>
<fmt:message key="global.javascript.calendar" var="calendarLangFile"/>
<fmt:message var="searchLabelMsg" key="billing.billingDigSearch.btnSearch"/>
<fmt:message key="oscar.billing.ca.on.billingON.selectProvider" var="billingSelectProviderLabel"/>
<carlos:scriptPolicy/>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="oscar.billing.ca.on.billingON.title"/></title>

    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>

    <style type="text/css">
        <!--
        .demo1 {
            color: #000033;
            background-color: lightgray;
            position: absolute;
            top: 50px;
            left: 170px;
            width: 190px;
            height: 80px;
            z-index: 99;
            visibility: hidden;
        }

        .demo1 th {
            background-color: silver;

        }

        .demo1 td {
            text-align: center;

        }

        -->
        select, input[type="text"] {
            margin-bottom: 0px;
        }

        .border1, .border1 th, .border1 td {
            border: 1px solid lightgray

        }

        .service-grid-button {
            background: none;
            border: 0;
            padding: 0;
            color: inherit;
            font: inherit;
            text-align: inherit;
            cursor: pointer;
            touch-action: manipulation;
        }

        .service-grid-description {
            display: block;
            width: 100%;
        }
    </style>

    <carlos:stylesheet href="/share/calendar/calendar.css" media="all" title="win2k-cold-1"/>
    <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
    <carlos:script src="/share/calendar/lang/${calendarLangFile}" defer="defer"/>
    <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
    <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>
    <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/ON/billingON.js" defer="defer"/>

    <%-- Autocomplete styles: code items are one-line with ellipsis; referral items are two-row --%>
    <style>
        .billing-ac-item { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; padding: 3px 6px; cursor: pointer; }
        .billing-ac-item strong { font-weight: 600; }
        .billing-ac-ref-row1 { padding: 2px 6px; }
        .billing-ac-ref-row2 { padding: 1px 6px; font-size: 0.82em; color: #666; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
        .ui-autocomplete { max-height: 280px; overflow-y: auto; overflow-x: hidden; z-index: 9999 !important; }
        .ui-menu-item > div:hover, .ui-menu-item:hover { background-color: #e8f0fe; }
    </style>
</head>

<body>
<div id="billingONConfig" hidden
     data-start="billing.on.form"
     data-context-path="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"
     data-search-label="${carlos:forHtmlAttribute(searchLabelMsg)}"
     data-select-provider-label="${carlos:forHtmlAttribute(billingSelectProviderLabel)}"
     data-config="${carlos:forJsonAttribute(formModel.clientConfig)}"></div>
<div id="Instrdiv" class="demo1">

    <table style="width: 99%;">
        <tr>
            <th style="text-align: right"><a href="#" data-on-click="billing.on.hideBox" data-layer="Instrdiv">X</a></th>
        </tr>
        <tr>
            <td><fmt:message key="oscar.billing.ca.on.billingON.defaultUnitAt"/></td>
        </tr>

    </table>
</div>
<div id="Layer1"
     style="position: absolute; left: 360px; top: 165px; width: 410px; height: 210px; z-index: 1; visibility: hidden">
    <table style="width: 98%; margin:auto; ">
        <tr>
            <td style="width: 96%; background-color:silver; height:12px;">
                <b><fmt:message key="oscar.billing.ca.on.billingON.billingFormLayer"/></b></td>
            <td style="width: 3%; background-color:silver; height:12px;"><b><a href="#"
                                                                               data-on-click="billing.on.hideLayer" data-layer="Layer1">X</a></b>
            </td>
        </tr>
        <c:forEach var="bf" items="${formModel.billForm.forms}">
        <tr>
            <td colspan="2" style="background-color:lightgray;"><b>
                <a href="#"
                   data-on-click="billing.on.selectForm"
                   data-code="${carlos:forHtmlAttribute(bf.code)}"
                   data-name="${carlos:forHtmlAttribute(bf.name)}"
                   data-bill-type="${carlos:forHtmlAttribute(bf.billType)}"><carlos:encode value='${bf.name}' context="html"/>
                </a>
            </b></td>
        </tr>
        </c:forEach>
    </table>
</div>

<div id="Layer2"
     style="position: absolute; left: 1px; top: 26px; width: 435px; height: 680px; z-index: 2; background-color: #FFCC00; border: 1px none #000000; visibility: hidden">
    <table style="width: 98%; margin:auto;">
        <tr>
            <td style="width: 10%"><b><fmt:message key="oscar.billing.ca.on.billingON.dxCode"/></b></td>
            <td style="width: 85%"><b><fmt:message key="oscar.billing.ca.on.billingON.description"/></b></td>
            <td><a href="#" data-on-click="billing.on.hideLayer" data-layer="Layer2">
            </a>
            </td>
        </tr>
    </table>


</div>

<form method="post" id="titlesearch" name="titlesearch" data-single-click="${formModel.visit.singleClickEnabled ? 'true' : 'false'}"
      action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/ON/ViewBillingONReview" data-on-submit="billing.on.submit">
    <input type="hidden" name="checkFlag" id="checkFlag"
           value="${carlos:forHtmlAttribute(formModel.requestContext.requestParamEchoes['checkFlag'])}"/>
    <input type="hidden" name="addToPatientDx"/>
    <input type="hidden" name="codeMatchToPatientDx"/>

    <c:if test="${not empty formModel.display.displayMessage}">
        <div class="smallFont">
            <carlos:encode value='${formModel.display.displayMessage}' context='html'/>
        </div>
    </c:if>

    <table class="xmyDarkGreen"
           style="width: 100%; background-color: silver;">
        <tr>
            <td><H4><i class="fa-solid fa-money-bill" style="margin-left:10px;"></i>&nbsp;<fmt:message key="oscar.billing.ca.on.billingON.headerTitle"/></H4></td>
            <td style="text-align: right"><a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/ON/ViewBillingONFavourite"
                                              target="billingfavourite"
                                              data-on-click="open-window" data-window="billingfavourite" data-window-size="800x700">
                    <i class="fa-solid fa-pen-to-square" aria-hidden="true"></i> <fmt:message key="oscar.billing.ca.on.billingON.edit"/>
                </a> <select name="cutlist" id="cutlist" data-on-change="billing.on.changeCut">
                    <option selected="selected" value=""><fmt:message key="oscar.billing.ca.on.billingON.superCodes"/></option>
                    <c:forEach var="fav" items="${formModel.lookupData.billingFavouriteOptions}">
                        <option value="<carlos:encode value='${fav.value}' context='htmlAttribute'/>"><carlos:encode value='${fav.text}' context='html'/></option>
                    </c:forEach>
                </select></td>
            <td style="text-align: right; width: 10%; white-space:nowrap">
                <input type="submit"
                       name="submit" value="<fmt:message key="oscar.billing.ca.on.billingON.next"/>" style="width: 120px;" class="btn btn-primary"/>
                <input
                        type="button" class="btn btn-secondary" name="button" value="<fmt:message key="oscar.billing.ca.on.billingON.exit"/>" style="width: 120px;"
                        data-on-click="close-window"/> &nbsp;
            </td>
        </tr>
    </table>

    <table style="width: 100%; border-spacing:2px;">
        <tr>
            <td>
					<table  style="width: 100%;">
                    <tr>
                        <td style="white-space:nowrap; width: 10%; text-align: center"><b>&nbsp;<carlos:encode value="${formModel.patientNameAge}" context="html"/> <carlos:encode value='${formModel.patient.rosterStatus}' context='html'/>
                        </b>
                            <c:choose>
                                <c:when test="${formModel.requestContext.appointmentNo eq '0'}">
                                    <span class="input-group">
								        <input type="text" class="form-control" id="service_date" name="service_date" readonly
                                           value="<carlos:encode value='${formModel.visit.serviceDateDefault}' context='htmlAttribute'/>"
                                           style="width: 80px; height:14px;  vertical-align: bottom;">
                                        <fmt:message key="oscar.billing.ca.on.billingON.chooseDate" var="serviceDateCalendarLabel"/>
                                        <button type="button" class="input-group-text" id="service_date_cal"
                                                aria-label="<carlos:encode value='${serviceDateCalendarLabel}' context='htmlAttribute'/>">
                                            <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                 style="height:14px;" alt=""></button></span>
                                </c:when>
                                <c:otherwise>
                                    <input type="text" id="service_date" name="service_date" readonly
								        value="${carlos:forHtmlAttribute(formModel.requestContext.requestParamEchoes['appointment_date'])}"
                                       maxlength="10" style="width: 80px;">
                                </c:otherwise>
                            </c:choose></td>
                        <td style="text-align: center;"
                            class="${not empty formModel.patient.billingRecommendations ? 'alert' : ''}"><c:forEach var="rec" items="${formModel.billingRecommendationLines}"><carlos:encode value="${rec}" context="html"/><br/></c:forEach>
                            <c:if test="${formModel.recommendationsUnavailable}">
                                <div class="alert alert-warning"><fmt:message key="billing.recommendations.unavailable"/></div>
                            </c:if>
                            <c:if test="${formModel.siteContextDegraded}">
                                <div class="alert alert-warning"><fmt:message key="billing.siteDefaults.unavailable"/></div>
                            </c:if>
                            <c:if test="${formModel.admissionDateUnavailable}">
                                <div class="alert alert-warning"><fmt:message key="billing.admissionDate.unavailable"/></div>
                            </c:if>
                        </td>
                    </tr>
                </table>

                <table class="border1" style="width: 100%;">
                    <tr>
                        <td style="width: 46%">
                            <table class="border1" style="width: 100%; border-spacing:2px;"
                            >
                                <tr>
                                    <td colspan="2"><fmt:message key="oscar.billing.ca.on.billingON.specialistBilling"/>
                                        &nbsp;&nbsp; <fmt:message key="oscar.billing.ca.on.billingON.defaultUnitAt"/>
                                    </td>
                                    <td style="vertical-align:top" rowspan="2">
                                        <table
                                                style="width: 100%;">
                                            <tr>
                                                <td colspan="2" style="white-space:nowrap;">
                                                    <div id="code_desc" style="width:210px; overflow:hidden; text-overflow: ellipsis;"></div>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td style="width: 15%"><fmt:message key="oscar.billing.ca.on.billingON.dx"/>
                                                </td>
                                                <td><input type="text" name="dxCode" class="form-control form-control-sm d-inline-block w-auto"
                                                           maxlength="40"
                                                           data-on-change="billing.on.changeDx"
                                                           value="<carlos:encode value='${formModel.visit.dxCodeDefault}' context='htmlAttribute'/>"/>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td><fmt:message key="oscar.billing.ca.on.billingON.dx1"/></td>
                                                <td><input type="text" name="dxCode1" class="form-control form-control-sm d-inline-block w-auto"
                                                           maxlength="40"
                                                           value="${carlos:forHtmlAttribute(formModel.requestContext.requestParamEchoes['dxCode1'])}"/>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td><fmt:message key="oscar.billing.ca.on.billingON.dx2"/></td>
                                                <td><input type="text" name="dxCode2" class="form-control form-control-sm d-inline-block w-auto"
                                                           maxlength="40"
                                                           value="${carlos:forHtmlAttribute(formModel.requestContext.requestParamEchoes['dxCode2'])}"/>
                                                </td>
                                            </tr>
                                        </table>
                                        <a href="#" data-on-click="billing.on.referralSearch"
                                           data-code-field="referralCode" data-name-field="referralDocName"><fmt:message key="oscar.billing.ca.on.billingON.referralDoctor"/></a>
                                        <input type="checkbox" name="rfcheck" value="checked"
                                            ${formModel.referralDefaults.checkedDefault eq 'checked' ? 'checked' : ''} data-on-click="billing.on.clickRefDoc"/><br/>
                                        <input
                                                type="text" name="referralCode" class="form-control form-control-sm d-inline-block w-auto" maxlength="6"
                                                placeholder="<fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.referralNo"/>"
                                                value="<carlos:encode value='${formModel.referralDefaults.noDefault}' context='htmlAttribute'/>"><br/>
                                        <input placeholder="<fmt:message key="demographic.demographiceditdemographic.formRefDoc"/>"
                                               type="text" name="referralDocName" class="form-control" maxlength="60"
                                               value="<carlos:encode value='${formModel.referralDefaults.nameDefault}' context='htmlAttribute'/>">
                                    </td>
                                </tr>
                                <tr>
                                    <td style="white-space:nowrap; width: 33%; text-align: center" class="xmyPink"><b><fmt:message key="oscar.billing.ca.on.billingON.codeTimePercent"/></b><br/>
                                        <c:forEach var="i" begin="0" end="5" varStatus="sc">
                                            <c:set var="__scKey" value="serviceCode${sc.index}"/>
                                            <c:set var="__suKey" value="serviceUnit${sc.index}"/>
                                            <c:set var="__saKey" value="serviceAt${sc.index}"/>
                                            <input type="text" name="serviceCode${sc.index}" class="form-control form-control-sm d-inline-block w-50"
                                                   value="${carlos:forHtmlAttribute(formModel.requestContext.requestParamEchoes[__scKey])}"
                                                   data-on-blur="billing.on.upCaseCtrl"/>x
                                            <input type="text" name="serviceUnit${sc.index}" size="2" maxlength="4"
                                                   style="width: 20px;" placeholder="1"
                                                   value="${carlos:forHtmlAttribute(formModel.requestContext.requestParamEchoes[__suKey])}"/>@
                                            <input type="text" name="serviceAt${sc.index}" size="3" maxlength="4"
                                                   style="width: 30px" placeholder="1"
                                                   value="${carlos:forHtmlAttribute(formModel.requestContext.requestParamEchoes[__saKey])}"/><br/>
                                        </c:forEach></td>
                                    <td style="white-space:nowrap; width: 33%; text-align: center" class="xmyPink"><b><fmt:message key="oscar.billing.ca.on.billingON.codeTimePercent"/></b><br/>
                                        <c:forEach var="i" begin="6" end="11" varStatus="sc">
                                            <c:set var="__scKey" value="serviceCode${sc.index}"/>
                                            <c:set var="__suKey" value="serviceUnit${sc.index}"/>
                                            <c:set var="__saKey" value="serviceAt${sc.index}"/>
                                            <input type="text" name="serviceCode${sc.index}" class="form-control form-control-sm d-inline-block w-50"
                                                   value="${carlos:forHtmlAttribute(formModel.requestContext.requestParamEchoes[__scKey])}"
                                                   data-on-blur="billing.on.upCaseCtrl"/>x
                                            <input type="text" name="serviceUnit${sc.index}" size="2" maxlength="2"
                                                   style="width: 20px;" placeholder="1"
                                                   value="${carlos:forHtmlAttribute(formModel.requestContext.requestParamEchoes[__suKey])}"/>@
                                            <input type="text" name="serviceAt${sc.index}" size="3" maxlength="4"
                                                   style="width: 30px" placeholder="1"
                                                   value="${carlos:forHtmlAttribute(formModel.requestContext.requestParamEchoes[__saKey])}"/><br/>
                                        </c:forEach></td>
                                </tr>
                            </table>
                        </td>
                        <td style="vertical-align:top">
                            <table class="border1 table-hover" style="width: 100%; border-spacing:2px;">
                                <tr>
                                    <td style="white-space:nowrap; width: 30%"><b><fmt:message key="oscar.billing.ca.on.billingON.billingPhysician"/></b></td>
                                    <td style="width: 20%">
                                        <%-- Multisite + non-multisite provider pickers fully driven
                                             by structured formModel site/provider data. --%>
                                        <c:choose>
                                            <c:when test="${formModel.multisite.enabled}">
                                                <select id="site" name="site" data-on-change="billing.on.changeSite">
                                                    <option value="none" style="background-color: white"><fmt:message key="oscar.billing.ca.on.billingON.selectClinic"/></option>
                                                    <c:forEach var="msite" items="${formModel.multisite.sites}">
                                                        <option value="<carlos:encode value='${msite.name}' context='htmlAttribute'/>"
                                                                style="background-color:<carlos:encode value='${msite.bgColor}' context='cssString'/>"
                                                                ${msite.name eq formModel.multisite.defaultSelectedSite ? 'selected' : ''}>
                                                            <carlos:encode value='${msite.name}' context='html'/>
                                                        </option>
                                                    </c:forEach>
                                                </select>
                                                <select id="xml_provider" name="xml_provider"></select>
                                            </c:when>
                                            <c:otherwise>
                                                <select name="xml_provider">
                                                    <option value="000000"><fmt:message key="oscar.billing.ca.on.billingON.selectProvider"/></option>
                                                    <c:forEach var="po" items="${formModel.providerPanel.providers}">
                                                        <c:set var="__poPrefix" value="${fn:substringBefore(po.proOhip, '|')}"/>
                                                        <option value="<carlos:encode value='${po.proOhip}' context='htmlAttribute'/>"
                                                                ${formModel.providerPanel.providerView eq fn:trim(__poPrefix) ? 'selected' : ''}>
                                                            <carlos:encode value='${po.lastName}, ${po.firstName}' context='html'/>
                                                        </option>
                                                    </c:forEach>
                                                </select>
                                            </c:otherwise>
                                        </c:choose>
                                    </td>
                                    <td style="white-space:nowrap; width: 30%"><b><fmt:message key="oscar.billing.ca.on.billingON.assignedPhysician"/></b></td>
                                    <td style="width: 20%"><carlos:encode value='${formModel.providerPanel.assgProviderDisplay}' context='html'/>
                                        <c:if test="${formModel.assignedProviderUnavailable}">
                                            <div class="alert alert-warning"><fmt:message key="billing.assignedProvider.unavailable"/></div>
                                        </c:if>
                                    </td>
                                </tr>
                                <tr>
                                    <td style="width: 30%"><b>
                                        <c:choose>
                                            <c:when test="${formModel.multisite.rmaEnabled}">
                                                <fmt:message key="oscar.billing.ca.on.billingON.clinicNbr"/>
                                            </c:when>
                                            <c:otherwise>
                                                <fmt:message key="billing.billingCorrection.formVisitType"/>
                                            </c:otherwise>
                                        </c:choose>
                                    </b></td>
                                    <td style="width: 20%"><select name="xml_visittype" data-on-change="billing.on.updateDate">
                                        <c:choose>
                                            <c:when test="${formModel.multisite.rmaEnabled}">
                                                <%-- clinic-nbr dropdown driven by pre-loaded
                                                     formModel.multisite.clinicNbrs (replaces ClinicNbrDao.findAll +
                                                     ProviderDao.getProvider/comments XML inline calls). --%>
                                                <c:forEach var="__c" items="${formModel.multisite.clinicNbrs}">
                                                    <option value="<carlos:encode value='${__c.displayLabel}' context='htmlAttribute'/>"
                                                            ${fn:startsWith(formModel.multisite.selectedClinicNbrPrefix, __c.nbrValue) ? 'selected' : ''}>
                                                        <carlos:encode value='${__c.displayLabel}' context='html'/>
                                                    </option>
                                                </c:forEach>
                                            </c:when>
                                            <c:otherwise>
                                        <option value="00| Clinic Visit"
                                                ${fn:startsWith(formModel.visit.visitType, '00') ? 'selected' : ''}><fmt:message key="oscar.billing.ca.on.billingON.visitType.00"/>
                                        </option>
                                        <option value="01| Outpatient Visit"
                                                ${fn:startsWith(formModel.visit.visitType, '01') ? 'selected' : ''}><fmt:message key="oscar.billing.ca.on.billingON.visitType.01"/>
                                        </option>
                                        <option value="02| Hospital Visit"
                                                ${fn:startsWith(formModel.visit.visitType, '02') ? 'selected' : ''}><fmt:message key="oscar.billing.ca.on.billingON.visitType.02"/>
                                        </option>
                                        <option value="03| ER"
                                                ${fn:startsWith(formModel.visit.visitType, '03') ? 'selected' : ''}><fmt:message key="oscar.billing.ca.on.billingON.visitType.03"/>
                                        </option>
                                        <option value="04| Nursing Home"
                                                ${fn:startsWith(formModel.visit.visitType, '04') ? 'selected' : ''}><fmt:message key="oscar.billing.ca.on.billingON.visitType.04"/>
                                        </option>
                                        <option value="05| Home Visit"
                                                ${fn:startsWith(formModel.visit.visitType, '05') ? 'selected' : ''}><fmt:message key="oscar.billing.ca.on.billingON.visitType.05"/>
                                        </option>
                                            </c:otherwise>
                                        </c:choose>
                                    </select></td>
                                    <td style="width: 30%"><b><fmt:message key="oscar.billing.ca.on.billingON.billingType"/></b></td>
                                    <td style="width: 20%">
                                        <%-- selectedBillType pre-resolved by the assembler:
                                             roster QU/FS forces PAT (when defaultServiceType != RN),
                                             then request param overrides. --%>
                                        <select name="xml_billtype" data-on-change="billing.on.changePrivate">
                                        <option value="ODP | Bill OHIP"
                                                ${fn:startsWith(formModel.billForm.selectedBillType, "ODP") ? "selected" : ""}><fmt:message key="oscar.billing.ca.on.billingON.billType.ODP"/>
                                        </option>
                                        <option value="WCB | Worker's Compensation Board"
                                                ${fn:startsWith(formModel.billForm.selectedBillType, "WCB") ? "selected" : ""}><fmt:message key="oscar.billing.ca.on.billingON.billType.WCB"/>
                                        </option>
                                        <option value="NOT | Do Not Bill"
                                                ${fn:startsWith(formModel.billForm.selectedBillType, "NOT") ? "selected" : ""}><fmt:message key="oscar.billing.ca.on.billingON.billType.NOT"/>
                                        </option>
                                        <option value="IFH | Interm Federal Health"
                                                ${fn:startsWith(formModel.billForm.selectedBillType, "IFH") ? "selected" : ""}><fmt:message key="oscar.billing.ca.on.billingON.billType.IFH"/>
                                        </option>
                                        <option value="PAT | Bill Patient"
                                                ${fn:startsWith(formModel.billForm.selectedBillType, "PAT") ? "selected" : ""}><fmt:message key="oscar.billing.ca.on.billingON.billType.PAT"/>
                                        </option>
                                        <option value="OCF | "
                                                ${fn:startsWith(formModel.billForm.selectedBillType, "OCF") ? "selected" : ""}><fmt:message key="oscar.billing.ca.on.billingON.billType.OCF"/>
                                        </option>
                                        <option value="ODS | "
                                                ${fn:startsWith(formModel.billForm.selectedBillType, "ODS") ? "selected" : ""}><fmt:message key="oscar.billing.ca.on.billingON.billType.ODS"/>
                                        </option>
                                        <option value="CPP | Canada Pension Plan"
                                                ${fn:startsWith(formModel.billForm.selectedBillType, "CPP") ? "selected" : ""}><fmt:message key="oscar.billing.ca.on.billingON.billType.CPP"/>
                                        </option>
                                        <option
                                                value="STD | Short Term Disability / Long Term Disability"
                                                ${fn:startsWith(formModel.billForm.selectedBillType, "STD") ? "selected" : ""}><fmt:message key="oscar.billing.ca.on.billingON.billType.STD"/>
                                        </option>
                                        <option value="BON | Bonus Codes"
                                                ${fn:startsWith(formModel.billForm.selectedBillType, "BON") ? "selected" : ""}><fmt:message key="oscar.billing.ca.on.billingON.billType.BON"/>
                                        </option>
                                    </select>
                                    </td>
                                </tr>
                                <tr>
                                    <td><b><fmt:message key="oscar.billing.ca.on.billingON.visitLocation"/></b></td>
                                    <td colspan="3"><select name="xml_location">
                                        <c:forEach var="loc" items="${formModel.lookupData.facilityNumOptions}">
                                            <option value="<carlos:encode value='${loc.code}|${loc.label}' context='htmlAttribute'/>"
                                                    ${fn:startsWith(formModel.visit.defaultLocation, loc.code) ? 'selected' : ''}>
                                                <carlos:encode value='${loc.label}' context='html'/>
                                            </option>
                                        </c:forEach>
                                    </select><fmt:message key="oscar.billing.ca.on.billingON.manualReviewFlag"/> <input type="checkbox" name="m_review" value="Y"
                                        ${formModel.requestContext.mReview eq 'Y' ? 'checked' : ''}></td>
                                </tr>
                                <tr>
                                    <td><b><fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode"/></b></td>
                                    <c:set var="__sliEcho" value="${formModel.requestContext.requestParamEchoes['xml_slicode']}"/>
                                    <td colspan="3"><select name="xml_slicode">
                                        <option value="<carlos:encode value='${formModel.visit.clinicNo}' context='htmlAttribute'/>">
                                            <fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode.NA"/>
                                        </option>
                                        <option value="HDS" ${__sliEcho eq 'HDS' ? 'selected' : ''}>
                                            <fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode.HDS"/>
                                        </option>
                                        <option value="HED" ${__sliEcho eq 'HED' ? 'selected' : ''}>
                                            <fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode.HED"/>
                                        </option>
                                        <option value="HIP" ${__sliEcho eq 'HIP' ? 'selected' : ''}>
                                            <fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode.HIP"/>
                                        </option>
                                        <option value="HOP" ${__sliEcho eq 'HOP' ? 'selected' : ''}>
                                            <fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode.HOP"/>
                                        </option>
                                        <option value="HRP" ${__sliEcho eq 'HRP' ? 'selected' : ''}>
                                            <fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode.HRP"/>
                                        </option>
                                        <option value="IHF" ${__sliEcho eq 'IHF' ? 'selected' : ''}>
                                            <fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode.IHF"/>
                                        </option>
                                        <option value="OFF" ${__sliEcho eq 'OFF' ? 'selected' : ''}>
                                            <fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode.OFF"/>
                                        </option>
                                        <option value="OTN" ${__sliEcho eq 'OTN' ? 'selected' : ''}>
                                            <fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode.OTN"/>
                                        </option>
                                        <option value="PDF" ${__sliEcho eq 'PDF' ? 'selected' : ''}>
                                            <fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode.PDF"/>
                                        </option>
                                        <option value="RTF" ${__sliEcho eq 'RTF' ? 'selected' : ''}>
                                            <fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode.RTF"/>
                                        </option>
                                    </select></td>
                                </tr>
                                <tr>
                                    <td><b><fmt:message key="oscar.billing.ca.on.billingON.admissionDate"/></b></td>
										<td>
                                        <%-- xml_vdate default resolved by the assembler:
                                             request param > admissionDate (from
                                             oscarVariables.inPatient + DemographicData
                                             with the visit-type 02/04 history fallback). --%>
											<div class="input-group input-group-sm">
											    <input type="text" name="xml_vdate" id="xml_vdate" data-on-change="billing.on.getDays"
                                               value="<carlos:encode value='${formModel.visit.defaultXmlVdate}' context='htmlAttribute'/>"
											class="form-control" readonly>
											<button type="button" class="btn btn-outline-secondary" id="xml_vdate_cal" title="<fmt:message key="oscar.billing.ca.on.billingON.chooseDate"/>">
											    <img alt="cal" style="height:14px;"
											         src="${ pageContext.request.contextPath }/images/cal.gif"></button>
											</div>
                                            <span id="duration_display"></span>
                                    </td>
                                    <td colspan="2"><a href="#"
                                                       data-on-click="billing.on.showLayer" data-layer="Layer1">
                                        <fmt:message key="oscar.billing.ca.on.billingON.billingFormLink"/></a>: <input type="text" name="billFormName" class="form-control"
											id="billFormName" readonly
                                                                 value="${carlos:forHtmlAttribute(fn:length(formModel.billForm.defaultFormName) lt 40 ? formModel.billForm.defaultFormName : fn:substring(formModel.billForm.defaultFormName, 0, 40))}"/>
                                        <input type="hidden" name="billForm" id="billForm"
                                               value="<carlos:encode value='${formModel.requestContext.ctlBillForm}' context="htmlAttribute"/>"/></td>
                                </tr>
                                <%-- Legacy non-multisite "site" dropdown (BillingSiteIdService +
                                     JdbcApptImpl.getLocationFromSchedule) now driven by
                                     formModel.lookupData.legacySiteContextEnabled / legacySiteOptions. --%>
                                <c:if test="${formModel.lookupData.legacySiteContextEnabled}">
                                <tr>
                                    <td style="text-align: right"><fmt:message key="oscar.billing.ca.on.billingON.site"/></td>
                                    <td colspan="3"><select name="siteId">
                                        <c:forEach var="site" items="${formModel.lookupData.legacySiteOptions}">
                                            <option value="<carlos:encode value='${site.name}' context='htmlAttribute'/>"
                                                    ${site.suggested ? 'selected' : ''}>
                                                <b><carlos:encode value='${site.name}' context='html'/></b>
                                            </option>
                                        </c:forEach>
                                    </select></td>
                                </tr>
                                </c:if>

                            </table>
                        </td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td>
                <table style="width: 100%; height:137px">
                    <tr>
                        <td style="vertical-align:top; width: 33%">
                            <c:forEach var="st" items="${formModel.serviceGrid.serviceTypes}">
                            <c:set var="g1Key" value="group1_${st}"/>
                            <div id="${carlos:forHtmlAttribute(g1Key)}" style="display: none;">
                                <table style="width: 100%;" class="border1 table-striped table-hover">
                                    <tr>
                                        <th style="width: 10%; white-space:nowrap; background-color:silver">
                                            <div class="smallFont"><carlos:encode value='${formModel.serviceGrid.titlesByServiceType[g1Key]}' context='html'/>
                                            </div>
                                        </th>
                                        <th style="width: 70%; background-color:silver">
                                            <div class="smallFont"><fmt:message key="oscar.billing.ca.on.billingON.description"/></div>
                                        </th>
                                        <th style="background-color:silver">
                                            <div class="smallFont"><fmt:message key="oscar.billing.ca.on.billingON.fee"/></div>
                                        </th>
                                    </tr>
                                    <c:forEach var="entry" items="${formModel.serviceGrid.codesByServiceType[g1Key]}">
                                    <c:set var="xmlParamKey" value="xml_${entry.serviceCode}"/>
                                    <c:set var="bgcolor" value="${not empty param[xmlParamKey] ? 'background-color: #66FF66;' : ''}"/>
                                    <tr>
                                        <td style="${carlos:forHtmlAttribute(entry.displayStyle)} text-align: left; white-space:nowrap; ${bgcolor}">
                                            <input
                                                    type="checkbox" id="xml_${carlos:forHtmlAttribute(entry.serviceCode)}"
                                                    name="xml_${carlos:forHtmlAttribute(entry.serviceCode)}" value="checked"
                                                    aria-label="${carlos:forHtmlAttribute(entry.serviceCode)}"
                                                    data-on-click="billing.on.gridCheckbox"
                                                    <c:if test="${param[xmlParamKey] eq 'checked'}">checked</c:if> />
                                            <button type="button" class="service-grid-button" data-service-code="${carlos:forHtmlAttribute(entry.serviceCode)}"
                                                    data-on-click="billing.on.gridButton"
                                                    <c:if test="${not formModel.visit.singleClickEnabled}">data-on-dblclick="billing.on.gridCodeDblClick"</c:if>><carlos:encode value='${entry.serviceCode}' context='html'/></button>
                                        </td>
                                        <td style="${carlos:forHtmlAttribute(entry.displayStyle)} ${bgcolor}"
                                                title="${carlos:forHtmlAttribute(fn:length(entry.serviceDesc) gt 30 ? entry.serviceDesc : '')}"
                                                class="${entry.displayStyle eq '' ? 'smallFont' : ''}">
                                            <button type="button" class="service-grid-button service-grid-description"
                                                    data-on-click="billing.on.gridButton"><c:choose><c:when test="${fn:length(entry.serviceDesc) gt 30}"><carlos:encode value="${fn:substring(entry.serviceDesc, 0, 30)}"/>...</c:when><c:otherwise><carlos:encode value="${entry.serviceDesc}"/></c:otherwise></c:choose>
                                            </button>
                                        </td>
                                        <td style="text-align: right; ${carlos:forHtmlAttribute(entry.displayStyle)} ${bgcolor}">
                                            <div class="smallFont"><carlos:encode value='${entry.serviceDisp}' context='html'/>
                                            </div>
                                            <input
                                                    type="hidden" name="sli_xml_${carlos:forHtmlAttribute(entry.serviceCode)}"
                                                    value="${carlos:forHtmlAttribute(entry.sliFlag)}"/>
                                        </td>
                                    </tr>
                                    </c:forEach>
                                </table>
                            </div>
                            </c:forEach>

                        </td>
                        <td style="width: 33%; vertical-align: top;">
                            <c:forEach var="st" items="${formModel.serviceGrid.serviceTypes}">
                            <c:set var="g2Key" value="group2_${st}"/>
                            <div id="${carlos:forHtmlAttribute(g2Key)}" style="display: none;">
                                <table style="width: 100%;" class="border1 table-striped table-hover">
                                    <tr>
                                        <th style="width: 10%; white-space:nowrap; background-color:silver">
                                            <div class="smallFont"><carlos:encode value='${formModel.serviceGrid.titlesByServiceType[g2Key]}' context='html'/>
                                            </div>
                                        </th>
                                        <th style="width: 70%; background-color:silver">
                                            <div class="smallFont"><fmt:message key="oscar.billing.ca.on.billingON.description"/></div>
                                        </th>
                                        <th style="background-color:silver">
                                            <div class="smallFont"><fmt:message key="oscar.billing.ca.on.billingON.fee"/></div>
                                        </th>
                                    </tr>
                                    <c:forEach var="entry" items="${formModel.serviceGrid.codesByServiceType[g2Key]}">
                                    <c:set var="xmlParamKey" value="xml_${entry.serviceCode}"/>
                                    <c:set var="bgcolor" value="${not empty param[xmlParamKey] ? 'background-color: #66FF66;' : ''}"/>
                                    <tr>
                                        <td style="text-align: left; ${carlos:forHtmlAttribute(entry.displayStyle)} white-space:nowrap; ${bgcolor}">
                                            <input
                                                    type="checkbox" id="xml_${carlos:forHtmlAttribute(entry.serviceCode)}"
                                                    name="xml_${carlos:forHtmlAttribute(entry.serviceCode)}" value="checked"
                                                    aria-label="${carlos:forHtmlAttribute(entry.serviceCode)}"
                                                    data-on-click="billing.on.gridCheckbox"
                                                    <c:if test="${param[xmlParamKey] eq 'checked'}">checked</c:if> />
                                            <button type="button" class="service-grid-button" data-service-code="${carlos:forHtmlAttribute(entry.serviceCode)}"
                                                    data-on-click="billing.on.gridButton"
                                                    <c:if test="${not formModel.visit.singleClickEnabled}">data-on-dblclick="billing.on.gridCodeDblClick"</c:if>><carlos:encode value='${entry.serviceCode}' context='html'/></button>
                                        </td>
                                        <td style="${carlos:forHtmlAttribute(entry.displayStyle)} ${bgcolor}"
                                                title="${carlos:forHtmlAttribute(fn:length(entry.serviceDesc) gt 30 ? entry.serviceDesc : '')}"
                                                class="${entry.displayStyle eq '' ? 'smallFont' : ''}">
                                            <button type="button" class="service-grid-button service-grid-description"
                                                    data-on-click="billing.on.gridButton">
                                                <c:choose><c:when test="${fn:length(entry.serviceDesc) gt 30}"><carlos:encode value="${fn:substring(entry.serviceDesc, 0, 30)}"/>...</c:when><c:otherwise><carlos:encode value="${entry.serviceDesc}"/></c:otherwise></c:choose>
                                            </button>
                                        </td>
                                        <td style="text-align: right;${carlos:forHtmlAttribute(entry.displayStyle)}  ${bgcolor}">
                                            <div class="smallFont"><carlos:encode value='${entry.serviceDisp}' context='html'/>
                                            </div>
                                            <input
                                                    type="hidden" name="sli_xml_${carlos:forHtmlAttribute(entry.serviceCode)}"
                                                    value="${carlos:forHtmlAttribute(entry.sliFlag)}"/>
                                        </td>
                                    </tr>
                                    </c:forEach>
                                </table>
                            </div>
                            </c:forEach>

                        </td>
                        <td style="width: 33%; vertical-align: top;">
                            <c:forEach var="st" items="${formModel.serviceGrid.serviceTypes}">
                            <c:set var="g3Key" value="group3_${st}"/>
                            <div id="${carlos:forHtmlAttribute(g3Key)}" style="display: none;">
                                <table style="width: 100%;" class="border1 table-striped table-hover">
                                    <tr>
                                        <th style="width: 10%; white-space:nowrap; background-color:silver">
                                            <div class="smallFont"><carlos:encode value='${formModel.serviceGrid.titlesByServiceType[g3Key]}' context='html'/>
                                            </div>
                                        </th>
                                        <th style="width: 70%; background-color:silver">
                                            <div class="smallFont"><fmt:message key="oscar.billing.ca.on.billingON.description"/></div>
                                        </th>
                                        <th style="background-color:silver">
                                            <div class="smallFont"><fmt:message key="oscar.billing.ca.on.billingON.fee"/></div>
                                        </th>
                                    </tr>
                                    <c:forEach var="entry" items="${formModel.serviceGrid.codesByServiceType[g3Key]}">
                                    <c:set var="xmlParamKey" value="xml_${entry.serviceCode}"/>
                                    <c:set var="bgcolor" value="${not empty param[xmlParamKey] ? 'background-color: #66FF66;' : ''}"/>
                                    <tr>
                                        <td style="text-align: left; ${carlos:forHtmlAttribute(entry.displayStyle)} white-space:nowrap; ${bgcolor}">
                                            <input
                                                    type="checkbox" id="xml_${carlos:forHtmlAttribute(entry.serviceCode)}"
                                                    name="xml_${carlos:forHtmlAttribute(entry.serviceCode)}" value="checked"
                                                    aria-label="${carlos:forHtmlAttribute(entry.serviceCode)}"
                                                    data-on-click="billing.on.gridCheckbox"
                                                    <c:if test="${param[xmlParamKey] eq 'checked'}">checked</c:if> />
                                            <button type="button" class="service-grid-button" data-service-code="${carlos:forHtmlAttribute(entry.serviceCode)}"
                                                    data-on-click="billing.on.gridButton"
                                                    <c:if test="${not formModel.visit.singleClickEnabled}">data-on-dblclick="billing.on.gridCodeDblClick"</c:if>><carlos:encode value='${entry.serviceCode}' context='html'/></button>
                                        </td>
                                        <td style="${carlos:forHtmlAttribute(entry.displayStyle)} ${bgcolor} "
                                                title="${carlos:forHtmlAttribute(fn:length(entry.serviceDesc) gt 30 ? entry.serviceDesc : '')}"
                                                class="${entry.displayStyle eq '' ? 'smallFont' : ''}">
                                            <button type="button" class="service-grid-button service-grid-description"
                                                    data-on-click="billing.on.gridButton">
                                                <c:choose><c:when test="${fn:length(entry.serviceDesc) gt 30}"><carlos:encode value="${fn:substring(entry.serviceDesc, 0, 30)}"/>...</c:when><c:otherwise><carlos:encode value="${entry.serviceDesc}"/></c:otherwise></c:choose>
                                            </button>
                                        </td>
                                        <td style="text-align: right; ${carlos:forHtmlAttribute(entry.displayStyle)}  ${bgcolor}">
                                            <div class="smallFont"><carlos:encode value='${entry.serviceDisp}' context='html'/>
                                            </div>
                                            <input
                                                    type="hidden" name="sli_xml_${carlos:forHtmlAttribute(entry.serviceCode)}"
                                                    value="${carlos:forHtmlAttribute(entry.sliFlag)}"/>
                                        </td>
                                    </tr>
                                    </c:forEach>
                                </table>
                            </div>
                            </c:forEach>

                        </td>
                    </tr>
                </table>
            </td>
        </tr>

        <input type="hidden" name="clinic_no" value="<carlos:encode value='${formModel.visit.clinicNo}' context='htmlAttribute'/>"/>
        <input type="hidden" name="demographic_no" value="<carlos:encode value='${formModel.requestContext.demographicNo}' context='htmlAttribute'/>"/>
        <input type="hidden" name="appointment_no" value="<carlos:encode value='${formModel.requestContext.appointmentNo}' context='htmlAttribute'/>"/>

        <input type="hidden" name="ohip_version" value="V03G"/>
        <input type="hidden" name="hin" value="<carlos:encode value='${formModel.demographic.hin}' context='htmlAttribute'/>"/>
        <input type="hidden" name="ver" value="<carlos:encode value='${formModel.demographic.ver}' context='htmlAttribute'/>"/>
        <input type="hidden" name="hc_type" value="<carlos:encode value='${formModel.demographic.hcType}' context='htmlAttribute'/>"/>
        <input type="hidden" name="sex" value="<carlos:encode value='${formModel.demographic.sex}' context='htmlAttribute'/>"/>

        <input type="hidden" name="start_time"
               value="${carlos:forHtmlAttribute(formModel.requestContext.requestParamEchoes['start_time'])}"/>

        <input type="hidden" name="demographic_dob" value="<carlos:encode value='${formModel.demographic.dob}' context='htmlAttribute'/>"/>

        <input type="hidden" name="apptProvider_no"
               value="${carlos:forHtmlAttribute(formModel.requestContext.requestParamEchoes['apptProvider_no'])}"/>
        <input type="hidden" name="asstProvider_no"
               value="${carlos:forHtmlAttribute(formModel.requestContext.requestParamEchoes['asstProvider_no'])}"/>

        <input type="hidden" name="demographic_name" value="<carlos:encode value='${formModel.requestContext.demoName}' context='htmlAttribute'/>"/>
        <input type="hidden" name="providerview" value="<carlos:encode value='${formModel.providerPanel.providerView}' context='htmlAttribute'/>"/>
        <input type="hidden" name="appointment_date"
               value="${carlos:forHtmlAttribute(formModel.requestContext.requestParamEchoes['appointment_date'])}"/>
        <input type="hidden" name="assgProvider_no"
               value="<carlos:encode value='${formModel.providerPanel.assgProviderNo}' context='htmlAttribute'/>"/>
        <%-- billForm is already declared at the form-name input above (line ~1573,
             id="billForm") — that field is the one toggleDiv() updates when the
             user switches forms. Keeping a second name="billForm" here would
             post two values for the same param, making the receiver dependent
             on parameter ordering. curBillForm tracks the original form. --%>
        <input type="hidden" name="curBillForm" value="<carlos:encode value='${formModel.requestContext.ctlBillForm}' context='htmlAttribute'/>"/>
        <input type="hidden" name="services_checked">
        <input type="hidden" name="url_back">
        <input type="hidden" name="billNo_old" id="billNo_old"
               value="${carlos:forHtmlAttribute(formModel.requestContext.requestParamEchoes['billNo_old'])}"/>
        <input type="hidden" name="billStatus_old" id="billStatus_old"
               value="${carlos:forHtmlAttribute(formModel.requestContext.requestParamEchoes['billStatus_old'])}"/>

    </table>

    <table style="width: 100%; border-spacing:2px;"
    >
	        <tr style="background-color: silver;">
	            <td><carlos:encode value='${formModel.requestContext.demoName}' context="html"/> - <b><fmt:message key="oscar.billing.ca.on.billingON.billingHistory"/></b> (last 5 records)</td>
	            <td style="width: 20%; text-align: right"><fmt:message key="oscar.billing.ca.on.billingON.last"/> <input type="text"
                                                                  name="day" value="365" class="form-control form-control-sm d-inline-block w-auto"/> <fmt:message key="oscar.billing.ca.on.billingON.days"/>
                <input type="button"
                       name="buttonDay" value="<fmt:message key="oscar.billing.ca.on.billingON.go"/>" data-on-click="billing.on.history"/>
            </td>
	        </tr>
	        <c:if test="${formModel.historyUnavailable}">
	            <tr>
	                <td colspan="2"><div class="alert alert-warning"><fmt:message key="billing.history.unavailable"/></div></td>
	            </tr>
	        </c:if>
	    </table>
</form>

<table style="width: 100%; border-spacing:2px;"
       class="myIvory">
    <tr>
        <td>
            <table class="border1 table-striped" style="width: 100%;">
                <tr class="myYellow" style="text-align: center">
                    <th style="white-space:nowrap"><fmt:message key="oscar.billing.ca.on.billingON.history.serialNo"/></th>
                    <th style="white-space:nowrap"><fmt:message key="oscar.billing.ca.on.billingON.history.billingDate"/></th>
                    <th style="white-space:nowrap"><fmt:message key="oscar.billing.ca.on.billingON.history.apptAdmDate"/></th>
                    <th style="white-space:nowrap"><fmt:message key="oscar.billing.ca.on.billingON.history.serviceCode"/></th>
                    <th style="white-space:nowrap"><fmt:message key="oscar.billing.ca.on.billingON.history.dx"/></th>
                    <th><fmt:message key="oscar.billing.ca.on.billingON.history.createDate"/></th>
                </tr>
                <c:forEach var="row" items="${formModel.patient.billingHistoryRows}">
                <tr style="text-align: center">
                    <td class="smallFont"><carlos:encode value='${row.id}' context='html'/></td>
                    <td class="smallFont"><carlos:encode value='${row.billingDate}' context='html'/></td>
                    <td class="smallFont"><carlos:encode value='${row.serviceDate}' context='html'/></td>
                    <td class="smallFont"><carlos:encode value='${row.serviceCode}' context='html'/></td>
                    <td class="smallFont"><carlos:encode value='${row.dx}' context='html'/></td>
                    <td class="smallFont"><carlos:encode value='${row.updateDate}' context='html'/></td>
                </tr>
                </c:forEach>
            </table>
        </td>
    </tr>
</table>

</body>
</html>
