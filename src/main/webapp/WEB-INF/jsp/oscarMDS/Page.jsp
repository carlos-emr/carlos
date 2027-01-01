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
    Paged inbox result fragment rendered by DocumentInboxController#showContent.
    Requires `inboxPageViewModel` (InboxPageViewModel) in request scope.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:script src="/js/carlosPage.js" defer="defer"/>
<carlos:script src="/js/mds/inboxPage.js" defer="defer"/>
<c:set var="vm" value="${inboxPageViewModel}"/>
<c:if test="${not empty vm}">
    <%-- Tells the inbox script an inbox page from any other answer, such as the sign-in page. --%>
    <div hidden data-carlos-inbox-page="${carlos:forHtmlAttribute(vm.pageNum() + 1)}"></div>
    <c:choose>
        <c:when test="${vm.isListView()}">
            <c:choose>
                <c:when test="${vm.pageNum() == 0}">
                    <div id="scrollNumber1" class="mb-2 d-flex align-items-center gap-2">
                        <input id="topFBtn" type="button" class="btn btn-primary btn-sm"
                               value="<fmt:message key='oscarMDS.index.btnForward'/>"
                               data-on-click="mds.page.forward"
                               data-search-provider-no="${carlos:forHtmlAttribute(vm.searchProviderNo())}"
                               data-status="${carlos:forHtmlAttribute(vm.ackStatus())}"/>
                        <input id="topFileBtn" type="button" class="btn btn-secondary btn-sm"
                               value="<fmt:message key='oscarMDS.index.btnFile'/>"
                               data-on-click="mds.page.file"
                               data-search-provider-no="${carlos:forHtmlAttribute(vm.searchProviderNo())}"
                               data-status="${carlos:forHtmlAttribute(vm.ackStatus())}"/>
                        <input type="hidden" name="totalNumberRow" id="totalNumberRow" value="${carlos:forHtmlAttribute(vm.totalRowCount())}"/>
                    </div>
                    <c:if test="${vm.inboxDocumentsIncomplete()}">
                        <div class="alert alert-warning py-1 mb-2" role="alert" data-inbox-incomplete="true">
                            <fmt:message key="inbox.documentsIncomplete"/>
                        </div>
                    </c:if>
                    <div id="listViewDocs">
                        <table id="summaryView" class="table table-striped table-sm tablesorter">
                            <thead>
                            <tr>
                                <th class="checkbox">
                                    <input type="checkbox" name="checkA" aria-label="Select all"
                                           data-on-click="mds.page.checkAll" data-form-id="lab_form"/>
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
                </c:when>
                <c:otherwise>
                    <c:if test="${vm.inboxDocumentsIncomplete()}">
                        <div class="alert alert-warning py-1 mb-2" role="alert" data-inbox-incomplete="true">
                            <fmt:message key="inbox.documentsIncomplete"/>
                        </div>
                    </c:if>
                    <table hidden><tbody id="carlos-inbox-summary-body">
                </c:otherwise>
            </c:choose>

            <c:forEach var="row" items="${vm.rows()}" varStatus="loop">
                <c:choose>
                    <c:when test="${row.itemKind() eq 'DOCUMENT'}">
                        <c:url var="rowUrl" value="/documentManager/ViewShowDocument">
                            <c:param name="inWindow" value="true"/>
                            <c:param name="segmentID" value="${row.segmentId()}"/>
                            <c:param name="providerNo" value="${vm.providerNo()}"/>
                            <c:param name="searchProviderNo" value="${vm.searchProviderNo()}"/>
                            <c:param name="status" value="${vm.ackStatus()}"/>
                            <c:param name="demoName" value="${row.patientName()}"/>
                        </c:url>
                    </c:when>
                    <c:when test="${row.itemKind() eq 'HRM'}">
                        <c:url var="rowUrl" value="/hospitalReportManager/Display">
                            <c:param name="inWindow" value="true"/>
                            <c:param name="id" value="${row.segmentId()}"/>
                            <c:param name="segmentID" value="${row.segmentId()}"/>
                            <c:param name="providerNo" value="${vm.providerNo()}"/>
                            <c:param name="searchProviderNo" value="${vm.searchProviderNo()}"/>
                            <c:param name="status" value="${vm.ackStatus()}"/>
                            <c:param name="demoName" value="${row.patientName()}"/>
                            <c:param name="duplicateLabIds" value="${row.duplicateLabIdsCsv()}"/>
                        </c:url>
                    </c:when>
                    <c:when test="${row.itemKind() eq 'MDS'}">
                        <c:url var="rowUrl" value="/oscarMDS/ViewSegmentDisplay">
                            <c:param name="segmentID" value="${row.segmentId()}"/>
                            <c:param name="providerNo" value="${vm.providerNo()}"/>
                            <c:param name="searchProviderNo" value="${vm.searchProviderNo()}"/>
                            <c:param name="status" value="${vm.ackStatus()}"/>
                        </c:url>
                    </c:when>
                    <c:when test="${row.itemKind() eq 'CML'}">
                        <c:url var="rowUrl" value="/lab/CA/ON/ViewCMLDisplay">
                            <c:param name="segmentID" value="${row.segmentId()}"/>
                            <c:param name="providerNo" value="${vm.providerNo()}"/>
                            <c:param name="searchProviderNo" value="${vm.searchProviderNo()}"/>
                            <c:param name="status" value="${vm.ackStatus()}"/>
                        </c:url>
                    </c:when>
                    <c:when test="${row.itemKind() eq 'HL7_REF_I12'}">
                        <c:url var="rowUrl" value="/lab/CA/ALL/ViewLabDisplay">
                            <c:param name="segmentID" value="${row.segmentId()}"/>
                            <c:param name="providerNo" value="${vm.providerNo()}"/>
                            <c:param name="searchProviderNo" value="${vm.searchProviderNo()}"/>
                            <c:param name="status" value="${vm.ackStatus()}"/>
                            <c:param name="inWindow" value="true"/>
                            <c:param name="showLatest" value="false"/>
                        </c:url>
                    </c:when>
                    <c:when test="${row.itemKind() eq 'HL7_TEXT'}">
                        <c:url var="rowUrl" value="/lab/CA/ALL/ViewLabDisplay">
                            <c:param name="segmentID" value="${row.segmentId()}"/>
                            <c:param name="providerNo" value="${vm.providerNo()}"/>
                            <c:param name="searchProviderNo" value="${vm.searchProviderNo()}"/>
                            <c:param name="status" value="${vm.ackStatus()}"/>
                            <c:param name="inWindow" value="true"/>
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
                    name="${carlos:forHtmlAttribute(row.rowName())}"
                    data-lab-type="${carlos:forHtmlAttribute(row.labType())}"
                    data-segment-id="${carlos:forHtmlAttribute(row.segmentId())}"
                    class="${carlos:forHtmlAttribute(row.rowCssClass())}">
                    <td class="checkbox">
                        <input type="checkbox"
                               id="flaggedLab_${carlos:forHtmlAttribute(row.segmentId())}_${carlos:forHtmlAttribute(row.labType())}"
                               name="flaggedLabs"
                               value="${carlos:forHtmlAttribute(row.segmentId())}:${carlos:forHtmlAttribute(row.labType())}"
                               <c:if test="${row.multipleAckCountUnavailable() or row.acknowledgedStatus() eq 'A'}">disabled="disabled"</c:if>/>
                        <input type="hidden"
                               name="labType${carlos:forHtmlAttribute(row.segmentId())}${carlos:forHtmlAttribute(row.labType())}"
                               value="${carlos:forHtmlAttribute(row.labType())}"/>
                        <input type="hidden" name="ackStatus"
                               value="${carlos:forHtmlAttribute(row.acknowledgedStatus())}"/>
                        <input type="hidden" name="patientName"
                               value="${carlos:forHtmlAttribute(row.patientName())}"/>
                    </td>
                    <td nowrap>
                        <a href="${carlos:forHtmlAttribute(rowUrl)}"
                           data-on-click="mds.page.openReport"><carlos:encode value="${row.unreadMarker()}"/><carlos:encode value="${row.patientName()}"/></a>
                    </td>
                    <td nowrap>${carlos:forHtml(row.sex())}</td>
                    <td nowrap>
                        <c:choose>
                            <c:when test="${row.abnormal()}"><fmt:message key="oscarMDS.index.msgAbnormal"/></c:when>
                            <c:otherwise>&nbsp;</c:otherwise>
                        </c:choose>
                    </td>
                    <td>${carlos:forHtml(row.label())}</td>
                    <td nowrap data-text="${carlos:forHtmlAttribute(row.sortDateIso())}">${carlos:forHtml(row.dateDisplay())}</td>
                    <td nowrap>${carlos:forHtml(row.requestingClient())}</td>
                    <td nowrap>${carlos:forHtml(row.disciplineDisplay())}</td>
                    <td nowrap>${carlos:forHtml(row.reportStatus())}</td>
                    <td nowrap>
                        <carlos:encode value="${row.ackCount()}"/>
                        <c:if test="${row.multipleAckCount() >= 0}">
                            (<carlos:encode value="${row.multipleAckCount()}"/>)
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

            <c:choose>
                <c:when test="${vm.pageNum() == 0}">
                    </tbody>
                    </table>
                    </div>
                </c:when>
                <c:otherwise>
                    </tbody>
                    </table>
                </c:otherwise>
            </c:choose>

            <c:if test="${vm.endOfResults()}">
                <div class="text-center text-muted py-2" data-carlos-inbox-end="true">
                    <c:choose>
                        <c:when test="${vm.emptyFirstPage()}">
                            <fmt:message key="oscarMDS.index.msgNoReports"/>
                        </c:when>
                        <c:otherwise>
                            <fmt:message key="oscarMDS.index.msgNoMoreReports"/>
                        </c:otherwise>
                    </c:choose>
                </div>
            </c:if>
        </c:when>

        <c:otherwise>
            <c:if test="${vm.inboxDocumentsIncomplete()}">
                <div class="alert alert-warning py-1 mb-2" role="alert" data-inbox-incomplete="true">
                    <fmt:message key="inbox.documentsIncomplete"/>
                </div>
            </c:if>
            <c:forEach var="row" items="${vm.rows()}">
                <c:set var="segmentID" value="${row.segmentId()}" scope="request"/>
                <div id="${row.itemKind() eq 'DOCUMENT' ? 'document_' : 'labdoc_'}${carlos:forHtmlAttribute(row.segmentId())}" class="mb-3"
                     data-lab-type="${carlos:forHtmlAttribute(row.labType())}"
                     data-segment-id="${carlos:forHtmlAttribute(row.segmentId())}">
                <c:catch var="itemRenderError">
                    <c:choose>
                        <c:when test="${row.itemKind() eq 'DOCUMENT'}">
                            <carlos:inboxItem page="/documentManager/ViewShowDocument"
                                              segmentID="${row.segmentId()}"
                                              providerNo="${vm.providerNo()}"
                                              searchProviderNo="${vm.searchProviderNo()}"
                                              status="${vm.ackStatus()}"
                                              inPreview="true"/>
                        </c:when>
                        <c:when test="${row.itemKind() eq 'HRM'}">
                            <carlos:inboxItem page="/hospitalReportManager/Display"
                                              id="${row.segmentId()}"
                                              segmentID="${row.segmentId()}"
                                              providerNo="${vm.providerNo()}"
                                              searchProviderNo="${vm.searchProviderNo()}"
                                              status="${vm.ackStatus()}"
                                              demoName="${row.patientName()}"
                                              duplicateLabIds="${row.duplicateLabIdsCsv()}"
                                              inboxInline="true"/>
                        </c:when>
                        <c:when test="${row.itemKind() eq 'MDS'}">
                            <carlos:inboxItem page="/oscarMDS/ViewSegmentDisplay"
                                              segmentID="${row.segmentId()}"
                                              providerNo="${vm.providerNo()}"
                                              searchProviderNo="${vm.searchProviderNo()}"
                                              status="${vm.ackStatus()}"
                                              inPreview="true"/>
                        </c:when>
                        <c:when test="${row.itemKind() eq 'CML'}">
                            <carlos:inboxItem page="/lab/CA/ON/ViewCMLDisplay"
                                              segmentID="${row.segmentId()}"
                                              providerNo="${vm.providerNo()}"
                                              searchProviderNo="${vm.searchProviderNo()}"
                                              status="${vm.ackStatus()}"
                                              inPreview="true"/>
                        </c:when>
                        <c:when test="${row.itemKind() eq 'HL7_TEXT' || row.itemKind() eq 'HL7_REF_I12'}">
                            <carlos:inboxItem page="/lab/CA/ALL/ViewLabDisplayAjax"
                                              segmentID="${row.segmentId()}"
                                              providerNo="${vm.providerNo()}"
                                              searchProviderNo="${vm.searchProviderNo()}"
                                              status="${vm.ackStatus()}"
                                              inPreview="true"/>
                        </c:when>
                        <c:otherwise>
                            <carlos:inboxItem page="/lab/CA/BC/ViewLabDisplay"
                                              segmentID="${row.segmentId()}"
                                              providerNo="${vm.providerNo()}"
                                              searchProviderNo="${vm.searchProviderNo()}"
                                              status="${vm.ackStatus()}"
                                              inPreview="true"/>
                        </c:otherwise>
                    </c:choose>
                </c:catch>
                <c:if test="${not empty itemRenderError}">
                    <div class="alert alert-warning mb-2" role="alert">
                        <fmt:message key="oscarMDS.segmentDisplay.msgLoadFailed"/>
                    </div>
                </c:if>
                </div>
            </c:forEach>
            <c:if test="${vm.endOfResults()}">
                <div class="text-center text-muted py-2" data-carlos-inbox-end="true">
                    <c:choose>
                        <c:when test="${vm.emptyFirstPage()}">
                            <fmt:message key="oscarMDS.index.msgNoReports"/>
                        </c:when>
                        <c:otherwise>
                            <fmt:message key="oscarMDS.index.msgNoMoreReports"/>
                        </c:otherwise>
                    </c:choose>
                </div>
            </c:if>
        </c:otherwise>
    </c:choose>
</c:if>
