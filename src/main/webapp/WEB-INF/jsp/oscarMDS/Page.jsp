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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="roleName$" value="${sessionScope.userrole},${sessionScope.user}"/>
<security:oscarSec roleName="${roleName$}" objectName="_lab" rights="r" reverse="true">
    <c:redirect url="/logoutPage"/>
</security:oscarSec>
<c:set var="vm" value="${requestScope.inboxPageViewModel}"/>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>

<c:if test="${vm.inboxDocumentsIncomplete}">
    <div data-inbox-incomplete="true" role="alert" class="alert alert-warning">
        <fmt:message key="inbox.documentsIncomplete"/>
    </div>
</c:if>

<c:choose>
    <c:when test="${vm.isListView}">
        <c:if test="${vm.pageNum == 0}">
            <div id="scrollNumber1" class="inbox-list-toolbar">
                <c:if test="${not empty vm.rows}">
                    <input type="button" id="topFBtn"
                           value="<fmt:message key='oscarMDS.index.btnForward'/>"
                           onclick="submitForward('${carlos:forJavaScriptAttribute(vm.searchProviderNo)}', '${carlos:forJavaScriptAttribute(vm.ackStatus)}');"/>
                    <c:if test="${empty vm.ackStatus or vm.ackStatus eq 'N'}">
                        <input type="button" id="topFileBtn"
                               value="<fmt:message key='oscarMDS.index.btnFile'/>"
                               onclick="submitFile('${carlos:forJavaScriptAttribute(vm.searchProviderNo)}', '${carlos:forJavaScriptAttribute(vm.ackStatus)}');"/>
                    </c:if>
                </c:if>
                <input type="hidden" id="currentNumberOfPages" value="0"/>
            </div>
            <div id="listViewDocs">
                <table id="summaryView" class="tablesorter">
                    <thead>
                        <tr>
                            <th>
                                <input type="checkbox" name="checkA" onclick="checkAllLabs('lab_form');"/>
                            </th>
                            <th><fmt:message key="oscarMDS.index.msgPatientName"/></th>
                            <th><fmt:message key="oscarMDS.index.msgSex"/></th>
                            <th><fmt:message key="oscarMDS.index.msgResultStatus"/></th>
                            <th><fmt:message key="oscarMDS.index.msgLabel"/></th>
                            <th>
                                <c:choose>
                                    <c:when test="${vm.dateSearchType eq 'receivedCreated'}">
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
                            <th>Ack #</th>
                        </tr>
                    </thead>
                    <tbody id="summaryBody">
        </c:if>
        <c:if test="${vm.pageNum > 0}">
            <table>
                <tbody>
        </c:if>

        <c:forEach var="row" items="${vm.rows}">
            <tr id="labdoc_${carlos:forHtmlAttribute(row.segmentId)}"
                data-lab-type="${carlos:forHtmlAttribute(row.labType)}"
                bgcolor="${carlos:forHtmlAttribute(row.rowBgColor)}"
                name="${carlos:forHtmlAttribute(row.rowName)}"
                class="${carlos:forHtmlAttribute(row.rowCssClass)}">
                <td>
                    <input type="checkbox"
                           id="flaggedLab_${carlos:forHtmlAttribute(row.segmentId)}_${carlos:forHtmlAttribute(row.labType)}"
                           name="flaggedLabs"
                           value="${carlos:forHtmlAttribute(row.segmentId)}:${carlos:forHtmlAttribute(row.labType)}"
                           <c:if test="${row.multipleAckCountUnavailable}">disabled="disabled"</c:if>/>
                    <label for="flaggedLab_${carlos:forHtmlAttribute(row.segmentId)}_${carlos:forHtmlAttribute(row.labType)}"
                           aria-label="<fmt:message key='dms.incomingDocs.select'/>"></label>
                    <input type="hidden"
                           name="labType${carlos:forHtmlAttribute(row.segmentId)}${carlos:forHtmlAttribute(row.labType)}"
                           value="${carlos:forHtmlAttribute(row.labType)}"/>
                    <input type="hidden" name="ackStatus" value="${carlos:forHtmlAttribute(row.matchedToPatient)}"/>
                    <input type="hidden" name="patientName" value="${carlos:forHtmlAttribute(row.patientName)}"/>
                </td>
                <td>
                    ${carlos:forHtml(row.unreadMarker)}<c:choose>
                        <c:when test="${row.itemKind.name() eq 'MDS'}">
                            <a href="${carlos:forHtmlAttribute(ctx)}/oscarMDS/ViewSegmentDisplay?segmentID=${carlos:forUriComponent(row.segmentId)}&amp;providerNo=${carlos:forUriComponent(vm.providerNo)}&amp;searchProviderNo=${carlos:forUriComponent(vm.searchProviderNo)}&amp;status=${carlos:forUriComponent(row.acknowledgedStatus)}"
                               onclick="parent.reportWindow(this.href); return false;">${carlos:forHtml(row.patientName)}</a>
                        </c:when>
                        <c:when test="${row.itemKind.name() eq 'CML'}">
                            <a href="${carlos:forHtmlAttribute(ctx)}/lab/CA/ON/ViewCMLDisplay?segmentID=${carlos:forUriComponent(row.segmentId)}&amp;providerNo=${carlos:forUriComponent(vm.providerNo)}&amp;searchProviderNo=${carlos:forUriComponent(vm.searchProviderNo)}&amp;status=${carlos:forUriComponent(row.acknowledgedStatus)}"
                               onclick="parent.reportWindow(this.href); return false;">${carlos:forHtml(row.patientName)}</a>
                        </c:when>
                        <c:when test="${row.itemKind.name() eq 'HL7_REF_I12'}">
                            <a href="${carlos:forHtmlAttribute(ctx)}/encounter/ViewRequest?segmentId=${carlos:forUriComponent(row.segmentId)}"
                               onclick="parent.popupConsultation('${carlos:forJavaScriptAttribute(row.segmentId)}'); return false;">${carlos:forHtml(row.patientName)}</a>
                        </c:when>
                        <c:when test="${row.itemKind.name() eq 'HL7_TEXT'}">
                            <a href="${carlos:forHtmlAttribute(ctx)}/lab/CA/ALL/ViewLabDisplay?inWindow=true&amp;segmentID=${carlos:forUriComponent(row.segmentId)}&amp;providerNo=${carlos:forUriComponent(vm.providerNo)}&amp;searchProviderNo=${carlos:forUriComponent(vm.searchProviderNo)}&amp;status=${carlos:forUriComponent(row.acknowledgedStatus)}&amp;showLatest=false"
                               onclick="parent.reportWindow(this.href); return false;">${carlos:forHtml(row.patientName)}</a>
                        </c:when>
                        <c:when test="${row.itemKind.name() eq 'DOCUMENT'}">
                            <a href="${carlos:forHtmlAttribute(ctx)}/documentManager/ViewShowDocument?inWindow=true&amp;segmentID=${carlos:forUriComponent(row.segmentId)}&amp;demoName=${carlos:forUriComponent(row.patientName)}"
                               onclick="reportWindow(this.href, screen.availHeight, screen.availWidth); return false;">${carlos:forHtml(row.patientName)}</a>
                        </c:when>
                        <c:when test="${row.itemKind.name() eq 'HRM'}">
                            <a href="${carlos:forHtmlAttribute(ctx)}/hospitalReportManager/Display?id=${carlos:forUriComponent(row.segmentId)}&amp;segmentID=${carlos:forUriComponent(row.segmentId)}&amp;providerNo=${carlos:forUriComponent(vm.providerNo)}&amp;searchProviderNo=${carlos:forUriComponent(vm.searchProviderNo)}&amp;status=${carlos:forUriComponent(row.acknowledgedStatus)}&amp;demoName=${carlos:forUriComponent(row.patientName)}&amp;duplicateLabIds=${carlos:forUriComponent(row.duplicateLabIdsCsv)}&amp;isListView=true&amp;inWindow=true"
                               onclick="reportWindow(this.href,850,1020); return false;">${carlos:forHtml(row.patientName)}</a>
                        </c:when>
                        <c:otherwise>
                            <a href="${carlos:forHtmlAttribute(ctx)}/lab/CA/BC/ViewLabDisplay?segmentID=${carlos:forUriComponent(row.segmentId)}&amp;providerNo=${carlos:forUriComponent(vm.providerNo)}&amp;searchProviderNo=${carlos:forUriComponent(vm.searchProviderNo)}&amp;status=${carlos:forUriComponent(row.acknowledgedStatus)}"
                               onclick="parent.reportWindow(this.href); return false;">${carlos:forHtml(row.patientName)}</a>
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
                <td>${carlos:forHtml(row.dateDisplay)}</td>
                <td>${carlos:forHtml(row.requestingClient)}</td>
                <td>${carlos:forHtml(row.disciplineDisplay)}</td>
                <td>${carlos:forHtml(row.reportStatus)}</td>
                <td>
                    ${carlos:forHtml(row.ackCount)}<c:if test="${row.multipleAckCount ge 0}"> (${carlos:forHtml(row.multipleAckCount)})</c:if>
                    <c:if test="${row.multipleAckCountUnavailable}">
                        <span class="text-warning" role="alert" data-carlos-cml-count-warning="unavailable"><fmt:message key="cml.versionChain.unavailable"/></span>
                    </c:if>
                </td>
            </tr>
        </c:forEach>

        <c:if test="${vm.showNoMoreItems}">
            <tr class="no-more-items-row">
                <td colspan="10">
                    <input type="hidden" name="NoMoreItems" value="true"/>
                    <c:choose>
                        <c:when test="${vm.noMoreItemsFirstPage}">
                            <fmt:message key="oscarMDS.index.msgNoReports"/>
                        </c:when>
                        <c:otherwise>
                            <fmt:message key="oscarMDS.index.msgNoMoreReports"/>
                        </c:otherwise>
                    </c:choose>
                </td>
            </tr>
        </c:if>

        <c:if test="${vm.pageNum == 0}">
                    </tbody>
                </table>
            </div>
            <input type="hidden" id="totalNumberRow" value="${carlos:forHtmlAttribute(vm.totalRowCount)}"/>
            <div id="loader" style="display:none;"></div>
            <script type="text/javascript">
                if (window.jQuery && jQuery.tablesorter) {
                    jQuery.tablesorter.addParser({
                        id: "dateOfTest",
                        is: function () { return false; },
                        format: function (s) {
                            var str = String(s || "");
                            if (str.indexOf("/") !== -1) {
                                return str.substring(str.indexOf("/") + 2, str.indexOf("/") + 12);
                            }
                            if (str.indexOf(" ") !== -1) {
                                return str.substring(0, 10);
                            }
                            return str;
                        },
                        type: "text"
                    });
                    jQuery("#summaryView").tablesorter({
                        headers: { 5: { sorter: "dateOfTest" } },
                        sortList: [[5, 1]]
                    });
                }
            </script>
        </c:if>
        <c:if test="${vm.pageNum > 0}">
                </tbody>
            </table>
        </c:if>
    </c:when>
    <c:otherwise>
        <c:if test="${vm.showNoMoreItems}">
            <div class="inbox-empty-notice">
                <input type="hidden" name="NoMoreItems" value="true"/>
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

        <c:forEach var="row" items="${vm.rows}">
            <c:set var="segmentID" value="${row.segmentId}" scope="request"/>
            <c:catch var="itemRenderError">
                <c:choose>
                    <c:when test="${row.itemKind.name() eq 'DOCUMENT'}">
                        <form id="frmDocumentDisplay_${carlos:forHtmlAttribute(row.segmentId)}">
                            <input type="hidden" name="segmentID" value="${carlos:forHtmlAttribute(row.segmentId)}"/>
                            <input type="hidden" name="demoName" value="${carlos:forHtmlAttribute(row.patientName)}"/>
                            <div id="document_${carlos:forHtmlAttribute(row.segmentId)}">
                                <jsp:include page="/documentManager/ViewShowDocument" flush="true">
                                    <jsp:param name="segmentID" value="${row.segmentId}"/>
                                    <jsp:param name="demoName" value="${row.patientName}"/>
                                    <jsp:param name="providerNo" value="${vm.providerNo}"/>
                                    <jsp:param name="searchProviderNo" value="${vm.searchProviderNo}"/>
                                    <jsp:param name="status" value="${row.acknowledgedStatus}"/>
                                </jsp:include>
                            </div>
                        </form>
                    </c:when>
                    <c:when test="${row.itemKind.name() eq 'HRM'}">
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
                    </c:when>
                    <c:otherwise>
                        <jsp:include page="/lab/CA/ALL/ViewLabDisplayAjax" flush="true">
                            <jsp:param name="segmentID" value="${row.segmentId}"/>
                            <jsp:param name="demoName" value="${row.patientName}"/>
                            <jsp:param name="providerNo" value="${vm.providerNo}"/>
                            <jsp:param name="searchProviderNo" value="${vm.searchProviderNo}"/>
                            <jsp:param name="status" value="${row.acknowledgedStatus}"/>
                            <jsp:param name="showLatest" value="false"/>
                        </jsp:include>
                    </c:otherwise>
                </c:choose>
            </c:catch>
            <c:if test="${not empty itemRenderError}">
                <div class="alert alert-warning" role="alert" data-inbox-item-error="true">
                    <fmt:message key="inbox.documentsIncomplete"/>
                </div>
            </c:if>
        </c:forEach>
    </c:otherwise>
</c:choose>
