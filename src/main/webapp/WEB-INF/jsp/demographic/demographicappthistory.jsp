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

    Modifications by CARLOS Contributors, 2026.
    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<!DOCTYPE html>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.i18n.datatablescode" var="datatablesCode"/>
<fmt:message key="global.btnClose" var="closeLabel"/>
<html lang="${pageContext.request.locale.language}">
<head>
    <carlos:scriptPolicy/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title><fmt:message key="demographic.demographicappthistory.title"/></title>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css"/>
    <carlos:stylesheet href="/css/demographic/demographicappthistory.css"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js" defer="defer"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/demographic/demographicappthistory.js" defer="defer"/>
</head>
<body>
<div class="container"
     data-start="demographic.appt-history"
     data-show-deleted="${history.showDeleted ? 'true' : 'false'}"
     data-deleted-url="${carlos:forHtmlAttribute(history.toggleDeletedUrl)}"
     data-active-url="${carlos:forHtmlAttribute(history.toggleNotDeletedUrl)}"
     data-datatables-lang-url="${pageContext.request.contextPath}/library/DataTables/i18n/${carlos:forUriComponent(datatablesCode)}.json">

    <div id="jsAlertBanner"
         class="alert alert-danger alert-dismissible appt-history-alert-hidden"
         role="alert">
        <span id="jsAlertText"></span>
        <button type="button"
                class="btn-close"
                data-on-click="appt-history.dismiss-alert"
                aria-label="${carlos:forHtmlAttribute(closeLabel)}"></button>
    </div>

    <div class="page-header-bar d-flex align-items-center justify-content-between py-2 mb-3 border-bottom" id="header">
        <div class="d-flex align-items-center gap-2">
            <i class="fa-solid fa-clock-rotate-left" aria-hidden="true"></i>
            <span class="fw-semibold"><fmt:message key="demographic.demographicappthistory.msgHistory"/></span>
        </div>
        <div class="text-muted small">
            <fmt:message key="demographic.demographicappthistory.msgResults"/>:
            <carlos:encode value="${history.patientLastName}"/>,<carlos:encode value="${history.patientFirstName}"/>(<carlos:encode value="${history.demographicNo}"/>)
        </div>
    </div>

    <div class="bg-light border rounded p-2">
        <div class="row g-2">
            <div class="col-12 col-md-2">
                <nav class="d-flex flex-column gap-1" aria-label="<fmt:message key="demographic.demographicappthistory.msgHistory"/>">
                    <label for="showDeleted">
                        <input type="checkbox" name="showDeleted" id="showDeleted"
                               data-on-change="appt-history.toggle-deleted"/>
                        <fmt:message key="demographic.demographicappthistory.msgShowDeleted"/>
                    </label>
                </nav>
            </div>

            <div class="col-12 col-md-10">
                <table id="apptHistoryTbl" class="table">
                    <thead>
                    <tr>
                        <th scope="col"><fmt:message key="demographic.demographicappthistory.msgApptDate"/></th>
                        <th scope="col"><fmt:message key="demographic.demographicappthistory.msgFrom"/></th>
                        <th scope="col"><fmt:message key="demographic.demographicappthistory.msgTo"/></th>
                        <th scope="col"><fmt:message key="demographic.demographicappthistory.msgStatus"/></th>
                        <th scope="col"><fmt:message key="demographic.demographicappthistory.msgType"/></th>
                        <th scope="col"><fmt:message key="demographic.demographicappthistory.msgReason"/></th>
                        <th scope="col"><fmt:message key="demographic.demographicappthistory.msgProvider"/></th>
                        <th scope="col"><fmt:message key="demographic.demographicappthistory.msgComments"/></th>
                        <c:if test="${history.multisitesEnabled}">
                            <th scope="col"><fmt:message key="Appointment.formLocation"/></th>
                        </c:if>
                    </tr>
                    </thead>
                    <tbody>
                    <c:if test="${history.appointmentsUnavailable}">
                        <tr>
                            <td colspan="${history.multisitesEnabled ? 9 : 8}"><fmt:message key="appointment.appointmentgrouprecords.legendUnavailable"/></td>
                        </tr>
                    </c:if>
                    <c:forEach items="${history.rows}" var="row">
                        <tr class="${row.deleted ? 'appt-history-deleted' : ''}"
                            data-appt-no="${carlos:forHtmlAttribute(row.appointmentNo)}"
                            data-demographic-no="${carlos:forHtmlAttribute(history.demographicNo)}"
                            data-provider-no="${carlos:forHtmlAttribute(row.providerNo)}">
                            <td>
                                <button type="button" class="link-button"
                                        data-on-click="appt-history.open"
                                        data-height="535" data-width="860"
                                        data-url="${carlos:forHtmlAttribute(row.editUrl)}"><carlos:encode value="${row.appointmentDate}"/></button>
                            </td>
                            <td class="time"><carlos:encode value="${row.startTime}"/>&nbsp;</td>
                            <td class="time"><carlos:encode value="${row.endTime}"/>&nbsp;</td>
                            <td>
                                <c:if test="${not empty row.statusDescription}">
                                    <carlos:encode value="${row.statusDescription}"/>&nbsp;
                                </c:if>
                            </td>
                            <td><carlos:encode value="${row.appointmentType}"/>&nbsp;</td>
                            <td><carlos:encode value="${row.reasonText}"/></td>
                            <td>
                                <c:choose>
                                    <c:when test="${row.providerMissing}">
                                        <fmt:message key="global.na"/>
                                    </c:when>
                                    <c:otherwise>
                                        <carlos:encode value="${row.providerName}"/>&nbsp;
                                    </c:otherwise>
                                </c:choose>
                            </td>
                            <td>
                                &nbsp;<carlos:encode value="${row.remarks}"/>
                                <c:if test="${not empty row.remarks and not empty row.comments}"><br/>&nbsp;</c:if>
                                <carlos:encode value="${row.comments}"/>
                            </td>
                            <c:if test="${history.multisitesEnabled}">
                                <td style="background-color:${carlos:forCssString(row.siteColor)}"><carlos:encode value="${row.siteLabel}"/></td>
                            </c:if>
                        </tr>
                    </c:forEach>
                    </tbody>
                </table>

                <c:if test="${history.hasPrevPage}">
                    <div class="mb-2">
                        <a class="btn btn-primary" href="${carlos:forHtmlAttribute(history.prevPageUrl)}">
                            <fmt:message key="demographic.demographicappthistory.btnPrevPage"/>
                        </a>
                    </div>
                </c:if>
                <c:if test="${history.hasNextPage}">
                    <div class="mb-2">
                        <a class="btn btn-primary" href="${carlos:forHtmlAttribute(history.nextPageUrl)}">
                            <fmt:message key="demographic.demographicappthistory.btnNextPage"/>
                        </a>
                    </div>
                </c:if>
            </div>
        </div>
    </div>
</div>
</body>
</html>
