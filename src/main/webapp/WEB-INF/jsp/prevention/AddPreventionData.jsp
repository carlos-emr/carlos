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
<%--
    AddPreventionData.jsp - Prevention / Immunization Data Entry Popup

    Popup form for adding or editing a patient's prevention or immunization record.
    Supports both creating a new prevention entry and editing an existing one (when
    an 'id' parameter is supplied). Also supports pre-population via lot number lookup
    through the Canadian Vaccine Catalogue (CVC).

    Features:
      - Add or edit immunization/prevention records linked to a patient demographic
      - Lot-number lookup via CVC to auto-populate vaccine brand, generic type, and SNOMED ID
      - Partial-date support for prevention dates (year or month/year precision)
      - DHIR (Digital Health Immunization Repository) integration for Ontario SSO sessions
      - Consent checking (ISPA and non-ISPA) before allowing DHIR submission
      - Unsaved-changes guard via beforeunload (cancelCloseWarning)
      - Logout signal handling via BroadcastChannel 'carlos_logout' and localStorage

    Request Parameters:
      - demographic_no  (String) patient demographic identifier
      - prevention      (String) prevention type name (e.g. "COVID19", "Influenza")
      - id              (String, optional) existing prevention record ID; triggers edit mode
      - snomedId        (String, optional) SNOMED concept ID for the vaccine
      - vaccineLabel    (String, optional) selected picklist name for a new dose
      - lotNumber       (String, optional) CVC lot number for auto-population
      - prevResultDesc  (String, optional) result description to pre-fill

    Security:
      - Served through PreventionPageController and PreventionRecordController
      - Requires '_prevention' write privilege

    @since 2001 (OSCAR McMaster original), enhanced 2026-03-20 with logout signal handling
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.javascript.calendar" var="calendarLang"/>
<carlos:scriptPolicy/>
<c:choose>
<c:when test="${page.isUnavailable()}">
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <title><fmt:message key="oscarprevention.index.oscarpreventiontitre"/></title>
    <carlos:stylesheet href="/css/prevention/addPreventionData.css"/>
</head>
<body>
<div class="prevention-unreadable" role="alert"><fmt:message key="${page.unavailableMessageKey}"/></div>
</body>
</html>
</c:when>
<c:otherwise>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="oscarprevention.index.oscarpreventiontitre"/></title>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/css/prevention/addPreventionData.css"/>
    <carlos:script src="/share/javascript/rx-input-validation.js" defer="defer"/>
    <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
    <carlos:script src="/share/calendar/lang/${calendarLang}" defer="defer"/>
    <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/prevention/addPreventionData.js" defer="defer"/>
    <fmt:message key="WriteScript.doseNotation" var="preventionDoseNotation"/>
</head>
<body>
<div data-start="prevention.addData" data-settings="${carlos:forJsonAttribute(page.clientSettings)}">
<table class="MainTable" id="scrollNumber1" role="presentation">
    <tr class="MainTableTopRow">
        <td class="MainTableTopRowLeftColumn prevention-add-header-cell">
            <h2><fmt:message key="oscarprevention.index.oscarpreventiontitre"/></h2>
        </td>
        <td class="MainTableTopRowRightColumn prevention-add-status-cell">
            <table class="TopStatusBar prevention-add-status-bar" role="presentation">
                <tr>
                    <td class="prevention-add-header-cell"><carlos:encode value="${page.nameAge}"/></td>
                    <td class="prevention-add-header-cell">&nbsp;</td>
                    <td class="prevention-add-links">
                        <%@ include file="/WEB-INF/jsp/includes/about-license-links.jspf" %>
                    </td>
                </tr>
            </table>
        </td>
    </tr>
