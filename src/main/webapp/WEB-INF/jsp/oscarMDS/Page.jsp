<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; version 3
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

    SPDX-License-Identifier: GPL-3.0-or-later

    Purpose:
        Scriptlet-free MVC fragment for List View and Reader Mode inbox pages.
        Consumes the immutable InboxPageViewModel prepared by DmsInboxManage2Action.

    @since 2026-12-19
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="vm" value="${requestScope.inboxPageViewModel}"/>

<c:if test="${(vm != null && vm.inboxDocumentsIncomplete()) || requestScope.inboxDocumentsIncomplete == true}">
    <div data-inbox-incomplete="true" role="alert" class="alert alert-warning mb-2">
        <fmt:message key="inbox.documentsIncomplete"/>
    </div>
</c:if>

<c:if test="${vm != null}">
    <c:choose>
        <c:when test="${vm.isListView()}">
            <c:if test="${vm.pageNum() == 0}">
                <div id="scrollNumber1" class="d-flex align-items-center gap-2 mb-2">
                    <input id="topFBtn" type="button" class="btn btn-primary btn-sm"
                           value="<fmt:message key='oscarMDS.index.btnForward'/>"
                           onclick="submitForward('${carlos:forJavaScriptAttribute(vm.searchProviderNo())}', '${carlos:forJavaScriptAttribute(vm.ackStatus())}')"/>
                    <input id="topFileBtn" type="button" class="btn btn-primary btn-sm"
                           value="<fmt:message key='oscarMDS.index.btnFile'/>"
                           onclick="submitFile('${carlos:forJavaScriptAttribute(vm.searchProviderNo())}', '${carlos:forJavaScriptAttribute(vm.ackStatus())}')"/>
                    <span id="loader" class="spinner-border spinner-border-sm text-secondary"
                          role="status" aria-hidden="true" hidden></span>
                </div>
                <div id="listViewDocs">
                <input type="hidden" id="totalNumberRow" value="${vm.totalRowCount()}"/>
                <table id="summaryView" class="tablesorter">
                    <thead>
                    <tr>
                        <th>
                            <input type="checkbox" name="checkA" onclick="checkAllLabs('lab_form')"/>
                        </th>
                        <th><fmt:message key="oscarMDS.index.msgPatientName"/></th>
                        <th><fmt:message key="oscarMDS.index.msgSex"/></th>
                        <th><fmt:message key="oscarMDS.index.msgResultStatus"/></th>
                        <th><fmt:message key="oscarMDS.index.msgLabel"/></th>
                        <th>
                            <c:choose>
                                <c:when test="${vm.inboxDateSearchType() eq 'receivedCreated'}">
                                    <fmt:message key="oscarMDS.index.msgDateCreated"/>
                                </c:when>
                                <c:otherwise>
                                    <fmt:message key="oscarMDS.index.msgDateTest"/>
                                </c:otherwise>
                            </c:choose>
                        </th>
                        <th><fmt:message key="oscarMDS.index.msgRequestingClient"/></th>
                        <th><fmt:message key="oscarMDS.index.msgDiscipline"/></th>
                        <th><fmt:message key="oscarMDS.index.msgReportStatus"/></th>
                        <th><fmt:message key="inboxhub.list.ackNumber"/></th>
                    </tr>
                    </thead>
                    <tbody id="carlos-inbox-summary-body">
            </c:if>
            <c:if test="${vm.pageNum() > 0}">
                <table hidden>
                    <tbody id="carlos-inbox-summary-body">
            </c:if>

            <c:forEach var="row" items="${vm.rows()}">
                <c:choose>
                    <c:when test="${row.itemKind().name() eq 'DOCUMENT'}">
                        <c:url var="rowUrl" value="/documentManager/ViewShowDocument">
                            <c:param name="segmentID" value="${row.segmentId()}"/>
                            <c:param name="providerNo" value="${vm.providerNo()}"/>
                            <c:param name="searchProviderNo" value="${vm.searchProviderNo()}"/>
                            <c:param name="status" value="${vm.ackStatus()}"/>
                            <c:param name="inWindow" value="true"/>
                            <c:param name="demoName" value="${row.patientName()}"/>
                        </c:url>
                    </c:when>
                    <c:when test="${row.itemKind().name() eq 'HRM'}">
                        <c:url var="rowUrl" value="/hospitalReportManager/Display">
                            <c:param name="id" value="${row.segmentId()}"/>
                            <c:param name="segmentID" value="${row.segmentId()}"/>
                            <c:param name="providerNo" value="${vm.providerNo()}"/>
                            <c:param name="searchProviderNo" value="${vm.searchProviderNo()}"/>
                            <c:param name="status" value="${vm.ackStatus()}"/>
                            <c:param name="inWindow" value="true"/>
                            <c:param name="duplicateLabIds" value="${row.duplicateLabIdsCsv()}"/>
                            <c:param name="demoName" value="${row.patientName()}"/>
                        </c:url>
                    </c:when>
                    <c:when test="${row.itemKind().name() eq 'MDS'}">
                        <c:url var="rowUrl" value="/oscarMDS/ViewSegmentDisplay">
                            <c:param name="segmentID" value="${row.segmentId()}"/>
                            <c:param name="providerNo" value="${vm.providerNo()}"/>
                            <c:param name="searchProviderNo" value="${vm.searchProviderNo()}"/>
                            <c:param name="status" value="${vm.ackStatus()}"/>
                        </c:url>
                    </c:when>
                    <c:when test="${row.itemKind().name() eq 'CML'}">
                        <c:url var="rowUrl" value="/lab/CA/ON/ViewCMLDisplay">
                            <c:param name="segmentID" value="${row.segmentId()}"/>
                            <c:param name="providerNo" value="${vm.providerNo()}"/>
                            <c:param name="searchProviderNo" value="${vm.searchProviderNo()}"/>
                            <c:param name="status" value="${vm.ackStatus()}"/>
                        </c:url>
                    </c:when>
                    <c:when test="${row.itemKind().name() eq 'HL7_REF_I12'}">
                        <c:url var="rowUrl" value="/encounter/ViewRequest">
                            <c:param name="requestId" value="${row.segmentId()}"/>
                            <c:param name="segmentId" value="${row.segmentId()}"/>
                        </c:url>
                    </c:when>
                    <c:when test="${row.itemKind().name() eq 'HL7_TEXT'}">
                        <c:url var="rowUrl" value="/lab/CA/ALL/ViewLabDisplay">
                            <c:param name="segmentID" value="${row.segmentId()}"/>
                            <c:param name="providerNo" value="${vm.providerNo()}"/>
                            <c:param name="searchProviderNo" value="${vm.searchProviderNo()}"/>
                            <c:param name="status" value="${vm.ackStatus()}"/>
                            <c:param name="inWindow" value="true"/>
                            <c:param name="showLatest" value="false"/>
                        </c:url>
                    </c:when>
                    <c:otherwise>
                        <c:url var="rowUrl" value="/lab/CA/BC/ViewLabDisplay">
                            <c:param name="segmentID" value="${row.segmentId()}"/>
                            <c:param name="providerNo" value="${vm.providerNo()}"/>
                            <c:param name="searchProviderNo" value="${vm.searchProviderNo()}"/>
                            <c:param name="status" value="${vm.ackStatus()}"/>
                        </c:url>
                    </c:otherwise>
                </c:choose>

                <tr id="labdoc_${carlos:forHtmlAttribute(row.segmentId())}"
                    data-lab-type="${carlos:forHtmlAttribute(row.labType())}"
                    data-segment-id="${carlos:forHtmlAttribute(row.segmentId())}"
                    name="${carlos:forHtmlAttribute(row.rowName())}"
                    class="${carlos:forHtmlAttribute(row.rowCssClass())}">
                    <td>
                        <input type="checkbox"
                               id="flaggedLab_${carlos:forHtmlAttribute(row.segmentId())}_${carlos:forHtmlAttribute(row.labType())}"
                               name="flaggedLabs"
                               value="${carlos:forHtmlAttribute(row.segmentId())}:${carlos:forHtmlAttribute(row.labType())}"
                               <c:if test="${row.multipleAckCountUnavailable()}">disabled="disabled"</c:if>/>
                        <input type="hidden"
                               name="labType${carlos:forHtmlAttribute(row.segmentId())}${carlos:forHtmlAttribute(row.labType())}"
                               value="${carlos:forHtmlAttribute(row.labType())}"/>
                        <input type="hidden" name="ackStatus"
                               value="${carlos:forHtmlAttribute(row.acknowledgedStatus())}"/>
                        <input type="hidden" name="patientName"
                               value="${carlos:forHtmlAttribute(row.patientName())}"/>
                    </td>
                    <td>
                        <a href="${carlos:forHtmlAttribute(rowUrl)}"
                           onclick="reportWindow(this.href); return false;">
                            ${carlos:forHtml(row.unreadMarker())}${carlos:forHtml(row.patientName())}
                        </a>
                    </td>
                    <td>${carlos:forHtml(row.sex())}</td>
                    <td>
                        <c:if test="${row.abnormal()}">
                            <fmt:message key="oscarMDS.index.msgAbnormal"/>
                        </c:if>
                    </td>
                    <td>${carlos:forHtml(row.label())}</td>
                    <td data-text="${carlos:forHtmlAttribute(row.sortDateIso())}">${carlos:forHtml(row.dateDisplay())}</td>
                    <td>${carlos:forHtml(row.requestingClient())}</td>
                    <td>${carlos:forHtml(row.disciplineDisplay())}</td>
                    <td>${carlos:forHtml(row.reportStatus())}</td>
                    <td>
                        ${row.ackCount()}
                        <c:if test="${row.multipleAckCount() >= 0}">
                            (${row.multipleAckCount()})
                        </c:if>
                        <c:if test="${row.multipleAckCountUnavailable()}">
                            <span class="text-warning" role="alert"
                                  data-carlos-cml-count-warning="unavailable">
                                <fmt:message key="cml.versionChain.unavailable"/>
                            </span>
                        </c:if>
                    </td>
                </tr>
            </c:forEach>

                    </tbody>
                </table>
            <c:if test="${vm.pageNum() == 0}">
                </div>
            </c:if>
        </c:when>

        <c:otherwise>
            <c:forEach var="row" items="${vm.rows()}">
                <c:set var="segmentID" value="${row.segmentId()}" scope="request"/>
                <c:catch var="itemRenderError">
                    <c:choose>
                        <c:when test="${row.itemKind().name() eq 'DOCUMENT'}">
                            <div id="document_${carlos:forHtmlAttribute(row.segmentId())}"
                                 data-lab-type="${carlos:forHtmlAttribute(row.labType())}"
                                 data-segment-id="${carlos:forHtmlAttribute(row.segmentId())}">
                                <jsp:include page="/documentManager/ViewShowDocument" flush="true">
                                    <jsp:param name="segmentID" value="${row.segmentId()}"/>
                                    <jsp:param name="providerNo" value="${vm.providerNo()}"/>
                                    <jsp:param name="searchProviderNo" value="${vm.searchProviderNo()}"/>
                                    <jsp:param name="status" value="${vm.ackStatus()}"/>
                                    <jsp:param name="inPreview" value="true"/>
                                </jsp:include>
                            </div>
                        </c:when>
                        <c:when test="${row.itemKind().name() eq 'HRM'}">
                            <div id="labdoc_${carlos:forHtmlAttribute(row.segmentId())}"
                                 data-lab-type="${carlos:forHtmlAttribute(row.labType())}"
                                 data-segment-id="${carlos:forHtmlAttribute(row.segmentId())}">
                                <jsp:include page="/hospitalReportManager/Display" flush="true">
                                    <jsp:param name="id" value="${row.segmentId()}"/>
                                    <jsp:param name="segmentID" value="${row.segmentId()}"/>
                                    <jsp:param name="providerNo" value="${vm.providerNo()}"/>
                                    <jsp:param name="searchProviderNo" value="${vm.searchProviderNo()}"/>
                                    <jsp:param name="status" value="${vm.ackStatus()}"/>
                                    <jsp:param name="inboxInline" value="true"/>
                                    <jsp:param name="duplicateLabIds" value="${row.duplicateLabIdsCsv()}"/>
                                    <jsp:param name="demoName" value="${row.patientName()}"/>
                                </jsp:include>
                            </div>
                        </c:when>
                        <c:when test="${row.itemKind().name() eq 'MDS'}">
                            <div id="labdoc_${carlos:forHtmlAttribute(row.segmentId())}"
                                 data-lab-type="${carlos:forHtmlAttribute(row.labType())}"
                                 data-segment-id="${carlos:forHtmlAttribute(row.segmentId())}">
                                <jsp:include page="/oscarMDS/ViewSegmentDisplay" flush="true">
                                    <jsp:param name="segmentID" value="${row.segmentId()}"/>
                                    <jsp:param name="providerNo" value="${vm.providerNo()}"/>
                                    <jsp:param name="searchProviderNo" value="${vm.searchProviderNo()}"/>
                                    <jsp:param name="status" value="${vm.ackStatus()}"/>
                                    <jsp:param name="inPreview" value="true"/>
                                </jsp:include>
                            </div>
                        </c:when>
                        <c:when test="${row.itemKind().name() eq 'CML'}">
                            <div id="labdoc_${carlos:forHtmlAttribute(row.segmentId())}"
                                 data-lab-type="${carlos:forHtmlAttribute(row.labType())}"
                                 data-segment-id="${carlos:forHtmlAttribute(row.segmentId())}">
                                <jsp:include page="/lab/CA/ON/ViewCMLDisplay" flush="true">
                                    <jsp:param name="segmentID" value="${row.segmentId()}"/>
                                    <jsp:param name="providerNo" value="${vm.providerNo()}"/>
                                    <jsp:param name="searchProviderNo" value="${vm.searchProviderNo()}"/>
                                    <jsp:param name="status" value="${vm.ackStatus()}"/>
                                    <jsp:param name="inPreview" value="true"/>
                                </jsp:include>
                            </div>
                        </c:when>
                        <c:when test="${row.itemKind().name() eq 'HL7_REF_I12'}">
                            <div id="labdoc_${carlos:forHtmlAttribute(row.segmentId())}"
                                 data-lab-type="${carlos:forHtmlAttribute(row.labType())}"
                                 data-segment-id="${carlos:forHtmlAttribute(row.segmentId())}">
                                <jsp:include page="/encounter/ViewRequest" flush="true">
                                    <jsp:param name="requestId" value="${row.segmentId()}"/>
                                    <jsp:param name="segmentId" value="${row.segmentId()}"/>
                                </jsp:include>
                            </div>
                        </c:when>
                        <c:when test="${row.itemKind().name() eq 'HL7_TEXT'}">
                            <div id="labdoc_${carlos:forHtmlAttribute(row.segmentId())}"
                                 data-lab-type="${carlos:forHtmlAttribute(row.labType())}"
                                 data-segment-id="${carlos:forHtmlAttribute(row.segmentId())}">
                                <jsp:include page="/lab/CA/ALL/ViewLabDisplayAjax" flush="true">
                                    <jsp:param name="segmentID" value="${row.segmentId()}"/>
                                    <jsp:param name="providerNo" value="${vm.providerNo()}"/>
                                    <jsp:param name="searchProviderNo" value="${vm.searchProviderNo()}"/>
                                    <jsp:param name="status" value="${vm.ackStatus()}"/>
                                    <jsp:param name="inPreview" value="true"/>
                                </jsp:include>
                            </div>
                        </c:when>
                        <c:otherwise>
                            <div id="labdoc_${carlos:forHtmlAttribute(row.segmentId())}"
                                 data-lab-type="${carlos:forHtmlAttribute(row.labType())}"
                                 data-segment-id="${carlos:forHtmlAttribute(row.segmentId())}">
                                <jsp:include page="/lab/CA/BC/ViewLabDisplay" flush="true">
                                    <jsp:param name="segmentID" value="${row.segmentId()}"/>
                                    <jsp:param name="providerNo" value="${vm.providerNo()}"/>
                                    <jsp:param name="searchProviderNo" value="${vm.searchProviderNo()}"/>
                                    <jsp:param name="status" value="${vm.ackStatus()}"/>
                                    <jsp:param name="inPreview" value="true"/>
                                </jsp:include>
                            </div>
                        </c:otherwise>
                    </c:choose>
                </c:catch>
                <c:if test="${not empty itemRenderError}">
                    <div class="alert alert-warning mb-2" role="alert">
                        <fmt:message key="oscarMDS.segmentDisplay.msgLoadFailed"/>
                    </div>
                </c:if>
            </c:forEach>
        </c:otherwise>
    </c:choose>

    <c:if test="${vm.endOfResults()}">
        <div class="text-center text-muted py-2">
            <c:choose>
                <c:when test="${vm.emptyFirstPage()}">
                    <fmt:message key="oscarMDS.index.msgNoReports"/>
                </c:when>
                <c:otherwise>
                    <fmt:message key="oscarMDS.index.msgNoMoreReports"/>
                </c:otherwise>
            </c:choose>
        </div>
        <div hidden data-carlos-inbox-end="true"></div>
    </c:if>
</c:if>

<c:if test="${not empty requestScope.oldestLab}">
    <script>
        oldestLab = "${carlos:forJavaScriptBlock(requestScope.oldestLab)}";
    </script>
</c:if>
