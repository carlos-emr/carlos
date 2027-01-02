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
    HL7 lab results display and acknowledgement view for CARLOS EMR.
    All request parsing, authorization checks, HL7 handler inspection, tickler lookups,
    macro parsing, and client settings are prepared by LabDisplayViewModelAssembler.
    Styles live in /css/lab/labDisplay.css and behavior lives in /js/lab/labDisplay.js.

    @since 2007-07-13
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setLocale value="${page.locale}"/>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<c:choose>
    <c:when test="${page.unreadable}">
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(page.languageTag)}">
<head>
    <meta charset="UTF-8">
    <title><fmt:message key="oscarMDS.segmentDisplay.msgUnreadable"/></title>
</head>
<body>
<c:if test="${page.printError}">
    <div class="alert alert-danger DoNotPrint" role="alert">The lab could not be printed due to an error. Please see the server logs for more detail.</div>
</c:if>
<p role="alert" data-testid="lab-unreadable"><fmt:message key="oscarMDS.segmentDisplay.msgUnreadable"/></p>
</body>
</html>
    </c:when>
    <c:otherwise>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(page.languageTag)}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/"/>
    <title><carlos:encode value="${page.title}"/></title>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/css/lab/labDisplay.css"/>
</head>
<body>
<div id="lab-display-root" data-start="lab.display" data-settings="${carlos:forJsonAttribute(page.clientSettings)}">
<c:if test="${page.printError}">
    <div class="alert alert-danger DoNotPrint" role="alert">The lab could not be printed due to an error. Please see the server logs for more detail.</div>
</c:if>
<c:if test="${not page.versionChainReliable}">
    <div class="alert alert-warning" role="alert" data-carlos-hl7-chain-warning="unavailable"><fmt:message key="cml.versionChain.unavailable"/></div>
</c:if>

