<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos

    SPDX-License-Identifier: GPL-3.0-or-later
--%>
<%--
  Purpose: Shows an Ontario MOH "L"-series XML report rendered from the structured mohLReport model.
  Paired action: OnMohLReportController populates mohLReport, optional mohLReportError, pageLang.
  One error banner shows when the file could not be read (mohLReportError) or when no report could be
  built from it (no mohLReport). The report needs no script in the browser.
  @since 2026-12-19
--%>
<%@ page language="java" contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>

<fmt:setBundle basename="oscarResources"/>

<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(not empty pageLang ? pageLang : pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
    <title>CARLOS Ontario MOH Report</title>
    <carlos:stylesheet href="/billing/CA/ON/billing.css"/>
    <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
    <carlos:stylesheet href="/css/billing-on-moh-lreport.css"/>
    <carlos:script src="/js/billing-on-moh-lreport-print.js" defer="defer"/>
</head>
<body class="BodyStyle">
<header class="noprint mb-3 p-2 border-bottom">
    <button type="button" id="mohLReportPrintBtn" class="btn btn-secondary">
        <fmt:message key="global.btnPrint"/>
    </button>
</header>

<main class="container-fluid py-2">
    <c:choose>
        <c:when test="${not empty mohLReportError}">
            <div id="MOHreportServerError" class="alert alert-danger" role="alert">
                <carlos:encode value="${mohLReportError}" context="html"/>
            </div>
        </c:when>
        <c:otherwise>
            <c:if test="${empty mohLReport}">
                <div id="MOHreportError" class="alert alert-danger" role="alert">
                    Unable to display this Ontario MOH XML report. The report data or stylesheet could not be processed.
                </div>
            </c:if>
            <div id="MOHreport"><c:if test="${not empty mohLReport}"><article class="moh-report moh-report-${carlos:forHtmlAttribute(mohLReport.kind)}">
                <c:if test="${not empty mohLReport.title or not empty mohLReport.metadata}">
                    <header class="moh-report-header">
                        <h1><carlos:encode value="${mohLReport.title}" context="html"/></h1>
                        <dl class="moh-report-meta">
                            <c:forEach var="field" items="${mohLReport.metadata}">
                                <dt><carlos:encode value="${field.label}" context="html"/></dt>
                                <dd><carlos:encode value="${field.value}" context="html"/></dd>
                            </c:forEach>
                        </dl>
                    </header>
                </c:if>
                <c:forEach var="group" items="${mohLReport.groups}">
                    <section class="moh-report-group">
                        <c:if test="${group.hasDetails}">
                            <h2>Group Details</h2>
                            <dl class="moh-report-meta">
                                <c:forEach var="field" items="${group.details}">
                                    <dt><carlos:encode value="${field.label}" context="html"/></dt>
                                    <dd><carlos:encode value="${field.value}" context="html"/></dd>
                                </c:forEach>
                            </dl>
                        </c:if>
                        <c:forEach var="provider" items="${group.providers}">
                            <section class="moh-report-provider">
                                <c:if test="${provider.hasDetails}">
                                    <h3>Physician</h3>
                                    <dl class="moh-report-meta">
                                        <c:forEach var="field" items="${provider.details}">
                                            <dt><carlos:encode value="${field.label}" context="html"/></dt>
                                            <dd><carlos:encode value="${field.value}" context="html"/></dd>
                                        </c:forEach>
                                    </dl>
                                </c:if>
                                <c:if test="${mohLReport.kind eq 'ou' and not empty provider.serviceRows}">
                                    <table class="moh-report-table">
                                        <thead>
                                            <tr>
                                                <th scope="col">Patient</th>
                                                <th scope="col">Health Number</th>
                                                <th scope="col">Birth Date</th>
                                                <th scope="col">Sex</th>
                                                <th scope="col">Service Date</th>
                                                <th scope="col">Service Code</th>
                                                <th scope="col">Service Description</th>
                                                <th scope="col" class="moh-report-numeric">Amount</th>
                                            </tr>
                                        </thead>
                                        <tbody>
                                            <c:forEach var="row" items="${provider.serviceRows}">
                                                <tr>
                                                    <td><carlos:encode value="${row.patientName}" context="html"/></td>
                                                    <td><carlos:encode value="${row.healthNumber}" context="html"/></td>
                                                    <td><carlos:encode value="${row.birthDate}" context="html"/></td>
                                                    <td><carlos:encode value="${row.sex}" context="html"/></td>
                                                    <td><carlos:encode value="${row.serviceDate}" context="html"/></td>
                                                    <td><carlos:encode value="${row.serviceCode}" context="html"/></td>
                                                    <td><carlos:encode value="${row.serviceDescription}" context="html"/></td>
                                                    <td class="moh-report-numeric"><carlos:encode value="${row.amount}" context="html"/></td>
                                                </tr>
                                            </c:forEach>
                                        </tbody>
                                    </table>
                                </c:if>
                                <c:if test="${mohLReport.kind ne 'ou' and (not empty provider.memberRows or provider.memberTotal ne null)}">
                                    <table class="moh-report-table">
                                        <thead>
                                            <tr>
                                                <th scope="col">Member Type</th>
                                                <th scope="col" class="moh-report-numeric">Total</th>
                                            </tr>
                                        </thead>
                                        <tbody>
                                            <c:forEach var="row" items="${provider.memberRows}">
                                                <tr>
                                                    <td><carlos:encode value="${row.memberType}" context="html"/></td>
                                                    <td class="moh-report-numeric"><carlos:encode value="${row.total}" context="html"/></td>
                                                </tr>
                                            </c:forEach>
                                        </tbody>
                                        <c:if test="${provider.memberTotal ne null}">
                                            <tfoot>
                                                <tr>
                                                    <th scope="row">Total Enrolment</th>
                                                    <td class="moh-report-numeric"><carlos:encode value="${provider.memberTotal}" context="html"/></td>
                                                </tr>
                                            </tfoot>
                                        </c:if>
                                    </table>
                                </c:if>
                            </section>
                        </c:forEach>
                    </section>
                </c:forEach>
            </article></c:if></div>
        </c:otherwise>
    </c:choose>
</main>
</body>
</html>
