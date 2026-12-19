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

    SPDX-License-Identifier: GPL-2.0-or-later

--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="/oscarSecuritytag" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="hasLabAccess" value="true"/>
<security:oscarSec roleName="${sessionScope.userrole},${sessionScope.user}" objectName="_lab" rights="r" reverse="true">
    <c:set var="hasLabAccess" value="false"/>
    <c:redirect url="/securityError?type=_lab"/>
</security:oscarSec>
<c:if test="${hasLabAccess}">
<c:set var="vm" value="${requestScope.inboxPageViewModel}"/>
<c:set var="ctxPath" value="${pageContext.request.contextPath}"/>

<c:if test="${vm.inboxDocumentsIncomplete}">
    <div data-inbox-incomplete="true" role="alert" class="alert alert-warning mb-2">
        <fmt:message key="inbox.documentsIncomplete"/>
    </div>
</c:if>

<c:if test="${not empty requestScope.oldestLab}">
    <input type="hidden" name="oldestLabValue" value="${carlos:forHtmlAttribute(requestScope.oldestLab)}"/>
</c:if>

<c:choose>
    <c:when test="${vm.isListView}">
        <c:if test="${vm.pageNum eq 0}">
            <div id="scrollNumber1" class="d-flex flex-wrap align-items-center gap-2 p-1">
                <c:if test="${not empty vm.rows}">
                    <button type="button" id="topFBtn" class="btn btn-sm btn-primary"
                            onclick="submitForward('${carlos:forJavaScriptAttribute(vm.searchProviderNo)}', '${carlos:forJavaScriptAttribute(vm.ackStatus)}');">
                        <fmt:message key="oscarMDS.index.btnForward"/>
                    </button>
                    <c:if test="${vm.ackStatus eq 'N' or empty vm.ackStatus}">
                        <button type="button" id="topFileBtn" class="btn btn-sm btn-secondary"
                                onclick="submitFile('${carlos:forJavaScriptAttribute(vm.searchProviderNo)}', '${carlos:forJavaScriptAttribute(vm.ackStatus)}');">
                            <fmt:message key="oscarMDS.index.btnFile"/>
                        </button>
                    </c:if>
                </c:if>
                <input type="hidden" id="currentNumberOfPages" value="0"/>
                <input type="hidden" id="totalNumberRow" value="${carlos:forHtmlAttribute(vm.totalRowCount)}"/>
            </div>

            <div id="listViewDocs">
                <table id="summaryView" class="tablesorter">
                    <thead>
                        <tr>
                            <th class="sorter-false">
                                <input type="checkbox" name="checkA"
                                       onclick="checkAllLabs('lab_form');"
                                       aria-label="<fmt:message key='dms.incomingDocs.select'/>"/>
                            </th>
                            <th><fmt:message key="oscarMDS.index.msgPatientName"/></th>
                            <th><fmt:message key="oscarMDS.index.msgSex"/></th>
                            <th><fmt:message key="oscarMDS.index.msgResultStatus"/></th>
                            <th><fmt:message key="oscarMDS.index.msgLabel"/></th>
                            <th>
                                <c:choose>
                                    <c:when test="${vm.inboxDateSearchType eq 'receivedCreated'}">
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
                    <tbody id="summaryBody">
        </c:if>

        <c:if test="${vm.pageNum gt 0}">
            <table>
                <tbody id="summaryBody">
        </c:if>

        <c:forEach var="row" items="${vm.rows}">
            <tr id="labdoc_${carlos:forHtmlAttribute(row.segmentId)}"
                data-lab-type="${carlos:forHtmlAttribute(row.labType)}"
                data-segment-id="${carlos:forHtmlAttribute(row.segmentId)}"
                name="${carlos:forHtmlAttribute(row.rowName)}"
                class="${carlos:forHtmlAttribute(row.rowCssClass)}">
                <td>
                    <label for="flaggedLab_${carlos:forHtmlAttribute(row.segmentId)}_${carlos:forHtmlAttribute(row.labType)}"
                           aria-label="<fmt:message key='dms.incomingDocs.select'/>">
                        <input type="checkbox"
                               id="flaggedLab_${carlos:forHtmlAttribute(row.segmentId)}_${carlos:forHtmlAttribute(row.labType)}"
                               name="flaggedLabs"
                               value="${carlos:forHtmlAttribute(row.segmentId)}:${carlos:forHtmlAttribute(row.labType)}"
                               <c:if test="${row.multipleAckCountUnavailable}">disabled="disabled"</c:if>/>
                    </label>
                    <input type="hidden"
                           name="labType${carlos:forHtmlAttribute(row.segmentId)}${carlos:forHtmlAttribute(row.labType)}"
                           value="${carlos:forHtmlAttribute(row.labType)}"/>
                    <input type="hidden" name="ackStatus" value="${row.matchedToPatient}"/>
                    <input type="hidden" name="patientName" value="${carlos:forHtmlAttribute(row.patientName)}"/>
                </td>
                <td>
                    <c:choose>
                        <c:when test="${row.itemKind.name() eq 'MDS'}">
                            <a href="${ctxPath}/oscarMDS/ViewSegmentDisplay?segmentID=${carlos:forUriComponent(row.segmentId)}&amp;providerNo=${carlos:forUriComponent(vm.providerNo)}&amp;searchProviderNo=${carlos:forUriComponent(vm.searchProviderNo)}&amp;status=${carlos:forUriComponent(row.acknowledgedStatus)}"
                               onclick="parent.reportWindow(this.href); return false;">${carlos:forHtml(row.unreadMarker)}${carlos:forHtml(row.patientName)}</a>
                        </c:when>
                        <c:when test="${row.itemKind.name() eq 'CML'}">
                            <a href="${ctxPath}/lab/CA/ON/ViewCMLDisplay?segmentID=${carlos:forUriComponent(row.segmentId)}&amp;providerNo=${carlos:forUriComponent(vm.providerNo)}&amp;searchProviderNo=${carlos:forUriComponent(vm.searchProviderNo)}&amp;status=${carlos:forUriComponent(row.acknowledgedStatus)}"
                               onclick="parent.reportWindow(this.href); return false;">${carlos:forHtml(row.unreadMarker)}${carlos:forHtml(row.patientName)}</a>
                        </c:when>
                        <c:when test="${row.itemKind.name() eq 'HL7_REF_I12'}">
                            <a href="${ctxPath}/encounter/ViewRequest?segmentId=${carlos:forUriComponent(row.segmentId)}"
                               onclick="parent.popupConsultation('${carlos:forJavaScriptAttribute(row.segmentId)}'); return false;">${carlos:forHtml(row.unreadMarker)}${carlos:forHtml(row.patientName)}</a>
                        </c:when>
                        <c:when test="${row.itemKind.name() eq 'HL7_TEXT'}">
                            <a href="${ctxPath}/lab/CA/ALL/ViewLabDisplay?inWindow=true&amp;segmentID=${carlos:forUriComponent(row.segmentId)}&amp;providerNo=${carlos:forUriComponent(vm.providerNo)}&amp;searchProviderNo=${carlos:forUriComponent(vm.searchProviderNo)}&amp;status=${carlos:forUriComponent(row.acknowledgedStatus)}&amp;showLatest=false"
                               onclick="parent.reportWindow(this.href); return false;">${carlos:forHtml(row.unreadMarker)}${carlos:forHtml(row.patientName)}</a>
                        </c:when>
                        <c:when test="${row.itemKind.name() eq 'DOCUMENT'}">
                            <a href="${ctxPath}/documentManager/ViewShowDocument?inWindow=true&amp;segmentID=${carlos:forUriComponent(row.segmentId)}&amp;demoName=${carlos:forUriComponent(row.patientName)}"
                               onclick="reportWindow(this.href, screen.availHeight, screen.availWidth); return false;">${carlos:forHtml(row.unreadMarker)}${carlos:forHtml(row.patientName)}</a>
                        </c:when>
                        <c:when test="${row.itemKind.name() eq 'HRM'}">
                            <a href="${ctxPath}/hospitalReportManager/Display?id=${carlos:forUriComponent(row.segmentId)}&amp;segmentID=${carlos:forUriComponent(row.segmentId)}&amp;providerNo=${carlos:forUriComponent(vm.providerNo)}&amp;searchProviderNo=${carlos:forUriComponent(vm.searchProviderNo)}&amp;status=${carlos:forUriComponent(row.acknowledgedStatus)}&amp;demoName=${carlos:forUriComponent(row.patientName)}&amp;duplicateLabIds=${carlos:forUriComponent(row.duplicateLabIdsCsv)}&amp;isListView=${vm.isListView}&amp;inWindow=true"
                               onclick="reportWindow(this.href); return false;">${carlos:forHtml(row.unreadMarker)}${carlos:forHtml(row.patientName)}</a>
                        </c:when>
                        <c:otherwise>
                            <a href="${ctxPath}/lab/CA/BC/ViewLabDisplay?segmentID=${carlos:forUriComponent(row.segmentId)}&amp;providerNo=${carlos:forUriComponent(vm.providerNo)}&amp;searchProviderNo=${carlos:forUriComponent(vm.searchProviderNo)}&amp;status=${carlos:forUriComponent(row.acknowledgedStatus)}"
                               onclick="parent.reportWindow(this.href); return false;">${carlos:forHtml(row.unreadMarker)}${carlos:forHtml(row.patientName)}</a>
                        </c:otherwise>
                    </c:choose>
                </td>
                <td>${carlos:forHtml(row.sex)}</td>
                <td>
                    <c:if test="${row.abnormal}">
                        <fmt:message key="oscarMDS.index.msgAbnormal"/>
                    </c:if>
                </td>
                <td>${carlos:forHtml(row.label)}</td>
                <td data-sort-value="${carlos:forHtmlAttribute(row.sortDateIso)}">${carlos:forHtml(row.dateDisplay)}</td>
                <td>${carlos:forHtml(row.requestingClient)}</td>
                <td>${carlos:forHtml(row.disciplineDisplay)}</td>
                <td>${carlos:forHtml(row.reportStatus)}</td>
                <td>
                    ${carlos:forHtml(row.ackCount)}<c:if test="${row.multipleAckCount ge 0}"> (${carlos:forHtml(row.multipleAckCount)})</c:if>
                    <c:if test="${row.multipleAckCountUnavailable}">
                        <span class="text-warning" role="alert" data-carlos-cml-count-warning="unavailable">
                            <fmt:message key="cml.versionChain.unavailable"/>
                        </span>
                    </c:if>
                </td>
            </tr>
        </c:forEach>

        <c:if test="${vm.pageNum eq 0}">
                    </tbody>
                </table>
            </div>
            <div id="loader" class="text-center p-2" style="display:none;" role="status" aria-live="polite">
                <span class="spinner-border spinner-border-sm" aria-hidden="true"></span>
                <span><fmt:message key="inboxhub.list.loadingSearchResults"/></span>
            </div>
        </c:if>

        <c:if test="${vm.pageNum gt 0}">
                </tbody>
            </table>
        </c:if>
    </c:when>

    <c:otherwise>
        <c:forEach var="row" items="${vm.rows}">
            <c:set var="segmentID" value="${row.segmentId}" scope="request"/>
            <c:catch var="itemRenderError">
                <c:choose>
                    <c:when test="${row.itemKind.name() eq 'DOCUMENT'}">
                        <form id="frmDocumentDisplay_${carlos:forHtmlAttribute(row.segmentId)}">
                            <input type="hidden" name="segmentID" value="${carlos:forHtmlAttribute(row.segmentId)}"/>
                            <input type="hidden" name="demoName" value="${carlos:forHtmlAttribute(row.patientName)}"/>
                        </form>
                        <div id="document_${carlos:forHtmlAttribute(row.segmentId)}"
                             data-lab-type="DOC"
                             data-segment-id="${carlos:forHtmlAttribute(row.segmentId)}">
                            <jsp:include page="/documentManager/ViewShowDocument" flush="true">
                                <jsp:param name="segmentID" value="${row.segmentId}"/>
                                <jsp:param name="demoName" value="${row.patientName}"/>
                                <jsp:param name="providerNo" value="${vm.providerNo}"/>
                                <jsp:param name="searchProviderNo" value="${vm.searchProviderNo}"/>
                                <jsp:param name="status" value="${row.acknowledgedStatus}"/>
                            </jsp:include>
                        </div>
                    </c:when>
                    <c:when test="${row.itemKind.name() eq 'HRM'}">
                        <div id="hrm_${carlos:forHtmlAttribute(row.segmentId)}"
                             data-lab-type="HRM"
                             data-segment-id="${carlos:forHtmlAttribute(row.segmentId)}">
                            <jsp:include page="/hospitalReportManager/Display" flush="true">
                                <jsp:param name="inboxInline" value="true"/>
                                <jsp:param name="id" value="${row.segmentId}"/>
                                <jsp:param name="segmentID" value="${row.segmentId}"/>
                                <jsp:param name="providerNo" value="${vm.providerNo}"/>
                                <jsp:param name="searchProviderNo" value="${vm.searchProviderNo}"/>
                                <jsp:param name="status" value="${row.acknowledgedStatus}"/>
                                <jsp:param name="demoName" value="${row.patientName}"/>
                                <jsp:param name="duplicateLabIds" value="${row.duplicateLabIdsCsv}"/>
                            </jsp:include>
                        </div>
                    </c:when>
                    <c:otherwise>
                        <div id="lab_${carlos:forHtmlAttribute(row.segmentId)}"
                             data-lab-type="${carlos:forHtmlAttribute(row.labType)}"
                             data-segment-id="${carlos:forHtmlAttribute(row.segmentId)}">
                            <jsp:include page="/lab/CA/ALL/ViewLabDisplayAjax" flush="true">
                                <jsp:param name="segmentID" value="${row.segmentId}"/>
                                <jsp:param name="demoName" value="${row.patientName}"/>
                                <jsp:param name="providerNo" value="${vm.providerNo}"/>
                                <jsp:param name="searchProviderNo" value="${vm.searchProviderNo}"/>
                                <jsp:param name="status" value="${row.acknowledgedStatus}"/>
                                <jsp:param name="showLatest" value="false"/>
                            </jsp:include>
                        </div>
                    </c:otherwise>
                </c:choose>
            </c:catch>
            <c:if test="${not empty itemRenderError}">
                <div class="alert alert-warning mb-2" role="alert">
                    <fmt:message key="inbox.documentsIncomplete"/>
                </div>
            </c:if>
        </c:forEach>
        <c:if test="${vm.pageNum eq 0}">
            <div id="loader" class="text-center p-2" style="display:none;" role="status" aria-live="polite">
                <span class="spinner-border spinner-border-sm" aria-hidden="true"></span>
                <span><fmt:message key="inboxhub.list.loadingSearchResults"/></span>
            </div>
        </c:if>
    </c:otherwise>
</c:choose>

<c:if test="${vm.showNoMoreItems}">
    <input type="hidden" name="NoMoreItems" value="true"/>
    <div class="inbox-no-more-items text-center p-2">
        <c:choose>
            <c:when test="${vm.noMoreItemsFirstPage}">
                <fmt:message key="oscarMDS.index.msgNoReports"/>
            </c:when>
            <c:otherwise>
                <fmt:message key="oscarMDS.index.msgNoMoreReports"/>
            </c:otherwise>
        </c:choose>
    </div>
</c:if>
</c:if>