</table>
<div class="container-fluid px-2 py-1">
    <c:if test="${page.dhirWarning}">
        <div class="alert alert-danger">
            <fmt:message key="oscarprevention.addpreventiondata.dhirWarning"/>
        </div>
    </c:if>

    <carlos:messages value="${page.errors}" cssClass="alert alert-danger"/>

    <c:choose>
        <c:when test="${page.preventionNotFound}">
            <h3 class="alert alert-danger"><fmt:message key="oscarprevention.addpreventiondata.preventionNotFound"/></h3>
        </c:when>
        <c:otherwise>
            <c:if test="${page.catalogueUncertain}">
                <div class="alert alert-warning"><fmt:message key="prevention.cvc.catalogueUncertain"/></div>
            </c:if>
            <form action="${pageContext.request.contextPath}/prevention/AddPrevention" method="post" data-on-submit="prevention.submit">
                <%-- Startup lot lookup runs before CSRFGuard's asynchronous form injection. --%>
                <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
                <%-- One rendering saves once (issue #4410): a double click or slow-response re-click
                     repeats this token and PreventionRecordController answers the repeat from the first save. --%>
                <input type="hidden" name="carlosPreventionSubmission" value="${carlos:forHtmlAttribute(page.submissionToken)}"/>
                <input type="hidden" name="prevention" value="${carlos:forHtmlAttribute(page.prevention)}"/>
                <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(page.demographicNo)}"/>
                <input type="hidden" name="providerNo" value="${carlos:forHtmlAttribute(page.providerNo)}"/>
                <c:if test="${page.snomedId ne null}">
                    <input type="hidden" name="snomedId" value="${carlos:forHtmlAttribute(page.snomedId)}"/>
                </c:if>
                <c:if test="${page.id ne null}">
                    <input type="hidden" name="id" value="${carlos:forHtmlAttribute(page.id)}"/>
                    <input type="hidden" name="layoutType" value="${carlos:forHtmlAttribute(page.layoutType)}"/>
                    <div class="prevention">
                        <fieldset>
                            <legend><fmt:message key="oscarprevention.addpreventiondata.summary"/></legend>
                            <%-- Derived display text is not an input to AddPrevention. Reposting its
                                 multiline Location: label also triggers response-splitting WAF rules. --%>
                            <label for="summary" class="visually-hidden"><fmt:message key="oscarprevention.addpreventiondata.summary"/></label>
                            <textarea class="form-control form-control-sm" id="summary" readonly><carlos:encode value="${page.summary}"/></textarea>
                        </fieldset>
                    </div>
                </c:if>

                <fmt:message key="oscarprevention.addpreventiondata.comments" var="commentsLabel"/>
                <fmt:message key="oscarprevention.addpreventiondata.lot" var="lotLabel"/>

                <c:choose>
                    <c:when test="${page.layoutType eq 'injection'}">
                        <div class="prevention">
                            <div class="row g-2">
                                <div class="col-md-5">
                                    <fieldset>
                                        <legend><fmt:message key="oscarprevention.addpreventiondata.prevention"/> <carlos:encode value="${page.displayName}"/></legend>
                                        <div>
                                            <label class="form-check-label d-block">
                                                <input name="given" type="radio" class="form-check-input" value="given" ${page.completed eq '0' ? 'checked' : ''}
                                                       data-on-click="prevention.setCompleted"
                                                       data-provider-no="${carlos:forHtmlAttribute(page.loggedInProviderNo)}"> <fmt:message key="oscarprevention.addpreventiondata.completed"/>
                                            </label>
                                            <label class="form-check-label d-block">
                                                <input name="given" type="radio" class="form-check-input" value="given_ext" ${page.completed eq '3' ? 'checked' : ''}
                                                       data-on-click="prevention.setCompletedExternal"> <fmt:message key="oscarprevention.addpreventiondata.completedexternally"/>
                                            </label>
                                            <label class="form-check-label d-block">
                                                <input name="given" type="radio" class="form-check-input" value="refused" ${page.completed eq '1' ? 'checked' : ''}> <fmt:message key="oscarprevention.addpreventiondata.refused"/>
                                            </label>
                                            <label class="form-check-label d-block">
                                                <input name="given" type="radio" class="form-check-input" value="ineligible" ${page.completed eq '2' ? 'checked' : ''}> <fmt:message key="oscarprevention.addpreventiondata.ineligible"/>
                                            </label>
                                        </div>
                                        <div>&nbsp;</div>
                                        <div>
                                            <div class="row g-2 align-items-center mb-1">
                                                <div class="col-sm-4"><label for="prevDate" class="col-form-label col-form-label-sm fields"><fmt:message key="oscarprevention.addpreventiondata.date"/></label></div>
                                                <div class="col-sm-8">
                                                    <input type="date" class="form-control form-control-sm" name="prevDate" id="prevDate"
                                                           data-on-input="prevention.prevDateInput" data-on-change="prevention.prevDateInput"
                                                           value="${carlos:forHtmlAttribute(page.prevDateInput)}" required
                                                           <c:if test="${page.partialDate}">aria-describedby="recordedDate"</c:if>/>
                                                    <c:if test="${page.partialDate}"><div id="recordedDate" class="form-text"><carlos:encode value="${page.recordedDateHint}"/></div></c:if>
                                                </div>
                                            </div>
                                            <div class="row g-2 align-items-center mb-1">
                                                <div class="col-sm-4"><label for="providerDrop" class="col-form-label col-form-label-sm fields"><fmt:message key="oscarprevention.addpreventiondata.provider"/></label></div>
                                                <div class="col-sm-8">
                                                    <input type="text" class="form-control form-control-sm" name="providerName" id="providerName"
                                                           value="${carlos:forHtmlAttribute(page.providerName)}"/>
                                                    <select data-on-change="prevention.providerChange" class="form-select form-select-sm" id="providerDrop" name="provider">
                                                        <c:forEach items="${page.providers}" var="prov">
                                                            <option value="${carlos:forHtmlAttribute(prov.providerNo)}" ${prov.selected ? 'selected' : ''}><carlos:encode value="${prov.label}"/></option>
                                                        </c:forEach>
                                                        <option value="-1" ${page.otherProviderSelected ? 'selected' : ''}><fmt:message key="oscarprevention.addpreventiondata.other"/></option>
                                                    </select>
                                                </div>
                                            </div>
                                            <div class="row g-2 align-items-center mb-1">
                                                <div class="col-sm-4"><label for="creator" class="col-form-label col-form-label-sm fields"><fmt:message key="oscarprevention.addpreventiondata.creator"/></label></div>
                                                <div class="col-sm-8"><input type="text" class="form-control form-control-sm" id="creator" name="creator" value="${carlos:forHtmlAttribute(page.creatorName)}" readonly/></div>
                                            </div>
                                        </div>
                                    </fieldset>
                                </div>
                                <div class="col-md-7">
                                    <fieldset>
                                        <legend><fmt:message key="oscarprevention.addpreventiondata.resultat"/></legend>
                                        <c:if test="${page.isHasTradeNames()}">
                                            <div class="row g-2 align-items-center mb-1">
                                                <div class="col-sm-4"><label for="cvcName" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.tradename"/></label></div>
                                                <div class="col-sm-8">
                                                    <select id="cvcName" name="cvcName" class="form-select form-select-sm" data-on-change="prevention.cvcNameChange">
                                                        <option value="-1"><fmt:message key="oscarprevention.addpreventiondata.selectbelow"/></option>
                                                        <c:forEach items="${page.tradeNames}" var="tn">
                                                            <option value="${carlos:forHtmlAttribute(tn.snomedConceptId)}" ${tn.selected ? 'selected="selected"' : ''}><carlos:encode value="${tn.displayName}"/></option>
                                                        </c:forEach>
                                                    </select>
                                                </div>
                                            </div>
                                            <div id="unknownName" class="prevention-block">
                                                <div class="row g-2 align-items-center mb-1">
                                                    <div class="col-sm-4"><label for="name" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.name"/></label></div>
                                                    <div class="col-sm-8"><input type="text" class="form-control form-control-sm" id="name" name="name" value="${carlos:forHtmlAttribute(page.nameValue)}"/></div>
                                                </div>
                                            </div>
                                        </c:if>
                                        <c:if test="${not page.isHasTradeNames()}">
                                            <div class="row g-2 align-items-center mb-1">
                                                <div class="col-sm-4"><label for="name" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.name"/></label></div>
                                                <div class="col-sm-8"><input type="text" class="form-control form-control-sm" id="name" name="name" value="${carlos:forHtmlAttribute(page.nameValue)}"/></div>
                                            </div>
                                        </c:if>

                                        <div class="row g-2 align-items-center mb-1">
                                            <div class="col-sm-4"><label for="location" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.location"/></label></div>
                                            <div class="col-sm-8">
                                                <select name="location" id="location" class="form-select form-select-sm" data-on-change="prevention.siteChange">
                                                    <option value=""></option>
                                                    <option value="Superior Deltoid Lt" ${page.location eq 'Superior Deltoid Lt' ? 'selected="selected"' : ''}>Superior Deltoid Lt</option>
                                                    <option value="Inferior Deltoid Lt" ${page.location eq 'Inferior Deltoid Lt' ? 'selected="selected"' : ''}>Inferior Deltoid Lt</option>
                                                    <option value="Anterolateral Thigh Lt" ${page.location eq 'Anterolateral Thigh Lt' ? 'selected="selected"' : ''}>Anterolateral Thigh Lt</option>
                                                    <option value="Gluteal Lt" ${page.location eq 'Gluteal Lt' ? 'selected="selected"' : ''}>Gluteal Lt</option>
                                                    <option value="Superior Deltoid Rt" ${page.location eq 'Superior Deltoid Rt' ? 'selected="selected"' : ''}>Superior Deltoid Rt</option>
                                                    <option value="Inferior Deltoid Rt" ${page.location eq 'Inferior Deltoid Rt' ? 'selected="selected"' : ''}>Inferior Deltoid Rt</option>
                                                    <option value="Anterolateral Thigh Rt" ${page.location eq 'Anterolateral Thigh Rt' ? 'selected="selected"' : ''}>Anterolateral Thigh Rt</option>
                                                    <option value="Gluteal Rt" ${page.location eq 'Gluteal Rt' ? 'selected="selected"' : ''}>Gluteal Rt</option>
                                                    <option value="Arm Lt" ${page.location eq 'Arm Lt' ? 'selected="selected"' : ''}>Arm Lt</option>
                                                    <option value="Arm Rt" ${page.location eq 'Arm Rt' ? 'selected="selected"' : ''}>Arm Rt</option>
                                                    <option value="Unknown" ${page.location eq 'Unknown' ? 'selected="selected"' : ''}>Unknown</option>
                                                    <option value="Mouth" ${page.location eq 'Mouth' ? 'selected="selected"' : ''}>Mouth</option>
                                                    <option value="Deltoid Lt" ${page.location eq 'Deltoid Lt' ? 'selected="selected"' : ''}>Deltoid Lt</option>
                                                    <option value="Deltoid Rt" ${page.location eq 'Deltoid Rt' ? 'selected="selected"' : ''}>Deltoid Rt</option>
                                                    <option value="Naris Lt" ${page.location eq 'Naris Lt' ? 'selected="selected"' : ''}>Naris Lt</option>
                                                    <option value="Naris Rt" ${page.location eq 'Naris Rt' ? 'selected="selected"' : ''}>Naris Rt</option>
                                                    <option value="Forearm Lt" ${page.location eq 'Forearm Lt' ? 'selected="selected"' : ''}>Forearm Lt</option>
                                                    <option value="Forearm Rt" ${page.location eq 'Forearm Rt' ? 'selected="selected"' : ''}>Forearm Rt</option>
                                                    <option value="Other" ${page.location eq 'Other' ? 'selected="selected"' : ''}>Other</option>
                                                    <option value="Nares (Lt and Rt)" ${page.location eq 'Nares (Lt and Rt)' ? 'selected="selected"' : ''}>Nares (Lt and Rt)</option>
                                                </select>
                                            </div>
                                        </div>

                                        <div id="locationDiv" class="${page.otherLocationSelected ? 'prevention-block' : 'prevention-hidden'}">
                                            <div class="row g-2 align-items-center mb-1">
                                                <div class="col-sm-4"><label for="location2" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.specifyLocation"/></label></div>
                                                <div class="col-sm-8"><input type="text" class="form-control form-control-sm" name="location2" id="location2" value="${carlos:forHtmlAttribute(page.location2)}"/></div>
                                            </div>
                                        </div>

                                        <div class="row g-2 align-items-center mb-1">
                                            <div class="col-sm-4"><label for="route" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.route"/></label></div>
                                            <div class="col-sm-8">
                                                <select name="route" id="route" class="form-select form-select-sm">
                                                    <option value=""></option>
                                                    <option value="ID" ${page.route eq 'ID' ? 'selected="selected"' : ''}>Intradermal: ID</option>
                                                    <option value="IM" ${page.route eq 'IM' ? 'selected="selected"' : ''}>Intramuscular: IM</option>
                                                    <option value="IN" ${page.route eq 'IN' ? 'selected="selected"' : ''}>Intranasal: IN</option>
                                                    <option value="IV" ${page.route eq 'IV' ? 'selected="selected"' : ''}>Intravenous: IV</option>
                                                    <option value="PO" ${page.route eq 'PO' ? 'selected="selected"' : ''}>Oral: PO</option>
                                                    <option value="SC" ${page.route eq 'SC' ? 'selected="selected"' : ''}>Subcutaneous: SC</option>
                                                    <c:if test="${not empty page.customRoute}">
                                                        <option value="${carlos:forHtmlAttribute(page.customRoute)}" selected="selected"><carlos:encode value="${page.customRoute}"/></option>
                                                    </c:if>
                                                </select>
                                            </div>
                                        </div>

                                        <div class="row g-2 align-items-center mb-1">
                                            <div class="col-sm-4"><label for="din" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.din"/></label></div>
                                            <div class="col-sm-8"><input type="text" class="form-control form-control-sm" name="din" id="din" value="${carlos:forHtmlAttribute(page.din)}"/></div>
                                        </div>

                                        <div class="row g-2 align-items-center mb-1">
                                            <div class="col-sm-4"><label for="dose" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.dose"/></label></div>
                                            <div class="col-sm-8"><textarea class="form-control form-control-sm" name="dose" id="dose" rows="1" data-on-input="prevention.doseInput" data-target="preventionDoseNotation"><carlos:encode value="${page.dose}"/></textarea><span id="preventionDoseNotation" role="status" data-message="${carlos:forHtmlAttribute(preventionDoseNotation)}"></span></div>
                                        </div>

                                        <div class="row g-2 align-items-center mb-1">
                                            <div class="col-sm-4"><label for="doseUnit" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.doseunit"/></label></div>
                                            <div class="col-sm-8">
                                                <select name="doseUnit" id="doseUnit" class="form-select form-select-sm">
                                                    <option value="" ${empty page.doseUnit ? 'selected="selected"' : ''}></option>
                                                    <option value="mL" ${page.doseUnit eq 'mL' ? 'selected="selected"' : ''}>mL</option>
                                                    <option value="mg" ${page.doseUnit eq 'mg' ? 'selected="selected"' : ''}>mg</option>
                                                    <option value="g" ${page.doseUnit eq 'g' ? 'selected="selected"' : ''}>g</option>
                                                    <option value="capsule" ${page.doseUnit eq 'capsule' ? 'selected="selected"' : ''}>capsule</option>
                                                    <option value="vial" ${page.doseUnit eq 'vial' ? 'selected="selected"' : ''}>vial</option>
                                                    <option value="dose" ${page.doseUnit eq 'dose' ? 'selected="selected"' : ''}>dose</option>
                                                    <c:if test="${not empty page.customDoseUnit}">
                                                        <option value="${carlos:forHtmlAttribute(page.customDoseUnit)}" selected="selected"><carlos:encode value="${page.customDoseUnit}"/></option>
                                                    </c:if>
                                                </select>
                                            </div>
                                        </div>

                                        <%-- Both layouts type a lot into the same field. A catalogue vaccine adds the lots of its brand, others the clinic's own list. --%>
                                        <div class="row g-2 align-items-center mb-1">
                                            <div class="col-sm-4">
                                                <c:choose>
                                                    <c:when test="${page.cvc}">
                                                        <label for="cvcLot" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.lot"/></label>
                                                    </c:when>
                                                    <c:otherwise>
                                                        <label for="lot" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.lot"/></label>
                                                    </c:otherwise>
                                                </c:choose>
                                            </div>
                                            <div class="col-sm-8">
                                                <c:choose>
                                                    <c:when test="${page.cvc}">
                                                        <input type="text" class="form-control form-control-sm prevention-block" name="lot" id="lot"
                                                               value="${carlos:forHtmlAttribute(page.lot)}"
                                                               aria-label="${carlos:forHtmlAttribute(lotLabel)}"
                                                               aria-describedby="cvcLotWarning"
                                                               data-on-input="prevention.manualLotInput"/>
                                                        <select data-on-change="prevention.cvcLotChange" class="form-select form-select-sm prevention-hidden"
                                                                id="cvcLot" name="cvcLot" aria-describedby="cvcLotWarning"></select>
                                                        <div id="cvcLotWarning" role="alert" class="text-danger" hidden><fmt:message key="prevention.cvc.lotExpired"/></div>
                                                    </c:when>
                                                    <c:otherwise>
                                                        <input type="text" class="form-control form-control-sm" name="lot" id="lot"
                                                               value="${carlos:forHtmlAttribute(page.lot)}"/>
                                                        <select data-on-change="prevention.lotDropChange" class="form-select form-select-sm"
                                                                id="lotDrop" name="lotItem" aria-label="${carlos:forHtmlAttribute(lotLabel)}">
                                                            <c:forEach items="${page.lotNumbers}" var="lotOpt">
                                                                <option value="${carlos:forHtmlAttribute(lotOpt.lotNumber)}" ${lotOpt.selected ? 'selected' : ''}><carlos:encode value="${lotOpt.lotNumber}"/></option>
                                                            </c:forEach>
                                                            <option value="-1"><fmt:message key="oscarprevention.addpreventiondata.other"/></option>
                                                        </select>
                                                    </c:otherwise>
                                                </c:choose>
                                            </div>
                                        </div>

                                        <c:if test="${page.cvc}">
                                            <div class="row g-2 align-items-center mb-1">
                                                <div class="col-sm-4"><label for="expiryDate" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.expirydate"/></label></div>
                                                <div class="col-sm-8"><input type="text" class="form-control form-control-sm" name="expiryDate" id="expiryDate" value="${carlos:forHtmlAttribute(page.expiryDate)}"/></div>
                                            </div>
                                        </c:if>

                                        <div class="row g-2 align-items-center mb-1">
                                            <div class="col-sm-4"><label for="manufacture" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.manufacture"/></label></div>
                                            <div class="col-sm-8"><input type="text" class="form-control form-control-sm" name="manufacture" id="manufacture" value="${carlos:forHtmlAttribute(page.manufacture)}"/></div>
                                        </div>
                                    </fieldset>
                                </div>
                            </div>
                            <div class="row g-2 mt-1">
                                <div class="col-12">
                                    <fieldset>
                                        <legend><fmt:message key="oscarprevention.addpreventiondata.comments"/></legend>
                                        <textarea class="form-control form-control-sm" name="comments" aria-label="${carlos:forHtmlAttribute(commentsLabel)}"><carlos:encode value="${page.comments}"/></textarea>
                                    </fieldset>
                                </div>
                            </div>
                        </div>
                    </c:when>

                    <c:when test="${page.layoutType eq 'h1n1'}">
                        <div class="prevention">
                            <div class="row g-2">
                                <div class="col-md-5">
                                    <fieldset>
                                        <legend><fmt:message key="oscarprevention.addpreventiondata.prevention"/> <carlos:encode value="${page.displayName}"/></legend>
                                        <div>
                                            <label class="form-check-label d-block">
                                                <input name="given" type="radio" class="form-check-input" value="given" ${page.completed eq '0' ? 'checked' : ''}
                                                       data-on-click="prevention.setCompleted"
                                                       data-provider-no="${carlos:forHtmlAttribute(page.loggedInProviderNo)}"> <fmt:message key="oscarprevention.addpreventiondata.completed"/>
                                            </label>
                                            <label class="form-check-label d-block">
                                                <input name="given" type="radio" class="form-check-input" value="given_ext" ${page.completed eq '3' ? 'checked' : ''}
                                                       data-on-click="prevention.setCompletedExternal"> <fmt:message key="oscarprevention.addpreventiondata.completedexternally"/>
                                            </label>
                                            <label class="form-check-label d-block">
                                                <input name="given" type="radio" class="form-check-input" value="refused" ${page.completed eq '1' ? 'checked' : ''}> <fmt:message key="oscarprevention.addpreventiondata.refused"/>
                                            </label>
                                            <label class="form-check-label d-block">
                                                <input name="given" type="radio" class="form-check-input" value="ineligible" ${page.completed eq '2' ? 'checked' : ''}> <fmt:message key="oscarprevention.addpreventiondata.ineligible"/>
                                            </label>
                                        </div>
                                        <div>&nbsp;</div>
                                        <div>
                                            <div class="row g-2 align-items-center mb-1">
                                                <div class="col-sm-4"><label for="prevDate" class="col-form-label col-form-label-sm fields"><fmt:message key="oscarprevention.addpreventiondata.date"/></label></div>
                                                <div class="col-sm-8">
                                                    <input type="date" class="form-control form-control-sm" name="prevDate" id="prevDate"
                                                           value="${carlos:forHtmlAttribute(page.prevDateInput)}" required
                                                           <c:if test="${page.partialDate}">aria-describedby="recordedDateH1n1"</c:if>/>
                                                    <c:if test="${page.partialDate}"><div id="recordedDateH1n1" class="form-text"><carlos:encode value="${page.recordedDateHint}"/></div></c:if>
                                                </div>
                                            </div>
                                            <div class="row g-2 align-items-center mb-1">
                                                <div class="col-sm-4"><label for="providerDrop" class="col-form-label col-form-label-sm fields"><fmt:message key="oscarprevention.addpreventiondata.provider"/></label></div>
                                                <div class="col-sm-8">
                                                    <input type="text" class="form-control form-control-sm" name="providerName" id="providerName"
                                                           value="${carlos:forHtmlAttribute(page.providerName)}"/>
                                                    <select data-on-change="prevention.providerChange" class="form-select form-select-sm" id="providerDrop" name="provider">
                                                        <c:forEach items="${page.providers}" var="prov">
                                                            <option value="${carlos:forHtmlAttribute(prov.providerNo)}" ${prov.selected ? 'selected' : ''}><carlos:encode value="${prov.label}"/></option>
                                                        </c:forEach>
                                                        <option value="-1" ${page.otherProviderSelected ? 'selected' : ''}><fmt:message key="oscarprevention.addpreventiondata.other"/></option>
                                                    </select>
                                                </div>
                                            </div>
                                            <div class="row g-2 align-items-center mb-1">
                                                <div class="col-sm-4"><label for="creator" class="col-form-label col-form-label-sm fields"><fmt:message key="oscarprevention.addpreventiondata.creator"/></label></div>
                                                <div class="col-sm-8"><input type="text" class="form-control form-control-sm" id="creator" name="creator" value="${carlos:forHtmlAttribute(page.creatorName)}" readonly/></div>
                                            </div>
                                        </div>
                                    </fieldset>
                                </div>
                                <div class="col-md-7">
                                    <fieldset>
                                        <legend><fmt:message key="oscarprevention.addpreventiondata.resultat"/></legend>
                                        <div class="row g-2 align-items-center mb-1">
                                            <div class="col-sm-4"><label for="h1n1Location" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.location"/></label></div>
                                            <div class="col-sm-8"><input type="text" class="form-control form-control-sm" id="h1n1Location" name="location" value="${carlos:forHtmlAttribute(page.h1n1Location)}"/></div>
                                        </div>
                                        <div class="row g-2 align-items-center mb-1">
                                            <div class="col-sm-4"><label for="h1n1Location2" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.otherlocation"/></label></div>
                                            <div class="col-sm-8"><input type="text" class="form-control form-control-sm" id="h1n1Location2" name="location2" value="${carlos:forHtmlAttribute(page.h1n1Location2)}"/></div>
                                        </div>
                                        <div class="row g-2 align-items-center mb-1">
                                            <div class="col-sm-4"><label for="h1n1Route" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.route"/></label></div>
                                            <div class="col-sm-8"><input type="text" class="form-control form-control-sm" id="h1n1Route" name="route" value="${carlos:forHtmlAttribute(page.h1n1Route)}"/></div>
                                        </div>
                                        <div class="row g-2 align-items-center mb-1">
                                            <div class="col-sm-4"><label for="h1n1Dose" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.dose"/></label></div>
                                            <div class="col-sm-8"><input type="text" class="form-control form-control-sm" name="dose" id="h1n1Dose" data-on-input="prevention.doseInput" data-target="preventionH1n1DoseNotation" value="${carlos:forHtmlAttribute(page.h1n1Dose)}"/><span id="preventionH1n1DoseNotation" role="status" data-message="${carlos:forHtmlAttribute(preventionDoseNotation)}"></span></div>
                                        </div>
                                        <div class="row g-2 align-items-center mb-1">
                                            <div class="col-sm-4"><label for="dose1" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.dose1"/></label></div>
                                            <div class="col-sm-8"><input type="checkbox" class="form-check-input" id="dose1" name="dose1" value="true" ${page.dose1 ? 'checked' : ''}/></div>
                                        </div>
                                        <div class="row g-2 align-items-center mb-1">
                                            <div class="col-sm-4"><label for="dose2" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.dose2"/></label></div>
                                            <div class="col-sm-8"><input type="checkbox" class="form-check-input" id="dose2" name="dose2" value="true" ${page.dose2 ? 'checked' : ''}/></div>
                                        </div>
                                        <div class="row g-2 align-items-center mb-1">
                                            <div class="col-sm-4"><label for="lot" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.lot"/></label></div>
                                            <div class="col-sm-8"><input type="text" class="form-control form-control-sm" id="lot" name="lot" value="${carlos:forHtmlAttribute(page.lot)}"/></div>
                                        </div>
                                        <div class="row g-2 align-items-center mb-1">
                                            <div class="col-sm-4"><label for="manufacture" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.manufacture"/></label></div>
                                            <div class="col-sm-8"><input type="text" class="form-control form-control-sm" id="manufacture" name="manufacture" value="${carlos:forHtmlAttribute(page.manufacture)}"/></div>
                                        </div>
                                    </fieldset>
                                    <fieldset>
                                        <legend><fmt:message key="oscarprevention.addpreventiondata.info"/></legend>
                                        <div class="row g-2 align-items-center mb-1">
                                            <div class="col-sm-4"><label for="gender" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.gender"/></label></div>
                                            <div class="col-sm-8"><input type="text" class="form-control form-control-sm" id="gender" name="gender" readonly value="${carlos:forHtmlAttribute(page.genderLabel)}"/></div>
                                        </div>
                                        <div class="row g-2 align-items-center mb-1">
                                            <div class="col-sm-4"><label for="age" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.age"/></label></div>
                                            <div class="col-sm-8"><input type="text" class="form-control form-control-sm" id="age" name="age" readonly value="${carlos:forHtmlAttribute(page.age)}"/></div>
                                        </div>
                                        <div class="row g-2 align-items-center mb-1">
                                            <div class="col-sm-4"><label for="chronic" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.chronic"/></label></div>
                                            <div class="col-sm-8">
                                                <select id="chronic" name="chronic" class="form-select form-select-sm">
                                                    <option value="false">No</option>
                                                    <option value="true" ${page.chronic eq 'true' ? 'selected' : ''}><fmt:message key="oscarprevention.addpreventiondata.yes"/></option>
                                                    <option value="cardiac disorder" ${page.chronic eq 'cardiac disorder' ? 'selected' : ''}>Cardiac Disorder</option>
                                                    <option value="diabetes" ${page.chronic eq 'diabetes' ? 'selected' : ''}>Diabetes</option>
                                                    <option value="cancer" ${page.chronic eq 'cancer' ? 'selected' : ''}>Cancer</option>
                                                    <option value="immunodeficiency" ${page.chronic eq 'immunodeficiency' ? 'selected' : ''}>Immunodeficiency</option>
                                                    <option value="immunosuppression" ${page.chronic eq 'immunosuppression' ? 'selected' : ''}>Immunosuppression</option>
                                                    <option value="renal disease" ${page.chronic eq 'renal disease' ? 'selected' : ''}>Renal Disease</option>
                                                    <option value="anemia or hemoglobinopathy" ${page.chronic eq 'anemia or hemoglobinopathy' ? 'selected' : ''}>Anemia or Hemoglobinopathy</option>
                                                    <option value="compromised management of respiratory secretions" ${page.chronic eq 'compromised management of respiratory secretions' ? 'selected' : ''}>Compromised Management of Respiratory Secretions</option>
                                                    <option value="Children/Adolescent with Longterm Acetylsalicylic Acid" ${page.chronic eq 'children/adolescent with longterm acetylsalicylic acid' ? 'selected' : ''}>Children/Adolescent with Longterm Acetylsalicylic Acid</option>
                                                </select>
                                            </div>
                                        </div>
                                        <div class="row g-2 align-items-center mb-1">
                                            <div class="col-sm-4"><label for="pregnant" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.pregnant"/></label></div>
                                            <div class="col-sm-8"><input type="checkbox" class="form-check-input" id="pregnant" name="pregnant" value="true" ${page.pregnant ? 'checked' : ''}/></div>
                                        </div>
                                        <div class="row g-2 align-items-center mb-1">
                                            <div class="col-sm-4"><label for="remote" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.remotesetting"/></label></div>
                                            <div class="col-sm-8"><input type="checkbox" class="form-check-input" id="remote" name="remote" value="true" ${page.remote ? 'checked' : ''}/></div>
                                        </div>
                                        <div class="row g-2 align-items-center mb-1">
                                            <div class="col-sm-4"><label for="healthcareworker" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.healthcareworker"/></label></div>
                                            <div class="col-sm-8">
                                                <select id="healthcareworker" name="healthcareworker" class="form-select form-select-sm">
                                                    <option value="false">No</option>
                                                    <option value="true" ${page.healthcareworker eq 'true' ? 'selected' : ''}><fmt:message key="oscarprevention.addpreventiondata.yes"/></option>
                                                    <option value="acute care" ${page.healthcareworker eq 'acute care' ? 'selected' : ''}>Acute Care</option>
                                                    <option value="chronic care" ${page.healthcareworker eq 'chronic care' ? 'selected' : ''}>Chronic Care</option>
                                                    <option value="community care" ${page.healthcareworker eq 'community care' ? 'selected' : ''}>Ambulatory/Community Care</option>
                                                    <option value="emergency medical services" ${page.healthcareworker eq 'emergency medical services' ? 'selected' : ''}>Emergency Medical Services</option>
                                                    <option value="laboratory" ${page.healthcareworker eq 'laboratory' ? 'selected' : ''}>Laboratory</option>
                                                    <option value="public health" ${page.healthcareworker eq 'public health' ? 'selected' : ''}>Public Health</option>
                                                    <option value="pharmacy" ${page.healthcareworker eq 'pharmacy' ? 'selected' : ''}>Pharmacy</option>
                                                    <option value="vaccine manufacturer" ${page.healthcareworker eq 'vaccine manufacturer' ? 'selected' : ''}>Vaccine Mfr</option>
                                                </select>
                                            </div>
                                        </div>
                                        <div class="row g-2 align-items-center mb-1">
                                            <div class="col-sm-4"><label for="householdcontact" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.householdcontact"/></label></div>
                                            <div class="col-sm-8"><input type="checkbox" class="form-check-input" id="householdcontact" name="householdcontact" value="true" ${page.householdcontact ? 'checked' : ''}/></div>
                                        </div>
                                        <div class="row g-2 align-items-center mb-1">
                                            <div class="col-sm-4"><label for="firstresponderpolice" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.firstresponderpolice"/></label></div>
                                            <div class="col-sm-8"><input type="checkbox" class="form-check-input" id="firstresponderpolice" name="firstresponderpolice" value="true" ${page.firstresponderpolice ? 'checked' : ''}/></div>
                                        </div>
                                        <div class="row g-2 align-items-center mb-1">
                                            <div class="col-sm-4"><label for="firstresponderfire" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.firstresponderfire"/></label></div>
                                            <div class="col-sm-8"><input type="checkbox" class="form-check-input" id="firstresponderfire" name="firstresponderfire" value="true" ${page.firstresponderfire ? 'checked' : ''}/></div>
                                        </div>
                                        <div class="row g-2 align-items-center mb-1">
                                            <div class="col-sm-4"><label for="swineworker" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.swineworker"/></label></div>
                                            <div class="col-sm-8"><input type="checkbox" class="form-check-input" id="swineworker" name="swineworker" value="true" ${page.swineworker ? 'checked' : ''}/></div>
                                        </div>
                                        <div class="row g-2 align-items-center mb-1">
                                            <div class="col-sm-4"><label for="poultryworker" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.poultryworker"/></label></div>
                                            <div class="col-sm-8"><input type="checkbox" class="form-check-input" id="poultryworker" name="poultryworker" value="true" ${page.poultryworker ? 'checked' : ''}/></div>
                                        </div>
                                        <div class="row g-2 align-items-center mb-1">
                                            <div class="col-sm-4"><label for="firstnations" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.firstnations"/></label></div>
                                            <div class="col-sm-8"><input type="checkbox" class="form-check-input" id="firstnations" name="firstnations" value="true" ${page.firstnations ? 'checked' : ''}/></div>
                                        </div>
                                    </fieldset>
                                </div>
                            </div>
                            <div class="row g-2 mt-1">
                                <div class="col-12">
                                    <fieldset>
                                        <legend><fmt:message key="oscarprevention.addpreventiondata.comments"/></legend>
                                        <textarea class="form-control form-control-sm" name="comments" aria-label="${carlos:forHtmlAttribute(commentsLabel)}"><carlos:encode value="${page.comments}"/></textarea>
                                    </fieldset>
                                </div>
                            </div>
                        </div>
                    </c:when>

                    <c:when test="${page.layoutType eq 'PAPMAM'}">
                        <div class="prevention">
                            <div class="row g-2">
                                <div class="col-md-5">
                                    <fieldset>
                                        <legend><fmt:message key="oscarprevention.addpreventiondata.prevention"/> <carlos:encode value="${page.displayName}"/></legend>
                                        <div>
                                            <label class="form-check-label d-block">
                                                <input name="given" type="radio" class="form-check-input" value="given" ${page.completed eq '0' ? 'checked' : ''}
                                                       data-on-click="prevention.setCompleted"
                                                       data-provider-no="${carlos:forHtmlAttribute(page.loggedInProviderNo)}"> <fmt:message key="oscarprevention.addpreventiondata.completed"/>
                                            </label>
                                            <label class="form-check-label d-block">
                                                <input name="given" type="radio" class="form-check-input" value="given_ext" ${page.completed eq '3' ? 'checked' : ''}
                                                       data-on-click="prevention.setCompletedExternal"> <fmt:message key="oscarprevention.addpreventiondata.completedexternally"/>
                                            </label>
                                            <label class="form-check-label d-block">
                                                <input name="given" type="radio" class="form-check-input" value="refused" ${page.completed eq '1' ? 'checked' : ''}> <fmt:message key="oscarprevention.addpreventiondata.refused"/>
                                            </label>
                                            <label class="form-check-label d-block">
                                                <input name="given" type="radio" class="form-check-input" value="ineligible" ${page.completed eq '2' ? 'checked' : ''}> <fmt:message key="oscarprevention.addpreventiondata.ineligible"/>
                                            </label>
                                        </div>
                                        <div>&nbsp;</div>
                                        <div>
                                            <div class="row g-2 align-items-center mb-1">
                                                <div class="col-sm-4"><label for="prevDate" class="col-form-label col-form-label-sm fields"><fmt:message key="oscarprevention.addpreventiondata.date"/></label></div>
                                                <div class="col-sm-8">
                                                    <input type="date" class="form-control form-control-sm" name="prevDate" id="prevDate"
                                                           value="${carlos:forHtmlAttribute(page.prevDateInput)}" required
                                                           <c:if test="${page.partialDate}">aria-describedby="recordedDateExam"</c:if>/>
                                                    <c:if test="${page.partialDate}"><div id="recordedDateExam" class="form-text"><carlos:encode value="${page.recordedDateHint}"/></div></c:if>
                                                </div>
                                            </div>
                                            <div class="row g-2 align-items-center mb-1">
                                                <div class="col-sm-4"><label for="providerDrop" class="col-form-label col-form-label-sm fields"><fmt:message key="oscarprevention.addpreventiondata.provider"/></label></div>
                                                <div class="col-sm-8">
                                                    <input type="text" class="form-control form-control-sm" name="providerName" id="providerName"
                                                           value="${carlos:forHtmlAttribute(page.providerName)}"/>
                                                    <select data-on-change="prevention.providerChange" class="form-select form-select-sm" id="providerDrop" name="provider">
                                                        <c:forEach items="${page.providers}" var="prov">
                                                            <option value="${carlos:forHtmlAttribute(prov.providerNo)}" ${prov.selected ? 'selected' : ''}><carlos:encode value="${prov.label}"/></option>
                                                        </c:forEach>
                                                        <option value="-1" ${page.otherProviderSelected ? 'selected' : ''}><fmt:message key="oscarprevention.addpreventiondata.other"/></option>
                                                    </select>
                                                </div>
                                            </div>
                                            <div class="row g-2 align-items-center mb-1">
                                                <div class="col-sm-4"><label for="creator" class="col-form-label col-form-label-sm fields"><fmt:message key="oscarprevention.addpreventiondata.creator"/></label></div>
                                                <div class="col-sm-8"><input type="text" class="form-control form-control-sm" id="creator" name="creator" value="${carlos:forHtmlAttribute(page.creatorName)}" readonly/></div>
                                            </div>
                                        </div>
                                    </fieldset>
                                </div>
                                <div class="col-md-7">
                                    <fieldset>
                                        <legend><fmt:message key="oscarprevention.addpreventiondata.resultat"/></legend>
                                        <carlos:encode value="${page.prevResultDesc}"/><br/>
                                        <label class="form-check-label d-block">
                                            <input type="radio" class="form-check-input" name="result" value="pending" ${page.result eq 'pending' ? 'checked' : ''}> <fmt:message key="oscarprevention.addpreventiondata.pending"/>
                                        </label>
                                        <label class="form-check-label d-block">
                                            <input type="radio" class="form-check-input" name="result" value="normal" ${page.result eq 'normal' ? 'checked' : ''}> <fmt:message key="oscarprevention.addpreventiondata.normal"/>
                                        </label>
                                        <label class="form-check-label d-block">
                                            <input type="radio" class="form-check-input" name="result" value="abnormal" ${page.result eq 'abnormal' ? 'checked' : ''}> <fmt:message key="oscarprevention.addpreventiondata.abnormal"/>
                                        </label>
                                        <label class="form-check-label">
                                            <input type="radio" class="form-check-input" name="result" value="other" ${page.result eq 'other' ? 'checked' : ''}> <fmt:message key="oscarprevention.addpreventiondata.other"/>
                                        </label>
                                        &nbsp;&nbsp;<fmt:message key="oscarprevention.addpreventiondata.reason"/>
                                        <fmt:message key="oscarprevention.addpreventiondata.reason" var="reasonLabel"/>
                                        <input type="text" class="form-control form-control-sm" name="reason" aria-label="${carlos:forHtmlAttribute(reasonLabel)}" value="${carlos:forHtmlAttribute(page.reason)}"/>
                                    </fieldset>
                                </div>
                            </div>
                            <div class="row g-2 mt-1">
                                <div class="col-12">
                                    <fieldset>
                                        <legend><fmt:message key="oscarprevention.addpreventiondata.comments"/></legend>
                                        <textarea class="form-control form-control-sm" name="comments" aria-label="${carlos:forHtmlAttribute(commentsLabel)}"><carlos:encode value="${page.comments}"/></textarea>
                                    </fieldset>
                                </div>
                            </div>
                        </div>
                    </c:when>

                    <c:when test="${page.layoutType eq 'history'}">
                        <div class="prevention">
                            <div class="row g-2">
                                <div class="col-md-5">
                                    <fieldset>
                                        <legend><fmt:message key="oscarprevention.addpreventiondata.prevention"/> <carlos:encode value="${page.displayName}"/></legend>
                                        <div>
                                            <label class="form-check-label d-block">
                                                <input name="given" type="radio" class="form-check-input" value="yes" ${page.completed eq '0' ? 'checked' : ''}> <fmt:message key="oscarprevention.addpreventiondata.yes"/>
                                            </label>
                                            <label class="form-check-label d-block">
                                                <input name="given" type="radio" class="form-check-input" value="never" ${page.completed eq '1' ? 'checked' : ''}> <fmt:message key="oscarprevention.addpreventiondata.history.never"/>
                                            </label>
                                            <label class="form-check-label d-block">
                                                <input name="given" type="radio" class="form-check-input" value="previous" ${page.completed eq '2' ? 'checked' : ''}> <fmt:message key="oscarprevention.addpreventiondata.previous"/>
                                            </label>
                                        </div>
                                        <div>
                                            <div class="row g-2 align-items-center mb-1">
                                                <div class="col-sm-4"><label for="prevDate" class="col-form-label col-form-label-sm fields"><fmt:message key="oscarprevention.addpreventiondata.date"/></label></div>
                                                <div class="col-sm-8">
                                                    <input type="date" class="form-control form-control-sm" name="prevDate" id="prevDate"
                                                           value="${carlos:forHtmlAttribute(page.prevDateInput)}" required
                                                           <c:if test="${page.partialDate}">aria-describedby="recordedDateHistory"</c:if>/>
                                                    <c:if test="${page.partialDate}"><div id="recordedDateHistory" class="form-text"><carlos:encode value="${page.recordedDateHint}"/></div></c:if>
                                                </div>
                                            </div>
                                            <div class="row g-2 align-items-center mb-1">
                                                <div class="col-sm-4"><label for="providerDrop" class="col-form-label col-form-label-sm fields"><fmt:message key="oscarprevention.addpreventiondata.provider"/></label></div>
                                                <div class="col-sm-8">
                                                    <input type="hidden" name="providerName" id="providerName" value="${carlos:forHtmlAttribute(page.providerName)}"/>
                                                    <select data-on-change="prevention.providerChange" class="form-select form-select-sm" id="providerDrop" name="provider">
                                                        <c:forEach items="${page.providers}" var="prov">
                                                            <option value="${carlos:forHtmlAttribute(prov.providerNo)}" ${prov.selected ? 'selected' : ''}><carlos:encode value="${prov.label}"/></option>
                                                        </c:forEach>
                                                        <option value="-1" ${page.otherProviderSelected ? 'selected' : ''}><fmt:message key="oscarprevention.addpreventiondata.other"/></option>
                                                    </select>
                                                </div>
                                            </div>
                                        </div>
                                    </fieldset>
                                </div>
                                <div class="col-md-7">
                                    <fieldset>
                                        <legend><fmt:message key="oscarprevention.addpreventiondata.comments"/></legend>
                                        <textarea class="form-control form-control-sm" name="comments" aria-label="${carlos:forHtmlAttribute(commentsLabel)}"><carlos:encode value="${page.comments}"/></textarea>
                                    </fieldset>
                                </div>
                            </div>
                        </div>
                    </c:when>
                </c:choose>

                <div class="row g-2 mt-1">
                    <div class="col-12">
                        <div class="prevention">
                            <fieldset>
                                <legend>
                                    <button type="button" class="link-button" data-on-click="prevention.toggleNextDate"><fmt:message key="oscarprevention.addpreventiondata.setnextdate"/></button>
                                </legend>
                                <div id="nextDateDiv" class="prevention-hidden">
                                    <div class="row g-2 align-items-center mb-1">
                                        <div class="col-sm-4"><label for="nextDate" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.nextdate"/></label></div>
                                        <div class="col-sm-8"><input type="date" class="form-control form-control-sm" name="nextDate" value="${carlos:forHtmlAttribute(page.nextDate)}" id="nextDate"></div>
                                    </div>
                                    <div class="row g-2 align-items-center mb-1">
                                        <div class="col-sm-4"><label for="neverWarn" class="col-form-label col-form-label-sm"><fmt:message key="oscarprevention.addpreventiondata.neverremind"/></label></div>
                                        <div class="col-sm-8">
                                            <input type="checkbox" class="form-check-input" name="neverWarn" id="neverWarn" value="neverRemind"
                                                   data-on-change="prevention.neverWarnChange" ${page.never ? 'checked' : ''}/>
                                            <fmt:message key="oscarprevention.addpreventiondata.reason"/>
                                            <fmt:message key="oscarprevention.addpreventiondata.reason" var="neverReasonLabel"/>
                                            <input type="text" class="form-control form-control-sm" name="neverReason" aria-label="${carlos:forHtmlAttribute(neverReasonLabel)}" value="${carlos:forHtmlAttribute(page.neverReason)}"/>
                                        </div>
                                    </div>
                                </div>
                            </fieldset>
                        </div>
                    </div>
                </div>

                <div class="row g-2 mt-1">
                    <div class="col-12">
                        <fmt:message key="oscarprevention.addpreventiondata.btnsave" var="msgBtnSave"/>
                        <fmt:message key="oscarprevention.addpreventiondata.saveandsubmit" var="msgBtnSaveSubmit"/>
                        <fmt:message key="oscarprevention.addpreventiondata.delete" var="msgBtnDelete"/>
                        <input type="submit" class="btn btn-primary btn-sm" id="savePrevention" value="${carlos:forHtmlAttribute(msgBtnSave)}">
                        <c:if test="${page.showSaveAndSubmit}">
                            <input type="submit" class="btn btn-primary btn-sm" id="savePreventionAndSubmit" value="${carlos:forHtmlAttribute(msgBtnSaveSubmit)}"
                                   formaction="${pageContext.request.contextPath}/prevention/AddPreventionAndSubmit">
                        </c:if>
                        <c:if test="${page.showDelete}">
                            <input type="submit" class="btn btn-danger btn-sm" id="deletePrevention" value="${carlos:forHtmlAttribute(msgBtnDelete)}"
                                   formaction="${pageContext.request.contextPath}/prevention/DeletePrevention"/>
                        </c:if>
                    </div>
                </div>
            </form>
        </c:otherwise>
    </c:choose>
</div>
</div>
</body>
</html>
</c:otherwise>
</c:choose>
