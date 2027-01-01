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
<fmt:setLocale value="${page.locale}"/>
<fmt:setBundle basename="oscarResources"/>
<c:choose>
    <c:when test="${page.unreadable}">
        <div class="alert alert-warning" role="alert" data-testid="lab-unreadable"><fmt:message key="oscarMDS.segmentDisplay.msgUnreadable"/></div>
    </c:when>
    <c:otherwise>
        <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/lab/labDisplayAjax.js" defer="defer"/>
        <fmt:message key="oscarMDS.segmentDisplay.btnAcknowledge" var="btnAcknowledge"/>
        <fmt:message key="oscarMDS.segmentDisplay.btnComment" var="btnComment"/>
        <fmt:message key="oscarMDS.index.btnForward" var="btnForward"/>
        <fmt:message key="global.btnPrint" var="btnPrint"/>
        <fmt:message key="oscarMDS.segmentDisplay.btnEChart" var="btnEChart"/>
        <div id="labdoc_${carlos:forHtmlAttribute(page.segmentId)}"
             data-lab-ajax-settings="${carlos:forJsonAttribute(page.settings)}">
            <c:if test="${page.printError}">
                <div class="alert alert-danger" role="alert">The lab could not be printed due to an error. Please see the server logs for more detail.</div>
            </c:if>
            <c:if test="${page.cmlVersionChainUnavailable}">
                <div class="alert alert-warning" role="alert" data-carlos-cml-chain="unavailable"><fmt:message key="cml.versionChain.unavailable"/></div>
                <fieldset disabled style="border:0;margin:0;padding:0;">
            </c:if>

            <form name="reassignForm_${carlos:forHtmlAttribute(page.segmentId)}" method="post" action="">
                <input type="hidden" name="flaggedLabs" value="${carlos:forHtmlAttribute(page.segmentId)}"/>
                <input type="hidden" name="selectedProviders" value=""/>
                <input type="hidden" name="labType" value="HL7"/>
                <input type="hidden" name="labType${carlos:forHtmlAttribute(page.segmentId)}HL7" value="imNotNull"/>
                <input type="hidden" name="providerNo" id="providerNo" value="${carlos:forHtmlAttribute(page.providerNo)}"/>
                <input type="hidden" name="ajax" value="yes"/>
            </form>

            <form name="labLabelForm" id="labLabelForm${carlos:forHtmlAttribute(page.segmentId)}" method="post"
                  action="" data-on-submit="labAjax.labelForm">
                <input type="hidden" id="labNum" name="lab_no" value="${carlos:forHtmlAttribute(page.labNo)}"/>
                <input type="hidden" id="label" name="label" value="${carlos:forHtmlAttribute(page.label)}"/>
            </form>

            <form name="acknowledgeForm" id="acknowledgeForm_${carlos:forHtmlAttribute(page.segmentId)}"
                  method="post" action="" data-on-submit="labAjax.noSubmit">
                <table style="width:100%; border:0; border-spacing:0;" role="presentation">
                    <tr>
                        <td style="vertical-align:top;">
                            <table style="width:100%; border:0; border-spacing:0;" role="presentation">
                                <tr>
                                    <td class="MainTableTopRowRightColumn" style="text-align:left; width:100%;">
                                        <input type="hidden" name="segmentID" value="${carlos:forHtmlAttribute(page.segmentId)}"/>
                                        <input type="hidden" name="multiID" value="${carlos:forHtmlAttribute(page.multiLabId)}"/>
                                        <input type="hidden" name="providerNo" value="${carlos:forHtmlAttribute(page.providerNo)}"/>
                                        <input type="hidden" name="status" value="${carlos:forHtmlAttribute(page.labStatus)}"
                                               id="status_${carlos:forHtmlAttribute(page.segmentId)}"/>
                                        <input type="hidden" name="comment" value=""
                                               id="comment_${carlos:forHtmlAttribute(page.segmentId)}"/>
                                        <input type="hidden" name="labType" value="HL7"/>
                                        <input type="hidden" name="ajaxcall" value="yes"/>
                                        <input type="hidden" id="demoName${carlos:forHtmlAttribute(page.segmentId)}"
                                               value="${carlos:forHtmlAttribute(page.demoNameEncoded)}"/>

                                        <c:if test="${not page.ackFlag}">
                                            <input type="button" value="${carlos:forHtmlAttribute(btnAcknowledge)}"
                                                   data-on-click="labAjax.ack"/>
                                            <input type="button" value="${carlos:forHtmlAttribute(btnComment)}"
                                                   data-on-click="labAjax.comment"/>
                                        </c:if>
                                        <input type="button" class="smallButton" value="${carlos:forHtmlAttribute(btnForward)}"
                                               data-on-click="labAjax.forward"
                                               data-url="${carlos:forHtmlAttribute(page.forwardPickerUrl)}"/>
                                        <input type="button" value=" ${carlos:forHtmlAttribute(btnPrint)} "
                                               data-on-click="labAjax.print"/>
                                        <input type="button" value="Msg" data-on-click="labAjax.action" data-action="msgLab"/>
                                        <input type="button" value="Tickler" data-on-click="labAjax.action" data-action="ticklerLab"/>
                                        <c:if test="${page.hasSearchProviderNo}">
                                            <input type="button" value=" ${carlos:forHtmlAttribute(btnEChart)} "
                                                   data-on-click="labAjax.popup"
                                                   data-url="${carlos:forHtmlAttribute(page.searchPatientUrl)}"
                                                   data-window="searchPatientWindow" data-width="680" data-height="360"/>
                                        </c:if>
                                        <input type="button" value="Req# ${carlos:forHtmlAttribute(page.reqTableId)}"
                                               title="Link to Requisition"
                                               data-on-click="labAjax.linkReq"
                                               data-url="${carlos:forHtmlAttribute(page.linkReqUrl)}"/>
                                        <c:if test="${page.recall}">
                                            <input type="button" value="Recall" data-on-click="labAjax.action" data-action="msgLabRecall"/>
                                        </c:if>

                                        <button type="button" id="createLabel" value="Label"
                                                data-on-click="labAjax.createLabel"${page.labelEmpty ? ' style="background-color:#6699FF;"' : ''}>Label</button>
                                        <button type="button" id="removeLabel_${carlos:forHtmlAttribute(page.segmentId)}"
                                                data-on-click="labAjax.removeLabel"${page.labelEmpty ? ' hidden' : ''}><fmt:message key="oscarMDS.segmentDisplay.btnRemoveLabel"/></button>
                                        <input type="text" id="label_${carlos:forHtmlAttribute(page.segmentId)}" name="label" value="" aria-label="Label"/>

                                        <c:if test="${page.showDiscipline}">
                                            <div class="text-break" data-testid="lab-discipline">
                                                <strong><fmt:message key="oscarMDS.index.msgDiscipline"/></strong>
                                                <span><carlos:encode value="${page.discipline}"/></span>
                                            </div>
                                        </c:if>
                                        <span id="labelspan_${carlos:forHtmlAttribute(page.segmentId)}" class="Field2"><em>Label: <carlos:encode value="${page.labelDisplay}"/> </em></span>
                                        <span class="Field2" id="labNextAppointment${carlos:forHtmlAttribute(page.segmentId)}"><em>Next Appointment: <carlos:encode value="${page.nextAppointment}"/></em></span>
                                    </td>
                                </tr>
                            </table>

                            <table style="width:100%; border:1px solid #bfcbe3; border-spacing:0; background-color:#9999CC;" role="presentation">
                                <c:if test="${not empty page.versionLinks}">
                                    <tr>
                                        <td class="Cell" colspan="2" style="text-align:center;">
                                            <div class="Field2">Version:&#160;&#160;
                                                <c:forEach items="${page.versionLinks}" var="ver">
                                                    <c:choose>
                                                        <c:when test="${ver.current}"><carlos:encode value="${ver.label}"/>&#160;</c:when>
                                                        <c:otherwise>
                                                            <a href="${carlos:forHtmlAttribute(ver.url)}"
                                                               data-on-click="labAjax.popup"
                                                               data-window="labVersion" data-width="950" data-height="850"><carlos:encode value="${ver.label}"/></a>&#160;
                                                        </c:otherwise>
                                                    </c:choose>
                                                </c:forEach>
                                            </div>
                                        </td>
                                    </tr>
                                </c:if>
                                <tr>
                                    <td style="width:66%; text-align:center;" class="Cell">
                                        <div class="Field2"><fmt:message key="oscarMDS.segmentDisplay.formDetailResults"/></div>
                                    </td>
                                    <td style="width:33%; text-align:center;" class="Cell">
                                        <div class="Field2"><fmt:message key="oscarMDS.segmentDisplay.formResultsInfo"/></div>
                                    </td>
                                </tr>
                                <tr>
                                    <td style="background-color:white; vertical-align:top;">
                                        <table style="width:100%; border:0; border-spacing:0;" role="presentation">
                                            <tr>
                                                <td style="width:67%; vertical-align:top;">
                                                    <table id="DemoTable${carlos:forHtmlAttribute(page.segmentId)}"
                                                           style="width:100%; border:0; border-spacing:0;${page.unmatchedPatient ? ' background-color:orange;' : ''}"
                                                           role="presentation"
                                                           <c:if test="${page.hasSearchProviderNo}"> data-search-provider-no="${carlos:forHtmlAttribute(page.searchProviderNo)}"</c:if>>
                                                        <tr>
                                                            <td style="white-space:nowrap;"><div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formPatientName"/>: </strong></div></td>
                                                            <td style="white-space:nowrap;">
                                                                <div class="FieldData" style="white-space:nowrap;">
                                                                    <c:choose>
                                                                        <c:when test="${not page.hasSearchProviderNo}">
                                                                            <button type="button" class="link-button" data-on-click="close-window"><carlos:encode value="${page.patientName}"/></button>
                                                                        </c:when>
                                                                        <c:otherwise>
                                                                            <a href="${carlos:forHtmlAttribute(page.searchPatientUrl)}"
                                                                               data-on-click="labAjax.popup"
                                                                               data-window="searchPatientWindow" data-width="680" data-height="360"><carlos:encode value="${page.patientName}"/></a>
                                                                        </c:otherwise>
                                                                    </c:choose>
                                                                </div>
                                                            </td>
                                                            <td colspan="2"></td>
                                                        </tr>
                                                        <tr>
                                                            <td style="white-space:nowrap;"><div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formDateBirth"/>: </strong></div></td>
                                                            <td style="white-space:nowrap;"><div class="FieldData" style="white-space:nowrap;"><carlos:encode value="${page.dob}"/></div></td>
                                                            <td colspan="2"></td>
                                                        </tr>
                                                        <tr>
                                                            <td style="white-space:nowrap;"><div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formAge"/>: </strong></div></td>
                                                            <td style="white-space:nowrap;"><div class="FieldData"><carlos:encode value="${page.age}"/></div></td>
                                                            <td style="white-space:nowrap;"><div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formSex"/>: </strong></div></td>
                                                            <td style="text-align:left; white-space:nowrap;"><div class="FieldData"><carlos:encode value="${page.sex}"/></div></td>
                                                        </tr>
                                                        <tr>
                                                            <td style="white-space:nowrap;"><div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formHealthNumber"/></strong></div></td>
                                                            <td style="white-space:nowrap;"><div class="FieldData" style="white-space:nowrap;"><carlos:encode value="${page.healthNum}"/></div></td>
                                                            <td colspan="2"></td>
                                                        </tr>
                                                    </table>
                                                </td>
                                                <td style="width:33%; vertical-align:top;">
                                                    <table style="width:100%; border:0; border-spacing:0;" role="presentation">
                                                        <tr>
                                                            <td style="white-space:nowrap;"><div class="FieldData" style="text-align:left;"><strong><fmt:message key="oscarMDS.segmentDisplay.formHomePhone"/>: </strong></div></td>
                                                            <td style="white-space:nowrap;"><div class="FieldData" style="text-align:left; white-space:nowrap;"><carlos:encode value="${page.homePhone}"/></div></td>
                                                        </tr>
                                                        <tr>
                                                            <td style="white-space:nowrap;"><div class="FieldData" style="text-align:left;"><strong><fmt:message key="oscarMDS.segmentDisplay.formWorkPhone"/>: </strong></div></td>
                                                            <td style="white-space:nowrap;"><div class="FieldData" style="text-align:left; white-space:nowrap;"><carlos:encode value="${page.workPhone}"/></div></td>
                                                        </tr>
                                                        <tr><td>&nbsp;</td><td>&nbsp;</td></tr>
                                                        <tr>
                                                            <td style="white-space:nowrap;"><div class="FieldData" style="text-align:left;"><strong><fmt:message key="oscarMDS.segmentDisplay.formPatientLocation"/>: </strong></div></td>
                                                            <td style="white-space:nowrap;"><div class="FieldData" style="text-align:left; white-space:nowrap;"><carlos:encode value="${page.patientLocation}"/></div></td>
                                                        </tr>
                                                    </table>
                                                </td>
                                            </tr>
                                        </table>
                                    </td>
                                    <td style="background-color:white; vertical-align:top;">
                                        <table style="width:100%; border:0; border-spacing:0;" role="presentation">
                                            <tr>
                                                <td><div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formDateService"/>:</strong></div></td>
                                                <td><div class="FieldData" style="white-space:nowrap;"><carlos:encode value="${page.serviceDate}"/></div></td>
                                            </tr>
                                            <c:if test="${page.showReportedOn}">
                                                <tr>
                                                    <td><div class="FieldData"><strong>Reported on:</strong></div></td>
                                                    <td><div class="FieldData" style="white-space:nowrap;"><carlos:encode value="${page.reportedOn}"/></div></td>
                                                </tr>
                                            </c:if>
                                            <tr>
                                                <td><div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formReportStatus"/>:</strong></div></td>
                                                <td><div class="FieldData" style="white-space:nowrap;"><carlos:encode value="${page.reportStatusLabel}"/></div></td>
                                            </tr>
                                            <tr>
                                                <td style="white-space:nowrap;"><div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formClientRefer"/>:</strong></div></td>
                                                <td style="white-space:nowrap;"><div class="FieldData" style="white-space:nowrap;"><carlos:encode value="${page.clientRef}"/></div></td>
                                            </tr>
                                            <tr>
                                                <td><div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formAccession"/>:</strong></div></td>
                                                <td><div class="FieldData" style="white-space:nowrap;"><carlos:encode value="${page.accessionNum}"/></div></td>
                                            </tr>
                                            <c:if test="${not empty page.patientRemark}">
                                                <tr>
                                                    <td><div class="FieldData"><strong>Remarks:</strong></div></td>
                                                    <td><div class="FieldData"><carlos:encode value="${page.patientRemark}" context="htmlWithBreakMarkers"/></div></td>
                                                </tr>
                                            </c:if>
                                        </table>
                                    </td>
                                </tr>
                                <tr>
                                    <td style="background-color:white;" colspan="2">
                                        <table style="width:100%; border:0; border-spacing:0;" role="presentation">
                                            <tr>
                                                <td style="background-color:white;"><div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formRequestingClient"/>: </strong><carlos:encode value="${page.docName}"/></div></td>
                                                <td style="background-color:white; text-align:right;"><div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formCCClient"/>: </strong><carlos:encode value="${page.ccDocs}"/></div></td>
                                            </tr>
                                        </table>
                                    </td>
                                </tr>
                                <tr>
                                    <td style="background-color:white; text-align:center;" colspan="2">
                                        <c:if test="${not empty page.ticklers}">
                                            <div id="ticklerWrap" class="DoNotPrint">
                                                <h3 style="color:#fff;">
                                                    <a href="#ticklerDisplay" id="open-ticklers"
                                                       data-on-click="labAjax.toggleSection"
                                                       data-target="ticklerDisplay">View Ticklers</a> Linked to this Lab
                                                </h3>
                                                <div id="ticklerDisplay" hidden>
                                                    <c:forEach items="${page.ticklers}" var="tickler">
                                                        <div style="text-align:left; background-color:#fff; padding:5px; width:600px;"
                                                             class="${tickler.completed ? 'completedTickler' : ''}">
                                                            <table style="width:100%;" role="presentation">
                                                                <tr>
                                                                    <td>
                                                                        <strong>Priority:</strong>
                                                                        <c:if test="${tickler.highPriority}">
                                                                            <span${tickler.completed ? '' : ' style="color:red;"'}>&#9873;</span>
                                                                        </c:if>
                                                                        <carlos:encode value="${tickler.priority}"/>
                                                                    </td>
                                                                    <td><strong>Service Date:</strong> <carlos:encode value="${tickler.serviceDate}"/></td>
                                                                    <td><strong>Assigned To:</strong> <carlos:encode value="${tickler.assignee}"/></td>
                                                                    <td style="width:90px;"><strong>Status:</strong> <carlos:encode value="${tickler.statusLabel}"/></td>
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

                                        <c:forEach items="${page.versionAcks}" var="verAck">
                                            <table style="width:100%; border-spacing:2px;" role="presentation">
                                                <tr>
                                                    <c:if test="${verAck.showVersionLabel}">
                                                        <td style="background-color:white; text-align:center; width:20%; vertical-align:top;">
                                                            <div class="FieldData"><strong>Version:</strong> <carlos:encode value="${verAck.versionLabel}"/></div>
                                                        </td>
                                                    </c:if>
                                                    <td style="background-color:white; ${verAck.showVersionLabel ? 'text-align:left; vertical-align:top;' : 'text-align:center;'}">
                                                        <div class="FieldData">
                                                            <c:forEach items="${verAck.entries}" var="ack">
                                                                <carlos:encode value="${ack.providerName}"/> :
                                                                <span style="color:red;"><carlos:encode value="${ack.statusLabel}"/></span>
                                                                <carlos:encode value="${ack.timestamp}"/>,
                                                                <span id="V${carlos:forHtmlAttribute(verAck.versionIndex)}commentLabel${carlos:forHtmlAttribute(page.segmentId)}${carlos:forHtmlAttribute(ack.oscarProviderNo)}"><carlos:encode value="${ack.commentTitle}"/></span><span id="V${carlos:forHtmlAttribute(verAck.versionIndex)}commentText${carlos:forHtmlAttribute(page.segmentId)}${carlos:forHtmlAttribute(ack.oscarProviderNo)}"> <carlos:encode value="${ack.commentText}"/></span>
                                                                <br/>
                                                            </c:forEach>
                                                        </div>
                                                    </td>
                                                </tr>
                                            </table>
                                        </c:forEach>
                                    </td>
                                </tr>
                            </table>

                            <c:forEach items="${page.sections}" var="section">
                                <table style="page-break-inside:avoid; background-color:#003399; border:0; border-spacing:0; width:100%;" role="presentation">
                                    <tr><td colspan="4" style="height:7px;">&nbsp;</td></tr>
                                    <tr>
                                        <td style="background-color:#FFCC00; width:300px; vertical-align:bottom;">
                                            <div class="Title2">
                                                <carlos:encode value="${section.title}"/>
                                                <c:if test="${section.orderInformation}">- <fmt:message key="oscarMDS.segmentDisplay.orderInformation"/></c:if>
                                            </div>
                                        </td>
                                        <td style="width:9px;">&nbsp;</td>
                                        <td style="width:9px;">&nbsp;</td>
                                        <td>&nbsp;</td>
                                    </tr>
                                </table>
                                <table style="width:100%; border:0; border-spacing:0; background-color:#CCCCFF;">
                                    <thead>
                                    <c:choose>
                                        <c:when test="${section.unstructuredDoc}">
                                            <tr class="Field2">
                                                <th scope="col" class="Cell" style="width:20%; text-align:center; vertical-align:bottom;"><fmt:message key="oscarMDS.segmentDisplay.formTestName"/></th>
                                                <th scope="col" class="Cell" style="width:60%; text-align:center; vertical-align:bottom;"><fmt:message key="oscarMDS.segmentDisplay.formResult"/></th>
                                                <th scope="col" class="Cell" style="width:20%; text-align:center; vertical-align:bottom;"><fmt:message key="oscarMDS.segmentDisplay.formDateTimeCompleted"/></th>
                                            </tr>
                                        </c:when>
                                        <c:otherwise>
                                            <tr class="Field2">
                                                <th scope="col" class="Cell" style="width:25%; text-align:center; vertical-align:bottom;"><fmt:message key="oscarMDS.segmentDisplay.formTestName"/></th>
                                                <th scope="col" class="Cell" style="width:15%; text-align:center; vertical-align:bottom;"><fmt:message key="oscarMDS.segmentDisplay.formResult"/></th>
                                                <th scope="col" class="Cell" style="width:5%; text-align:center; vertical-align:bottom;"><fmt:message key="oscarMDS.segmentDisplay.formAbn"/></th>
                                                <th scope="col" class="Cell" style="width:15%; text-align:center; vertical-align:bottom;"><fmt:message key="oscarMDS.segmentDisplay.formReferenceRange"/></th>
                                                <th scope="col" class="Cell" style="width:10%; text-align:center; vertical-align:bottom;"><fmt:message key="oscarMDS.segmentDisplay.formUnits"/></th>
                                                <th scope="col" class="Cell" style="width:15%; text-align:center; vertical-align:bottom;"><fmt:message key="oscarMDS.segmentDisplay.formDateTimeCompleted"/></th>
                                                <th scope="col" class="Cell" style="width:6%; text-align:center; vertical-align:bottom;"><fmt:message key="oscarMDS.segmentDisplay.formNew"/></th>
                                            </tr>
                                        </c:otherwise>
                                    </c:choose>
                                    </thead>
                                    <tbody>
                                    <c:forEach items="${section.rows}" var="row">
                                        <c:set var="labResultBlocked" value="${row.blocked}"/>
                                        <c:set var="labPdfPreview" value="${row.pdfPreview}"/>
                                        <c:choose>
                                            <c:when test="${row.kind eq 'OBR_HEADER'}">
                                                <tr>
                                                    <td style="text-align:left; vertical-align:top;"><span style="font-size:16px; font-weight:bold;"><carlos:encode value="${row.obrName}"/></span></td>
                                                    <td colspan="6"><carlos:encode value="${row.orderStatus}"/></td>
                                                </tr>
                                            </c:when>
                                            <c:when test="${row.kind eq 'OBX_DATA'}">
                                                <tr class="${carlos:forHtmlAttribute(row.lineClass)}">
                                                    <td style="vertical-align:top; text-align:left;"><carlos:encode value="${row.indent}"/><c:choose>
                                                        <c:when test="${row.embeddedPdf}"><a href="${carlos:forHtmlAttribute(row.linkHref)}"><carlos:encode value="${row.linkLabel}"/></a></c:when>
                                                        <c:otherwise><a href="${carlos:forHtmlAttribute(row.linkHref)}" data-on-click="labAjax.popup" data-width="900" data-height="660"><carlos:encode value="${row.linkLabel}"/></a></c:otherwise>
                                                    </c:choose></td>
                                                    <td style="text-align:${row.leftAlignResult ? 'left' : 'right'};">
                                                        <c:choose>
                                                            <c:when test="${row.embeddedPdf}"><a href="${carlos:forHtmlAttribute(row.embeddedPdfHref)}" class="lab-embedded-pdf-download"><fmt:message key="lab.embeddedPdf.download"/></a></c:when>
                                                            <c:when test="${row.unsupportedEd}"><em class="lab-embedded-document-unsupported"><fmt:message key="lab.embeddedPdf.notPdf"/></em></c:when>
                                                            <c:when test="${row.rtfPreview}">${carlos:forHtmlContentWithBreaks(row.resultText)}</c:when>
                                                            <c:when test="${row.italicValue}"><em><carlos:encode value="${row.resultText}" context="htmlWithBreakMarkers"/></em></c:when>
                                                            <c:otherwise><carlos:encode value="${row.resultText}" context="htmlWithBreakMarkers"/></c:otherwise>
                                                        </c:choose>
                                                        <%@ include file="/WEB-INF/jspf/lab-blocked-marker.jspf" %>
                                                    </td>
                                                    <c:if test="${not section.unstructuredDoc or row.embeddedPdf or row.unsupportedEd}">
                                                        <td style="text-align:center;"><carlos:encode value="${row.abnFlag}"/></td>
                                                        <td style="text-align:left;"><carlos:encode value="${row.refRange}" context="htmlWithBreakMarkers"/></td>
                                                        <td style="text-align:left;"><carlos:encode value="${row.units}"/></td>
                                                    </c:if>
                                                    <td style="text-align:center;"><carlos:encode value="${row.timestamp}"/></td>
                                                    <c:if test="${not section.unstructuredDoc or row.embeddedPdf or row.unsupportedEd}">
                                                        <td style="text-align:center;"><carlos:encode value="${row.resultStatus}"/></td>
                                                    </c:if>
                                                </tr>
                                                <%@ include file="/WEB-INF/jspf/lab-embedded-pdf-preview.jspf" %>
                                            </c:when>
                                            <c:when test="${row.kind eq 'OBX_NARRATIVE'}">
                                                <tr class="NormalRes">
                                                    <td style="vertical-align:top; text-align:left;" colspan="8">
                                                        <c:choose>
                                                            <c:when test="${row.embeddedPdf}"><a href="${carlos:forHtmlAttribute(row.embeddedPdfHref)}" class="lab-embedded-pdf-download" style="margin-left:100px;"><fmt:message key="lab.embeddedPdf.download"/></a></c:when>
                                                            <c:when test="${row.unsupportedEd}"><em class="lab-embedded-document-unsupported" style="margin-left:100px;"><fmt:message key="lab.embeddedPdf.notPdf"/></em></c:when>
                                                            <c:otherwise><pre style="margin:0 0 0 100px;"><carlos:encode value="${row.resultText}" context="htmlWithBreakMarkers"/></pre></c:otherwise>
                                                        </c:choose>
                                                        <%@ include file="/WEB-INF/jspf/lab-blocked-marker.jspf" %>
                                                    </td>
                                                </tr>
                                                <%@ include file="/WEB-INF/jspf/lab-embedded-pdf-preview.jspf" %>
                                            </c:when>
                                            <c:when test="${row.kind eq 'MEDITECH_NARRATIVE'}">
                                                <tr class="${carlos:forHtmlAttribute(row.lineClass)}">
                                                    <td style="text-align:left;" colspan="5"><carlos:encode value="${row.resultText}" context="htmlWithBreakMarkers"/><%@ include file="/WEB-INF/jspf/lab-blocked-marker.jspf" %></td>
                                                    <td style="text-align:center;"><carlos:encode value="${row.timestamp}"/></td>
                                                    <td style="text-align:center;"><carlos:encode value="${row.resultStatus}"/></td>
                                                </tr>
                                                <%@ include file="/WEB-INF/jspf/lab-embedded-pdf-preview.jspf" %>
                                            </c:when>
                                            <c:when test="${row.kind eq 'OBR_RESULT_FALLBACK'}">
                                                <tr>
                                                    <td colspan="7" style="vertical-align:top; text-align:left;"><carlos:encode value="${row.resultText}" context="htmlWithBreakMarkers"/><c:if test="${not empty row.resultText}"><%@ include file="/WEB-INF/jspf/lab-blocked-marker.jspf" %></c:if></td>
                                                </tr>
                                            </c:when>
                                        </c:choose>
                                    </c:forEach>
                                    </tbody>
                                </table>
                            </c:forEach>

                            <table style="width:100%; border:0; border-spacing:0; background-color:#003399;" class="MainTableBottomRowRightColumn" role="presentation">
                                <tr>
                                    <td style="text-align:left; width:50%;">
                                        <c:if test="${not page.ackFlag}">
                                            <input type="button" value="${carlos:forHtmlAttribute(btnAcknowledge)}" data-on-click="labAjax.ack"/>
                                            <input type="button" value="${carlos:forHtmlAttribute(btnComment)}" data-on-click="labAjax.comment"/>
                                        </c:if>
                                        <input type="button" class="smallButton" value="${carlos:forHtmlAttribute(btnForward)}"
                                               data-on-click="labAjax.forward"
                                               data-url="${carlos:forHtmlAttribute(page.forwardPickerUrl)}"/>
                                        <input type="button" value=" ${carlos:forHtmlAttribute(btnPrint)} " data-on-click="labAjax.print"/>
                                        <c:if test="${page.hasSearchProviderNo}">
                                            <input type="button" value=" ${carlos:forHtmlAttribute(btnEChart)} "
                                                   data-on-click="labAjax.popup"
                                                   data-url="${carlos:forHtmlAttribute(page.searchPatientUrl)}"
                                                   data-window="searchPatientWindow" data-width="680" data-height="360"/>
                                        </c:if>
                                    </td>
                                    <td style="width:50%; vertical-align:middle; text-align:left;">
                                        <span class="Field2"><em><fmt:message key="oscarMDS.segmentDisplay.msgReportEnd"/></em></span>
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <a style="color:white;" href="#rawhl7_${carlos:forHtmlAttribute(page.segmentId)}"
                               data-on-click="labAjax.toggleSection"
                               data-target="rawhl7_${carlos:forHtmlAttribute(page.segmentId)}">show/hide</a>
                            <pre id="rawhl7_${carlos:forHtmlAttribute(page.segmentId)}" hidden><carlos:encode value="${page.rawHl7}"/></pre>
                        </td>
                    </tr>
                    <tr>
                        <td><hr style="width:100%; border-color:red;"/></td>
                    </tr>
                </table>
            </form>

            <c:if test="${page.cmlVersionChainUnavailable}">
                </fieldset>
            </c:if>
        </div>
    </c:otherwise>
</c:choose>