<c:forEach items="${page.reports}" var="report">
<div id="lab_${carlos:forHtmlAttribute(report.segmentId)}">
    <form name="labLabelForm_${carlos:forHtmlAttribute(report.segmentId)}" method="post"
          action="${pageContext.request.contextPath}/lab/CA/ALL/createLabLabel">
        <input type="hidden" id="labellabNum_${carlos:forHtmlAttribute(report.segmentId)}" name="lab_no"
               value="${carlos:forHtmlAttribute(report.labNo)}">
        <input type="hidden" id="label_${carlos:forHtmlAttribute(report.segmentId)}" name="label"
               value="${carlos:forHtmlAttribute(report.label)}">
    </form>

    <c:if test="${report.offerFiling}">
    <fmt:message key="lab.filing.error" var="filingErrorMsg"/>
    <fmt:message key="lab.filing.select" var="filingSelectMsg"/>
    <dialog id="labFiling_${carlos:forHtmlAttribute(report.segmentId)}"
            data-lab-filing="${carlos:forHtmlAttribute(report.segmentId)}"
            data-reviewer-provider="${carlos:forHtmlAttribute(report.reviewerProviderNo)}"
            data-endpoint="${carlos:forHtmlAttribute(report.filingEndpoint)}"
            data-error-message="${carlos:forHtmlAttribute(filingErrorMsg)}"
            data-select-message="${carlos:forHtmlAttribute(filingSelectMsg)}">
        <form method="post" action="${carlos:forHtmlAttribute(report.filingEndpoint)}">
            <h2><fmt:message key="lab.filing.title"/></h2>
            <label data-filing-comment><fmt:message key="oscarMDS.segmentDisplay.btnComment"/>
                <textarea name="comment" maxlength="2000" class="form-control"></textarea>
            </label>
            <details>
                <summary><fmt:message key="lab.filing.fileFor"/></summary>
                <p><fmt:message key="lab.filing.olderVersions"/></p>
                <c:forEach items="${report.filingCandidates}" var="candidate">
                <label class="d-block">
                    <input type="checkbox" name="providerNo"
                           value="${carlos:forHtmlAttribute(candidate.providerNo)}" ${candidate.allowed ? '' : 'disabled'}>
                    <carlos:encode value="${candidate.providerName}"/>
                    <c:if test="${not candidate.allowed}"> (<fmt:message key="lab.filing.optedOut"/>)</c:if>
                </label>
                </c:forEach>
            </details>
            <p data-filing-error role="alert" class="text-danger"></p>
            <button type="submit" class="btn btn-primary"><fmt:message key="global.btnSubmit"/></button>
            <button type="button" data-filing-cancel class="btn btn-secondary"><fmt:message key="global.btnCancel"/></button>
        </form>
    </dialog>
    </c:if>

    <fieldset ${page.versionChainReliable ? '' : 'disabled'}>
    <form name="acknowledgeForm_${carlos:forHtmlAttribute(report.segmentId)}"
          id="acknowledgeForm_${carlos:forHtmlAttribute(report.segmentId)}"
          method="post"
          action="${pageContext.request.contextPath}/lab/CA/ALL/PrintPDF"
          data-on-submit="lab.prevent-submit">
        <input type="hidden" name="CSRF-TOKEN" value="">

        <table class="lab-layout-full" role="presentation">
            <tr>
                <td class="valign-top">
                    <table class="MainTableTopRowRightColumn lab-layout-full" role="presentation">
                        <tr>
                            <td>
                                <input type="hidden" name="segmentID" value="${carlos:forHtmlAttribute(report.segmentId)}">
                                <input type="hidden" name="multiID" value="${carlos:forHtmlAttribute(report.multiLabId)}">
                                <input type="hidden" name="providerNo" id="providerNo_${carlos:forHtmlAttribute(report.segmentId)}"
                                       value="${carlos:forHtmlAttribute(report.providerNo)}">
                                <input type="hidden" name="status" value="${carlos:forHtmlAttribute(report.labStatus)}"
                                       id="labStatus_${carlos:forHtmlAttribute(report.segmentId)}">
                                <input type="hidden" name="comment" value="">
                                <input type="hidden" name="labType" value="HL7">

                                <div class="d-flex align-items-center input-group-sm">
                                    <c:if test="${report.showMacros}">
                                    <div class="dropdown macro-dropdown">
                                        <button class="btn btn-outline-primary btn-sm dropdown-toggle" type="button"
                                                id="dropdownMenuButton_${carlos:forHtmlAttribute(report.segmentId)}"
                                                data-bs-toggle="dropdown" aria-expanded="false">Macros</button>
                                        <ul class="dropdown-menu" aria-labelledby="dropdownMenuButton_${carlos:forHtmlAttribute(report.segmentId)}">
                                            <c:forEach items="${report.macros}" var="macro">
                                            <li>
                                                <button type="button" class="dropdown-item"
                                                        data-on-click="lab.run-macro"
                                                        data-macro-name="${carlos:forHtmlAttribute(macro.name)}"
                                                        data-form-id="acknowledgeForm_${carlos:forHtmlAttribute(report.segmentId)}"
                                                        data-segment-id="${carlos:forHtmlAttribute(report.segmentId)}"
                                                        data-close-on-success="${macro.closeOnSuccess ? 'true' : 'false'}"><carlos:encode value="${macro.name}"/></button>
                                            </li>
                                            </c:forEach>
                                        </ul>
                                    </div>
                                    </c:if>

                                    <c:if test="${not report.ackFlag and page.versionChainReliable}">
                                    <fmt:message key="oscarMDS.segmentDisplay.btnAcknowledge" var="btnAckLabel"/>
                                    <input type="button" class="btn btn-sm btn-outline-primary"
                                           value="${carlos:forHtmlAttribute(btnAckLabel)}"
                                           data-on-click="lab.acknowledge"
                                           data-segment-id="${carlos:forHtmlAttribute(report.segmentId)}"
                                           data-ack-mode="${carlos:forHtmlAttribute(report.ackMode)}">
                                    </c:if>

                                    <c:if test="${report.offerFiling}">
                                    <button type="button" class="btn btn-sm btn-outline-secondary"
                                            data-file-for="${carlos:forHtmlAttribute(report.segmentId)}"
                                            data-on-click="lab.file-for-others"
                                            data-segment-id="${carlos:forHtmlAttribute(report.segmentId)}"><fmt:message key="lab.filing.fileFor"/></button>
                                    </c:if>

                                    <c:if test="${page.versionChainReliable}">
                                    <fmt:message key="oscarMDS.segmentDisplay.btnComment" var="btnCommentLabel"/>
                                    <fmt:message key="oscarMDS.index.btnForward" var="btnForwardLabel"/>
                                    <input type="button" class="btn btn-sm btn-outline-secondary"
                                           value="${carlos:forHtmlAttribute(btnCommentLabel)}"
                                           data-on-click="lab.comment"
                                           data-segment-id="${carlos:forHtmlAttribute(report.segmentId)}">
                                    <input type="button" class="btn btn-sm btn-outline-secondary"
                                           value="${carlos:forHtmlAttribute(btnForwardLabel)}"
                                           data-on-click="lab.forward"
                                           data-segment-id="${carlos:forHtmlAttribute(report.segmentId)}">
                                    </c:if>

                                    <fmt:message key="global.btnClose" var="btnCloseLabel"/>
                                    <fmt:message key="global.btnPrint" var="btnPrintLabel"/>
                                    <input type="button" class="btn btn-sm btn-outline-secondary"
                                           value=" ${carlos:forHtmlAttribute(btnCloseLabel)} "
                                           data-on-click="close-window">
                                    <input type="button" class="btn btn-sm btn-outline-secondary"
                                           value=" ${carlos:forHtmlAttribute(btnPrintLabel)} "
                                           data-on-click="lab.print-pdf"
                                           data-segment-id="${carlos:forHtmlAttribute(report.segmentId)}" ${page.versionChainReliable ? '' : 'disabled'}>

                                    <input type="button" class="btn btn-sm btn-outline-secondary" value="Msg"
                                           data-on-click="lab.action"
                                           data-segment-id="${carlos:forHtmlAttribute(report.segmentId)}"
                                           data-lab-action="msgLab">
                                    <input type="button" class="btn btn-sm btn-outline-secondary" value="Tickler"
                                           data-on-click="lab.action"
                                           data-segment-id="${carlos:forHtmlAttribute(report.segmentId)}"
                                           data-lab-action="ticklerLab">

                                    <c:if test="${report.showReviewAndUnlink}">
                                    <fmt:message key="oscarMDS.segmentDisplay.btnUnlinkDemo" var="btnUnlinkLabel"/>
                                    <a class="btn btn-sm btn-outline-secondary" target="_blank" rel="noopener"
                                       href="${carlos:forHtmlAttribute(report.reviewUrl)}"><fmt:message key="lab.assignment.review"/></a>
                                    <input type="button" class="btn btn-sm btn-outline-secondary"
                                           value="${carlos:forHtmlAttribute(btnUnlinkLabel)}"
                                           data-lab-no="${carlos:forHtmlAttribute(report.segmentId)}"
                                           data-assignment-revision="${carlos:forHtmlAttribute(report.reportRevision)}"
                                           data-on-click="lab.unlink">
                                    </c:if>

                                    <c:if test="${report.showEChartButton}">
                                    <fmt:message key="oscarMDS.segmentDisplay.btnEChart" var="btnEChartLabel"/>
                                    <input type="button" class="btn btn-sm btn-outline-secondary"
                                           value=" ${carlos:forHtmlAttribute(btnEChartLabel)}"
                                           data-on-click="lab.open-popup"
                                           data-popup-url="${carlos:forHtmlAttribute(report.patientSearchUrl)}"
                                           data-popup-height="360"
                                           data-popup-width="680"
                                           data-popup-name="encounter">
                                    </c:if>

                                    <input type="button" class="btn btn-sm btn-outline-secondary"
                                           value="Req# ${carlos:forHtmlAttribute(report.reqTableId)}"
                                           title="Link to Requisition"
                                           data-on-click="lab.link-req"
                                           data-segment-id="${carlos:forHtmlAttribute(report.segmentId)}"
                                           data-req-id="${carlos:forHtmlAttribute(report.reqId)}">

                                    <c:if test="${report.showShortcutForm1}">
                                    <input type="button" class="btn btn-sm btn-outline-secondary"
                                           value="${carlos:forHtmlAttribute(report.shortcutForm1Short)}"
                                           data-on-click="lab.open-popup"
                                           data-popup-url="${carlos:forHtmlAttribute(report.shortcutForm1Url)}"
                                           data-popup-height="700"
                                           data-popup-width="1024"
                                           data-popup-name="${carlos:forHtmlAttribute(report.shortcutForm1Short)}">
                                    </c:if>

                                    <c:if test="${report.showShortcutForm2}">
                                    <input type="button" class="btn btn-sm btn-outline-secondary"
                                           value="${carlos:forHtmlAttribute(report.shortcutForm2Short)}"
                                           data-on-click="lab.open-popup"
                                           data-popup-url="${carlos:forHtmlAttribute(report.shortcutForm2Url)}"
                                           data-popup-height="700"
                                           data-popup-width="1024"
                                           data-popup-name="${carlos:forHtmlAttribute(report.shortcutForm2Short)}">
                                    </c:if>

                                    <c:if test="${report.showRecall}">
                                    <input type="button" class="btn btn-sm btn-outline-secondary" value="Recall"
                                           data-on-click="lab.action"
                                           data-segment-id="${carlos:forHtmlAttribute(report.segmentId)}"
                                           data-lab-action="msgLabRecall">
                                    </c:if>

                                    <c:if test="${report.showLabelControls}">
                                    <button type="button" class="btn btn-sm btn-outline-secondary"
                                            id="createLabel_${carlos:forHtmlAttribute(report.segmentId)}"
                                            value="Label"
                                            data-on-click="lab.create-label"
                                            data-segment-id="${carlos:forHtmlAttribute(report.segmentId)}">Label</button>
                                    <button type="button" class="btn btn-sm btn-outline-secondary"
                                            id="removeLabel_${carlos:forHtmlAttribute(report.segmentId)}"
                                            data-on-click="lab.remove-label"
                                            data-segment-id="${carlos:forHtmlAttribute(report.segmentId)}" ${report.hasLabel ? '' : 'hidden'}><fmt:message key="oscarMDS.segmentDisplay.btnRemoveLabel"/></button>
                                    <input type="hidden" id="labNum_${carlos:forHtmlAttribute(report.segmentId)}"
                                           name="lab_no" value="${carlos:forHtmlAttribute(report.labNo)}">
                                    <input type="text" class="form-control form-control-sm lab-label-input"
                                           id="acklabel_${carlos:forHtmlAttribute(report.segmentId)}"
                                           name="label" aria-label="Label" value="">
                                    <span id="labelspan_${carlos:forHtmlAttribute(report.segmentId)}"><i><carlos:encode value="${report.labelDisplay}"/> </i></span>
                                    </c:if>
                                </div>

                                <c:if test="${report.showDiscipline}">
                                <div class="text-break" data-testid="lab-discipline">
                                    <strong><fmt:message key="oscarMDS.index.msgDiscipline"/></strong>
                                    <span><carlos:encode value="${report.discipline}"/></span>
                                </div>
                                </c:if>
                            </td>
                        </tr>
                    </table>

                    <table class="lab-results-frame" role="presentation">
                        <c:if test="${not empty report.versionLinks}">
                        <tr>
                            <td class="Cell" colspan="2">
                                <div class="Field2">
                                    Version:&#160;&#160;
                                    <c:forEach items="${report.versionLinks}" var="version">
                                        <c:choose>
                                            <c:when test="${version.current}">v<carlos:encode value="${version.versionNumber}"/>&#160;</c:when>
                                            <c:otherwise><a href="${carlos:forHtmlAttribute(version.url)}">v<carlos:encode value="${version.versionNumber}"/></a>&#160;</c:otherwise>
                                        </c:choose>
                                    </c:forEach>
                                    <a href="${carlos:forHtmlAttribute(report.allVersionsUrl)}">All</a>&#160;
                                </div>
                            </td>
                        </tr>
                        </c:if>

                        <tr>
                            <td class="Cell lab-col-66">
                                <div class="Field2"><fmt:message key="oscarMDS.segmentDisplay.formDetailResults"/></div>
                            </td>
                            <td class="Cell lab-col-33">
                                <div class="Field2"><fmt:message key="oscarMDS.segmentDisplay.formResultsInfo"/></div>
                            </td>
                        </tr>

                        <tr>
                            <td class="lab-cell-white-top">
                                <table class="lab-layout-full valign-top" role="presentation">
                                    <tr class="valign-top">
                                        <td class="lab-col-33 align-left valign-top">
                                            <table class="lab-layout-full valign-top${report.linkedToDemographic ? '' : ' lab-cell-demographics-unmatched'}"
                                                   id="DemoTable${carlos:forHtmlAttribute(report.segmentId)}" role="presentation">
                                                <tr>
                                                    <td class="valign-top align-left">
                                                        <table class="lab-layout-full valign-top" role="presentation">
                                                            <tr>
                                                                <td class="no-wrap">
                                                                    <div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formPatientName"/>: </strong></div>
                                                                </td>
                                                                <td class="no-wrap">
                                                                    <div class="FieldData">
                                                                        <c:choose>
                                                                            <c:when test="${report.patientNameLinksToSearch}">
                                                                                <a href="${carlos:forHtmlAttribute(report.patientSearchUrl)}"
                                                                                   data-on-click="lab.open-popup"
                                                                                   data-popup-height="360"
                                                                                   data-popup-width="680"
                                                                                   data-popup-name="searchPatientWindow"><carlos:encode value="${report.patientName}"/></a>
                                                                            </c:when>
                                                                            <c:otherwise>
                                                                                <button type="button" class="link-button" data-on-click="close-window"><carlos:encode value="${report.patientName}"/></button>
                                                                            </c:otherwise>
                                                                        </c:choose>
                                                                    </div>
                                                                </td>
                                                                <td colspan="2"></td>
                                                            </tr>
                                                            <tr>
                                                                <td class="no-wrap">
                                                                    <div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formDateBirth"/>: </strong></div>
                                                                </td>
                                                                <td class="no-wrap">
                                                                    <div class="FieldData"><carlos:encode value="${report.dob}"/></div>
                                                                </td>
                                                                <td colspan="2"></td>
                                                            </tr>
                                                            <tr>
                                                                <td class="no-wrap">
                                                                    <div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formAge"/>: </strong></div>
                                                                </td>
                                                                <td class="no-wrap">
                                                                    <div class="FieldData"><carlos:encode value="${report.age}"/></div>
                                                                </td>
                                                                <td colspan="2"></td>
                                                            </tr>
                                                            <tr>
                                                                <td class="no-wrap">
                                                                    <div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formHealthNumber"/></strong></div>
                                                                </td>
                                                                <td class="no-wrap">
                                                                    <div class="FieldData"><carlos:encode value="${report.healthNum}"/></div>
                                                                </td>
                                                                <td colspan="2"></td>
                                                            </tr>
                                                            <c:if test="${not empty report.olisPatientOpenKeys}">
                                                            <tr>
                                                                <td colspan="4">
                                                                    <div class="FieldData" data-testid="olis-patient-open">
                                                                        <c:set var="olisPatientDetails"><c:forEach items="${report.olisPatientOpenKeys}" var="element" varStatus="position"><c:if test="${!position.first}">, </c:if><fmt:message key="olis.patient.element.${element}"/></c:forEach></c:set>
                                                                        <fmt:message key="oscarMDS.segmentDisplay.msgOlisPatientOpen" var="olisPatientOpenMsg"><fmt:param value="${olisPatientDetails}"/></fmt:message>
                                                                        <carlos:encode value="${olisPatientOpenMsg}"/>
                                                                    </div>
                                                                </td>
                                                            </tr>
                                                            </c:if>
                                                            <c:if test="${report.showNextAppointment}">
                                                            <tr>
                                                                <td class="no-wrap">
                                                                    <div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formNextAppointment"/></strong></div>
                                                                </td>
                                                                <td class="no-wrap">
                                                                    <div class="FieldData" id="labNextAppointment${carlos:forHtmlAttribute(report.segmentId)}"><carlos:encode value="${report.nextAppointment}"/></div>
                                                                </td>
                                                                <td colspan="2"></td>
                                                            </tr>
                                                            </c:if>
                                                        </table>
                                                    </td>
                                                    <td class="lab-col-33 valign-top">
                                                        <table class="lab-layout-full valign-top" role="presentation">
                                                            <tr>
                                                                <td class="no-wrap">
                                                                    <div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formHomePhone"/>: </strong></div>
                                                                </td>
                                                                <td class="no-wrap">
                                                                    <div class="FieldData"><carlos:encode value="${report.homePhone}"/></div>
                                                                </td>
                                                            </tr>
                                                            <tr>
                                                                <td class="no-wrap">
                                                                    <div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formWorkPhone"/>: </strong></div>
                                                                </td>
                                                                <td class="no-wrap">
                                                                    <div class="FieldData"><carlos:encode value="${report.workPhone}"/></div>
                                                                </td>
                                                            </tr>
                                                            <tr>
                                                                <td class="no-wrap">
                                                                    <div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formSex"/>: </strong></div>
                                                                </td>
                                                                <td class="align-left no-wrap">
                                                                    <div class="FieldData"><carlos:encode value="${report.sex}"/></div>
                                                                </td>
                                                            </tr>
                                                            <tr>
                                                                <td class="no-wrap">
                                                                    <div class="FieldData">
                                                                        <c:choose>
                                                                            <c:when test="${report.excellerisOn}"><strong>Reported by:</strong></c:when>
                                                                            <c:otherwise><strong><fmt:message key="oscarMDS.segmentDisplay.formPatientLocation"/>: </strong></c:otherwise>
                                                                        </c:choose>
                                                                    </div>
                                                                </td>
                                                                <td class="no-wrap">
                                                                    <div class="FieldData"><carlos:encode value="${report.patientLocation}"/></div>
                                                                </td>
                                                            </tr>
                                                        </table>
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                </table>
                            </td>

                            <td class="lab-cell-white-top">
                                <table class="lab-layout-full" role="presentation">
                                    <tr>
                                        <td>
                                            <div class="FieldData">
                                                <c:choose>
                                                    <c:when test="${report.cls}"><strong><fmt:message key="oscarMDS.segmentDisplay.formDateServiceCLS"/>:</strong></c:when>
                                                    <c:otherwise><strong><fmt:message key="oscarMDS.segmentDisplay.formDateService"/>:</strong></c:otherwise>
                                                </c:choose>
                                            </div>
                                        </td>
                                        <td><div class="FieldData"><carlos:encode value="${report.serviceDate}"/></div></td>
                                    </tr>
                                    <c:if test="${report.excellerisOn}">
                                    <tr>
                                        <td><div class="FieldData"><strong>Reported on:</strong></div></td>
                                        <td><div class="FieldData"><carlos:encode value="${report.reportStatusChangeDate}"/></div></td>
                                    </tr>
                                    </c:if>
                                    <tr>
                                        <td><div class="FieldData"><strong>Date of Request:</strong></div></td>
                                        <td><div class="FieldData"><carlos:encode value="${report.requestDate}"/></div></td>
                                    </tr>
                                    <tr>
                                        <td><div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formDateReceivedCLS"/>:</strong></div></td>
                                        <td><div class="FieldData"><carlos:encode value="${report.dateLabReceived}"/></div></td>
                                    </tr>
                                    <tr>
                                        <td><div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formReportStatus"/>:</strong></div></td>
                                        <td><div class="FieldData"><carlos:encode value="${report.orderStatus}"/></div></td>
                                    </tr>
                                    <tr><td colspan="2"></td></tr>
                                    <tr>
                                        <td class="no-wrap"><div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formClientRefer"/>:</strong></div></td>
                                        <td class="no-wrap"><div class="FieldData"><carlos:encode value="${report.clientRef}"/></div></td>
                                    </tr>
                                    <tr>
                                        <td><div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formAccession"/>:</strong></div></td>
                                        <td><div class="FieldData"><carlos:encode value="${report.accessionNum}"/></div></td>
                                    </tr>
                                    <c:if test="${report.excellerisOn and not empty report.alternativePatientIdentifier}">
                                    <tr>
                                        <td><div class="FieldData"><strong>Reference #:</strong></div></td>
                                        <td><div class="FieldData"><carlos:encode value="${report.alternativePatientIdentifier}"/></div></td>
                                    </tr>
                                    </c:if>
                                    <c:if test="${not empty report.remarks}">
                                    <tr>
                                        <td><div class="FieldData"><strong>Remarks:</strong></div></td>
                                        <td><div class="FieldData">${carlos:forHtmlContentWithBreakMarkers(report.remarks)}</div></td>
                                    </tr>
                                    </c:if>
                                </table>
                            </td>
                        </tr>

                        <tr>
                            <td class="lab-cell-white" colspan="2">
                                <table class="lab-layout-full" role="presentation">
                                    <tr>
                                        <td class="lab-cell-white">
                                            <div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formRequestingClient"/>: </strong><carlos:encode value="${report.docName}"/></div>
                                        </td>
                                        <td class="lab-cell-white align-right">
                                            <div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formCCClient"/>: </strong><carlos:encode value="${report.ccDocs}"/></div>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>

                        <tr>
                            <td class="lab-cell-white-center" colspan="2">
                                <c:if test="${not empty report.linkedTicklers}">
                                <div id="ticklerWrap" class="DoNotPrint">
                                    <h4 class="lab-tickler-heading"><button type="button" class="link-button lab-tickler-heading" id="open-ticklers" data-on-click="lab.toggle-section" data-target-id="ticklerDisplay">View Ticklers</button> Linked to this Lab</h4>
                                    <div id="ticklerDisplay" class="lab-hidden">
                                        <c:forEach items="${report.linkedTicklers}" var="tickler">
                                        <div class="lab-tickler-card${tickler.completed ? ' completedTickler' : ''}">
                                            <table class="lab-layout-full" role="presentation">
                                                <tr>
                                                    <td><b>Priority:</b>
                                                        <c:if test="${tickler.highPriority}"><span class="${tickler.completed ? '' : 'lab-flag-high'}">&#9873;</span></c:if>
                                                        <carlos:encode value="${tickler.priority}"/>
                                                    </td>
                                                    <td><b>Service Date:</b> <carlos:encode value="${tickler.serviceDate}"/></td>
                                                    <td><b>Assigned To:</b> <carlos:encode value="${tickler.assignedTo}"/></td>
                                                    <td class="lab-tickler-status-cell"><b>Status:</b> ${tickler.completed ? 'Completed' : 'Active'}</td>
                                                </tr>
                                                <tr>
                                                    <td colspan="4"><carlos:encode value="${tickler.message}"/></td>
                                                </tr>
                                            </table>
                                        </div>
                                        <br/>
                                        </c:forEach>
                                    </div>
                                </div>
                                </c:if>

                                <c:if test="${page.showPendingTicklers}">
                                <table class="lab-layout-full" role="presentation">
                                    <tr>
                                        <td class="alert alert-info alert-dismissible fade show">
                                            <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
                                            <strong>INFO</strong> The following <carlos:encode value="${page.pendingTicklerCount}"/>
                                            <a class="alert-link" href="${carlos:forHtmlAttribute(page.pendingTicklersUrl)}"
                                               data-on-click="lab.open-popup" data-popup-height="450" data-popup-width="1200"
                                               data-popup-name="openTicklers">ticklers</a>
                                            are marked pending:
                                            <c:forEach items="${page.pendingTicklers}" var="tickler" varStatus="loop">
                                                <c:if test="${not loop.first}">, </c:if>
                                                <a class="alert-link" href="${carlos:forHtmlAttribute(tickler.editUrl)}"
                                                   target="_blank" rel="noopener noreferrer"><carlos:encode value="${tickler.message}"/></a>
                                            </c:forEach>
                                        </td>
                                    </tr>
                                </table>
                                </c:if>

                                <c:if test="${page.hasDuplicateInfo}">
                                <table class="lab-duplicate-table" role="presentation">
                                    <tr>
                                        <td class="alert alert-info alert-dismissible fade show">
                                            <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
                                            <div class="info-section">
                                                <p><b>Warning:</b> You are viewing a version of a lab result that is a duplicate of previously received version <b>v<carlos:encode value="${page.duplicateOfLab}"/></b>.</p>
                                            </div>
                                        </td>
                                    </tr>
                                </table>
                                </c:if>

                                <c:forEach items="${report.ackHistory}" var="history">
                                <table class="lab-layout-full" role="presentation">
                                    <tr>
                                        <c:choose>
                                            <c:when test="${history.showVersionColumn}">
                                                <td class="lab-cell-white align-center lab-col-20">
                                                    <div class="FieldData"><b>Version:</b> v<carlos:encode value="${history.versionNumber}"/></div>
                                                </td>
                                                <td class="lab-cell-white align-left lab-col-80">
                                            </c:when>
                                            <c:otherwise>
                                                <td class="lab-cell-white align-center">
                                            </c:otherwise>
                                        </c:choose>
                                            <div class="FieldData">
                                                <c:choose>
                                                    <c:when test="${empty history.entries}">
                                                        <span class="lab-ack-status">N/A</span>
                                                    </c:when>
                                                    <c:otherwise>
                                                        <c:forEach items="${history.entries}" var="entry">
                                                            <carlos:encode value="${entry.providerName}"/> :
                                                            <span class="lab-ack-status">
                                                                <c:choose>
                                                                    <c:when test="${entry.statusCode eq 'A'}"><fmt:message key="oscarMDS.segmentDisplay.statusAcknowledged"/></c:when>
                                                                    <c:when test="${entry.statusCode eq 'F'}"><fmt:message key="oscarMDS.segmentDisplay.statusFiledNotAcknowledged"/></c:when>
                                                                    <c:otherwise><fmt:message key="oscarMDS.segmentDisplay.statusNotAcknowledged"/></c:otherwise>
                                                                </c:choose>
                                                            </span>
                                                            <c:if test="${entry.statusCode eq 'A'}">
                                                                <carlos:encode value="${entry.timestamp}"/>,
                                                            </c:if>
                                                            <span id="${carlos:forHtmlAttribute(entry.commentLabelId)}">${entry.hasComment ? 'comment : ' : 'no comment'}</span><span
                                                                id="${carlos:forHtmlAttribute(entry.commentTextId)}"><carlos:encode value="${entry.comment}"/></span>
                                                            <br/>
                                                        </c:forEach>
                                                    </c:otherwise>
                                                </c:choose>
                                            </div>
                                        </td>
                                    </tr>
                                </table>
                                </c:forEach>
                            </td>
                        </tr>
                    </table>

                    <c:forEach items="${report.sections}" var="section">
                    <table class="lab-section-banner-table" role="presentation">
                        <tr><td colspan="4">&nbsp;</td></tr>
                        <tr>
                            <td class="lab-section-banner-cell">
                                <div class="Title2">
                                    <carlos:encode value="${section.heading}"/>
                                    <c:if test="${section.orderInformation}">- <fmt:message key="oscarMDS.segmentDisplay.orderInformation"/></c:if>
                                </div>
                            </td>
                            <td class="lab-section-spacer">&nbsp;</td>
                            <td class="lab-section-spacer">&nbsp;</td>
                            <td>&nbsp;</td>
                        </tr>
                    </table>

                    <table id="${carlos:forHtmlAttribute(section.tableId)}"
                           class="${section.tableKind eq 'meditech-narrative' ? 'lab-results-table-meditech' : 'lab-results-table'}">
                        <c:if test="${section.tableKind eq 'unstructured'}">
                        <thead>
                            <tr class="Field2">
                                <th scope="col" class="Cell valign-bottom lab-col-20"><fmt:message key="oscarMDS.segmentDisplay.formTestName"/></th>
                                <th scope="col" class="Cell valign-bottom lab-col-60"><fmt:message key="oscarMDS.segmentDisplay.formResult"/></th>
                                <th scope="col" class="Cell valign-bottom lab-col-20">
                                    <c:choose>
                                        <c:when test="${section.cls}"><fmt:message key="oscarMDS.segmentDisplay.formDateTimeCompletedCLS"/></c:when>
                                        <c:otherwise><fmt:message key="oscarMDS.segmentDisplay.formDateTimeCompleted"/></c:otherwise>
                                    </c:choose>
                                </th>
                            </tr>
                        </thead>
                        </c:if>

                        <c:if test="${section.tableKind eq 'structured'}">
                        <thead>
                            <c:if test="${section.showSpecimenInfo}">
                            <tr><td colspan="9"></td></tr>
                            <tr>
                                <td class="lab-specimen-label">SPECIMEN SOURCE:</td>
                                <td class="lab-specimen-value" colspan="7"><carlos:encode value="${section.specimenSource}"/></td>
                            </tr>
                            <tr>
                                <td class="lab-specimen-label">SPECIMEN DESCRIPTION:</td>
                                <td class="lab-specimen-value" colspan="7"><carlos:encode value="${section.specimenDescription}"/></td>
                            </tr>
                            <tr><td colspan="9"></td></tr>
                            </c:if>
                            <tr class="Field2">
                                <th scope="col" class="Cell valign-bottom lab-col-25"><fmt:message key="oscarMDS.segmentDisplay.formTestName"/></th>
                                <th scope="col" class="Cell valign-bottom lab-col-15"><fmt:message key="oscarMDS.segmentDisplay.formResult"/></th>
                                <th scope="col" class="Cell valign-bottom lab-col-5"><fmt:message key="oscarMDS.segmentDisplay.formAbn"/></th>
                                <th scope="col" class="Cell valign-bottom lab-col-15"><fmt:message key="oscarMDS.segmentDisplay.formReferenceRange"/></th>
                                <th scope="col" class="Cell valign-bottom lab-col-10"><fmt:message key="oscarMDS.segmentDisplay.formUnits"/></th>
                                <th scope="col" class="Cell valign-bottom lab-col-15">
                                    <c:choose>
                                        <c:when test="${section.cls}"><fmt:message key="oscarMDS.segmentDisplay.formDateTimeCompletedCLS"/></c:when>
                                        <c:otherwise><fmt:message key="oscarMDS.segmentDisplay.formDateTimeCompleted"/></c:otherwise>
                                    </c:choose>
                                </th>
                                <th scope="col" class="Cell valign-bottom lab-col-6"><fmt:message key="oscarMDS.segmentDisplay.formNew"/></th>
                                <c:if test="${section.showLicenseColumn}">
                                <th scope="col" class="Cell valign-bottom lab-col-6">License #</th>
                                </c:if>
                            </tr>
                        </thead>
                        </c:if>

                        <tbody>
                        <c:forEach items="${section.rows}" var="row">
                            <c:choose>
                                <c:when test="${row.rowType eq 'obr-header'}">
                                    <tr class="${row.alternateRow ? 'lab-row-odd' : 'lab-row-even'}">
                                        <td class="valign-top align-left">
                                            <c:choose>
                                                <c:when test="${row.boldLargeObr}"><span class="lab-obr-title"><carlos:encode value="${row.obxName}"/></span></c:when>
                                                <c:otherwise><carlos:encode value="${row.obxName}"/></c:otherwise>
                                            </c:choose>
                                        </td>
                                        <c:choose>
                                            <c:when test="${not empty row.obrStatus}">
                                                <td colspan="${carlos:forHtmlAttribute(row.colspan)}"><carlos:encode value="${row.obrStatus}"/></td>
                                            </c:when>
                                            <c:otherwise>
                                                <td colspan="${carlos:forHtmlAttribute(row.colspan)}">&nbsp;</td>
                                            </c:otherwise>
                                        </c:choose>
                                    </tr>
                                </c:when>

                                <c:when test="${row.rowType eq 'unstructured-header'}">
                                    <tr class="NarrativeRes">
                                        <td colspan="2" class="align-left">
                                            <a href="${carlos:forHtmlAttribute(row.observationHref)}"
                                               data-on-click="lab.open-popup" data-popup-height="660" data-popup-width="900"><carlos:encode value="${row.obxName}"/></a>
                                        </td>
                                    </tr>
                                </c:when>

                                <c:when test="${row.rowType eq 'epsilon-named' or row.rowType eq 'hhsemr-named'}">
                                    <tr class="${carlos:forHtmlAttribute(row.lineClass)} ${row.alternateRow ? 'lab-row-odd' : 'lab-row-even'}">
                                        <td class="valign-top align-left">${row.indented ? '&nbsp; &nbsp; &nbsp;' : '&nbsp;'}<c:choose><c:when test="${row.popupObservation}"><a href="${carlos:forHtmlAttribute(row.observationHref)}" data-on-click="lab.open-popup" data-popup-height="660" data-popup-width="900"><carlos:encode value="${row.obxName}"/></a></c:when><c:otherwise><a href="${carlos:forHtmlAttribute(row.observationHref)}"><carlos:encode value="${row.obxName}"/></a></c:otherwise></c:choose>&nbsp;<c:if test="${not empty row.loincInfoUrl}"><a href="${carlos:forHtmlAttribute(row.loincInfoUrl)}" data-on-click="lab.open-popup" data-popup-height="660" data-popup-width="1000" data-popup-name="loincInfo">info</a></c:if></td>
                                        <td class="align-right">
                                            <c:choose>
                                                <c:when test="${row.resultKind eq 'download-pdf'}"><a href="${carlos:forHtmlAttribute(row.embeddedDownloadHref)}" class="lab-embedded-pdf-download"><fmt:message key="lab.embeddedPdf.download"/></a></c:when>
                                                <c:when test="${row.resultKind eq 'not-pdf'}"><em class="lab-embedded-document-unsupported"><fmt:message key="lab.embeddedPdf.notPdf"/></em></c:when>
                                                <c:otherwise>${carlos:forHtmlContentWithBreakMarkers(row.resultText)}</c:otherwise>
                                            </c:choose>
                                            <c:if test="${row.blocked}"><span title="Do Not Disclose Without Explicit Patient Consent">(BLOCKED)</span></c:if>
                                        </td>
                                        <td class="align-center"><carlos:encode value="${row.abnormalFlag}"/></td>
                                        <td class="align-left">${carlos:forHtmlContentWithBreakMarkers(row.referenceRange)}</td>
                                        <td class="align-left"><carlos:encode value="${row.units}"/></td>
                                        <td class="align-center"><carlos:encode value="${row.timestamp}"/></td>
                                        <td class="align-center"><carlos:encode value="${row.resultStatus}"/></td>
                                    </tr>
                                    <c:if test="${not empty row.labPdfPreview}"><c:set var="labPdfPreview" value="${row.labPdfPreview}"/><%@ include file="/WEB-INF/jspf/lab-embedded-pdf-preview.jspf" %></c:if>
                                </c:when>

                                <c:when test="${row.rowType eq 'epsilon-unnamed' or row.rowType eq 'hhsemr-unnamed'}">
                                    <tr class="NormalRes ${row.alternateRow ? 'lab-row-odd' : 'lab-row-even'}">
                                        <td class="valign-top align-left" colspan="9">
                                            <c:choose>
                                                <c:when test="${row.resultKind eq 'download-pdf'}"><a href="${carlos:forHtmlAttribute(row.embeddedDownloadHref)}" class="lab-embedded-pdf-download lab-embedded-indented"><fmt:message key="lab.embeddedPdf.download"/></a></c:when>
                                                <c:when test="${row.resultKind eq 'not-pdf'}"><em class="lab-embedded-document-unsupported lab-embedded-indented"><fmt:message key="lab.embeddedPdf.notPdf"/></em></c:when>
                                                <c:otherwise><pre class="lab-pre-indented">${carlos:forHtmlContentWithBreakMarkers(row.resultText)}<c:if test="${row.blocked}"><span title="Do Not Disclose Without Explicit Patient Consent">(BLOCKED)</span></c:if></pre></c:otherwise>
                                            </c:choose>
                                        </td>
                                    </tr>
                                    <c:if test="${not empty row.labPdfPreview}"><c:set var="labPdfPreview" value="${row.labPdfPreview}"/><%@ include file="/WEB-INF/jspf/lab-embedded-pdf-preview.jspf" %></c:if>
                                </c:when>

                                <c:when test="${row.rowType eq 'spire-long'}">
                                    <tr class="${carlos:forHtmlAttribute(row.lineClass)} ${row.alternateRow ? 'lab-row-odd' : 'lab-row-even'}">
                                        <td class="valign-top align-left">${row.indented ? '&nbsp; &nbsp; &nbsp;' : '&nbsp;'}<a href="${carlos:forHtmlAttribute(row.observationHref)}" data-on-click="lab.open-popup" data-popup-height="660" data-popup-width="900"><carlos:encode value="${row.obxName}"/></a>&nbsp;<c:if test="${not empty row.loincInfoUrl}"><a href="${carlos:forHtmlAttribute(row.loincInfoUrl)}" data-on-click="lab.open-popup" data-popup-height="660" data-popup-width="1000" data-popup-name="loincInfo">info</a></c:if></td>
                                        <td class="align-left" colspan="4">${carlos:forHtmlContentWithBreakMarkers(row.resultText)}<c:if test="${row.blocked}"><span title="Do Not Disclose Without Explicit Patient Consent">(BLOCKED)</span></c:if></td>
                                        <c:if test="${row.showAbnormalFlagCell}"><td class="align-center"><carlos:encode value="${row.abnormalFlag}"/></td></c:if>
                                        <c:if test="${row.showRefRangeCell}"><td class="align-left">${carlos:forHtmlContentWithBreakMarkers(row.referenceRange)}</td></c:if>
                                        <c:if test="${row.showUnitsCell}"><td class="align-left"><carlos:encode value="${row.units}"/></td></c:if>
                                        <td class="align-center"><carlos:encode value="${row.timestamp}"/></td>
                                        <td class="align-center"><carlos:encode value="${row.resultStatus}"/></td>
                                    </tr>
                                </c:when>

                                <c:when test="${row.rowType eq 'spire-short'}">
                                    <tr class="${carlos:forHtmlAttribute(row.lineClass)} ${row.alternateRow ? 'lab-row-odd' : 'lab-row-even'}">
                                        <td class="valign-top align-left">${row.indented ? '&nbsp; &nbsp; &nbsp;' : '&nbsp;'}<a href="${carlos:forHtmlAttribute(row.observationHref)}" data-on-click="lab.open-popup" data-popup-height="660" data-popup-width="900"><carlos:encode value="${row.obxName}"/></a>&nbsp;<c:if test="${not empty row.loincInfoUrl}"><a href="${carlos:forHtmlAttribute(row.loincInfoUrl)}" data-on-click="lab.open-popup" data-popup-height="660" data-popup-width="1000" data-popup-name="loincInfo">info</a></c:if></td>
                                        <td class="align-right">${carlos:forHtmlContentWithBreakMarkers(row.resultText)}<c:if test="${row.blocked}"><span title="Do Not Disclose Without Explicit Patient Consent">(BLOCKED)</span></c:if></td>
                                        <td class="align-center"><carlos:encode value="${row.abnormalFlag}"/></td>
                                        <td class="align-left">${carlos:forHtmlContentWithBreakMarkers(row.referenceRange)}</td>
                                        <td class="align-left"><carlos:encode value="${row.units}"/></td>
                                        <td class="align-center"><carlos:encode value="${row.timestamp}"/></td>
                                        <td class="align-center"><carlos:encode value="${row.resultStatus}"/></td>
                                    </tr>
                                </c:when>

                                <c:when test="${row.rowType eq 'unstructured'}">
                                    <tr class="NarrativeRes ${row.alternateRow ? 'lab-row-odd' : 'lab-row-even'}">
                                        <c:if test="${row.showNameCell}">
                                            <td class="valign-top align-left">${row.indented ? '&nbsp; &nbsp; &nbsp;' : '&nbsp;'}<a href="${carlos:forHtmlAttribute(row.observationHref)}" data-on-click="lab.open-popup" data-popup-height="660" data-popup-width="900"><c:if test="${not row.blankNameLink}"><carlos:encode value="${row.obxName}"/></c:if></a></td>
                                        </c:if>
                                        <td class="align-left">
                                            <c:choose>
                                                <c:when test="${row.resultKind eq 'rtf-preview'}">${carlos:forHtmlContentWithBreaks(row.resultText)}</c:when>
                                                <c:otherwise><span>${carlos:forHtmlContentWithBreakMarkers(row.resultText)}<c:if test="${row.blocked}"><span title="Do Not Disclose Without Explicit Patient Consent">(BLOCKED)</span></c:if></span></c:otherwise>
                                            </c:choose>
                                        </td>
                                        <td class="align-center"><c:if test="${row.showTimestamp}"><carlos:encode value="${row.timestamp}"/></c:if></td>
                                    </tr>
                                    <c:if test="${not empty row.labPdfPreview}"><c:set var="labPdfPreview" value="${row.labPdfPreview}"/><%@ include file="/WEB-INF/jspf/lab-embedded-pdf-preview.jspf" %></c:if>
                                </c:when>

                                <c:when test="${row.rowType eq 'narrative-line'}">
                                    <tr class="NarrativeRes ${row.alternateRow ? 'lab-row-odd' : 'lab-row-even'}">
                                        <td colspan="5" class="align-left"><span>${carlos:forHtmlContentWithBreakMarkers(row.resultText)}<c:if test="${row.blocked}"><span title="Do Not Disclose Without Explicit Patient Consent">(BLOCKED)</span></c:if></span></td>
                                        <td class="align-center"><carlos:encode value="${row.timestamp}"/></td>
                                        <td class="align-center"><carlos:encode value="${row.resultStatus}"/></td>
                                    </tr>
                                    <c:if test="${not empty row.labPdfPreview}"><c:set var="labPdfPreview" value="${row.labPdfPreview}"/><%@ include file="/WEB-INF/jspf/lab-embedded-pdf-preview.jspf" %></c:if>
                                </c:when>

                                <c:when test="${row.rowType eq 'alpha-ft' or row.rowType eq 'pathl7-ft' or row.rowType eq 'cls-unstructured'}">
                                    <tr class="${carlos:forHtmlAttribute(row.lineClass)} ${row.alternateRow ? 'lab-row-odd' : 'lab-row-even'}">
                                        <c:choose>
                                            <c:when test="${not row.showNameCell}"><td></td></c:when>
                                            <c:otherwise>
                                                <td class="valign-top align-left">${row.indented ? '&nbsp; &nbsp; &nbsp;' : '&nbsp;'}<c:choose><c:when test="${row.popupObservation}"><a href="${carlos:forHtmlAttribute(row.observationHref)}" data-on-click="lab.open-popup" data-popup-height="660" data-popup-width="900"><c:if test="${not row.blankNameLink}"><carlos:encode value="${row.obxName}"/></c:if></a></c:when><c:otherwise><a href="${carlos:forHtmlAttribute(row.observationHref)}"><c:if test="${not row.blankNameLink}"><carlos:encode value="${row.obxName}"/></c:if></a></c:otherwise></c:choose><c:if test="${not empty row.loincInfoUrl}"> <a href="${carlos:forHtmlAttribute(row.loincInfoUrl)}" data-on-click="lab.open-popup" data-popup-height="660" data-popup-width="1000" data-popup-name="loincInfo">info</a></c:if></td>
                                            </c:otherwise>
                                        </c:choose>
                                        <td colspan="4">
                                            <c:choose>
                                                <c:when test="${row.rowType eq 'alpha-ft'}"><pre class="lab-pre-courier">       ${carlos:forHtmlContentWithBreakMarkers(row.resultText)}<c:if test="${row.blocked}"><span title="Do Not Disclose Without Explicit Patient Consent">(BLOCKED)</span></c:if></pre></c:when>
                                                <c:otherwise>${carlos:forHtmlContentWithBreakMarkers(row.resultText)}<c:if test="${row.blocked}"><span title="Do Not Disclose Without Explicit Patient Consent">(BLOCKED)</span></c:if></c:otherwise>
                                            </c:choose>
                                        </td>
                                        <td class="align-center"><carlos:encode value="${row.timestamp}"/></td>
                                        <td class="align-center"><carlos:encode value="${row.resultStatus}"/></td>
                                        <c:if test="${section.showLicenseColumn}"><td><carlos:encode value="${row.licenseNo}"/></td></c:if>
                                    </tr>
                                    <c:if test="${not empty row.labPdfPreview}"><c:set var="labPdfPreview" value="${row.labPdfPreview}"/><%@ include file="/WEB-INF/jspf/lab-embedded-pdf-preview.jspf" %></c:if>
                                </c:when>

                                <c:when test="${row.rowType eq 'standard'}">
                                    <tr class="${carlos:forHtmlAttribute(row.lineClass)} ${row.alternateRow ? 'lab-row-odd' : 'lab-row-even'}">
                                        <c:choose>
                                            <c:when test="${not row.showNameCell}"><td></td></c:when>
                                            <c:otherwise>
                                                <td class="valign-top align-left">${row.indented ? '&nbsp; &nbsp; &nbsp;' : '&nbsp;'}<c:choose><c:when test="${row.popupObservation}"><a href="${carlos:forHtmlAttribute(row.observationHref)}" data-on-click="lab.open-popup" data-popup-height="660" data-popup-width="900"><c:if test="${not row.blankNameLink}"><carlos:encode value="${row.obxName}"/></c:if></a></c:when><c:otherwise><a href="${carlos:forHtmlAttribute(row.observationHref)}"><c:if test="${not row.blankNameLink}"><carlos:encode value="${row.obxName}"/></c:if></a></c:otherwise></c:choose><c:if test="${not empty row.loincInfoUrl}"> <a href="${carlos:forHtmlAttribute(row.loincInfoUrl)}" data-on-click="lab.open-popup" data-popup-height="660" data-popup-width="1000" data-popup-name="loincInfo">info</a></c:if></td>
                                            </c:otherwise>
                                        </c:choose>
                                        <td class="${row.resultAlign eq 'left' ? 'align-left' : 'align-right'}">
                                            <c:choose>
                                                <c:when test="${row.resultKind eq 'download-pdf'}"><a href="${carlos:forHtmlAttribute(row.embeddedDownloadHref)}" class="lab-embedded-pdf-download"><fmt:message key="lab.embeddedPdf.download"/></a></c:when>
                                                <c:when test="${row.resultKind eq 'not-pdf'}"><em class="lab-embedded-document-unsupported"><fmt:message key="lab.embeddedPdf.notPdf"/></em></c:when>
                                                <c:when test="${row.resultEmphasized}"><em>${carlos:forHtmlContentWithBreakMarkers(row.resultText)}</em></c:when>
                                                <c:otherwise>${carlos:forHtmlContentWithBreakMarkers(row.resultText)}</c:otherwise>
                                            </c:choose>
                                            <c:if test="${row.blocked}"><span title="Do Not Disclose Without Explicit Patient Consent">(BLOCKED)</span></c:if>
                                        </td>
                                        <td class="align-center"><carlos:encode value="${row.abnormalFlag}"/></td>
                                        <td class="align-left">${carlos:forHtmlContentWithBreakMarkers(row.referenceRange)}</td>
                                        <td class="align-left"><carlos:encode value="${row.units}"/></td>
                                        <td class="align-center"><carlos:encode value="${row.timestamp}"/></td>
                                        <td class="align-center"><carlos:encode value="${row.resultStatus}"/></td>
                                        <c:if test="${section.showLicenseColumn}"><td><carlos:encode value="${row.licenseNo}"/></td></c:if>
                                    </tr>
                                    <c:if test="${not empty row.labPdfPreview}"><c:set var="labPdfPreview" value="${row.labPdfPreview}"/><%@ include file="/WEB-INF/jspf/lab-embedded-pdf-preview.jspf" %></c:if>
                                </c:when>

                                <c:when test="${row.rowType eq 'comment'}">
                                    <tr class="NormalRes ${row.alternateRow ? 'lab-row-odd' : 'lab-row-even'}">
                                        <c:if test="${not row.indentPre}"><td class="valign-top align-left" colspan="1"></td></c:if>
                                        <td class="valign-top align-left" colspan="${carlos:forHtmlAttribute(row.colspan)}">
                                            <pre class="${row.indentPre ? 'lab-pre-indented' : 'lab-pre-flush'}"><c:choose><c:when test="${row.breakMarkers}">${carlos:forHtmlContentWithBreakMarkers(row.resultText)}</c:when><c:otherwise><carlos:encode value="${row.resultText}"/></c:otherwise></c:choose></pre>
                                        </td>
                                    </tr>
                                </c:when>

                                <c:when test="${row.rowType eq 'obr-fallback'}">
                                    <tr class="${row.alternateRow ? 'lab-row-odd' : 'lab-row-even'}">
                                        <td colspan="7" class="valign-top align-left">${carlos:forHtmlContentWithBreakMarkers(row.resultText)}</td>
                                    </tr>
                                </c:when>
                            </c:choose>
                        </c:forEach>
                        </tbody>
                    </table>
                    </c:forEach>

                    <c:if test="${not empty report.spireZdsRows}">
                    <table class="lab-results-table">
                        <thead>
                            <tr class="Field2">
                                <th scope="col" class="Cell valign-bottom lab-col-25"><fmt:message key="oscarMDS.segmentDisplay.formTestName"/></th>
                                <th scope="col" class="Cell valign-bottom lab-col-15"><fmt:message key="oscarMDS.segmentDisplay.formResult"/></th>
                                <th scope="col" class="Cell valign-bottom lab-col-15"><fmt:message key="oscarMDS.segmentDisplay.formProvider"/></th>
                                <th scope="col" class="Cell valign-bottom lab-col-15"><fmt:message key="oscarMDS.segmentDisplay.formDateTimeCompleted"/></th>
                                <th scope="col" class="Cell valign-bottom lab-col-6"><fmt:message key="oscarMDS.segmentDisplay.formNew"/></th>
                            </tr>
                        </thead>
                        <tbody>
                        <c:forEach items="${report.spireZdsRows}" var="zds">
                            <tr class="NormalRes ${zds.alternateRow ? 'lab-row-odd' : 'lab-row-even'}">
                                <td class="valign-top align-left"><carlos:encode value="${zds.name}"/></td>
                                <td class="align-right"><carlos:encode value="${zds.result}"/></td>
                                <td class="align-center"><carlos:encode value="${zds.provider}"/></td>
                                <td class="align-center"><carlos:encode value="${zds.timestamp}"/></td>
                                <td class="align-center"><carlos:encode value="${zds.status}"/></td>
                            </tr>
                        </c:forEach>
                        </tbody>
                    </table>
                    </c:if>

                    <table class="MainTableBottomRowRightColumn lab-layout-full" role="presentation">
                        <tr>
                            <td class="align-left lab-col-50">
                                <c:if test="${not report.ackFlag and page.versionChainReliable}">
                                <fmt:message key="oscarMDS.segmentDisplay.btnAcknowledge" var="footerAckLabel"/>
                                <input type="button" class="btn btn-sm btn-outline-primary"
                                       value="${carlos:forHtmlAttribute(footerAckLabel)}"
                                       data-on-click="lab.acknowledge"
                                       data-segment-id="${carlos:forHtmlAttribute(report.segmentId)}"
                                       data-ack-mode="${carlos:forHtmlAttribute(report.ackMode)}">
                                </c:if>
                                <c:if test="${page.versionChainReliable}">
                                <fmt:message key="oscarMDS.segmentDisplay.btnComment" var="footerCommentLabel"/>
                                <fmt:message key="oscarMDS.index.btnForward" var="footerForwardLabel"/>
                                <input type="button" class="btn btn-sm btn-outline-secondary"
                                       value="${carlos:forHtmlAttribute(footerCommentLabel)}"
                                       data-on-click="lab.comment"
                                       data-segment-id="${carlos:forHtmlAttribute(report.segmentId)}">
                                <input type="button" class="btn btn-sm btn-outline-secondary"
                                       value="${carlos:forHtmlAttribute(footerForwardLabel)}"
                                       data-on-click="lab.forward"
                                       data-segment-id="${carlos:forHtmlAttribute(report.segmentId)}">
                                </c:if>
                                <fmt:message key="global.btnClose" var="footerCloseLabel"/>
                                <fmt:message key="global.btnPrint" var="footerPrintLabel"/>
                                <input type="button" class="btn btn-sm btn-outline-secondary"
                                       value=" ${carlos:forHtmlAttribute(footerCloseLabel)} "
                                       data-on-click="close-window">
                                <input type="button" class="btn btn-sm btn-outline-secondary"
                                       value=" ${carlos:forHtmlAttribute(footerPrintLabel)} "
                                       data-on-click="lab.print-pdf"
                                       data-segment-id="${carlos:forHtmlAttribute(report.segmentId)}" ${page.versionChainReliable ? '' : 'disabled'}>
                                <c:if test="${report.showEChartButton}">
                                <fmt:message key="oscarMDS.segmentDisplay.btnEChart" var="footerEChartLabel"/>
                                <input type="button" class="btn btn-sm btn-outline-secondary"
                                       value=" ${carlos:forHtmlAttribute(footerEChartLabel)} "
                                       data-on-click="lab.open-popup"
                                       data-popup-url="${carlos:forHtmlAttribute(report.patientSearchUrl)}"
                                       data-popup-height="360"
                                       data-popup-width="680"
                                       data-popup-name="encounter">
                                </c:if>
                            </td>
                            <td class="valign-top align-left lab-col-50">
                                <span class="Field2"><i>
                                    <c:choose>
                                        <c:when test="${report.cls}"><fmt:message key="oscarMDS.segmentDisplay.msgReportEndCLS"/></c:when>
                                        <c:otherwise><fmt:message key="oscarMDS.segmentDisplay.msgReportEnd"/></c:otherwise>
                                    </c:choose>
                                </i></span>
                            </td>
                        </tr>
                    </table>

                    <br/>
                    <table role="presentation">
                        <c:if test="${page.hasMissingTests}">
                        <tr>
                            <td class="alert alert-info">
                                <div class="info-section">
                                    <p>&nbsp;&nbsp;<b>Info:</b> The following tests were not included in this version of the lab results:</p>
                                    <table class="test-list" role="presentation">
                                        <c:forEach var="entry" items="${page.missingTests}">
                                        <tr>
                                            <td><span>&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;<carlos:encode value="${entry.name}"/></span></td>
                                            <td><b>&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;<span class="status"><carlos:encode value="${entry.statusDescription}"/></span></b></td>
                                        </tr>
                                        </c:forEach>
                                        <tr>
                                            <td><span>&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;If items are *reported under separate cover* see v1</span></td>
                                            <td></td>
                                        </tr>
                                    </table>
                                </div>
                            </td>
                        </tr>
                        </c:if>
                        <c:forEach items="${report.allLicenseNames}" var="licenseName">
                        <tr><td><carlos:encode value="${licenseName}"/></td></tr>
                        </c:forEach>
                    </table>
                </td>
            </tr>
        </table>
    </form>
    </fieldset>

    <button type="button" class="plain-button lab-raw-hl7-toggle"
            data-on-click="lab.toggle-section"
            data-target-id="${carlos:forHtmlAttribute(report.rawHl7ElementId)}">show</button>
    <pre id="${carlos:forHtmlAttribute(report.rawHl7ElementId)}" class="lab-hidden"><carlos:encode value="${report.rawHl7}"/></pre>
