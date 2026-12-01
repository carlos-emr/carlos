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

--%>
<%--
  ChartSpace page shell (#4349, PR1).

  Purpose: static frame for the ChartSpace chart view. Each box is loaded and rendered
           client-side by js/chartspace/*; box sizes are the --cs-* variables in chartspace.css.
  Request attribute: demographicNo (Integer), set by the gate action after its
           security check.
  Request attributes: csPatientName (full name, "Last, First") and csPatientAge (localized,
           optional), both set by the gate action. Only name and age are rendered, in the
           title and heading; no date of birth, sex, HIN or MRP. csLegacyChartUrl is the
           "Open legacy eChart" link for the same encounter (ChartViewRoute builds it).
           csLayoutJson, csLayoutLabelKey and csLayoutSource are the provider's resolved layout
           (ChartSpaceLayoutService), its name's bundle key and who chose it. csExpandOnHover
           (Boolean) is the provider's "Expand ChartSpace Boxes on Hover" preference.
  No CSRF bootstrap include: the page performs no POST (read-only JSON GET).
  @since 2026-10-09
--%>
<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="chartspace.chartSpace.title" var="csTitle"/>
<fmt:message key="chartspace.chartSpace.sectionTop" var="csSectionTop"/>
<fmt:message key="chartspace.chartSpace.sectionLeft" var="csSectionLeft"/>
<fmt:message key="chartspace.chartSpace.sectionRight" var="csSectionRight"/>
<fmt:message key="chartspace.chartSpace.sectionHidden" var="csSectionHidden"/>
<fmt:message key="chartspace.chartSpace.btnHidden" var="csBtnHidden"/>
<fmt:message key="chartspace.chartSpace.msgHiddenHasData" var="csMsgHiddenHasData"/>
<fmt:message key="chartspace.chartSpace.btnClose" var="csBtnClose"/>
<fmt:message key="chartspace.chartSpace.linkLegacyEchart" var="csLinkLegacyEchart"/>
<fmt:message key="chartspace.chartSpace.titleAllergies" var="csTitleAllergies"/>
<fmt:message key="chartspace.chartSpace.titleMedications" var="csTitleMedications"/>
<fmt:message key="chartspace.chartSpace.medLongTerm" var="csMedLongTerm"/>
<fmt:message key="chartspace.chartSpace.medExpiringSoon" var="csMedExpiringSoon"/>
<fmt:message key="chartspace.chartSpace.medExpired" var="csMedExpired"/>
<fmt:message key="chartspace.chartSpace.medDiscontinued" var="csMedDiscontinued"/>
<fmt:message key="chartspace.chartSpace.medExternal" var="csMedExternal"/>
<fmt:message key="chartspace.chartSpace.titlePreventions" var="csTitlePreventions"/>
<fmt:message key="chartspace.chartSpace.prevDue" var="csPrevDue"/>
<fmt:message key="chartspace.chartSpace.prevTimingReview" var="csPrevTimingReview"/>
<fmt:message key="chartspace.chartSpace.prevUpToDate" var="csPrevUpToDate"/>
<fmt:message key="chartspace.chartSpace.prevDeclined" var="csPrevDeclined"/>
<fmt:message key="chartspace.chartSpace.prevIneligible" var="csPrevIneligible"/>
<fmt:message key="chartspace.chartSpace.prevPending" var="csPrevPending"/>
<fmt:message key="chartspace.chartSpace.prevNotDocumented" var="csPrevNotDocumented"/>
<fmt:message key="chartspace.chartSpace.titleDocuments" var="csTitleDocuments"/>
<fmt:message key="chartspace.chartSpace.titleLabs" var="csTitleLabs"/>
<fmt:message key="chartspace.chartSpace.titleTicklers" var="csTitleTicklers"/>
<fmt:message key="chartspace.chartSpace.titleMeasurements" var="csTitleMeasurements"/>
<fmt:message key="chartspace.chartSpace.titleConsultations" var="csTitleConsultations"/>
<fmt:message key="chartspace.chartSpace.titleForms" var="csTitleForms"/>
<fmt:message key="chartspace.chartSpace.titleEForms" var="csTitleEForms"/>
<fmt:message key="chartspace.chartSpace.flagAbnormal" var="csFlagAbnormal"/>
<fmt:message key="chartspace.chartSpace.flagUrgent" var="csFlagUrgent"/>
<fmt:message key="chartspace.chartSpace.flagUnread" var="csFlagUnread"/>
<fmt:message key="chartspace.chartSpace.flagOverdue" var="csFlagOverdue"/>
<fmt:message key="chartspace.chartSpace.flagHighPriority" var="csFlagHighPriority"/>
<fmt:message key="chartspace.chartSpace.flagNoReport" var="csFlagNoReport"/>
<fmt:message key="chartspace.chartSpace.msgLoading" var="csMsgLoading"/>
<fmt:message key="chartspace.chartSpace.msgEmpty" var="csMsgEmpty"/>
<fmt:message key="chartspace.chartSpace.msgNoAccess" var="csMsgNoAccess"/>
<fmt:message key="chartspace.chartSpace.msgError" var="csMsgError"/>
<fmt:message key="chartspace.chartSpace.labelSeveritySevere" var="csSevSevere"/>
<fmt:message key="chartspace.chartSpace.labelSeverityModerate" var="csSevModerate"/>
<fmt:message key="chartspace.chartSpace.labelSeverityMild" var="csSevMild"/>
<fmt:message key="chartspace.chartSpace.labelSeverityNone" var="csSevNone"/>
<fmt:message key="chartspace.chartSpace.labelSeverityUnknown" var="csSevUnknown"/>
<%-- No <fmt:param>: JSTL returns these patterns verbatim (no MessageFormat), and
     chartspace.js substitutes {0} (block title) and {1} (record count) as text. --%>
<fmt:message key="chartspace.chartSpace.announceLoaded" var="csAnnounceLoaded"/>
<fmt:message key="chartspace.chartSpace.announceEmpty" var="csAnnounceEmpty"/>
<fmt:message key="chartspace.chartSpace.announceNoAccess" var="csAnnounceNoAccess"/>
<fmt:message key="chartspace.chartSpace.announceError" var="csAnnounceError"/>
<fmt:message key="chartspace.chartSpace.countOf" var="csCountOf"/>
<fmt:message key="chartspace.chartSpace.countTitle" var="csCountTitle"/>
<fmt:message key="chartspace.chartSpace.moreHover" var="csMoreHover"/>
<fmt:message key="chartspace.chartSpace.moreClick" var="csMoreClick"/>
<fmt:message key="chartspace.chartSpace.allShown" var="csAllShown"/>
<fmt:message key="chartspace.chartSpace.scrollAll" var="csScrollAll"/>
<fmt:message key="chartspace.chartSpace.showLess" var="csShowLess"/>
<fmt:message key="chartspace.chartSpace.notesPlaceholder" var="csNotesPlaceholder"/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title><carlos:encode value="${csPatientName}"/>${empty csPatientAge ? '' : ' &middot; '}<carlos:encode value="${csPatientAge}"/> &middot; <carlos:encode value="${csTitle}"/></title>
    <%@ include file="/WEB-INF/jspf/bootstrap-css.jspf" %>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/css/global.css">
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/css/chartspace.css">
</head>
<body class="cs-page">
<header class="cs-header">
    <h1 class="cs-title"><carlos:encode value="${csPatientName}"/>
        <span class="cs-patient-age">${empty csPatientAge ? '' : '<span aria-hidden="true">&middot;</span> '}<carlos:encode value="${csPatientAge}"/></span></h1>
    <button type="button" id="cs-hidden-toggle" class="btn btn-outline-secondary btn-sm"
            aria-expanded="false" aria-controls="cs-hidden-panel" data-has-data="false" disabled>
        <carlos:encode value="${csBtnHidden}"/> (0)
    </button>
    <fmt:message key="chartspace.layout.label" var="csLayoutLabel"/>
    <fmt:message key="${csLayoutLabelKey}" var="csLayoutName"/>
    <span id="cs-layout-name" class="cs-layout-name"><carlos:encode value="${csLayoutLabel}"/> <carlos:encode value="${csLayoutName}"/></span>
    <a id="cs-legacy-link" class="btn btn-outline-primary btn-sm ms-auto"
       href="<carlos:encode value="${csLegacyChartUrl}" context="htmlAttribute"/>"><carlos:encode value="${csLinkLegacyEchart}"/></a>
</header>

<div class="cs-layout" id="cs-layout" data-empty-left="false" data-empty-right="false">
    <aside class="cs-side cs-side-left">
        <section id="cs-left" class="cs-left" aria-labelledby="cs-left-title">
            <h2 id="cs-left-title" class="visually-hidden"><carlos:encode value="${csSectionLeft}"/></h2>
        </section>
    </aside>
    <main class="cs-main">
        <section id="cs-top" class="cs-top" aria-labelledby="cs-top-title">
            <h2 id="cs-top-title" class="visually-hidden"><carlos:encode value="${csSectionTop}"/></h2>
        </section>
        <%-- Notes are read-only in ChartSpace for now (#4349); until they are built, say where they are written. --%>
        <p class="cs-notes-placeholder"><carlos:encode value="${csNotesPlaceholder}"/></p>
    </main>
    <aside class="cs-side cs-side-right">
        <section id="cs-right" class="cs-right" aria-labelledby="cs-right-title">
            <h2 id="cs-right-title" class="visually-hidden"><carlos:encode value="${csSectionRight}"/></h2>
        </section>
    </aside>
</div>

<section id="cs-hidden-panel" class="cs-hidden-panel" role="region"
         aria-labelledby="cs-hidden-title" hidden>
    <div class="cs-hidden-head">
        <h2 id="cs-hidden-title" class="h6 mb-0" tabindex="-1"><carlos:encode value="${csSectionHidden}"/></h2>
        <button type="button" id="cs-hidden-close" class="btn btn-sm btn-outline-secondary">
            <carlos:encode value="${csBtnClose}"/>
        </button>
    </div>
    <div id="cs-hidden-body" class="cs-hidden-body"></div>
</section>

<%-- The single page-level status region: chartspace.js writes one short message
     per settled block. Kept outside the cards and the hidden panel so it is
     never hidden or moved. --%>
<div id="cs-announcer" class="visually-hidden" role="status" aria-live="polite"></div>

<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-layout.js"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-block-fetch.js"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-allergies.js"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-medications.js"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-preventions.js"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-rows.js"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace.js"></script>
<script>
    document.addEventListener('DOMContentLoaded', function () {
        window.ChartSpace.init({
            contextPath: '${carlos:forJavaScript(pageContext.request.contextPath)}',
            demographicNo: '${carlos:forJavaScript(demographicNo)}',
            // The provider's layout as JSON (ChartSpaceLayout), JavaScript-string encoded.
            layout: JSON.parse('${carlos:forJavaScript(csLayoutJson)}'),
            // Preferences > eChart: boxes with more rows than they show open on hover.
            expandOnHover: ${csExpandOnHover ? 'true' : 'false'},
            i18n: {
                btnHidden: '${carlos:forJavaScript(csBtnHidden)}',
                msgHiddenHasData: '${carlos:forJavaScript(csMsgHiddenHasData)}',
                msgLoading: '${carlos:forJavaScript(csMsgLoading)}',
                msgEmpty: '${carlos:forJavaScript(csMsgEmpty)}',
                msgNoAccess: '${carlos:forJavaScript(csMsgNoAccess)}',
                msgError: '${carlos:forJavaScript(csMsgError)}',
                announceLoaded: '${carlos:forJavaScript(csAnnounceLoaded)}',
                announceEmpty: '${carlos:forJavaScript(csAnnounceEmpty)}',
                announceNoAccess: '${carlos:forJavaScript(csAnnounceNoAccess)}',
                announceError: '${carlos:forJavaScript(csAnnounceError)}',
                countOf: '${carlos:forJavaScript(csCountOf)}',
                countTitle: '${carlos:forJavaScript(csCountTitle)}',
                moreHover: '${carlos:forJavaScript(csMoreHover)}',
                moreClick: '${carlos:forJavaScript(csMoreClick)}',
                allShown: '${carlos:forJavaScript(csAllShown)}',
                scrollAll: '${carlos:forJavaScript(csScrollAll)}',
                showLess: '${carlos:forJavaScript(csShowLess)}',
                titles: {
                    allergies: '${carlos:forJavaScript(csTitleAllergies)}',
                    medications: '${carlos:forJavaScript(csTitleMedications)}',
                    preventions: '${carlos:forJavaScript(csTitlePreventions)}',
                    documents: '${carlos:forJavaScript(csTitleDocuments)}',
                    labs: '${carlos:forJavaScript(csTitleLabs)}',
                    ticklers: '${carlos:forJavaScript(csTitleTicklers)}',
                    measurements: '${carlos:forJavaScript(csTitleMeasurements)}',
                    consultations: '${carlos:forJavaScript(csTitleConsultations)}',
                    forms: '${carlos:forJavaScript(csTitleForms)}',
                    eforms: '${carlos:forJavaScript(csTitleEForms)}'
                },
                flags: {
                    ABNORMAL: '${carlos:forJavaScript(csFlagAbnormal)}',
                    URGENT: '${carlos:forJavaScript(csFlagUrgent)}',
                    UNREAD: '${carlos:forJavaScript(csFlagUnread)}',
                    OVERDUE: '${carlos:forJavaScript(csFlagOverdue)}',
                    HIGH_PRIORITY: '${carlos:forJavaScript(csFlagHighPriority)}',
                    NO_REPORT: '${carlos:forJavaScript(csFlagNoReport)}'
                },
                prevention: {
                    DUE: '${carlos:forJavaScript(csPrevDue)}',
                    TIMING_REVIEW: '${carlos:forJavaScript(csPrevTimingReview)}',
                    UP_TO_DATE: '${carlos:forJavaScript(csPrevUpToDate)}',
                    DECLINED: '${carlos:forJavaScript(csPrevDeclined)}',
                    INELIGIBLE: '${carlos:forJavaScript(csPrevIneligible)}',
                    PENDING: '${carlos:forJavaScript(csPrevPending)}',
                    NOT_DOCUMENTED: '${carlos:forJavaScript(csPrevNotDocumented)}'
                },
                medication: {
                    longTerm: '${carlos:forJavaScript(csMedLongTerm)}',
                    expiringSoon: '${carlos:forJavaScript(csMedExpiringSoon)}',
                    expired: '${carlos:forJavaScript(csMedExpired)}',
                    discontinued: '${carlos:forJavaScript(csMedDiscontinued)}',
                    external: '${carlos:forJavaScript(csMedExternal)}'
                },
                severity: {
                    severe: '${carlos:forJavaScript(csSevSevere)}',
                    moderate: '${carlos:forJavaScript(csSevModerate)}',
                    mild: '${carlos:forJavaScript(csSevMild)}',
                    none: '${carlos:forJavaScript(csSevNone)}',
                    unknown: '${carlos:forJavaScript(csSevUnknown)}'
                }
            }
        });
    });
</script>
</body>
</html>
