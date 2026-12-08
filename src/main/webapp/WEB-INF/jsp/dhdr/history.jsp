<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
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

    Ontario DHDR: one patient's drug and pharmacy service history (issue #3983)

    Purpose:
    The page ViewDhdrHistory2Action forwards to. It shows the CARLOS side of the patient's
    identity, the search period controls, the mandated disclaimer, and the regions the page's
    scripts fill from a search: notices, the DHDR side of the identity, and the five views
    (drug summary and comparative, pharmacy service summary and comparative, and the in-place
    detail of any event). See docs/plans/dhdr-integration-3983-plan.md, section 11.3.

    Model (request attribute "model", a DhdrHistoryViewModel): everything shown before the first
    search. Nothing here comes from DHDR; the search's JSON reply carries that, and the scripts
    write it into the page with textContent only.

    Security:
    - The action has already checked _rx read for this patient and set this page's own
      Content-Security-Policy, whose nonce it published as the cspNonce request attribute.
      Scripts are external files from CARLOS itself; the only inline block is the CSRF bootstrap
      in csrf-token.jspf, which carries that nonce.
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
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<c:set var="flatpickrLanguage" value="${model.locale.language == 'es' || model.locale.language == 'fr' || model.locale.language == 'pl' || model.locale.language == 'pt' ? model.locale.language : 'en'}"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(model.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <title><carlos:encode value="${model.serviceLabel}"/> - <carlos:encode value="${model.patientName}"/></title>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(ctx)}/library/flatpickr/flatpickr.min.css"/>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(ctx)}/share/css/dhdr.css"/>
    <script defer src="${carlos:forHtmlAttribute(ctx)}/library/flatpickr/flatpickr.min.js"></script>
    <c:if test="${flatpickrLanguage != 'en'}">
        <script defer src="${carlos:forHtmlAttribute(ctx)}/library/flatpickr/l10n/${carlos:forUriComponent(flatpickrLanguage)}.js"></script>
    </c:if>
    <script defer src="${carlos:forHtmlAttribute(ctx)}/share/javascript/dhdr/dhdr-reconnect.js"></script>
    <script defer src="${carlos:forHtmlAttribute(ctx)}/share/javascript/dhdr/dhdr-views.js"></script>
    <script defer src="${carlos:forHtmlAttribute(ctx)}/share/javascript/dhdr/dhdr-history.js"></script>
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
                                (<fmt:message key="dhdr.history.label.age"><fmt:param value="${model.identity.emrAge}"/></fmt:message>)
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
                    <fmt:message key="dhdr.history.label.periodHelp">
                        <fmt:param value="${model.maxDaysBack}"/>
                        <fmt:param value="${model.earliestDate}"/>
                    </fmt:message>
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
                        <thead class="table-light"></thead>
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
                                    <thead class="table-light"></thead>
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
                                    <thead class="table-light"></thead>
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
                        <thead class="table-light"></thead>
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
                                    <thead class="table-light"></thead>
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
                                    <thead class="table-light"></thead>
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
</body>
</html>
