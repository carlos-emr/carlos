<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

    This software is published under the GNU Affero General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU Affero General Public License
    as published by the Free Software Foundation; either version 3
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program; if not, see <https://www.gnu.org/licenses/>.

    SPDX-License-Identifier: AGPL-3.0-or-later

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos

    Ontario DHDR: one patient's drug and pharmacy service history (issue #3983)

    Purpose:
    The page DhdrPageController forwards to. It shows the CARLOS side of the patient's
    identity, the search period controls, the mandated disclaimer, and the regions the page's
    scripts fill from a search: notices, the DHDR side of the identity, and the five views
    (drug summary and comparative, pharmacy service summary and comparative, and the in-place
    detail of any event). See docs/plans/dhdr-integration-3983-plan.md, section 11.3.

    Consent override (plan sections 6 and 11.3): when a search is blocked by the patient's
    consent directive, dhdr-consent-override.js opens the consent prompt (dhdrConsentModal) with
    the mandated message and the Continue, Refuse and Cancel choices. After Continue the same
    dialog shows the Context Management events and the "another session is open" take-over
    question; the PCOI viewlet then opens in its own dialog (dhdrViewletModal), in an iframe
    the page's frame-src policy allows only from the allowlisted origins, and the outcome is
    shown above the search that follows (dhdrConsentNotices). Neither dialog closes on Escape or
    a backdrop click, so a decision is always recorded or explicitly cancelled.

    Model (request attribute "model", a DhdrHistoryViewModel): everything shown before the first
    search. Nothing here comes from DHDR; the search's JSON reply carries that, and the scripts
    write it into the page with textContent only.

    Security:
    - The controller has already checked _rx read for this patient and set this page's own
      Content-Security-Policy, whose nonce it published as the cspNonce request attribute, and the
      page declares <carlos:scriptPolicy/>.
      Scripts are external files from CARLOS itself; the only extra bootstrap is
      csrf-token.jspf, which carries that nonce.
    - Every value is written through the CARLOS null-safe encoders. The labels reach the scripts
      as JSON in an HTML-attribute-encoded data attribute and are read back through the DOM.
    - The disclaimer address is an administrator's setting; it is a link only when it is an
      https address, and it opens without a referrer.

    @since 2026-12-08
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setLocale value="${model.locale}"/>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<c:set var="flatpickrLanguage" value="${model.locale.language == 'es' || model.locale.language == 'fr' || model.locale.language == 'pl' || model.locale.language == 'pt' ? model.locale.language : 'en'}"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(model.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <title><carlos:encode value="${model.serviceLabel}"/> - <carlos:encode value="${model.patientName}"/></title>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <carlos:stylesheet href="/library/flatpickr/flatpickr.min.css"/>
    <carlos:stylesheet href="/share/css/dhdr.css"/>
    <carlos:script src="/library/flatpickr/flatpickr.min.js" defer="defer"/>
    <c:choose>
        <c:when test="${flatpickrLanguage == 'es'}"><carlos:script src="/library/flatpickr/l10n/es.js" defer="defer"/></c:when>
        <c:when test="${flatpickrLanguage == 'fr'}"><carlos:script src="/library/flatpickr/l10n/fr.js" defer="defer"/></c:when>
        <c:when test="${flatpickrLanguage == 'pl'}"><carlos:script src="/library/flatpickr/l10n/pl.js" defer="defer"/></c:when>
        <c:when test="${flatpickrLanguage == 'pt'}"><carlos:script src="/library/flatpickr/l10n/pt.js" defer="defer"/></c:when>
    </c:choose>
    <carlos:script src="/share/javascript/dhdr/dhdr-reconnect.js" defer="defer"/>
    <carlos:script src="/share/javascript/dhdr/dhdr-views.js" defer="defer"/>
    <carlos:script src="/share/javascript/dhdr/dhdr-history.js" defer="defer"/>
    <carlos:script src="/share/javascript/dhdr/dhdr-consent-override.js" defer="defer"/>
</head>
<body class="bg-light">
<%-- Required: the page's searches, saves and printouts are fetch() POSTs. --%>
<%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>

<div id="dhdrPage"
     data-context-path="${carlos:forHtmlAttribute(ctx)}"
     data-demographic-no="${carlos:forHtmlAttribute(model.demographicNo)}"
     data-set-up="${model.setUp ? 'true' : 'false'}"
     data-today="${carlos:forHtmlAttribute(model.today)}"
     data-earliest="${carlos:forHtmlAttribute(model.earliestDate)}"
     data-latest="${carlos:forHtmlAttribute(model.latestDate)}"
     data-max-days="${carlos:forHtmlAttribute(model.maxDaysBack)}"
     data-flatpickr-language="${carlos:forHtmlAttribute(flatpickrLanguage)}"
     data-labels="${carlos:forHtmlAttribute(model.labelsJson)}">

<header class="page-header-bar page-header-bar--flex">
    <h1 class="page-header-title">
        <i class="fa-solid fa-prescription-bottle-medical page-header-icon" aria-hidden="true"></i>
        <carlos:encode value="${model.serviceLabel}"/>
        <span class="text-body-secondary">&ndash;</span>
        <carlos:encode value="${model.patientName}"/>
    </h1>
    <div class="d-flex flex-wrap align-items-center gap-2 small">
        <span id="dhdrOrganisation" class="text-body-secondary"></span>
        <span id="dhdrConnection" class="badge text-bg-secondary">
            <i class="fa-solid fa-plug" aria-hidden="true"></i>
            <span id="dhdrConnectionText"><fmt:message key="dhdr.history.label.connection.notSearched"/></span>
        </span>
    </div>
</header>

<main class="container-fluid pb-4">

    <div id="jsAlertBanner" class="alert alert-danger" role="alert" hidden>
        <i class="fa-solid fa-circle-xmark" aria-hidden="true"></i>
        <span id="jsAlertText"></span>
    </div>

    <c:if test="${not model.setUp}">
        <div class="alert alert-warning" role="alert">
            <i class="fa-solid fa-triangle-exclamation" aria-hidden="true"></i>
            <fmt:message key="dhdr.history.msg.NOT_SET_UP"/>
            <c:if test="${not empty model.missingSetup}">
                <ul class="mb-0 mt-1">
                    <c:forEach var="missingItem" items="${model.missingSetup}">
                        <li><carlos:encode value="${missingItem}"/></li>
                    </c:forEach>
                </ul>
            </c:if>
        </div>
    </c:if>

    <%-- Patient identity (DHDR03.02). The CARLOS row is filled here; the DHDR row and the
         mismatch markers come from each search. CARLOS data is never changed from DHDR. --%>
    <section class="card mb-3" aria-labelledby="dhdrIdentityHeading">
        <div class="card-header py-2">
            <h2 id="dhdrIdentityHeading" class="h6 mb-0">
                <i class="fa-solid fa-id-card" aria-hidden="true"></i>
                <fmt:message key="dhdr.history.label.identity"/>
            </h2>
        </div>
        <div class="card-body p-0 table-responsive">
            <table id="dhdrIdentityTable" class="table table-sm mb-0 align-middle">
                <thead>
                <tr>
                    <th scope="col"><span class="visually-hidden"><fmt:message key="dhdr.history.label.source"/></span></th>
                    <c:forEach var="identityItem" items="${model.identity.items}">
                        <th scope="col"><fmt:message key="dhdr.history.label.item.${identityItem.name}"/></th>
                    </c:forEach>
                </tr>
                </thead>
                <tbody id="dhdrIdentityBody">
                <tr>
                    <th scope="row"><fmt:message key="dhdr.history.label.source.emr"/></th>
                    <c:forEach var="identityItem" items="${model.identity.items}">
                        <td data-item="${carlos:forHtmlAttribute(identityItem.name)}">
                            <carlos:encode value="${identityItem.emr}"/>
                            <c:if test="${identityItem.name == 'BIRTH_DATE' and not empty model.identity.emrAge}">
                                <fmt:message key="dhdr.history.label.age" var="dhdrAgeText"><fmt:param value="${model.identity.emrAge}"/></fmt:message>
                                (<carlos:encode value="${dhdrAgeText}"/>)
                            </c:if>
                        </td>
                    </c:forEach>
                </tr>
                <tr>
                    <th scope="row"><fmt:message key="dhdr.history.label.source.dhdr"/></th>
                    <td colspan="${fn:length(model.identity.items)}" class="text-body-secondary fst-italic">
                        <fmt:message key="dhdr.history.label.identity.notSearched"/>
                    </td>
                </tr>
                </tbody>
            </table>
        </div>
    </section>

    <%-- Search period (DHDR02.01 to DHDR02.03). The scripts send it with fetch(); the form's
         real address and method let CSRFGuard give it a token as well. --%>
    <section class="card mb-3" aria-labelledby="dhdrSearchHeading">
        <div class="card-header py-2">
            <h2 id="dhdrSearchHeading" class="h6 mb-0">
                <i class="fa-solid fa-magnifying-glass" aria-hidden="true"></i>
                <fmt:message key="dhdr.history.label.search"/>
            </h2>
        </div>
        <div class="card-body">
            <form id="dhdrSearchForm" method="post" action="${carlos:forHtmlAttribute(ctx)}/dhdr/search"
                  class="row g-2 align-items-end" novalidate>
                <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(model.demographicNo)}"/>
                <fieldset class="col-12 col-lg-auto">
                    <legend class="form-label small mb-1"><fmt:message key="dhdr.history.label.period"/></legend>
                    <div class="btn-group btn-group-sm" role="group">
                        <input type="radio" class="btn-check" name="mode" id="dhdrModeDays" value="DAYS_BACK"
                               autocomplete="off" ${model.defaultMode == 'DAYS_BACK' ? 'checked' : ''}/>
                        <label class="btn btn-outline-primary" for="dhdrModeDays"><fmt:message key="dhdr.history.label.mode.DAYS_BACK"/></label>
                        <input type="radio" class="btn-check" name="mode" id="dhdrModeRange" value="DATE_RANGE"
                               autocomplete="off" ${model.defaultMode == 'DATE_RANGE' ? 'checked' : ''}/>
                        <label class="btn btn-outline-primary" for="dhdrModeRange"><fmt:message key="dhdr.history.label.mode.DATE_RANGE"/></label>
                        <input type="radio" class="btn-check" name="mode" id="dhdrModeAll" value="ALL_EVENTS"
                               autocomplete="off" ${model.defaultMode == 'ALL_EVENTS' ? 'checked' : ''}/>
                        <label class="btn btn-outline-primary" for="dhdrModeAll"><fmt:message key="dhdr.history.label.mode.ALL_EVENTS"/></label>
                    </div>
                </fieldset>
                <div class="col-6 col-sm-4 col-lg-2" data-period-field="DAYS_BACK">
                    <label class="form-label small mb-1" for="dhdrDays"><fmt:message key="dhdr.history.label.daysBack"/></label>
                    <input id="dhdrDays" name="days" type="number" inputmode="numeric" class="form-control form-control-sm"
                           min="1" max="${carlos:forHtmlAttribute(model.maxDaysBack)}" step="1"
                           value="${carlos:forHtmlAttribute(model.defaultDays)}"/>
                </div>
                <div class="col-6 col-sm-4 col-lg-2" data-period-field="DATE_RANGE">
                    <label class="form-label small mb-1" for="dhdrFrom">
                        <i class="fa-solid fa-calendar-days" aria-hidden="true"></i>
                        <fmt:message key="dhdr.history.label.from"/>
                    </label>
                    <input id="dhdrFrom" name="from" type="text" class="form-control form-control-sm dhdr-date"
                           placeholder="yyyy-mm-dd" autocomplete="off" spellcheck="false"
                           value="${carlos:forHtmlAttribute(model.defaultFrom)}"/>
                </div>
                <div class="col-6 col-sm-4 col-lg-2" data-period-field="DATE_RANGE">
                    <label class="form-label small mb-1" for="dhdrTo">
                        <i class="fa-solid fa-calendar-days" aria-hidden="true"></i>
                        <fmt:message key="dhdr.history.label.to"/>
                    </label>
                    <input id="dhdrTo" name="to" type="text" class="form-control form-control-sm dhdr-date"
                           placeholder="yyyy-mm-dd" autocomplete="off" spellcheck="false"
                           value="${carlos:forHtmlAttribute(model.defaultTo)}"/>
                </div>
                <div class="col-12 col-lg-auto d-flex flex-wrap gap-2">
                    <button id="dhdrSearchButton" type="submit" class="btn btn-primary btn-sm" ${model.setUp ? '' : 'disabled'}>
                        <i class="fa-solid fa-magnifying-glass" aria-hidden="true"></i>
                        <fmt:message key="dhdr.history.btn.search"/>
                    </button>
                    <c:if test="${model.canSaveDefault}">
                        <button id="dhdrSaveDefault" type="button" class="btn btn-outline-secondary btn-sm">
                            <i class="fa-solid fa-floppy-disk" aria-hidden="true"></i>
                            <fmt:message key="dhdr.history.btn.saveDefault"/>
                        </button>
                    </c:if>
                </div>
                <div class="col-12 small text-body-secondary">
                    <fmt:message key="dhdr.history.label.periodHelp" var="dhdrPeriodHelpText">
                        <fmt:param value="${model.maxDaysBack}"/>
                        <fmt:param value="${model.earliestDate}"/>
                    </fmt:message>
                    <carlos:encode value="${dhdrPeriodHelpText}"/>
                </div>
            </form>
            <div class="d-flex flex-wrap align-items-center gap-2 mt-2 small" aria-live="polite">
                <span id="dhdrSearching" class="text-body-secondary" hidden>
                    <span class="spinner-border spinner-border-sm" aria-hidden="true"></span>
                    <fmt:message key="dhdr.history.label.searching"/>
                </span>
                <span id="dhdrPeriodText" class="fw-semibold"></span>
                <span id="dhdrSearchedAt" class="text-body-secondary"></span>
                <span id="dhdrDefaultSaved" class="text-success" hidden></span>
            </div>
        </div>
    </section>

    <%-- The mandated disclaimer (DHDR03.03): above the results, never overlaying them, never
         needing to be closed. The wording is fixed in DhdrMessages and stays in English. --%>
    <div class="alert alert-warning mb-3" role="note">
        <i class="fa-solid fa-triangle-exclamation" aria-hidden="true"></i>
        <carlos:encode value="${model.disclaimerBeforeLink}"/><c:choose>
            <c:when test="${fn:startsWith(model.disclaimerUrl, 'https://')}"><a href="${carlos:forHtmlAttribute(model.disclaimerUrl)}"
               target="_blank" rel="noopener noreferrer" class="alert-link"><carlos:encode value="${model.disclaimerUrl}"/>
                <i class="fa-solid fa-up-right-from-square" aria-hidden="true"></i><span class="visually-hidden"><fmt:message key="dhdr.history.label.opensNewWindow"/></span></a></c:when>
            <c:otherwise><carlos:encode value="${model.disclaimerUrl}"/></c:otherwise>
        </c:choose><carlos:encode value="${model.disclaimerAfterLink}"/>
    </div>

    <%-- The consent step's own outcome (plan section 6.3), shown above the search that followed
         it; it stays until the next search. Filled by dhdr-consent-override.js. --%>
    <div id="dhdrConsentNotices"></div>

    <%-- Notices (DHDR14.01): each message with its code, description, severity, date and time,
         support reference and what to do next. Filled by the scripts. --%>
    <div id="dhdrNotices" class="mb-3"></div>

    <%-- The connect to ONE ID (plan section 6.5). Posted in this window; the return lands on
         dhdr/resume, which brings the window back here to run the waiting search. --%>
    <form id="dhdrConnectForm" method="post" action="${carlos:forHtmlAttribute(ctx)}/oneId/connect" hidden>
        <input type="hidden" name="returnDestination" value="DHDR_RESUME"/>
    </form>

    <%-- The printout (DHDR10.03, section 11.4). The scripts post it with fetch() and open the PDF. --%>
    <form id="dhdrPrintForm" method="post" action="${carlos:forHtmlAttribute(ctx)}/dhdr/print" hidden>
        <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(model.demographicNo)}"/>
        <input type="hidden" name="printToken" value=""/>
    </form>

    <section id="dhdrResults" aria-labelledby="dhdrResultsHeading" hidden>
        <h2 id="dhdrResultsHeading" class="visually-hidden"><fmt:message key="dhdr.history.label.results"/></h2>

        <ul class="nav nav-tabs" id="dhdrTabs" role="tablist">
            <li class="nav-item" role="presentation">
                <button class="nav-link active" id="dhdrTabDrugSummary" data-bs-toggle="tab" data-bs-target="#dhdrPaneDrugSummary"
                        data-view="drugSummary" type="button" role="tab" aria-controls="dhdrPaneDrugSummary" aria-selected="true">
                    <fmt:message key="dhdr.history.tab.drugSummary"/>
                    <span class="badge text-bg-secondary" data-count="drug">0</span>
                </button>
            </li>
            <li class="nav-item" role="presentation">
                <button class="nav-link" id="dhdrTabDrugComparative" data-bs-toggle="tab" data-bs-target="#dhdrPaneDrugComparative"
                        data-view="drugComparative" type="button" role="tab" aria-controls="dhdrPaneDrugComparative" aria-selected="false">
                    <fmt:message key="dhdr.history.tab.drugComparative"/>
                    <span class="badge text-bg-secondary" data-count="drug">0</span>
                </button>
            </li>
            <li class="nav-item" role="presentation">
                <button class="nav-link" id="dhdrTabServiceSummary" data-bs-toggle="tab" data-bs-target="#dhdrPaneServiceSummary"
                        data-view="serviceSummary" type="button" role="tab" aria-controls="dhdrPaneServiceSummary" aria-selected="false">
                    <fmt:message key="dhdr.history.tab.serviceSummary"/>
                    <span class="badge text-bg-secondary" data-count="service">0</span>
                </button>
            </li>
            <li class="nav-item" role="presentation">
                <button class="nav-link" id="dhdrTabServiceComparative" data-bs-toggle="tab" data-bs-target="#dhdrPaneServiceComparative"
                        data-view="serviceComparative" type="button" role="tab" aria-controls="dhdrPaneServiceComparative" aria-selected="false">
                    <fmt:message key="dhdr.history.tab.serviceComparative"/>
                    <span class="badge text-bg-secondary" data-count="service">0</span>
                </button>
            </li>
        </ul>

        <%-- Toolbar shared by the four views (DHDR03.04, DHDR03.05, DHDR04.03, DHDR05.03,
             DHDR07.03, DHDR08.02, DHDR10.03). The scripts fill the filter choices from the
             values each search returned. --%>
        <div id="dhdrToolbar" class="border border-top-0 bg-white p-2 d-flex flex-wrap align-items-end gap-2">
            <div>
                <label class="form-label small mb-0" for="dhdrFilterGeneric">
                    <i class="fa-solid fa-filter" aria-hidden="true"></i>
                    <fmt:message key="dhdr.history.label.filter.genericName"/>
                </label>
                <select id="dhdrFilterGeneric" class="form-select form-select-sm" data-filter="genericName"></select>
            </div>
            <div>
                <label class="form-label small mb-0" for="dhdrFilterDate">
                    <i class="fa-solid fa-filter" aria-hidden="true"></i>
                    <fmt:message key="dhdr.history.label.filter.dispensedDate"/>
                </label>
                <select id="dhdrFilterDate" class="form-select form-select-sm" data-filter="dispensedDay"></select>
            </div>
            <div>
                <label class="form-label small mb-0" for="dhdrFilterPrescriber">
                    <i class="fa-solid fa-filter" aria-hidden="true"></i>
                    <fmt:message key="dhdr.history.label.filter.prescriber"/>
                </label>
                <select id="dhdrFilterPrescriber" class="form-select form-select-sm" data-filter="prescriber"></select>
            </div>
            <div class="btn-group btn-group-sm" role="group" aria-label="<fmt:message key='dhdr.history.label.sort'/>">
                <button type="button" class="btn btn-outline-secondary" data-sort="date">
                    <i class="fa-solid fa-arrow-down-wide-short" aria-hidden="true"></i>
                    <fmt:message key="dhdr.history.btn.sortDate"/>
                </button>
                <button type="button" class="btn btn-outline-secondary" data-sort="name">
                    <i class="fa-solid fa-arrow-down-wide-short" aria-hidden="true"></i>
                    <fmt:message key="dhdr.history.btn.sortName"/>
                </button>
            </div>
            <div class="btn-group btn-group-sm" role="group" data-summary-only>
                <button type="button" id="dhdrExpandAll" class="btn btn-outline-secondary">
                    <i class="fa-solid fa-angles-down" aria-hidden="true"></i>
                    <fmt:message key="dhdr.history.btn.expandAll"/>
                </button>
                <button type="button" id="dhdrCollapseAll" class="btn btn-outline-secondary">
                    <i class="fa-solid fa-angles-up" aria-hidden="true"></i>
                    <fmt:message key="dhdr.history.btn.collapseAll"/>
                </button>
            </div>
            <div class="dropdown">
                <button type="button" class="btn btn-outline-secondary btn-sm dropdown-toggle" data-bs-toggle="dropdown"
                        data-bs-auto-close="outside" aria-expanded="false">
                    <i class="fa-solid fa-table-columns" aria-hidden="true"></i>
                    <fmt:message key="dhdr.history.btn.columns"/>
                </button>
                <div class="dropdown-menu p-2 small" id="dhdrColumnChoices">
                    <div class="form-check" data-column-scope="drug">
                        <input class="form-check-input" type="checkbox" id="dhdrColPrescriberPhone" data-column="prescriberPhone" checked/>
                        <label class="form-check-label" for="dhdrColPrescriberPhone"><fmt:message key="dhdr.history.col.prescriberPhone"/></label>
                    </div>
                    <div class="form-check" data-column-scope="service">
                        <input class="form-check-input" type="checkbox" id="dhdrColPharmacy" data-column="pharmacy" checked/>
                        <label class="form-check-label" for="dhdrColPharmacy"><fmt:message key="dhdr.history.col.pharmacy"/></label>
                    </div>
                    <div class="form-check" data-column-scope="service">
                        <input class="form-check-input" type="checkbox" id="dhdrColPharmacist" data-column="pharmacist" checked/>
                        <label class="form-check-label" for="dhdrColPharmacist"><fmt:message key="dhdr.history.col.pharmacist"/></label>
                    </div>
                    <div class="form-check" data-column-scope="service">
                        <input class="form-check-input" type="checkbox" id="dhdrColPharmacyFax" data-column="pharmacyFax" checked/>
                        <label class="form-check-label" for="dhdrColPharmacyFax"><fmt:message key="dhdr.history.col.pharmacyFax"/></label>
                    </div>
                </div>
            </div>
            <button type="button" id="dhdrToggleDhdrSide" class="btn btn-outline-secondary btn-sm" aria-pressed="true" data-comparative-only hidden>
                <i class="fa-solid fa-eye-slash" aria-hidden="true"></i>
                <span><fmt:message key="dhdr.history.btn.hideDhdr"/></span>
            </button>
            <button type="button" id="dhdrPrint" class="btn btn-outline-primary btn-sm ms-auto">
                <i class="fa-solid fa-print" aria-hidden="true"></i>
                <fmt:message key="dhdr.history.btn.print"/>
            </button>
            <div class="w-100 d-flex flex-wrap align-items-center gap-1" id="dhdrFilterChips" aria-live="polite"></div>
            <div class="w-100 small text-body-secondary" id="dhdrShownCount" aria-live="polite"></div>
        </div>

        <div class="tab-content border border-top-0 bg-white">
            <div class="tab-pane fade show active" id="dhdrPaneDrugSummary" role="tabpanel" aria-labelledby="dhdrTabDrugSummary" tabindex="0">
                <div class="table-responsive dhdr-scroll">
                    <table class="table table-sm table-hover align-middle mb-0 dhdr-table" data-list="drug" data-layout="summary">
                        <caption class="visually-hidden"><fmt:message key="dhdr.history.tab.drugSummary"/></caption>
                        <%-- A placeholder header: dhdr-views.js renderHead() replaces it with the list's columns. --%>
                        <thead class="table-light"><tr><th scope="col"><span class="visually-hidden"><fmt:message key="dhdr.history.tab.drugSummary"/></span></th></tr></thead>
                        <tbody></tbody>
                    </table>
                </div>
            </div>
            <div class="tab-pane fade" id="dhdrPaneDrugComparative" role="tabpanel" aria-labelledby="dhdrTabDrugComparative" tabindex="0">
                <div class="row g-2 p-2">
                    <div class="col-12 col-xl-6">
                        <div class="card h-100 dhdr-emr-card">
                            <div class="card-header py-2 d-flex flex-wrap align-items-center gap-2">
                                <h3 class="h6 mb-0">
                                    <i class="fa-solid fa-file-prescription" aria-hidden="true"></i>
                                    <fmt:message key="dhdr.history.label.emrMedications"/>
                                    <span class="badge text-bg-secondary" data-count="emr">0</span>
                                </h3>
                                <div class="form-check form-switch ms-auto mb-0 small">
                                    <input class="form-check-input" type="checkbox" role="switch" id="dhdrEmrCurrentOnly"/>
                                    <label class="form-check-label" for="dhdrEmrCurrentOnly"><fmt:message key="dhdr.history.label.currentOnly"/></label>
                                </div>
                            </div>
                            <div class="table-responsive dhdr-scroll">
                                <table class="table table-sm table-hover align-middle mb-0 dhdr-table" data-list="emr">
                                    <caption class="visually-hidden"><fmt:message key="dhdr.history.label.emrMedications"/></caption>
                                    <%-- A placeholder header: dhdr-views.js renderHead() replaces it with the list's columns. --%>
                                    <thead class="table-light"><tr><th scope="col"><span class="visually-hidden"><fmt:message key="dhdr.history.label.emrMedications"/></span></th></tr></thead>
                                    <tbody></tbody>
                                </table>
                            </div>
                        </div>
                    </div>
                    <div class="col-12 col-xl-6" data-dhdr-side>
                        <div class="card h-100 dhdr-dhdr-card">
                            <div class="card-header py-2">
                                <h3 class="h6 mb-0">
                                    <i class="fa-solid fa-prescription-bottle-medical" aria-hidden="true"></i>
                                    <fmt:message key="dhdr.history.label.dhdrDispenses"/>
                                    <span class="badge text-bg-secondary" data-count="drug">0</span>
                                </h3>
                            </div>
                            <div class="table-responsive dhdr-scroll">
                                <table class="table table-sm table-hover align-middle mb-0 dhdr-table" data-list="drug" data-layout="comparative">
                                    <caption class="visually-hidden"><fmt:message key="dhdr.history.label.dhdrDispenses"/></caption>
                                    <%-- A placeholder header: dhdr-views.js renderHead() replaces it with the list's columns. --%>
                                    <thead class="table-light"><tr><th scope="col"><span class="visually-hidden"><fmt:message key="dhdr.history.label.dhdrDispenses"/></span></th></tr></thead>
                                    <tbody></tbody>
                                </table>
                            </div>
                        </div>
                    </div>
                </div>
            </div>
            <div class="tab-pane fade" id="dhdrPaneServiceSummary" role="tabpanel" aria-labelledby="dhdrTabServiceSummary" tabindex="0">
                <div class="table-responsive dhdr-scroll">
                    <table class="table table-sm table-hover align-middle mb-0 dhdr-table" data-list="service" data-layout="summary">
                        <caption class="visually-hidden"><fmt:message key="dhdr.history.tab.serviceSummary"/></caption>
                        <%-- A placeholder header: dhdr-views.js renderHead() replaces it with the list's columns. --%>
                        <thead class="table-light"><tr><th scope="col"><span class="visually-hidden"><fmt:message key="dhdr.history.tab.serviceSummary"/></span></th></tr></thead>
                        <tbody></tbody>
                    </table>
                </div>
            </div>
            <div class="tab-pane fade" id="dhdrPaneServiceComparative" role="tabpanel" aria-labelledby="dhdrTabServiceComparative" tabindex="0">
                <div class="row g-2 p-2">
                    <div class="col-12 col-xl-6">
                        <div class="card h-100 dhdr-emr-card">
                            <div class="card-header py-2 d-flex flex-wrap align-items-center gap-2">
                                <h3 class="h6 mb-0">
                                    <i class="fa-solid fa-file-prescription" aria-hidden="true"></i>
                                    <fmt:message key="dhdr.history.label.emrMedications"/>
                                    <span class="badge text-bg-secondary" data-count="emr">0</span>
                                </h3>
                                <div class="form-check form-switch ms-auto mb-0 small">
                                    <input class="form-check-input" type="checkbox" role="switch" id="dhdrEmrCurrentOnlyService"/>
                                    <label class="form-check-label" for="dhdrEmrCurrentOnlyService"><fmt:message key="dhdr.history.label.currentOnly"/></label>
                                </div>
                            </div>
                            <div class="table-responsive dhdr-scroll">
                                <table class="table table-sm table-hover align-middle mb-0 dhdr-table" data-list="emr">
                                    <caption class="visually-hidden"><fmt:message key="dhdr.history.label.emrMedications"/></caption>
                                    <%-- A placeholder header: dhdr-views.js renderHead() replaces it with the list's columns. --%>
                                    <thead class="table-light"><tr><th scope="col"><span class="visually-hidden"><fmt:message key="dhdr.history.label.emrMedications"/></span></th></tr></thead>
                                    <tbody></tbody>
                                </table>
                            </div>
                        </div>
                    </div>
                    <div class="col-12 col-xl-6" data-dhdr-side>
                        <div class="card h-100 dhdr-dhdr-card">
                            <div class="card-header py-2">
                                <h3 class="h6 mb-0">
                                    <i class="fa-solid fa-prescription-bottle-medical" aria-hidden="true"></i>
                                    <fmt:message key="dhdr.history.label.dhdrServices"/>
                                    <span class="badge text-bg-secondary" data-count="service">0</span>
                                </h3>
                            </div>
                            <div class="table-responsive dhdr-scroll">
                                <table class="table table-sm table-hover align-middle mb-0 dhdr-table" data-list="service" data-layout="comparative">
                                    <caption class="visually-hidden"><fmt:message key="dhdr.history.label.dhdrServices"/></caption>
                                    <%-- A placeholder header: dhdr-views.js renderHead() replaces it with the list's columns. --%>
                                    <thead class="table-light"><tr><th scope="col"><span class="visually-hidden"><fmt:message key="dhdr.history.label.dhdrServices"/></span></th></tr></thead>
                                    <tbody></tbody>
                                </table>
                            </div>
                        </div>
                    </div>
                </div>
            </div>
        </div>
    </section>

    <div id="dhdrAnnouncer" class="visually-hidden" role="status" aria-live="polite"></div>
