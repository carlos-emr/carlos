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
    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Billing Report</title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <style>
        /* Send and Send again are buttons (they post, they go nowhere) that read as the links OSCAR 19 showed. */
        .teleplan-send-button { font: inherit; vertical-align: baseline; }
    </style>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/BC/teleplanSubmission.js" defer="defer"/>
</head>

<body>
<h3><fmt:message key="admin.admin.genTeleplanFile2"/></h3>

<div class="container-fluid card card-body bg-body-tertiary"
     data-start="billing.teleplan.submission"
     data-send-action="${pageContext.request.contextPath}/billing/CA/BC/ManageTeleplanSendFile"
     data-year="${carlos:forHtmlAttribute(page.thisYear)}">
    <div id="Layer2"
         style="position: absolute; left: 76px; top: 190px; width: 129px; height: 123px; z-index: 2; border: 1px none #000000; visibility: hidden;">
        <table width="100%" border="0" cellspacing="0" cellpadding="0" style="background-color:white">
            <tr bgcolor="#DDDDEE">
                <td align="CENTER">Last5 Years</td>
            </tr>
            <%-- Each year reopens this page's Activity List for that year: a GET without providers only renders it
                 (#4439 D3). They opened the simulation page, which has no Activity List, and each was listed twice. --%>
            <c:forEach items="${page.years}" var="year">
                <tr>
                    <td align="CENTER"><a
                            href="${pageContext.request.contextPath}/billing/CA/BC/GenerateTeleplanFile?year=${carlos:forUriComponent(year)}">YEAR <carlos:encode value="${year}"/>
                    </a></td>
                </tr>
            </c:forEach>
        </table>
    </div>


    <h4>Teleplan Report - <carlos:encode value="${page.thisYear}"/>
    </h4>
    <c:if test="${not empty page.error}"><carlos:encode value="${page.error}"/></c:if>
    <c:if test="${page.moreInvoices}">
        <div class="alert alert-info" role="status"><fmt:message key="billing.bc.teleplan.moreInvoices"/></div>
    </c:if>

    <c:if test="${page.canGenerate}">
        <p class="form-text"><fmt:message key="billing.bc.teleplan.batchHint"/></p>
        <form action="${pageContext.request.contextPath}/billing/CA/BC/GenerateTeleplanFile" method="post"
              data-on-submit="billing.teleplan.checkSubmit"
              class="d-flex flex-wrap align-items-center gap-2">

            Select provider
            <select name="providers">
                <c:if test="${page.canGenerateAll}">
                    <option value="all">All Providers</option>
                </c:if>
                <c:forEach items="${page.providers}" var="provider">
                    <option value="${carlos:forHtmlAttribute(provider.ohipNo)}"><carlos:encode value="${provider.lastName}"/>,<carlos:encode value="${provider.firstName}"/>
                    </option>
                </c:forEach>
            </select>
            <input class="btn btn-primary" type="submit" name="Submit" value="Create Report">
        </form>
    </c:if>

    Activity List | <a href="#" data-on-click="billing.teleplan.showArchive" data-target="Layer2">Show Archive</a>
    <button class="btn float-end" type="button" value="Print" data-on-click="print-page">
        <i class="fa-solid fa-print"></i> Print</button>


    <table class="table table-striped table-sm">
        <thead>
        <tr style="background-color:${carlos:forHtmlAttribute(page.yearColor)}">
            <th width="12%">Provider</th>
            <th width="14%">Group Number</th>
            <th width="20%">Creation Date</th>
            <th width="15%">Claims/Records</th>
            <th>Teleplan</th>
            <th width="15%">MSP Filename</th>
            <th>HTML Filename</th>
        </tr>
        </thead>
        <tbody>
        <c:forEach var="batch" items="${page.batches}">
            <tr bgcolor="${carlos:forHtmlAttribute(batch.rowColor)}" align="center">
                <td><carlos:encode value="${batch.providerOhipNo}"/>&nbsp;</td>
                <td><carlos:encode value="${batch.groupNo}"/>&nbsp;</td>
                <td><carlos:encode value="${batch.updateDateTime}"/>&nbsp;</td>
                <td><carlos:encode value="${batch.claimRecord}"/>&nbsp;</td>
                <td><c:choose>
                    <c:when test="${batch.sendState eq 'SEND_AGAIN'}">
                        <fmt:message key="billing.bc.manageTeleplan.sendAgainConfirm" var="sendAgainConfirm"/>
                        <span class="text-danger teleplan-unconfirmed"><fmt:message
                                key="billing.bc.manageTeleplan.unconfirmedUpload"/>
                            (<carlos:encode value="${batch.unconfirmedAt}"/>)</span><br>
                        <button type="button" class="teleplan-send-again btn btn-link p-0 teleplan-send-button"
                                data-on-click="billing.teleplan.send"
                                data-batch-id="${carlos:forHtmlAttribute(batch.id)}"
                                data-reconciled-attempt="${carlos:forHtmlAttribute(batch.unconfirmedAttempt)}"
                                data-confirm="${carlos:forHtmlAttribute(sendAgainConfirm)}">
                            <fmt:message key="billing.bc.manageTeleplan.sendAgain"/>
                        </button>
                    </c:when>
                    <c:when test="${batch.sendState eq 'IN_PROGRESS'}">
                        <span class="teleplan-in-progress"><fmt:message
                                key="billing.bc.manageTeleplan.uploadInProgress"/>
                            (<carlos:encode value="${batch.unconfirmedAt}"/>)</span>
                    </c:when>
                    <c:when test="${batch.sendState eq 'SEND'}">
                        <button type="button" class="btn btn-link p-0 teleplan-send-button"
                                data-on-click="billing.teleplan.send"
                                data-batch-id="${carlos:forHtmlAttribute(batch.id)}">
                            Send
                        </button>
                    </c:when>
                    <c:when test="${batch.sendState eq 'OUT_OF_SCOPE'}">
                        <span title="Claim file outside your billing scope">&mdash;</span>
                    </c:when>
                    <c:otherwise>
                        Sent
                    </c:otherwise>
                </c:choose></td>

                <%-- DownloadBilling serves only a file a batch in billactivity names, from HOME_DIR (#4439 D5),
                     and only within the caller's billing scope. --%>
                <td><c:choose>
                    <c:when test="${batch.downloadableMsp}">
                        <a href="${pageContext.request.contextPath}/billing/CA/BC/DownloadBilling?filename=${carlos:forUriComponent(batch.ohipFilename)}&amp;type=msp">
                            <carlos:encode value="${batch.ohipFilename}"/>
                        </a>
                    </c:when>
                    <c:otherwise><span title="Shared claim file outside your billing scope">&mdash;</span></c:otherwise>
                </c:choose></td>
                <td><c:choose>
                    <c:when test="${batch.downloadableHtml}">
                        <a href="${pageContext.request.contextPath}/billing/CA/BC/DownloadBilling?filename=${carlos:forUriComponent(batch.htmlFilename)}&amp;type=html">
                            <carlos:encode value="${batch.htmlFilename}"/>
                        </a>
                    </c:when>
                    <c:otherwise><span title="Report outside your billing scope">&mdash;</span></c:otherwise>
                </c:choose></td>
            </tr>
        </c:forEach>
        </tbody>
    </table>
</div>
</body>
</html>
