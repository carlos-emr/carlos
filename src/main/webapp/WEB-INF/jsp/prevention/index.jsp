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
    Page    : prevention/index
    Purpose : Displays the immunization and screening prevention record for a patient.
              Provides a navigable list of prevention types (immunizations and screenings),
              shows existing prevention records, and allows entry of new immunizations via
              a brand autocomplete selector and lot-number lookup.

    Features:
      - Vaccine brand autocomplete (loaded from eform images or bundled catalogue)
      - Keyboard-navigable brand selector populating brand, dose, route, DIN, and manufacturer
      - Lot-number autocomplete via CVC query endpoint
      - Bootstrap 5 alert-based dismissible SSO / ISPA / non-ISPA warnings
      - Decision-support colour-coded recommendations via Drools
      - DHIR (Digital Health Immunization Repository) submission status

    Parameters:
      @param demographic_no  String  patient demographic number (required)

    @since 2005-10-26
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="source" tagdir="/WEB-INF/tags" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="oscarprevention.index.oscarpreventiontitre"/></title>
    <carlos:stylesheet href="/share/css/OscarStandardLayout.css"/>
    <carlos:stylesheet href="/css/autocomplete.css"/>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css" media="all"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/css/prevention/index.css"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
    <carlos:script src="/share/javascript/popupmenu.js" defer="defer"/>
    <carlos:script src="/share/javascript/menutility.js" defer="defer"/>
    <script src="${pageContext.request.contextPath}/csrfguard"></script>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/share/javascript/carlos-tooltip.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/prevention/index.js" defer="defer"/>
