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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<fmt:message key="oscarMDS.segmentDisplay.msgComment" var="msgComment"/>
<fmt:message key="oscarMDS.segmentDisplay.btnAcknowledge" var="btnAcknowledge"/>
<fmt:message key="oscarMDS.index.btnForward" var="btnForward"/>
<fmt:message key="global.btnClose" var="btnClose"/>
<fmt:message key="global.btnPrint" var="btnPrint"/>
<fmt:message key="oscarMDS.segmentDisplay.btnEChart" var="btnEChart"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${ctx}/images/favicon.ico"/>
    <title><carlos:encode value="${page.patientName}"/> <fmt:message key="oscarMDS.segmentDisplay.title"/></title>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/share/css/OscarStandardLayout.css"/>
    <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
    <carlos:stylesheet href="/css/lab/legacyLabDisplay.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/lab/legacyLabDisplay.js" defer="defer"/>
</head>
<body>
<form name="reassignForm" method="post" action="${ctx}/lab/CA/BC/Forward">
    <input type="hidden" name="flaggedLabs" value="${carlos:forHtmlAttribute(page.segmentId)}"/>
    <input type="hidden" name="selectedProviders" value=""/>
    <input type="hidden" name="favorites" value=""/>
    <input type="hidden" name="labType" value="BCP"/>
    <c:if test="${not empty page.safeSegmentId}">
        <input type="hidden" name="labType${carlos:forHtmlAttribute(page.safeSegmentId)}BCP" value="imNotNull"/>
    </c:if>
    <input type="hidden" name="providerNo" value="${carlos:forHtmlAttribute(page.providerNo)}"/>
</form>