</div>
</c:forEach>
</div>

<carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
<carlos:script src="/js/demographicProviderAutocomplete.js" defer="defer"/>
<carlos:script src="/js/carlosAutocomplete.js" defer="defer"/>
<carlos:script src="/library/dompurify/purify.min.js" defer="defer"/>
<carlos:script src="/js/documentImageLoader.js" defer="defer"/>
<%@ include file="/WEB-INF/jsp/documentManager/documentMutationScripts.jspf" %>
<carlos:script src="/share/javascript/csrfTokenFetch.js" defer="defer"/>
<carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
<carlos:script src="/js/carlosPage.js" defer="defer"/>
<carlos:script src="/share/javascript/labFiling.js" defer="defer"/>
<carlos:script src="/js/lab/labDisplay.js" defer="defer"/>
<carlos:script src="/share/javascript/oscarMDSIndex.js" defer="defer"/>
</body>
</html>
    </c:otherwise>
</c:choose>
<%--
   AD Address
   CE Coded Entry
   CF Coded Element With Formatted Values
   CK Composite ID With Check Digit
   CN Composite ID And Name
   CP Composite Price
   CX Extended Composite ID With Check Digit
   DT Date
   ED Encapsulated Data
   FT Formatted Text (Display)
   MO Money
   NM Numeric
   PN Person Name
   RP Reference Pointer
   SN Structured Numeric
   ST String Data.
   TM Time
   TN Telephone Number
   TS Time Stamp (Date & Time)
   TX Text Data (Display)
   XAD Extended Address
   XCN Extended Composite Name And Number For Persons
   XON Extended Composite Name And Number For Organizations
   XPN Extended Person Number
   XTN Extended Telecommunications Number
--%>
