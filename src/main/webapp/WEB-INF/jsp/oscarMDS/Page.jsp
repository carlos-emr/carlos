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
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="secRoleName" value="${sessionScope.userrole},${sessionScope.user}"/>
<security:oscarSec roleName="${secRoleName}" objectName="_lab" rights="r" reverse="true">
    <c:redirect url="/securityError?type=_lab"/>
</security:oscarSec>

<c:if test="${inboxPageViewModel.inboxDocumentsIncomplete}">
    <div data-inbox-incomplete="true" role="alert" class="alert alert-warning">
        <fmt:message key="inbox.documentsIncomplete"/>
    </div>
</c:if>

<c:if test="${oldestLab != null}">
    <input type="hidden" name="oldestLab" value="<carlos:encode value='${oldestLab}' context='htmlAttribute'/>"/>
</c:if>

<c:choose>
    <c:when test="${inboxPageViewModel.listView}">
        <c:if test="${inboxPageViewModel.pageNum == 0}">
            <script type="text/javascript">
                function submitLabel(lblval) {
                    if (document.forms['labLabelForm'] && document.forms['acknowledgeForm']) {
                        document.forms['labLabelForm'].label.value = document.forms['acknowledgeForm'].label.value;
                    }
                }
                if (typeof jQuery !== "undefined" && jQuery.tablesorter) {
                    jQuery.tablesorter.addParser({
                        id: 'dateOfTest',
                        is: function () {
                            return false;
                        },
                        format: function (s) {
                            var str = String(s || "");
                            if (str.indexOf("/") !== -1) {
                                return str.substr(str.indexOf("/") + 2, 10);
                            }
                            if (str.indexOf(" ") !== -1) {
                                return str.substr(0, 10);
                            }
                            return str;
                        },
                        type: 'text'
                    });
                    jQuery(function () {
                        jQuery("#summaryView").tablesorter({
                            sortList: [[5, 1]],
                            headers: {
                                0: { sorter: false },
                                5: { sorter: 'dateOfTest' }
                            }
                        });
                    });
                }
            </script>

            <div id="scrollNumber1">
                <c:if test="${inboxPageViewModel.totalRowCount > 0}">
                    <input type="button" id="topFBtn" class="smallButton"
                           value="<fmt:message key='oscarMDS.index.btnForward'/>"
                           onclick="submitForward('${carlos:forJavaScriptAttribute(inboxPageViewModel.searchProviderNo)}', '${carlos:forJavaScriptAttribute(inboxPageViewModel.ackStatus)}');"/>
                    <c:if test="${empty inboxPageViewModel.ackStatus or inboxPageViewModel.ackStatus eq 'N'}">
                        <input type="button" id="topFileBtn" class="smallButton"
                               value="<fmt:message key='oscarMDS.index.btnFile'/>"
                               onclick="submitFile('${carlos:forJavaScriptAttribute(inboxPageViewModel.searchProviderNo)}', '${carlos:forJavaScriptAttribute(inboxPageViewModel.ackStatus)}');"/>
                    </c:if>
                </c:if>
            </div>
            <input type="hidden" id="currentNumberOfPages" value="0"/>
            <input type="hidden" id="totalNumberRow" value="${inboxPageViewModel.totalRowCount}"/>

            <div id="listViewDocs">
                <table id="summaryView" class="tablesorter">
                    <thead>
                        <tr>
                            <th>
                                <input type="checkbox" name="checkA" onclick="checkAllLabs('lab_form');"
                                       aria-label="<fmt:message key='dms.incomingDocs.select'/>"/>
                            </th>
                            <th><fmt:message key="oscarMDS.index.msgPatientName"/></th>
                            <th><fmt:message key="oscarMDS.index.msgSex"/></th>
                            <th><fmt:message key="oscarMDS.index.msgResultStatus"/></th>
                            <th><fmt:message key="oscarMDS.index.msgLabel"/></th>
                            <th>
                                <c:choose>
                                    <c:when test="${inboxPageViewModel.dateSearchType eq 'receivedCreated'}">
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

        <c:forEach var="row" items="${inboxPageViewModel.rows}">
            <c:set var="checkboxId" value="flaggedLab_${row.segmentId}_${row.labType}"/>
            <tr id="labdoc_<carlos:encode value='${row.segmentId}' context='htmlAttribute'/>"
                data-segment-id="<carlos:encode value='${row.segmentId}' context='htmlAttribute'/>"
                data-lab-type="<carlos:encode value='${row.labType}' context='htmlAttribute'/>"
                bgcolor="<carlos:encode value='${row.rowBgColor}' context='htmlAttribute'/>"
                name="<carlos:encode value='${row.rowName}' context='htmlAttribute'/>"
                class="<carlos:encode value='${row.rowCssClass}' context='htmlAttribute'/>">
                <td>
                    <label for="<carlos:encode value='${checkboxId}' context='htmlAttribute'/>"
                           aria-label="<fmt:message key='dms.incomingDocs.select'/>">
                        <input type="checkbox"
                               id="<carlos:encode value='${checkboxId}' context='htmlAttribute'/>"
                               name="flaggedLabs"
                               value="<carlos:encode value='${row.segmentId}' context='htmlAttribute'/>:<carlos:encode value='${row.labType}' context='htmlAttribute'/>"
                               <c:if test="${row.multipleAckCountUnavailable}">disabled="disabled"</c:if>/>
                    </label>
                    <input type="hidden"
                           name="labType<carlos:encode value='${row.segmentId}' context='htmlAttribute'/><carlos:encode value='${row.labType}' context='htmlAttribute'/>"
                           value="<carlos:encode value='${row.labType}' context='htmlAttribute'/>"/>
                    <input type="hidden" name="ackStatus" value="${row.matchedToPatient ? 'true' : 'false'}"/>
                    <input type="hidden" name="patientName" value="<carlos:encode value='${row.patientName}' context='htmlAttribute'/>"/>
                </td>
                <td>
                    <carlos:encode value="${row.unreadMarker}" context="html"/>
                    <c:choose>
                        <c:when test="${row.itemKindName eq 'MDS'}">
                            <a href="${pageContext.request.contextPath}/oscarMDS/ViewSegmentDisplay?segmentID=${carlos:forUriComponent(row.segmentId)}&amp;providerNo=${carlos:forUriComponent(inboxPageViewModel.providerNo)}&amp;searchProviderNo=${carlos:forUriComponent(inboxPageViewModel.searchProviderNo)}&amp;status=${carlos:forUriComponent(inboxPageViewModel.ackStatus)}"
                               onclick="parent.reportWindow(this.href); return false;"><carlos:encode value="${row.patientName}" context="html"/></a>
                        </c:when>
                        <c:when test="${row.itemKindName eq 'CML'}">
                            <a href="${pageContext.request.contextPath}/lab/CA/ON/ViewCMLDisplay?segmentID=${carlos:forUriComponent(row.segmentId)}&amp;providerNo=${carlos:forUriComponent(inboxPageViewModel.providerNo)}&amp;searchProviderNo=${carlos:forUriComponent(inboxPageViewModel.searchProviderNo)}&amp;status=${carlos:forUriComponent(inboxPageViewModel.ackStatus)}"
                               onclick="parent.reportWindow(this.href); return false;"><carlos:encode value="${row.patientName}" context="html"/></a>
                        </c:when>
                        <c:when test="${row.itemKindName eq 'HL7_REF_I12'}">
                            <a href="${pageContext.request.contextPath}/encounter/ViewRequest?segmentId=${carlos:forUriComponent(row.segmentId)}"
                               onclick="parent.popupConsultation('${carlos:forJavaScriptAttribute(row.segmentId)}'); return false;"><carlos:encode value="${row.patientName}" context="html"/></a>
                        </c:when>
                        <c:when test="${row.itemKindName eq 'HL7_TEXT'}">
                            <a href="${pageContext.request.contextPath}/lab/CA/ALL/ViewLabDisplay?inWindow=true&amp;segmentID=${carlos:forUriComponent(row.segmentId)}&amp;providerNo=${carlos:forUriComponent(inboxPageViewModel.providerNo)}&amp;searchProviderNo=${carlos:forUriComponent(inboxPageViewModel.searchProviderNo)}&amp;status=${carlos:forUriComponent(inboxPageViewModel.ackStatus)}&amp;showLatest=false"
                               onclick="parent.reportWindow(this.href); return false;"><carlos:encode value="${row.patientName}" context="html"/></a>
                        </c:when>
                        <c:when test="${row.itemKindName eq 'DOCUMENT'}">
                            <a href="${pageContext.request.contextPath}/documentManager/ViewShowDocument?inWindow=true&amp;segmentID=${carlos:forUriComponent(row.segmentId)}&amp;demoName=${carlos:forUriComponent(row.patientName)}"
                               onclick="reportWindow(this.href, screen.availHeight, screen.availWidth); return false;"><carlos:encode value="${row.patientName}" context="html"/></a>
                        </c:when>
                        <c:when test="${row.itemKindName eq 'HRM'}">
                            <a href="${pageContext.request.contextPath}/hospitalReportManager/Display?id=${carlos:forUriComponent(row.segmentId)}&amp;segmentID=${carlos:forUriComponent(row.segmentId)}&amp;providerNo=${carlos:forUriComponent(inboxPageViewModel.providerNo)}&amp;searchProviderNo=${carlos:forUriComponent(inboxPageViewModel.searchProviderNo)}&amp;status=${carlos:forUriComponent(inboxPageViewModel.ackStatus)}&amp;demoName=${carlos:forUriComponent(row.patientName)}&amp;duplicateLabIds=${carlos:forUriComponent(row.duplicateLabIdsCsv)}&amp;isListView=true&amp;inWindow=true"
                               onclick="reportWindow(this.href, 850, 1020); return false;"><carlos:encode value="${row.patientName}" context="html"/></a>
                        </c:when>
                        <c:otherwise>
                            <a href="${pageContext.request.contextPath}/lab/CA/BC/ViewLabDisplay?segmentID=${carlos:forUriComponent(row.segmentId)}&amp;providerNo=${carlos:forUriComponent(inboxPageViewModel.providerNo)}&amp;searchProviderNo=${carlos:forUriComponent(inboxPageViewModel.searchProviderNo)}&amp;status=${carlos:forUriComponent(inboxPageViewModel.ackStatus)}"
                               onclick="parent.reportWindow(this.href); return false;"><carlos:encode value="${row.patientName}" context="html"/></a>
                        </c:otherwise>
                    </c:choose>
                </td>
                <td><carlos:encode value="${row.sex}" context="html"/></td>
                <td>
                    <c:if test="${row.abnormal}">
                        <fmt:message key="oscarMDS.index.msgAbnormal"/>
                    </c:if>
                </td>
                <td class="lab-label"><carlos:encode value="${row.label}" context="html"/></td>
                <td><carlos:encode value="${row.dateDisplay}" context="html"/></td>
                <td><carlos:encode value="${row.requestingClient}" context="html"/></td>
                <td><carlos:encode value="${row.disciplineDisplay}" context="html"/></td>
                <td>
                    <c:choose>
                        <c:when test="${row.reportStatus eq 'F'}">
                            <fmt:message key="oscarMDS.index.msgFinal"/>
                        </c:when>
                        <c:when test="${row.reportStatus eq 'P'}">
                            <fmt:message key="oscarMDS.index.msgPartial"/>
                        </c:when>
                        <c:otherwise>
                            <carlos:encode value="${row.reportStatus}" context="html"/>
                        </c:otherwise>
                    </c:choose>
                </td>
                <td>
                    <carlos:encode value="${row.ackCount}" context="html"/><c:if test="${row.multipleAckCount >= 0}"> (<carlos:encode value="${row.multipleAckCount}" context="html"/>)</c:if>
                    <c:if test="${row.multipleAckCountUnavailable}">
                        <span class="text-warning" role="alert" data-carlos-cml-count-warning="unavailable"><fmt:message key="cml.versionChain.unavailable"/></span>
                    </c:if>
                </td>
            </tr>
        </c:forEach>

        <c:if test="${inboxPageViewModel.showNoMoreItems}">
            <tr class="no-more-items">
                <td colspan="10" align="center">
                    <input type="hidden" name="NoMoreItems" value="true"/>
                    <c:choose>
                        <c:when test="${inboxPageViewModel.noMoreItemsFirstPage}">
                            <fmt:message key="oscarMDS.index.msgNoReports"/>
                        </c:when>
                        <c:otherwise>
                            <fmt:message key="oscarMDS.index.msgNoMoreReports"/>
                        </c:otherwise>
                    </c:choose>
                </td>
            </tr>
        </c:if>

        <c:if test="${inboxPageViewModel.pageNum == 0}">
                    </tbody>
                </table>
            </div>
            <div id="loader" style="display:none;"></div>
        </c:if>
    </c:when>

    <c:otherwise>
        <c:forEach var="row" items="${inboxPageViewModel.rows}">
            <c:set var="segmentID" value="${row.segmentId}" scope="request"/>
            <c:choose>
                <c:when test="${row.document}">
                    <!-- segment ID <carlos:encode value="${row.segmentId}" context="html"/>  -->
                    <!-- demographic name <carlos:encode value="${row.patientName}" context="html"/>  -->
                    <form id="frmDocumentDisplay_<carlos:encode value='${row.segmentId}' context='htmlAttribute'/>">
                        <input type="hidden" name="segmentID" value="<carlos:encode value='${row.segmentId}' context='htmlAttribute'/>"/>
                        <input type="hidden" name="demoName" value="<carlos:encode value='${row.patientName}' context='htmlAttribute'/>"/>
                    </form>
                    <div id="document_<carlos:encode value='${row.segmentId}' context='htmlAttribute'/>">
                        <jsp:include page="/documentManager/ViewShowDocument" flush="true">
                            <jsp:param name="segmentID" value="${row.segmentId}"/>
                            <jsp:param name="demoName" value="${row.patientName}"/>
                            <jsp:param name="providerNo" value="${inboxPageViewModel.providerNo}"/>
                            <jsp:param name="searchProviderNo" value="${inboxPageViewModel.searchProviderNo}"/>
                            <jsp:param name="status" value="${inboxPageViewModel.ackStatus}"/>
                        </jsp:include>
                    </div>
                </c:when>
                <c:when test="${row.hrm}">
                    <jsp:include page="/WEB-INF/jsp/hospitalReportManager/displayHRMReport.jsp" flush="true">
                        <jsp:param name="inboxInline" value="true"/>
                        <jsp:param name="id" value="${row.segmentId}"/>
                        <jsp:param name="segmentID" value="${row.segmentId}"/>
                        <jsp:param name="providerNo" value="${inboxPageViewModel.providerNo}"/>
                        <jsp:param name="searchProviderNo" value="${inboxPageViewModel.searchProviderNo}"/>
                        <jsp:param name="status" value="${inboxPageViewModel.ackStatus}"/>
                        <jsp:param name="demoName" value="${row.patientName}"/>
                        <jsp:param name="duplicateLabIds" value="${row.duplicateLabIdsCsv}"/>
                    </jsp:include>
                </c:when>
                <c:otherwise>
                    <jsp:include page="/lab/CA/ALL/ViewLabDisplayAjax" flush="true">
                        <jsp:param name="segmentID" value="${row.segmentId}"/>
                        <jsp:param name="demoName" value="${row.patientName}"/>
                        <jsp:param name="providerNo" value="${inboxPageViewModel.providerNo}"/>
                        <jsp:param name="searchProviderNo" value="${inboxPageViewModel.searchProviderNo}"/>
                        <jsp:param name="status" value="${inboxPageViewModel.ackStatus}"/>
                        <jsp:param name="showLatest" value="false"/>
                    </jsp:include>
                </c:otherwise>
            </c:choose>
        </c:forEach>

        <c:if test="${inboxPageViewModel.showNoMoreItems}">
            <div align="center">
                <input type="hidden" name="NoMoreItems" value="true"/>
                <c:choose>
                    <c:when test="${inboxPageViewModel.noMoreItemsFirstPage}">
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