</head>
<body class="BodyStyle">
<div data-start="prevention.index" data-settings="${carlos:forJsonAttribute(page.clientSettings)}">
    <div><source:cdsSourceFields demographicNo="${page.demographicNo}" category="Immunizations"/></div>
    <carlos:messages value="${page.errorMessages}" cssClass="alert alert-danger"/>
    <carlos:messages value="${page.infoMessages}" cssClass="alert alert-success"/>

    <table class="MainTable" id="scrollNumber1" role="presentation">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRowLeftColumnx">
                <h3><i class="fa-solid fa-syringe" aria-hidden="true"></i><fmt:message key="oscarprevention.index.oscarpreventiontitre"/></h3>
            </td>
            <td class="MainTableTopRowRightColumnx">
                <table class="TopStatusBarx" role="presentation">
                    <tr>
                        <td><h4><carlos:encode value="${page.nameAge}"/></h4></td>
                        <td></td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td class="MainTableLeftColumnX prevention-sidebar-col">
                <div class="leftBox">
                    <h3>&nbsp;Preventions</h3>
                    <div class="prevention-sidebar-panel">
                        <span>Screenings</span>
                        <ul>
                            <c:forEach items="${page.screenings}" var="item">
                                <li class="py-0">
                                    <a href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(item.url)}"
                                       data-on-click="prevention.openPopup"
                                       data-width="900" data-height="600"
                                       data-window-name="${carlos:forHtmlAttribute(item.windowName)}"
                                       title="${carlos:forHtmlAttribute(item.desc)}"><carlos:encode value="${item.label}"/></a>
                                </li>
                            </c:forEach>
                        </ul>
                        <span>Immunizations</span>
                        <ul>
                            <c:forEach items="${page.immunizations}" var="item">
                                <li class="py-0">
                                    <a href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(item.url)}"
                                       data-on-click="prevention.openPopup"
                                       data-width="900" data-height="600"
                                       data-window-name="${carlos:forHtmlAttribute(item.windowName)}"
                                       title="${carlos:forHtmlAttribute(item.desc)}"><carlos:encode value="${item.label}"/><c:if test="${item.ispa}">*</c:if></a>
                                </li>
                            </c:forEach>
                        </ul>
                        <span>Other</span>
                        <ul>
                            <c:forEach items="${page.others}" var="item">
                                <li class="py-0">
                                    <a href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(item.url)}"
                                       data-on-click="prevention.openPopup"
                                       data-width="900" data-height="600"
                                       data-window-name="${carlos:forHtmlAttribute(item.windowName)}"
                                       title="${carlos:forHtmlAttribute(item.desc)}"><carlos:encode value="${item.label}"/></a>
                                </li>
                            </c:forEach>
                        </ul>
                    </div>
                </div>
                <c:if test="${page.showOldImmunizations}">
                    <a href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.oldImmunizationsUrl)}"
                       data-on-click="prevention.openPopup"
                       data-width="960" data-height="700"
                       data-window-name="oldImms">Old <fmt:message key="global.immunizations"/></a>
                    <br/>
                </c:if>
            </td>

            <td class="MainTableRightColumn valign-top">
                <%-- Sent only by submitPrint(); see index.js for why submit is refused. --%>
                <form name="printFrm" method="post" data-on-submit="prevention.preventSubmit"
                      action="${pageContext.request.contextPath}/prevention/printPrevention">
                    <input type="hidden" name="immunizationOnly" value="false"/>

                    <c:if test="${page.printError}">
                        <c:choose>
                            <c:when test="${page.printUnreadable}">
                                <div class="alert alert-danger" role="alert" id="preventionPrintUnreadable"><fmt:message key="prevention.unreadable.print"/></div>
                            </c:when>
                            <c:otherwise>
                                <div class="alert alert-danger" role="alert">An error occurred while trying to print</div>
                            </c:otherwise>
                        </c:choose>
                    </c:if>

                    <c:if test="${page.showSsoWarning}">
                        <div class="alert alert-warning d-flex align-items-center" id="ssoWarning" role="alert">
                            <span class="me-2"><fmt:message key="oscarprevention.addpreventiondata.dhirWarning"/></span>
                            <button type="button" class="btn-close ms-auto" aria-label="Dismiss"
                                    data-on-click="prevention.dismissWarning"
                                    data-preference-key="prevention_sso_warning"
                                    data-target="ssoWarning"></button>
                        </div>
                    </c:if>

                    <c:if test="${page.showIspaWarning}">
                        <div class="alert alert-warning d-flex align-items-center" id="ispaWarning" role="alert">
                            <span class="me-2">Warning: This patient has not consented to send ISPA vaccines to DHIR</span>
                            <button type="button" class="btn-close ms-auto" aria-label="Dismiss"
                                    data-on-click="prevention.dismissWarning"
                                    data-preference-key="prevention_ispa_warning"
                                    data-target="ispaWarning"></button>
                        </div>
                    </c:if>

                    <c:if test="${page.showNonIspaWarning}">
                        <div class="alert alert-warning d-flex align-items-center" id="nonIspaWarning" role="alert">
                            <span class="me-2">Warning: This patient has not consented to send non-ISPA vaccines to DHIR</span>
                            <button type="button" class="btn-close ms-auto" aria-label="Dismiss"
                                    data-on-click="prevention.dismissWarning"
                                    data-preference-key="prevention_non_ispa_warning"
                                    data-target="nonIspaWarning"></button>
                        </div>
                    </c:if>

                    <a href="https://www.phac-aspc.gc.ca/im/is-cv/index-eng.php"
                       data-on-click="prevention.openExternal" rel="noopener">Immunization Schedules - Public Health Agency of Canada</a>

                    <c:if test="${page.hasRecommendations}">
                        <div class="recommendations">
                            <span class="prevention-recommendations-title">Prevention Recommendations</span>
                            <div class="mt-1">
                                <c:if test="${not empty page.warnings}">
                                    <div class="alert alert-danger py-1 mb-1" role="alert">
                                        <c:forEach items="${page.warnings}" var="warn">
                                            <carlos:encode value="${warn}"/><br/>
                                        </c:forEach>
                                    </div>
                                </c:if>
                                <c:if test="${not empty page.reminders}">
                                    <div class="alert alert-info py-1 mb-1" role="alert">
                                        <c:forEach items="${page.reminders}" var="reminder">
                                            <carlos:encode value="${reminder}"/><br/>
                                        </c:forEach>
                                    </div>
                                </c:if>
                                <c:if test="${page.dsProblems}">
                                    <div class="alert alert-danger py-1 mb-1" role="alert">Decision Support Had Errors Running.</div>
                                </c:if>
                            </div>
                        </div>
                    </c:if>

                    <c:choose>
                        <c:when test="${page.useCvcLookup}">
                            <%-- No name: the box is inside the print form and must not be posted with it. --%>
                            <label for="lotNumberToAdd2" class="visually-hidden">Add a vaccine by brand, generic or lot number</label>
                            <input type="text" id="lotNumberToAdd2" class="form-control form-control-sm prevention-search-input"
                                   placeholder="Add by Brand/Generic/Lot#" autocomplete="off"/>
                            <div id="lotNumberToAdd2_choices" class="autocomplete"></div>
                        </c:when>
                        <c:otherwise>
                            <label for="immunization" class="visually-hidden">Pick a vaccine by brand or generic name</label>
                            <input type="text" id="immunization" class="form-control form-control-sm prevention-search-input"
                                   placeholder="Pick vaccine brand/generic" autocomplete="off"/>
                            <div id="immunization_choices" class="autocomplete"></div>
                        </c:otherwise>
                    </c:choose>

                    <table class="legend" role="presentation">
                        <tr>
                            <td><b>Legend: </b></td>
                            <c:forEach items="${page.legend}" var="entry">
                                <td>
                                    <table class="colour_codes" role="presentation">
                                        <tr><td class="${carlos:forHtmlAttribute(entry.colorClass)}">${carlos:forHtmlContent(entry.symbol)}<c:if test="${empty entry.symbol}"> </c:if></td></tr>
                                    </table>
                                </td>
                                <td class="align-center no-wrap"><carlos:encode value="${entry.label}"/></td>
                            </c:forEach>
                        </tr>
                    </table>

                    <div>
                        <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(page.demographicNo)}"/>
                        <%-- The print form posts the patient and the ticked type names only. --%>
                        <input type="hidden" id="demographicNo" name="demographicNo" value="${carlos:forHtmlAttribute(page.demographicNo)}"/>

                        <c:choose>
                            <c:when test="${page.preventionsUnreadable}">
                                <div class="alert alert-danger" role="alert" id="preventionsUnreadable"><fmt:message key="prevention.unreadable.message"/></div>
                            </c:when>
                            <c:when test="${not page.classicView}">
                                <c:forEach items="${page.sections}" var="section">
                                    <div class="preventionSection">
                                        <c:if test="${section.catalogueUncertain}">
                                            <div class="alert alert-warning"><fmt:message key="prevention.cvc.catalogueUncertain"/></div>
                                        </c:if>
                                        <c:choose>
                                            <c:when test="${section.hasRecords}">
                                                <div class="prevention-print-check-wrap">
                                                    <input class="prevention-initially-hidden" type="checkbox" name="printHP"
                                                           value="${carlos:forHtmlAttribute(section.prevName)}" checked="checked"/>
                                                </div>
                                            </c:when>
                                            <c:otherwise>
                                                <div class="prevention-print-space-wrap">
                                                    <span class="prevention-initially-hidden" name="printSp">&nbsp;</span>
                                                </div>
                                            </c:otherwise>
                                        </c:choose>
                                        <div class="headPrevention">
                                            <p>
                                                <c:if test="${section.offered}">
                                                    <a href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(section.addUrl)}"
                                                       data-on-click="prevention.openPopup"
                                                       data-width="900" data-height="600"
                                                       data-window-name="${carlos:forHtmlAttribute(section.windowName)}">
                                                </c:if>
                                                <span title="${carlos:forHtmlAttribute(section.desc)}" class="prevention-section-name"><carlos:encode value="${section.displayName}"/><c:if test="${section.ispa}">*</c:if></span>
                                                <c:if test="${section.offered}"></a></c:if>
                                                <br/>
                                            </p>
                                        </div>
                                        <c:forEach items="${section.records}" var="record">
                                            <div class="preventionProcedure"
                                                 data-carlos-tooltip-header="${carlos:forHtmlAttribute(record.tooltipHeader)}"
                                                 data-carlos-tooltip-body="${carlos:forHtmlAttribute(record.tooltipBody)}">
                                                <button type="button" class="plain-button prevention-procedure-trigger"
                                                        data-on-click="prevention.openPopup"
                                                        data-width="900" data-height="600"
                                                        data-window-name="addPreventionData"
                                                        data-url="${pageContext.request.contextPath}${carlos:forHtmlAttribute(record.editUrl)}">
                                                    <p class="${carlos:forHtmlAttribute(record.statusClass)}">
                                                        <c:if test="${record.showOtherVaccineName}"><fmt:message key="oscarprevention.addpreventiondata.name"/> <carlos:encode value="${record.vaccineName}"/><br/></c:if>
                                                        Age: <carlos:encode value="${record.age}"/> <c:if test="${record.abnormalResult}">result:<carlos:encode value="${record.result}"/></c:if>
                                                        <br/>
                                                        Date: <carlos:encode value="${record.date}"/>
                                                        <c:choose>
                                                            <c:when test="${record.showComments}">
                                                                <span class="comments d-block"><span><carlos:encode value="${record.comments}"/></span></span>
                                                            </c:when>
                                                            <c:when test="${record.hasCommentsFootnote}">
                                                                <span class="footnote">1</span>
                                                            </c:when>
                                                        </c:choose>
                                                        <c:choose>
                                                            <c:when test="${not empty record.dhirStatus}">
                                                                <span class="footnote prevention-dhir-status"><carlos:encode value="${record.dhirStatus}"/></span>
                                                            </c:when>
                                                            <c:when test="${record.showNotSubmitted}">
                                                                <span class="footnote prevention-dhir-not-submitted">Not Submitted</span>
                                                            </c:when>
                                                        </c:choose>
                                                    </p>
                                                </button>
                                            </div>
                                        </c:forEach>
                                    </div>
                                </c:forEach>

                                <a href="#otherElements" class="prevention-toggle-link"
                                   data-on-click="prevention.toggleElement"
                                   data-target="otherElements">show/hide all other Preventions</a>
                                <div class="prevention-initially-hidden" id="otherElements">
                                    <c:forEach items="${page.hiddenSections}" var="section">
                                        <div class="preventionSection">
                                            <c:if test="${section.catalogueUncertain}">
                                                <div class="alert alert-warning"><fmt:message key="prevention.cvc.catalogueUncertain"/></div>
                                            </c:if>
                                            <c:choose>
                                                <c:when test="${section.hasRecords}">
                                                    <div class="prevention-print-check-wrap">
                                                        <input class="prevention-initially-hidden" type="checkbox" name="printHP"
                                                               value="${carlos:forHtmlAttribute(section.prevName)}" checked="checked"/>
                                                    </div>
                                                </c:when>
                                                <c:otherwise>
                                                    <div class="prevention-print-space-wrap">
                                                        <span class="prevention-initially-hidden" name="printSp">&nbsp;</span>
                                                    </div>
                                                </c:otherwise>
                                            </c:choose>
                                            <div class="headPrevention">
                                                <p>
                                                    <c:if test="${section.offered}">
                                                        <a href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(section.addUrl)}"
                                                           data-on-click="prevention.openPopup"
                                                           data-width="900" data-height="600"
                                                           data-window-name="${carlos:forHtmlAttribute(section.windowName)}">
                                                    </c:if>
                                                    <span title="${carlos:forHtmlAttribute(section.desc)}" class="prevention-section-name"><carlos:encode value="${section.displayName}"/><c:if test="${section.ispa}">*</c:if></span>
                                                    <c:if test="${section.offered}"></a></c:if>
                                                    <br/>
                                                </p>
                                            </div>
                                            <c:forEach items="${section.records}" var="record">
                                                <div class="preventionProcedure"
                                                     data-carlos-tooltip-header="${carlos:forHtmlAttribute(record.tooltipHeader)}"
                                                     data-carlos-tooltip-body="${carlos:forHtmlAttribute(record.tooltipBody)}">
                                                    <button type="button" class="plain-button prevention-procedure-trigger"
                                                            data-on-click="prevention.openPopup"
                                                            data-width="900" data-height="600"
                                                            data-window-name="addPreventionData"
                                                            data-url="${pageContext.request.contextPath}${carlos:forHtmlAttribute(record.editUrl)}">
                                                        <p class="${carlos:forHtmlAttribute(record.statusClass)}">
                                                            <c:if test="${record.showOtherVaccineName}"><fmt:message key="oscarprevention.addpreventiondata.name"/> <carlos:encode value="${record.vaccineName}"/><br/></c:if>
                                                            Age: <carlos:encode value="${record.age}"/> <br/>
                                                            Date: <carlos:encode value="${record.date}"/>
                                                            <c:choose>
                                                                <c:when test="${record.showComments}">
                                                                    <span class="comments d-block"><span><carlos:encode value="${record.comments}"/></span></span>
                                                                </c:when>
                                                                <c:when test="${record.hasCommentsFootnote}">
                                                                    <span class="footnote">1</span>
                                                                </c:when>
                                                            </c:choose>
                                                            <c:choose>
                                                                <c:when test="${not empty record.dhirStatus}">
                                                                    <span class="footnote prevention-dhir-status"><carlos:encode value="${record.dhirStatus}"/></span>
                                                                </c:when>
                                                                <c:when test="${record.showNotSubmitted}">
                                                                    <span class="footnote prevention-dhir-not-submitted">Not Submitted</span>
                                                                </c:when>
                                                            </c:choose>
                                                        </p>
                                                    </button>
                                                </div>
                                            </c:forEach>
                                        </div>
                                    </c:forEach>
                                </div>
                            </c:when>
                            <c:otherwise>
                                <c:forEach items="${page.classicSets}" var="set">
                                    <div class="immSet">
                                        <h2 class="prevention-set-heading">
                                            <c:choose>
                                                <c:when test="${set.catalogueReview}"><fmt:message key="prevention.cvc.reviewHeading"/></c:when>
                                                <c:otherwise><carlos:encode value="${set.title}"/></c:otherwise>
                                            </c:choose>
                                            <span><carlos:encode value="${set.effective}"/></span>
                                        </h2>
                                        <a href="#${carlos:forHtmlAttribute(set.domId)}" class="prevention-toggle-link"
                                           data-on-click="prevention.toggleElement"
                                           data-target="${carlos:forHtmlAttribute(set.domId)}">show/hide</a>
                                        <div class="preventionSet ${set.hidden ? 'prevention-initially-hidden' : ''}" id="${carlos:forHtmlAttribute(set.domId)}">
                                            <c:forEach items="${set.sections}" var="section">
                                                <div class="preventionSection">
                                                    <c:if test="${section.catalogueUncertain}">
                                                        <div class="alert alert-warning"><fmt:message key="prevention.cvc.catalogueUncertain"/></div>
                                                    </c:if>
                                                    <c:if test="${section.hasRecords}">
                                                        <div class="prevention-classic-print-check-wrap">
                                                            <input class="prevention-initially-hidden" type="checkbox"
                                                                   data-on-change="prevention.syncPrintSelection"
                                                                   name="printHP"
                                                                   value="${carlos:forHtmlAttribute(section.prevName)}" checked="checked"/>
                                                        </div>
                                                    </c:if>
                                                    <div class="headPrevention">
                                                        <p>
                                                            <c:if test="${section.offered}">
                                                                <a href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(section.addUrl)}"
                                                                   data-on-click="prevention.openPopup"
                                                                   data-width="900" data-height="600"
                                                                   data-window-name="${carlos:forHtmlAttribute(section.windowName)}">
                                                            </c:if>
                                                            <span title="${carlos:forHtmlAttribute(section.desc)}" class="prevention-section-name"><carlos:encode value="${section.displayName}"/></span>
                                                            <c:if test="${section.offered}"></a></c:if>
                                                            <br/>
                                                        </p>
                                                    </div>
                                                    <c:forEach items="${section.records}" var="record">
                                                        <div class="preventionProcedure">
                                                            <button type="button" class="plain-button prevention-procedure-trigger"
                                                                    data-on-click="prevention.openPopup"
                                                                    data-width="900" data-height="600"
                                                                    data-window-name="addPreventionData"
                                                                    data-url="${pageContext.request.contextPath}${carlos:forHtmlAttribute(record.editUrl)}">
                                                                <p class="${carlos:forHtmlAttribute(record.statusClass)}">
                                                                    <c:if test="${record.showOtherVaccineName}"><fmt:message key="oscarprevention.addpreventiondata.name"/> <carlos:encode value="${record.vaccineName}"/><br/></c:if>
                                                                    Age: <carlos:encode value="${record.age}"/> <br/>
                                                                    Date: <carlos:encode value="${record.date}"/>
                                                                </p>
                                                            </button>
                                                        </div>
                                                    </c:forEach>
                                                </div>
                                            </c:forEach>
                                        </div>
                                    </div>
                                </c:forEach>
                            </c:otherwise>
                        </c:choose>
                    </div>

                    <table class="legend" role="presentation">
                        <tr>
                            <td><b>Legend: </b></td>
                            <c:forEach items="${page.legend}" var="entry">
                                <td>
                                    <table class="colour_codes" role="presentation">
                                        <tr><td class="${carlos:forHtmlAttribute(entry.colorClass)}">${carlos:forHtmlContent(entry.symbol)}<c:if test="${empty entry.symbol}"> </c:if></td></tr>
                                    </table>
                                </td>
                                <td class="align-center no-wrap"><carlos:encode value="${entry.label}"/></td>
                            </c:forEach>
                        </tr>
                    </table>
                </form>
            </td>
        </tr>
        <tr>
            <td class="MainTableBottomRowLeftColumnX">
                <span id="print_buttons">
                    <input type="button" class="noPrint btn btn-secondary" name="printButton"
                           data-on-click="prevention.enableOrPrint" value="Enable Print"/>
                </span>
            </td>
            <td>&nbsp;</td>
        </tr>
    </table>
</div>
</body>
</html>
