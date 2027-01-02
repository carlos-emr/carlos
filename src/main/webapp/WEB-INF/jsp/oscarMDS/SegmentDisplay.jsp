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
    Legacy MDS lab report viewer rendered by LabDisplayController#showMds.
    Model attribute `page` (MdsSegmentDisplayViewModel) is assembled by MdsSegmentDisplayViewModelAssembler.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="oscarMDS.segmentDisplay.msgComment" var="msgCommentPrompt"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><carlos:encode value="${page.patientName}"/> - <fmt:message key="oscarMDS.segmentDisplay.title"/></title>
    <carlos:stylesheet href="/oscarMDS/encounterStyles.css"/>
    <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/mds/segmentDisplay.js" defer="defer"/>
    <style>
        @media print {
            .DoNotPrint {
                display: none;
            }
        }
        .mds-report-wrapper {
            padding: 0 1rem;
        }
        .mds-row-highlight {
            background-color: #FFCC00;
        }
        .mds-patient-table {
            border-color: #999999;
            background-color: #ffffff;
        }
        .mds-highlight-table {
            background-color: #FFCC00;
        }
    </style>
</head>
<body>
<div class="mds-report-wrapper"
     data-start="mds.segmentDisplay"
     data-context-path="${pageContext.request.contextPath}"
     data-segment-id="${carlos:forHtmlAttribute(page.segmentId)}"
     data-comment-prompt="${carlos:forHtmlAttribute(msgCommentPrompt)}">

    <form name="reassignForm" method="post" action="${pageContext.request.contextPath}/oscarMDS/Forward">
        <input type="hidden" name="flaggedLabs" value="${carlos:forHtmlAttribute(page.segmentId)}"/>
        <input type="hidden" name="selectedProviders" value=""/>
        <input type="hidden" name="labType" value="MDS"/>
        <input type="hidden" name="segmentID" value="${carlos:forHtmlAttribute(page.segmentId)}"/>
        <input type="hidden" name="providerNo" value="${carlos:forHtmlAttribute(page.providerNo)}"/>
        <input type="hidden" name="searchProviderNo" value="${carlos:forHtmlAttribute(page.searchProviderNo)}"/>
        <input type="hidden" name="status" value="${carlos:forHtmlAttribute(page.status)}"/>
    </form>

    <form name="acknowledgeForm" method="post" action="${pageContext.request.contextPath}/oscarMDS/UpdateStatus">
        <input type="hidden" name="segmentID" value="${carlos:forHtmlAttribute(page.segmentId)}"/>
        <input type="hidden" name="multiID" value="${carlos:forHtmlAttribute(page.multiLabId)}"/>
        <input type="hidden" name="providerNo" value="${carlos:forHtmlAttribute(page.providerNo)}"/>
        <input type="hidden" name="status" value="A"/>
        <input type="hidden" name="comment" value=""/>
        <input type="hidden" name="labType" value="MDS"/>

        <table style="width: 100%; height: 100%; border: 0;" role="presentation">
            <tr>
                <td style="vertical-align: top;">
                    <table style="width: 100%; border: 0;" class="MainTableTopRowRightColumn" role="presentation">
                        <tr>
                            <td style="text-align: left; width: 100%;">
                                <table style="width: 100%; border: 0;" role="presentation">
                                    <tr>
                                        <td style="text-align: left; width: 50%;" class="DoNotPrint">
                                            <c:if test="${page.showAcknowledge}">
                                                <input type="submit"
                                                       value="<fmt:message key='oscarMDS.segmentDisplay.btnAcknowledge'/>"
                                                       data-on-click="mds.segmentDisplay.acknowledge">
                                            </c:if>
                                            <input type="button" class="smallButton"
                                                   value="<fmt:message key='oscarMDS.index.btnForward'/>"
                                                   data-on-click="mds.segmentDisplay.popup"
                                                   data-height="397" data-width="700"
                                                   data-window="providerselect"
                                                   data-url="${pageContext.request.contextPath}/oscarMDS/ViewSelectProvider?docId=${carlos:forUriComponent(page.segmentId)}&amp;providerNo=${carlos:forUriComponent(page.providerNo)}&amp;searchProviderNo=${carlos:forUriComponent(page.searchProviderNo)}&amp;status=${carlos:forUriComponent(page.status)}">
                                            <input type="button"
                                                   value=" <fmt:message key='global.btnClose'/> "
                                                   data-on-click="close-window">
                                            <input type="button"
                                                   value=" <fmt:message key='global.btnPrint'/> "
                                                   data-on-click="print-page">
                                            <c:if test="${page.hasDemo}">
                                                <input type="button" value="Msg"
                                                       data-on-click="mds.segmentDisplay.popupUrl"
                                                       data-height="700" data-width="960"
                                                       data-window="msg"
                                                       data-url="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.msgUrl)}"/>
                                                <input type="button" value="Tickler"
                                                       data-on-click="mds.segmentDisplay.popupUrl"
                                                       data-height="450" data-width="600"
                                                       data-window="tickler"
                                                       data-url="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.ticklerUrl)}"/>
                                            </c:if>
                                            <c:choose>
                                                <c:when test="${page.calledFromEChart}">
                                                    <input type="button"
                                                           value=" <fmt:message key='oscarMDS.segmentDisplay.btnEChart'/> "
                                                           data-on-click="close-window">
                                                </c:when>
                                                <c:otherwise>
                                                    <input type="button"
                                                           value=" <fmt:message key='oscarMDS.segmentDisplay.btnEChart'/> "
                                                           data-on-click="mds.segmentDisplay.popup"
                                                           data-height="360" data-width="680"
                                                           data-window="searchPatientWindow"
                                                           data-url="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.patientSearchUrl)}">
                                                </c:otherwise>
                                            </c:choose>
                                        </td>
                                        <td style="text-align: right; width: 50%;" class="Field2">
                                            <c:if test="${page.hasDemo}">
                                                <a href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.apptHistoryUrl)}"
                                                   data-on-click="open-window"
                                                   data-window="apptHistory"
                                                   data-window-size="900x400">
                                                    <fmt:message key="oscarMDS.segmentDisplay.formNextAppointment"/>:
                                                    <carlos:encode value="${page.nextAppointment}"/>
                                                </a>
                                            </c:if>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                    </table>

                    <c:if test="${page.loadFailed}">
                        <div id="mdsLoadFailed" role="alert"
                             style="margin:6px 0;padding:8px 10px;border:2px solid #990000;background:#ffecec;color:#660000;font-weight:bold;">
                            <fmt:message key="oscarMDS.segmentDisplay.msgLoadFailed"/>
                        </div>
                    </c:if>

                    <table style="width: 100%; border: 1px solid #999999;" class="mds-patient-table" role="presentation">
                        <tr>
                            <td style="width: 66%;" class="MainTableTopRowRightColumn">
                                <table style="width: 100%; border: 0;" role="presentation">
                                    <tr>
                                        <td style="text-align: left;" class="FieldData">
                                            <strong><fmt:message key="oscarMDS.segmentDisplay.formPatientName"/>:</strong>
                                            <a href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.patientSearchUrl)}"
                                               data-on-click="open-window"
                                               data-window="searchPatientWindow"
                                               data-window-size="680x360"><carlos:encode value="${page.patientName}"/></a>
                                        </td>
                                        <td style="text-align: left;" class="FieldData">
                                            <strong><fmt:message key="oscarMDS.segmentDisplay.formSex"/>:</strong>
                                            <carlos:encode value="${page.sex}"/>
                                        </td>
                                        <td style="text-align: left;" class="FieldData">
                                            <strong><fmt:message key="${carlos:forHtmlAttribute(page.healthNumberLabelKey)}"/>:</strong>
                                            <carlos:encode value="${page.healthNumber}"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td style="text-align: left;" class="FieldData">
                                            <strong><fmt:message key="oscarMDS.segmentDisplay.formDateBirth"/>:</strong>
                                            <carlos:encode value="${page.dob}"/>
                                        </td>
                                        <td style="text-align: left;" class="FieldData">
                                            <strong><fmt:message key="oscarMDS.segmentDisplay.formAge"/>:</strong>
                                            <carlos:encode value="${page.age}"/>
                                        </td>
                                        <td style="text-align: left;" class="FieldData">
                                            <strong><fmt:message key="oscarMDS.segmentDisplay.formHomePhone"/>:</strong>
                                            <carlos:encode value="${page.homePhone}"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td style="text-align: left;" class="FieldData">
                                            <strong><fmt:message key="oscarMDS.segmentDisplay.formWorkPhone"/>:</strong>
                                            <carlos:encode value="${page.workPhone}"/>
                                        </td>
                                        <td style="text-align: left;" class="FieldData" colspan="2">
                                            <strong><fmt:message key="oscarMDS.segmentDisplay.formPatientLocation"/>:</strong>
                                            <carlos:encode value="${page.patientLocation}"/>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                            <td style="width: 34%;" class="MainTableTopRowRightColumn">
                                <table style="width: 100%; border: 0;" role="presentation">
                                    <tr>
                                        <td style="text-align: left;" class="FieldData">
                                            <strong><fmt:message key="oscarMDS.segmentDisplay.formDateService"/>:</strong>
                                            <carlos:encode value="${page.reportDate}"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td style="text-align: left;" class="FieldData">
                                            <strong><fmt:message key="oscarMDS.segmentDisplay.formReportStatus"/>:</strong>
                                            <carlos:encode value="${page.reportStatus}"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td style="text-align: left;" class="FieldData">
                                            <strong><fmt:message key="oscarMDS.segmentDisplay.formClientRefer"/>:</strong>
                                            <carlos:encode value="${page.clientNo}"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td style="text-align: left;" class="FieldData">
                                            <strong><fmt:message key="oscarMDS.segmentDisplay.formAccession"/>:</strong>
                                            <carlos:encode value="${page.accessionNo}"/>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr>
                            <td colspan="2" class="FieldData">
                                <strong><fmt:message key="oscarMDS.segmentDisplay.formRequestingClient"/>:</strong>
                                <carlos:encode value="${page.referringDoctor}"/>
                                &nbsp;&nbsp;
                                <strong><fmt:message key="oscarMDS.segmentDisplay.formReportToClient"/>:</strong>
                                <carlos:encode value="${page.admittingDoctor}"/>
                                &nbsp;&nbsp;
                                <strong><fmt:message key="oscarMDS.segmentDisplay.formCCClient"/>:</strong>
                                <carlos:encode value="${page.consultingDoctor}"/>
                            </td>
                        </tr>
                    </table>

                    <c:if test="${not empty page.versions}">
                        <table style="width: 100%; border: 0;" class="MainTableTopRowRightColumn" role="presentation">
                            <tr>
                                <td class="Field2">
                                    <c:forEach var="ver" items="${page.versions}">
                                        <c:choose>
                                            <c:when test="${ver.current}">
                                                <strong>v<carlos:encode value="${ver.versionNumber}"/></strong>&nbsp;
                                            </c:when>
                                            <c:otherwise>
                                                <a href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(ver.url)}">v<carlos:encode value="${ver.versionNumber}"/></a>&nbsp;
                                            </c:otherwise>
                                        </c:choose>
                                    </c:forEach>
                                </td>
                            </tr>
                        </table>
                    </c:if>

                    <c:forEach var="versionStatus" items="${page.statusHistory}">
                        <table style="width: 100%; border: 0;" class="MainTableTopRowRightColumn" role="presentation">
                            <c:if test="${versionStatus.loadFailedOlder}">
                                <tr>
                                    <td class="FieldData" style="color:#660000;font-weight:bold;">
                                        v<carlos:encode value="${versionStatus.versionNumber}"/>:
                                        <fmt:message key="oscarMDS.segmentDisplay.msgLoadFailed"/>
                                    </td>
                                </tr>
                            </c:if>
                            <c:forEach var="entry" items="${versionStatus.entries}">
                                <tr>
                                    <td class="FieldData">
                                        <c:if test="${versionStatus.showVersionLabel}">
                                            <strong>v<carlos:encode value="${versionStatus.versionNumber}"/></strong>
                                        </c:if>
                                        <carlos:encode value="${entry.providerName}"/>
                                        <c:choose>
                                            <c:when test="${entry.acknowledged}">
                                                <span style="color:red;"><carlos:encode value="${entry.status}"/></span>
                                            </c:when>
                                            <c:otherwise>
                                                <carlos:encode value="${entry.status}"/>
                                            </c:otherwise>
                                        </c:choose>
                                        <carlos:encode value="${entry.timestamp}"/>
                                        <carlos:encode value="${entry.commentText}"/>
                                    </td>
                                </tr>
                            </c:forEach>
                        </table>
                    </c:forEach>

                    <c:forEach var="section" items="${page.sections}">
                        <c:choose>
                            <c:when test="${section.microbiology}">
                                <table style="width: 100%; background-color: #003399; border: 0;<c:if test='${section.index > 0}'> page-break-before: always;</c:if>"
                                       cellpadding="0" cellspacing="0" role="presentation">
                                    <tr>
                                        <td colspan="4" style="height: 7px;">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td style="background-color: #FFCC00; width: 200px; height: 22px; vertical-align: bottom;">
                                            <div class="Title2"><fmt:message key="oscarMDS.segmentDisplay.msgMicrobiology"/></div>
                                        </td>
                                        <td style="text-align: right; background-color: #FFCC00; width: 100px;">&nbsp;</td>
                                        <td style="width: 9px;">&nbsp;</td>
                                        <td>&nbsp;</td>
                                    </tr>
                                </table>
                                <table style="width: 100%; border: 0; background-color: #CCCCFF;" cellspacing="0" cellpadding="2" class="tblDiscs">
                                    <tr class="Field2">
                                        <td style="width: 25%; text-align: center; vertical-align: bottom;" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formTestName"/></td>
                                        <td style="width: 15%; text-align: center; vertical-align: bottom;" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formResult"/></td>
                                        <td style="width: 5%; text-align: center; vertical-align: bottom;" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formAbn"/></td>
                                        <td style="width: 15%; text-align: center; vertical-align: bottom;" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formReferenceRange"/></td>
                                        <td style="width: 10%; text-align: center; vertical-align: bottom;" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formUnits"/></td>
                                        <td style="width: 15%; text-align: center; vertical-align: bottom;" class="Cell">&nbsp;</td>
                                        <td style="width: 6%; text-align: center; vertical-align: bottom;" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formTestLocation"/></td>
                                        <td style="width: 6%; text-align: center; vertical-align: bottom;" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formNew"/></td>
                                    </tr>
                                    <c:forEach var="heading" items="${section.headings}">
                                        <tr class="NormalRes">
                                            <td style="text-align: center;" colspan="8">
                                                <c:choose>
                                                    <c:when test="${empty heading}">&nbsp;</c:when>
                                                    <c:otherwise><carlos:encode value="${heading}"/></c:otherwise>
                                                </c:choose>
                                            </td>
                                        </tr>
                                    </c:forEach>
                                    <c:forEach var="block" items="${section.blocks}">
                                        <c:choose>
                                            <c:when test="${block.sensitivityMatrix}">
                                                <tr class="NormalRes">
                                                    <td colspan="8" style="text-align: center;">
                                                        <strong><fmt:message key="oscarMDS.segmentDisplay.msgCultureAndSensitivity"/></strong>
                                                    </td>
                                                </tr>
                                                <tr class="NormalRes">
                                                    <td>&nbsp;</td>
                                                    <c:forEach var="org" items="${block.organisms}">
                                                        <td style="text-align: center;"><strong><carlos:encode value="${org}"/></strong></td>
                                                    </c:forEach>
                                                    <td colspan="${carlos:forHtmlAttribute(block.trailingColspan)}">&nbsp;</td>
                                                </tr>
                                                <c:forEach var="abx" items="${block.antibioticRows}" varStatus="abxStatus">
                                                    <tr class="NormalRes ${abxStatus.index % 2 == 1 ? 'mds-row-highlight' : ''}">
                                                        <td><carlos:encode value="${abx.name}"/></td>
                                                        <c:forEach var="val" items="${abx.values}">
                                                            <td style="text-align: center;"><carlos:encode value="${val}"/></td>
                                                        </c:forEach>
                                                        <td colspan="${carlos:forHtmlAttribute(block.trailingColspan)}">&nbsp;</td>
                                                    </tr>
                                                </c:forEach>
                                            </c:when>
                                            <c:otherwise>
                                                <c:set var="res" value="${block.resultRow}"/>
                                                <tr class="${carlos:forHtmlAttribute(res.cssClass)} ${res.alternateRow ? 'mds-row-highlight' : ''}">
                                                    <td style="vertical-align: top; text-align: left;"><carlos:encode value="${res.testName}"/></td>
                                                    <c:choose>
                                                        <c:when test="${res.lineContinued}">
                                                            <c:forEach var="note" items="${res.notes}" varStatus="noteStatus">
                                                                <c:if test="${noteStatus.first}">
                                                                    <td style="text-align: left;" colspan="5"><carlos:encode value="${note}"/></td>
                                                                    <td style="text-align: center;"><carlos:encode value="${res.labId}"/></td>
                                                                    <td style="text-align: center;"><carlos:encode value="${res.resultStatus}"/></td>
                                                                </c:if>
                                                            </c:forEach>
                                                        </c:when>
                                                        <c:otherwise>
                                                            <td style="text-align: left;"><carlos:encode value="${res.observationValue}"/></td>
                                                            <td style="text-align: center;"><carlos:encode value="${res.abnormalFlags}"/></td>
                                                            <td style="text-align: left;"><carlos:encode value="${res.referenceRange}"/></td>
                                                            <td style="text-align: left;"><carlos:encode value="${res.units}"/></td>
                                                            <td style="text-align: center;">&nbsp;</td>
                                                            <td style="text-align: center;"><carlos:encode value="${res.labId}"/></td>
                                                            <td style="text-align: center;"><carlos:encode value="${res.resultStatus}"/></td>
                                                        </c:otherwise>
                                                    </c:choose>
                                                </tr>
                                                <c:forEach var="note" items="${res.notes}" varStatus="noteStatus">
                                                    <c:if test="${!res.lineContinued || !noteStatus.first}">
                                                        <tr class="${carlos:forHtmlAttribute(res.cssClass)} ${res.alternateRow ? 'mds-row-highlight' : ''}">
                                                            <td>&nbsp;</td>
                                                            <td style="text-align: left;" colspan="5"><carlos:encode value="${note}"/></td>
                                                            <td>&nbsp;</td>
                                                            <td>&nbsp;</td>
                                                        </tr>
                                                    </c:if>
                                                </c:forEach>
                                            </c:otherwise>
                                        </c:choose>
                                    </c:forEach>
                                    <c:if test="${section.deletedOnly}">
                                        <tr>
                                            <td colspan="9" style="text-align: center;"><i>--- results deleted ---</i></td>
                                        </tr>
                                    </c:if>
                                </table>
                            </c:when>
                            <c:otherwise>
                                <table style="page-break-inside: avoid; width: 100%; background-color: #003399; border: 0;"
                                       cellpadding="0" cellspacing="0" role="presentation">
                                    <tr>
                                        <td colspan="4" style="height: 7px;">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td style="background-color: #FFCC00; width: 200px; height: 22px; vertical-align: bottom;">
                                            <div class="Title2"><carlos:encode value="${section.reportFlag}"/></div>
                                        </td>
                                        <td style="text-align: right; background-color: #FFCC00; width: 100px;">&nbsp;</td>
                                        <td style="width: 9px;">&nbsp;</td>
                                        <td>&nbsp;</td>
                                    </tr>
                                </table>
                                <table style="width: 100%; border: 0; background-color: #CCCCFF;" cellspacing="0" cellpadding="2" class="tblDiscs">
                                    <tr class="Field2">
                                        <td style="width: 25%; text-align: center; vertical-align: bottom;" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formTestName"/></td>
                                        <td style="width: 15%; text-align: center; vertical-align: bottom;" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formResult"/></td>
                                        <td style="width: 5%; text-align: center; vertical-align: bottom;" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formAbn"/></td>
                                        <td style="width: 15%; text-align: center; vertical-align: bottom;" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formReferenceRange"/></td>
                                        <td style="width: 10%; text-align: center; vertical-align: bottom;" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formUnits"/></td>
                                        <td style="width: 15%; text-align: center; vertical-align: bottom;" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formDateTimeCompleted"/></td>
                                        <td style="width: 6%; text-align: center; vertical-align: bottom;" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formTestLocation"/></td>
                                        <td style="width: 6%; text-align: center; vertical-align: bottom;" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formNew"/></td>
                                    </tr>
                                    <c:forEach var="heading" items="${section.headings}">
                                        <tr class="NormalRes">
                                            <td style="text-align: center;" colspan="8">
                                                <c:choose>
                                                    <c:when test="${empty heading}">&nbsp;</c:when>
                                                    <c:otherwise><carlos:encode value="${heading}"/></c:otherwise>
                                                </c:choose>
                                            </td>
                                        </tr>
                                    </c:forEach>
                                    <c:forEach var="block" items="${section.blocks}">
                                        <c:set var="res" value="${block.resultRow}"/>
                                        <tr class="${carlos:forHtmlAttribute(res.cssClass)} ${res.alternateRow ? 'mds-row-highlight' : ''}">
                                            <td style="vertical-align: top; text-align: left;">
                                                <a href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(res.valuesUrl)}"><carlos:encode value="${res.testName}"/></a>
                                            </td>
                                            <c:choose>
                                                <c:when test="${res.lineContinued}">
                                                    <c:forEach var="note" items="${res.notes}" varStatus="noteStatus">
                                                        <c:if test="${noteStatus.first}">
                                                            <td style="text-align: left;" colspan="5"><carlos:encode value="${note}"/></td>
                                                            <td style="text-align: center;"><carlos:encode value="${res.labId}"/></td>
                                                            <td style="text-align: center;"><carlos:encode value="${res.resultStatus}"/></td>
                                                        </c:if>
                                                    </c:forEach>
                                                </c:when>
                                                <c:otherwise>
                                                    <td style="text-align: right;"><carlos:encode value="${res.observationValue}"/></td>
                                                    <td style="text-align: center;"><carlos:encode value="${res.abnormalFlags}"/></td>
                                                    <td style="text-align: left;"><carlos:encode value="${res.referenceRange}"/></td>
                                                    <td style="text-align: left;"><carlos:encode value="${res.units}"/></td>
                                                    <td style="text-align: center;"><carlos:encode value="${res.timeStamp}"/></td>
                                                    <td style="text-align: center;"><carlos:encode value="${res.labId}"/></td>
                                                    <td style="text-align: center;"><carlos:encode value="${res.resultStatus}"/></td>
                                                </c:otherwise>
                                            </c:choose>
                                        </tr>
                                        <c:forEach var="note" items="${res.notes}" varStatus="noteStatus">
                                            <c:if test="${!res.lineContinued || !noteStatus.first}">
                                                <tr class="${carlos:forHtmlAttribute(res.cssClass)} ${res.alternateRow ? 'mds-row-highlight' : ''}">
                                                    <td>&nbsp;</td>
                                                    <td style="text-align: left;" colspan="5"><carlos:encode value="${note}"/></td>
                                                    <td>&nbsp;</td>
                                                    <td>&nbsp;</td>
                                                </tr>
                                            </c:if>
                                        </c:forEach>
                                    </c:forEach>
                                    <c:if test="${section.deletedOnly}">
                                        <tr>
                                            <td colspan="9" style="text-align: center;"><i>--- results deleted ---</i></td>
                                        </tr>
                                    </c:if>
                                </table>
                            </c:otherwise>
                        </c:choose>
                    </c:forEach>

                    <table style="width: 100%; border: 0;" class="MainTableBottomRowRightColumn DoNotPrint" role="presentation">
                        <tr>
                            <td style="text-align: left; width: 50%;">
                                <c:if test="${page.showAcknowledge}">
                                    <input type="submit"
                                           value="<fmt:message key='oscarMDS.segmentDisplay.btnAcknowledge'/>"
                                           data-on-click="mds.segmentDisplay.acknowledge">
                                </c:if>
                                <input type="button" class="smallButton"
                                       value="<fmt:message key='oscarMDS.index.btnForward'/>"
                                       data-on-click="mds.segmentDisplay.popup"
                                       data-height="397" data-width="700"
                                       data-window="providerselect"
                                       data-url="${pageContext.request.contextPath}/oscarMDS/ViewSelectProvider?docId=${carlos:forUriComponent(page.segmentId)}&amp;providerNo=${carlos:forUriComponent(page.providerNo)}&amp;searchProviderNo=${carlos:forUriComponent(page.searchProviderNo)}&amp;status=${carlos:forUriComponent(page.status)}">
                                <input type="button"
                                       value=" <fmt:message key='global.btnClose'/> "
                                       data-on-click="close-window">
                                <input type="button"
                                       value=" <fmt:message key='global.btnPrint'/> "
                                       data-on-click="print-page">
                                <c:if test="${page.hasDemo}">
                                    <input type="button" value="Msg"
                                           data-on-click="mds.segmentDisplay.popupUrl"
                                           data-height="700" data-width="960"
                                           data-window="msg"
                                           data-url="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.msgUrl)}"/>
                                    <input type="button" value="Tickler"
                                           data-on-click="mds.segmentDisplay.popupUrl"
                                           data-height="450" data-width="600"
                                           data-window="tickler"
                                           data-url="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.ticklerUrl)}"/>
                                </c:if>
                                <c:choose>
                                    <c:when test="${page.calledFromEChart}">
                                        <input type="button"
                                               value=" <fmt:message key='oscarMDS.segmentDisplay.btnEChart'/> "
                                               data-on-click="close-window">
                                    </c:when>
                                    <c:otherwise>
                                        <input type="button"
                                               value=" <fmt:message key='oscarMDS.segmentDisplay.btnEChart'/> "
                                               data-on-click="mds.segmentDisplay.popup"
                                               data-height="360" data-width="680"
                                               data-window="searchPatientWindow"
                                               data-url="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.patientSearchUrl)}">
                                    </c:otherwise>
                                </c:choose>
                            </td>
                        </tr>
                    </table>
                </td>
            </tr>
        </table>
    </form>
</div>
</body>
</html>