<form name="acknowledgeForm" method="post" action="${ctx}/oscarMDS/UpdateStatus">
    <table class="cell-spacing-0 cell-padding-0" style="width:100%;" role="presentation">
        <tr>
            <td class="valign-top">
                <table class="cell-spacing-0 cell-padding-3" style="width:100%;" role="presentation">
                    <tr>
                        <td class="MainTableTopRowRightColumn align-left" style="width:100%;">
                            <input type="hidden" name="segmentID" value="${carlos:forHtmlAttribute(page.segmentId)}"/>
                            <input type="hidden" name="multiID" value="${carlos:forHtmlAttribute(page.multiLabId)}"/>
                            <input type="hidden" name="providerNo" value="${carlos:forHtmlAttribute(page.providerNo)}"/>
                            <input type="hidden" name="status" value="A"/>
                            <input type="hidden" name="comment" value=""/>
                            <input type="hidden" name="labType" value="BCP"/>
                            <c:if test="${page.hasProviderNo and page.reportFound}">
                                <input type="submit" value="${carlos:forHtmlAttribute(btnAcknowledge)}"
                                       data-on-click="lab.legacyDisplay.confirmAck"
                                       data-prompt-message="${carlos:forHtmlAttribute(msgComment)}"/>
                            </c:if>
                            <input type="button" class="smallButton" value="${carlos:forHtmlAttribute(btnForward)}"
                                   data-on-click="lab.legacyDisplay.popup"
                                   data-url="${carlos:forHtmlAttribute(page.forwardPickerUrl)}"
                                   data-window="providerselect" data-width="700" data-height="397"/>
                            <input type="button" value=" ${carlos:forHtmlAttribute(btnClose)} " data-on-click="close-window"/>
                            <input type="button" value=" ${carlos:forHtmlAttribute(btnPrint)} " data-on-click="print-page"/>
                            <c:if test="${page.hasDemographic}">
                                <input type="button" value="Msg"
                                       data-on-click="lab.legacyDisplay.popup"
                                       data-url="${carlos:forHtmlAttribute(page.msgUrl)}"
                                       data-window="msg" data-width="960" data-height="700"/>
                                <input type="button" value="Tickler"
                                       data-on-click="lab.legacyDisplay.popup"
                                       data-url="${carlos:forHtmlAttribute(page.ticklerUrl)}"
                                       data-window="tickler" data-width="600" data-height="450"/>
                            </c:if>
                            <c:if test="${page.hasSearchProviderNo}">
                                <input type="button" value=" ${carlos:forHtmlAttribute(btnEChart)} "
                                       data-on-click="lab.legacyDisplay.popup"
                                       data-url="${carlos:forHtmlAttribute(page.searchPatientUrl)}"
                                       data-window="searchPatientWindow" data-width="680" data-height="360"/>
                            </c:if>
                            <span class="Field2"><em>Next Appointment: <carlos:encode value="${page.nextAppointment}"/></em></span>
                        </td>
                    </tr>
                </table>

                <c:if test="${not page.reportFound or page.loadFailed}">
                    <div class="FieldData legacy-lab-alert" role="alert">
                        <c:choose>
                            <c:when test="${page.reportFound}"><fmt:message key="oscarMDS.segmentDisplay.msgLoadFailed"/></c:when>
                            <c:otherwise><fmt:message key="oscarMDS.segmentDisplay.msgReportEmpty"/></c:otherwise>
                        </c:choose>
                    </div>
                </c:if>

                <table class="cell-spacing-0 cell-padding-3 cell-borders legacy-lab-header-shell" role="presentation">
                    <c:if test="${not empty page.versions}">
                        <tr>
                            <td class="Cell align-center" colspan="2">
                                <div class="Field2">Version:&#160;&#160;
                                    <c:forEach items="${page.versions}" var="ver">
                                        <c:choose>
                                            <c:when test="${ver.current}"><carlos:encode value="${ver.label}"/>&#160;</c:when>
                                            <c:otherwise><a href="${carlos:forHtmlAttribute(ver.url)}"><carlos:encode value="${ver.label}"/></a>&#160;</c:otherwise>
                                        </c:choose>
                                    </c:forEach>
                                </div>
                            </td>
                        </tr>
                    </c:if>
                    <tr>
                        <td class="Cell align-center" style="width:66%;">
                            <div class="Field2"><fmt:message key="oscarMDS.segmentDisplay.formDetailResults"/></div>
                        </td>
                        <td class="Cell align-center" style="width:33%;">
                            <div class="Field2"><fmt:message key="oscarMDS.segmentDisplay.formResultsInfo"/></div>
                        </td>
                    </tr>
                    <tr>
                        <td class="bg-white valign-top">
                            <table class="cell-spacing-0 cell-padding-2" style="width:100%;" role="presentation">
                                <tr>
                                    <td class="valign-top align-left">
                                        <table class="cell-spacing-0 cell-padding-3" style="width:100%;" role="presentation">
                                            <tr>
                                                <td colspan="2" class="no-wrap">
                                                    <div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formPatientName"/>: </strong></div>
                                                </td>
                                                <td colspan="2" class="no-wrap">
                                                    <div class="FieldData no-wrap">
                                                        <c:choose>
                                                            <c:when test="${not page.hasSearchProviderNo}">
                                                                <button type="button" class="link-button" data-on-click="close-window"><carlos:encode value="${page.patientName}"/></button>
                                                            </c:when>
                                                            <c:otherwise>
                                                                <a href="${carlos:forHtmlAttribute(page.searchPatientUrl)}"
                                                                   data-on-click="lab.legacyDisplay.popup"
                                                                   data-window="searchPatientWindow" data-width="680" data-height="360"><carlos:encode value="${page.patientName}"/></a>
                                                            </c:otherwise>
                                                        </c:choose>
                                                    </div>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td colspan="2" class="no-wrap">
                                                    <div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formDateBirth"/>: </strong></div>
                                                </td>
                                                <td colspan="2" class="no-wrap">
                                                    <div class="FieldData no-wrap"><carlos:encode value="${page.patientDob}"/></div>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td colspan="2" class="no-wrap">
                                                    <div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formAge"/>: </strong><carlos:encode value="${page.patientAge}"/></div>
                                                </td>
                                                <td colspan="2" class="no-wrap">
                                                    <div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formSex"/>: </strong><carlos:encode value="${page.patientSex}"/></div>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td colspan="2" class="no-wrap">
                                                    <div class="FieldData"><strong>
                                                        <c:choose>
                                                            <c:when test="${page.healthNumberIsMdsId}"><fmt:message key="oscarMDS.segmentDisplay.formMDSIDNumber"/></c:when>
                                                            <c:otherwise><fmt:message key="oscarMDS.segmentDisplay.formHealthNumber"/></c:otherwise>
                                                        </c:choose>
                                                    </strong></div>
                                                </td>
                                                <td colspan="2" class="no-wrap">
                                                    <div class="FieldData no-wrap"><carlos:encode value="${page.healthNumber}"/></div>
                                                </td>
                                            </tr>
                                        </table>
                                    </td>
                                    <td class="valign-top" style="width:33%;">
                                        <table class="cell-spacing-0 cell-padding-3" style="width:100%;" role="presentation">
                                            <tr>
                                                <td class="no-wrap"><div class="FieldData align-left"><strong><fmt:message key="oscarMDS.segmentDisplay.formHomePhone"/>: </strong></div></td>
                                                <td class="no-wrap"><div class="FieldData align-left no-wrap"><carlos:encode value="${page.homePhone}"/></div></td>
                                            </tr>
                                            <tr>
                                                <td class="no-wrap"><div class="FieldData align-left"><strong><fmt:message key="oscarMDS.segmentDisplay.formWorkPhone"/>: </strong></div></td>
                                                <td class="no-wrap"><div class="FieldData align-left no-wrap">&nbsp;</div></td>
                                            </tr>
                                            <tr>
                                                <td class="no-wrap">&nbsp;</td>
                                                <td class="no-wrap">&nbsp;</td>
                                            </tr>
                                            <tr>
                                                <td class="no-wrap"><div class="FieldData align-left"><strong><fmt:message key="oscarMDS.segmentDisplay.formPatientLocation"/>: </strong></div></td>
                                                <td class="no-wrap"><div class="FieldData align-left no-wrap"><carlos:encode value="${page.patientLocation}"/></div></td>
                                            </tr>
                                        </table>
                                    </td>
                                </tr>
                            </table>
                        </td>
                        <td class="bg-white valign-top">
                            <table class="cell-spacing-0 cell-padding-1" style="width:100%;" role="presentation">
                                <tr>
                                    <td><div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formDateService"/>:</strong></div></td>
                                    <td><div class="FieldData no-wrap"><carlos:encode value="${page.serviceDate}"/></div></td>
                                </tr>
                                <tr>
                                    <td><div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formReportStatus"/>:</strong></div></td>
                                    <td><div class="FieldData no-wrap"><carlos:encode value="${page.reportStatus}"/></div></td>
                                </tr>
                                <tr>
                                    <td class="no-wrap"><div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formClientRefer"/>:</strong></div></td>
                                    <td class="no-wrap"><div class="FieldData no-wrap"><carlos:encode value="${page.docNum}"/></div></td>
                                </tr>
                                <tr>
                                    <td><div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formAccession"/>:</strong></div></td>
                                    <td><div class="FieldData no-wrap"><carlos:encode value="${page.accessionNum}"/></div></td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                    <tr>
                        <td class="bg-white" colspan="2">
                            <table class="cell-spacing-0 cell-padding-0" style="width:100%;" role="presentation">
                                <tr>
                                    <td class="bg-white">
                                        <div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formRequestingClient"/>: </strong><carlos:encode value="${page.docName}"/></div>
                                    </td>
                                    <td class="bg-white">
                                        <div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formReportToClient"/>: </strong></div>
                                    </td>
                                    <td class="bg-white align-right">
                                        <div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formCCClient"/>: </strong><carlos:encode value="${page.ccedDocs}"/></div>
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                    <c:if test="${page.showStatusSection}">
                        <tr>
                            <td class="bg-white align-center" colspan="2">
                                <c:forEach items="${page.statuses}" var="verStatus">
                                    <table class="cell-spacing-2 cell-padding-2" style="width:100%;" role="presentation">
                                        <tr>
                                            <c:if test="${verStatus.showVersionLabel}">
                                                <td class="bg-white align-center valign-top" style="width:20%;">
                                                    <div class="FieldData"><strong>Version:</strong> <carlos:encode value="${verStatus.versionLabel}"/></div>
                                                </td>
                                            </c:if>
                                            <td class="bg-white ${verStatus.showVersionLabel ? 'align-left valign-top' : 'align-center'}">
                                                <div class="FieldData">
                                                    <c:forEach items="${verStatus.acks}" var="ack">
                                                        <carlos:encode value="${ack.providerName}"/> :
                                                        <span class="legacy-lab-ack-status"><carlos:encode value="${ack.status}"/></span>
                                                        <c:if test="${ack.acknowledged}">
                                                            <carlos:encode value="${ack.timestamp}"/>,
                                                            <carlos:encode value="${ack.commentText}"/>
                                                        </c:if>
                                                        <br/>
                                                    </c:forEach>
                                                </div>
                                            </td>
                                        </tr>
                                    </table>
                                </c:forEach>
                            </td>
                        </tr>
                    </c:if>
                </table>

                <c:forEach items="${page.groups}" var="group">
                    <table class="cell-spacing-0 cell-padding-0 legacy-lab-group-bar" role="presentation">
                        <tr><td colspan="4" style="height:7px;">&nbsp;</td></tr>
                        <tr>
                            <td class="valign-bottom legacy-lab-group-title" style="width:200px;">
                                <div class="Title2"><carlos:encode value="${group.groupName}"/></div>
                            </td>
                            <td class="legacy-lab-group-title" style="width:100px;">&nbsp;</td>
                            <td style="width:9px;">&nbsp;</td>
                            <td>&nbsp;</td>
                        </tr>
                    </table>
                    <table class="cell-spacing-0 cell-padding-2 legacy-lab-results-table">
                        <thead>
                        <tr class="Field2">
                            <th scope="col" class="Cell align-center valign-bottom" style="width:25%;"><fmt:message key="oscarMDS.segmentDisplay.formTestName"/></th>
                            <th scope="col" class="Cell align-center valign-bottom" style="width:15%;"><fmt:message key="oscarMDS.segmentDisplay.formResult"/></th>
                            <th scope="col" class="Cell align-center valign-bottom" style="width:5%;"><fmt:message key="oscarMDS.segmentDisplay.formAbn"/></th>
                            <th scope="col" class="Cell align-center valign-bottom" style="width:15%;"><fmt:message key="oscarMDS.segmentDisplay.formReferenceRange"/></th>
                            <th scope="col" class="Cell align-center valign-bottom" style="width:10%;"><fmt:message key="oscarMDS.segmentDisplay.formUnits"/></th>
                            <th scope="col" class="Cell align-center valign-bottom" style="width:15%;"><fmt:message key="oscarMDS.segmentDisplay.formDateTimeCompleted"/></th>
                            <th scope="col" class="Cell align-center valign-bottom" style="width:6%;"><fmt:message key="oscarMDS.segmentDisplay.formTestLocation"/></th>
                            <th scope="col" class="Cell align-center valign-bottom" style="width:6%;"><fmt:message key="oscarMDS.segmentDisplay.formNew"/></th>
                        </tr>
                        </thead>
                        <tbody>
                        <c:forEach items="${group.rows}" var="row">
                            <c:if test="${row.isLabResult and row.showServiceHeader}">
                                <tr>
                                    <td class="valign-top align-left"><carlos:encode value="${row.serviceName}"/></td>
                                    <td colspan="7">&nbsp;</td>
                                </tr>
                            </c:if>
                            <c:if test="${row.isLabResult}">
                                <tr class="${carlos:forHtmlAttribute(row.lineClass)}">
                                    <td class="valign-top align-left">&nbsp; &nbsp; <a href="${carlos:forHtmlAttribute(row.testHistoryUrl)}"><carlos:encode value="${row.testName}"/></a></td>
                                    <td class="align-right"><carlos:encode value="${row.result}" context="htmlWithBreakMarkers"/></td>
                                    <td class="align-center"><carlos:encode value="${row.abn}"/></td>
                                    <td class="align-left"><carlos:encode value="${row.referenceRange}"/></td>
                                    <td class="align-left"><carlos:encode value="${row.units}"/></td>
                                    <td class="align-center"><carlos:encode value="${row.timeStamp}"/></td>
                                    <td class="align-center"><carlos:encode value="${row.locationId}"/></td>
                                    <td class="align-center"><carlos:encode value="${row.resultStatus}"/></td>
                                </tr>
                            </c:if>
                            <c:if test="${row.hasNotes}">
                                <tr class="${carlos:forHtmlAttribute(row.lineClass)}">
                                    <td class="valign-top align-left" colspan="8"><pre class="legacy-lab-note-pre"><carlos:encode value="${row.notes}" context="htmlWithBreakMarkers"/></pre></td>
                                </tr>
                            </c:if>
                        </c:forEach>
                        <c:forEach items="${group.headerResults}" var="msg">
                            <tr class="NormalRes">
                                <td class="valign-top align-left" colspan="8"><pre class="legacy-lab-note-pre"><carlos:encode value="${msg}" context="htmlWithBreakMarkers"/></pre></td>
                            </tr>
                        </c:forEach>
                        </tbody>
                    </table>
                </c:forEach>

                <table class="MainTableBottomRowRightColumn cell-spacing-0 cell-padding-3 legacy-lab-footer" role="presentation">
                    <tr>
                        <td class="align-left" style="width:50%;">
                            <c:if test="${page.hasProviderNo and page.reportFound}">
                                <input type="submit" value="${carlos:forHtmlAttribute(btnAcknowledge)}"
                                       data-on-click="lab.legacyDisplay.confirmAck"
                                       data-prompt-message="${carlos:forHtmlAttribute(msgComment)}"/>
                            </c:if>
                            <input type="button" class="smallButton" value="${carlos:forHtmlAttribute(btnForward)}"
                                   data-on-click="lab.legacyDisplay.popup"
                                   data-url="${carlos:forHtmlAttribute(page.forwardPickerUrl)}"
                                   data-window="providerselect" data-width="700" data-height="397"/>
                            <input type="button" value=" ${carlos:forHtmlAttribute(btnClose)} " data-on-click="close-window"/>
                            <input type="button" value=" ${carlos:forHtmlAttribute(btnPrint)} " data-on-click="print-page"/>
                            <c:if test="${page.hasDemographic}">
                                <input type="button" value="Msg"
                                       data-on-click="lab.legacyDisplay.popup"
                                       data-url="${carlos:forHtmlAttribute(page.msgUrl)}"
                                       data-window="msg" data-width="960" data-height="700"/>
                                <input type="button" value="Tickler"
                                       data-on-click="lab.legacyDisplay.popup"
                                       data-url="${carlos:forHtmlAttribute(page.ticklerUrl)}"
                                       data-window="tickler" data-width="600" data-height="450"/>
                            </c:if>
                            <c:if test="${page.hasSearchProviderNo}">
                                <input type="button" value=" ${carlos:forHtmlAttribute(btnEChart)} "
                                       data-on-click="lab.legacyDisplay.popup"
                                       data-url="${carlos:forHtmlAttribute(page.searchPatientUrl)}"
                                       data-window="searchPatientWindow" data-width="680" data-height="360"/>
                            </c:if>
                        </td>
                        <td class="valign-middle align-left" style="width:50%;">
                            <span class="Field2"><em><fmt:message key="oscarMDS.segmentDisplay.msgReportEnd"/></em></span>
                        </td>
                    </tr>
                </table>
            </td>
        </tr>
    </table>
</form>
</body>
</html>