</main>
</div>

<%-- Consent prompt (DHDR09.03, DHDR09.04; plan sections 6 and 11.3). The mandated message is set
     by the script from the labels, verbatim; the reason is optional and recorded with the choice.
     Static backdrop and no Escape: the step ends only through one of its own buttons. --%>
<div class="modal fade" id="dhdrConsentModal" tabindex="-1" data-bs-backdrop="static" data-bs-keyboard="false"
     aria-labelledby="dhdrConsentTitle" aria-describedby="dhdrConsentMessage" aria-hidden="true">
    <div class="modal-dialog modal-dialog-centered">
        <div class="modal-content">
            <div class="modal-header py-2">
                <h2 class="modal-title h5" id="dhdrConsentTitle">
                    <i class="fa-solid fa-lock" aria-hidden="true"></i>
                    <fmt:message key="dhdr.history.consent.title.prompt"/>
                </h2>
            </div>
            <div class="modal-body">
                <p id="dhdrConsentMessage" class="fw-semibold mb-2"></p>
                <p class="small mb-3"><fmt:message key="dhdr.history.consent.prompt.question"/></p>
                <div class="mb-2">
                    <label class="form-label small mb-1" for="dhdrConsentReason"><fmt:message key="dhdr.history.consent.label.reason"/></label>
                    <textarea id="dhdrConsentReason" class="form-control form-control-sm" rows="3" maxlength="512"
                              aria-describedby="dhdrConsentReasonHelp"></textarea>
                    <div id="dhdrConsentReasonHelp" class="form-text"><fmt:message key="dhdr.history.consent.label.reasonHelp"/></div>
                </div>
                <div id="dhdrConsentStatus" class="alert alert-info py-2 mb-2" role="status" hidden>
                    <span class="spinner-border spinner-border-sm me-2" aria-hidden="true"></span>
                    <span id="dhdrConsentStatusText"></span>
                </div>
                <div id="dhdrConsentNotice"></div>
                <div id="dhdrConsentActions"></div>
            </div>
            <div class="modal-footer py-2" id="dhdrConsentDecisions">
                <button type="button" class="btn btn-sm btn-primary" data-consent-decision="CONTINUE">
                    <i class="fa-solid fa-unlock" aria-hidden="true"></i>
                    <fmt:message key="dhdr.history.consent.btn.continue"/>
                </button>
                <button type="button" class="btn btn-sm btn-outline-danger" data-consent-decision="REFUSE">
                    <i class="fa-solid fa-ban" aria-hidden="true"></i>
                    <fmt:message key="dhdr.history.consent.btn.refuse"/>
                </button>
                <button type="button" class="btn btn-sm btn-outline-secondary" data-consent-decision="CANCEL">
                    <i class="fa-solid fa-xmark" aria-hidden="true"></i>
                    <fmt:message key="dhdr.history.consent.btn.cancel"/>
                </button>
            </div>
        </div>
    </div>
</div>

<%-- The PCOI viewlet window (plan section 6.4). The frame is created by the script for each load,
     sandboxed, and only from the launch address the server issued. The header says when the
     CARLOS session will end and how long the ONE ID connection lasts. --%>
<div class="modal fade" id="dhdrViewletModal" tabindex="-1" data-bs-backdrop="static" data-bs-keyboard="false"
     aria-labelledby="dhdrViewletTitle" aria-hidden="true">
    <div class="modal-dialog modal-xl modal-dialog-scrollable">
        <div class="modal-content">
            <div class="modal-header py-2">
                <h2 class="modal-title h5" id="dhdrViewletTitle">
                    <i class="fa-solid fa-user-shield" aria-hidden="true"></i>
                    <fmt:message key="dhdr.history.consent.title.viewlet"/>
                </h2>
            </div>
            <div id="dhdrViewletLimits" class="small px-3 py-2 border-bottom bg-body-tertiary">
                <div class="d-flex flex-wrap align-items-center gap-2">
                    <i class="fa-solid fa-clock" aria-hidden="true"></i>
                    <span id="dhdrViewletLimitsText"></span>
                    <button type="button" id="dhdrViewletStay" class="btn btn-sm btn-outline-primary py-0" hidden>
                        <i class="fa-solid fa-user-clock" aria-hidden="true"></i>
                        <fmt:message key="dhdr.history.consent.btn.staySignedIn"/>
                    </button>
                    <span class="ms-auto" id="dhdrViewletConnectionText"></span>
                </div>
            </div>
            <div class="modal-body p-0">
                <div id="dhdrViewletNotice" class="px-3 pt-2"></div>
                <%-- The script hides this with the hidden attribute, which Bootstrap's d-flex
                     (display: flex !important) would override; the flex layout is on the inner box. --%>
                <div id="dhdrViewletLoading" class="p-3" role="status">
                    <div class="d-flex align-items-center gap-2">
                        <span class="spinner-border spinner-border-sm" aria-hidden="true"></span>
                        <span id="dhdrViewletLoadingText"></span>
                    </div>
                </div>
                <div id="dhdrViewletFrameBox"></div>
            </div>
            <div class="modal-footer py-2">
                <button type="button" id="dhdrViewletReload" class="btn btn-sm btn-outline-secondary">
                    <i class="fa-solid fa-arrows-rotate" aria-hidden="true"></i>
                    <fmt:message key="dhdr.history.consent.btn.reload"/>
                </button>
                <button type="button" id="dhdrViewletClose" class="btn btn-sm btn-secondary">
                    <i class="fa-solid fa-xmark" aria-hidden="true"></i>
                    <fmt:message key="dhdr.history.consent.btn.close"/>
                </button>
            </div>
        </div>
    </div>
</div>

<%-- The refused and cancelled messages (DHDR09.05) close by themselves. --%>
<fmt:message key="dhdr.history.consent.btn.close" var="dhdrCloseLabel"/>
<div class="toast-container position-fixed bottom-0 end-0 p-3">
    <div id="dhdrConsentToast" class="toast" role="status" aria-live="polite" aria-atomic="true" data-bs-delay="8000">
        <div class="d-flex">
            <div class="toast-body">
                <i class="fa-solid fa-circle-info" aria-hidden="true"></i>
                <span id="dhdrConsentToastText"></span>
            </div>
            <button type="button" class="btn-close me-2 m-auto" data-bs-dismiss="toast"
                    aria-label="${carlos:forHtmlAttribute(dhdrCloseLabel)}"></button>
        </div>
    </div>
</div>
</body>
</html>
