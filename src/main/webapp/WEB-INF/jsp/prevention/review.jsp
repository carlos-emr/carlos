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
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>CARLOS Prevention Review Screen</title>
    <carlos:stylesheet href="/share/css/OscarStandardLayout.css"/>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/css/prevention/review.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/prevention/review.js" defer="defer"/>
</head>
<body class="BodyStyle prevention-review-body">
<%@ include file="flowsheetCompletion.jspf" %>
<table class="MainTable" id="scrollNumber1" role="presentation">
    <tr class="MainTableTopRow">
        <td class="MainTableTopRowLeftColumn prevention-review-left-col">
            DHIR Submission Review
        </td>
        <td class="MainTableTopRowRightColumn">
            <table class="TopStatusBar" role="presentation">
                <tr>
                    <td></td>
                    <td>&nbsp;</td>
                    <td class="prevention-review-links">
                        <a href="${pageContext.request.contextPath}/encounter/ViewAbout" target="_blank" rel="noopener"><fmt:message key="global.about"/></a>
                        | <a href="${pageContext.request.contextPath}/encounter/ViewLicense" target="_blank" rel="noopener"><fmt:message key="global.license"/></a>
                    </td>
                </tr>
            </table>
        </td>
    </tr>
    <tr>
        <td class="MainTableLeftColumn valign-top">&nbsp;</td>
        <td class="MainTableRightColumn valign-top">
            <c:if test="${page.missingOneIdWarning}">
                <div class="dhir-warning-banner">
                    <fmt:message key="oscarprevention.addpreventiondata.dhirWarning"/>
                </div>
            </c:if>

            <br/>

            <c:forEach items="${page.immunizations}" var="imm" varStatus="line">
                <table class="dhir-layout-table" role="presentation">
                    <tr>
                        <td class="dhir-details-col">
                            <c:if test="${line.first}">
                                <table class="dhir-section-table">
                                    <thead>
                                    <tr>
                                        <th scope="colgroup" colspan="2" class="dhir-section-heading">Submitter</th>
                                    </tr>
                                    </thead>
                                    <tbody>
                                    <tr>
                                        <td class="dhir-label-col"><b>Name:</b></td>
                                        <td><carlos:encode value="${page.submitter.name}"/></td>
                                    </tr>
                                    <tr>
                                        <td class="dhir-label-col"><b>OneId username:</b></td>
                                        <td><carlos:encode value="${page.submitter.username}"/></td>
                                    </tr>
                                    <tr>
                                        <td class="dhir-label-col"><b>Phone:</b></td>
                                        <td><carlos:encode value="${page.submitter.phone}"/></td>
                                    </tr>
                                    </tbody>
                                </table>

                                <br/>

                                <table class="dhir-section-table">
                                    <thead>
                                    <tr>
                                        <th scope="colgroup" colspan="2" class="dhir-section-heading">Source</th>
                                    </tr>
                                    </thead>
                                    <tbody>
                                    <tr>
                                        <td class="dhir-label-col"><b>Name:</b></td>
                                        <td><carlos:encode value="${page.source.name}"/></td>
                                    </tr>
                                    <tr>
                                        <td class="dhir-label-col"><b>Software:</b></td>
                                        <td><carlos:encode value="${page.source.software}"/></td>
                                    </tr>
                                    <tr>
                                        <td class="dhir-label-col"><b>Version:</b></td>
                                        <td><carlos:encode value="${page.source.version}"/></td>
                                    </tr>
                                    <tr>
                                        <td class="dhir-label-col"><b>Endpoint:</b></td>
                                        <td><carlos:encode value="${page.source.endpoint}"/></td>
                                    </tr>
                                    </tbody>
                                </table>

                                <br/>

                                <table class="dhir-section-table">
                                    <thead>
                                    <tr>
                                        <th scope="colgroup" colspan="2" class="dhir-section-heading">Sender</th>
                                    </tr>
                                    </thead>
                                    <tbody>
                                    <tr>
                                        <td class="dhir-label-col"><b>Name:</b></td>
                                        <td><carlos:encode value="${page.sender}"/></td>
                                    </tr>
                                    </tbody>
                                </table>

                                <br/>

                                <table class="dhir-section-table">
                                    <thead>
                                    <tr>
                                        <th scope="colgroup" colspan="2" class="dhir-section-heading">Organization</th>
                                    </tr>
                                    </thead>
                                    <tbody>
                                    <tr>
                                        <td class="dhir-label-col"><b>Phu Id:</b></td>
                                        <td><carlos:encode value="${page.organization.phuId}"/></td>
                                    </tr>
                                    <tr>
                                        <td class="dhir-label-col"><b>PHU Name:</b></td>
                                        <td><carlos:encode value="${page.organization.phuName}"/></td>
                                    </tr>
                                    </tbody>
                                </table>

                                <br/>

                                <table class="dhir-section-table">
                                    <thead>
                                    <tr>
                                        <th scope="colgroup" colspan="2" class="dhir-section-heading">Patient</th>
                                    </tr>
                                    </thead>
                                    <tbody>
                                    <tr>
                                        <td class="dhir-label-col"><b>Demographic No:</b></td>
                                        <td><carlos:encode value="${page.patient.id}"/></td>
                                    </tr>
                                    <tr>
                                        <td class="dhir-label-col"><b>Name:</b></td>
                                        <td><carlos:encode value="${page.patient.name}"/></td>
                                    </tr>
                                    <tr>
                                        <td class="dhir-label-col"><b>HIN:</b></td>
                                        <td><carlos:encode value="${page.patient.hin}"/></td>
                                    </tr>
                                    <tr>
                                        <td class="dhir-label-col"><b>Phone:</b></td>
                                        <td><carlos:encode value="${page.patient.phone}"/></td>
                                    </tr>
                                    <tr>
                                        <td class="dhir-label-col"><b>Gender:</b></td>
                                        <td><carlos:encode value="${page.patient.gender}"/></td>
                                    </tr>
                                    <tr>
                                        <td class="dhir-label-col"><b>DOB:</b></td>
                                        <td><carlos:encode value="${page.patient.dob}"/></td>
                                    </tr>
                                    <tr>
                                        <td class="dhir-label-col valign-top"><b>Address:</b></td>
                                        <td>
                                            <carlos:encode value="${page.patient.address}"/>
                                            <br/><carlos:encode value="${page.patient.city}"/>
                                            <br/><carlos:encode value="${page.patient.state}"/>
                                            <br/><carlos:encode value="${page.patient.postal}"/>
                                        </td>
                                    </tr>
                                    </tbody>
                                </table>

                                <br/>
                            </c:if>

                            <table class="dhir-section-table">
                                <thead>
                                <tr>
                                    <th scope="colgroup" colspan="2" class="dhir-section-heading">Immunization</th>
                                </tr>
                                </thead>
                                <tbody>
                                <tr>
                                    <td class="dhir-label-col"><b>Vaccine Code:</b></td>
                                    <td><carlos:encode value="${imm.vaccineCode}"/></td>
                                </tr>
                                <tr>
                                    <td class="dhir-label-col"><b>Vaccine Code Display:</b></td>
                                    <td><carlos:encode value="${imm.vaccineCodeDisplay}"/></td>
                                </tr>
                                <tr>
                                    <td class="dhir-label-col"><b>Date Given:</b></td>
                                    <td><carlos:encode value="${imm.dateGiven}"/></td>
                                </tr>
                                <tr>
                                    <td class="dhir-label-col"><b>Primary Source:</b></td>
                                    <td><carlos:encode value="${imm.primarySource}"/></td>
                                </tr>
                                <c:if test="${imm.showReportOrigin}">
                                    <tr>
                                        <td class="dhir-label-col"><b>Report Origin:</b></td>
                                        <td><carlos:encode value="${imm.reportOrigin}"/></td>
                                    </tr>
                                </c:if>
                                <tr>
                                    <td class="dhir-label-col"><b>Lot #:</b></td>
                                    <td><carlos:encode value="${imm.lotNumber}"/></td>
                                </tr>
                                <tr>
                                    <td class="dhir-label-col"><b>Expiration Date:</b></td>
                                    <td><carlos:encode value="${imm.expirationDate}"/></td>
                                </tr>
                                <tr>
                                    <td class="dhir-label-col"><b>Site:</b></td>
                                    <td><carlos:encode value="${imm.site}"/></td>
                                </tr>
                                <tr>
                                    <td class="dhir-label-col"><b>Route Display:</b></td>
                                    <td><carlos:encode value="${imm.routeDisplay}"/></td>
                                </tr>
                                <tr>
                                    <td class="dhir-label-col"><b>Dose Qty:</b></td>
                                    <td><carlos:encode value="${imm.doseQty}"/></td>
                                </tr>
                                <tr>
                                    <td class="dhir-label-col"><b>Dose Unit:</b></td>
                                    <td><carlos:encode value="${imm.doseUnit}"/></td>
                                </tr>
                                <tr>
                                    <td class="dhir-label-col"><b>Reason:</b></td>
                                    <td><carlos:encode value="${imm.reason}"/></td>
                                </tr>
                                <tr>
                                    <th scope="colgroup" colspan="2" class="dhir-section-heading">Performer Information</th>
                                </tr>
                                <tr>
                                    <td class="dhir-label-col"><b>Provider No:</b></td>
                                    <td><carlos:encode value="${imm.performerProviderNo}"/></td>
                                </tr>
                                <tr>
                                    <td class="dhir-label-col"><b>Name:</b></td>
                                    <td><carlos:encode value="${imm.performerName}"/></td>
                                </tr>
                                <tr>
                                    <td class="dhir-label-col"><b>Id Type:</b></td>
                                    <td><carlos:encode value="${imm.performerIdType}"/></td>
                                </tr>
                                <tr>
                                    <td class="dhir-label-col"><b>Id:</b></td>
                                    <td><carlos:encode value="${imm.performerId}"/></td>
                                </tr>
                                <tr>
                                    <td class="dhir-label-col"><b>Qualification:</b></td>
                                    <td><carlos:encode value="${imm.performerQualification}"/></td>
                                </tr>
                                </tbody>
                            </table>
                        </td>
                        <td class="valign-top">
                            <table class="dhir-errors-table">
                                <thead>
                                <tr>
                                    <th scope="col" class="dhir-errors-heading">Validation Errors</th>
                                </tr>
                                </thead>
                                <tbody>
                                <c:forEach items="${page.validationErrors}" var="error">
                                    <tr>
                                        <td><carlos:encode value="${error}"/></td>
                                    </tr>
                                </c:forEach>
                                </tbody>
                            </table>
                        </td>
                    </tr>
                </table>
                <br/>
            </c:forEach>

            <c:if test="${empty page.immunizations}">
                <table class="dhir-section-table">
                    <thead>
                    <tr>
                        <th scope="colgroup" colspan="2" class="dhir-section-heading">Submitter</th>
                    </tr>
                    </thead>
                    <tbody>
                    <tr>
                        <td class="dhir-label-col"><b>Name:</b></td>
                        <td><carlos:encode value="${page.submitter.name}"/></td>
                    </tr>
                    <tr>
                        <td class="dhir-label-col"><b>OneId username:</b></td>
                        <td><carlos:encode value="${page.submitter.username}"/></td>
                    </tr>
                    <tr>
                        <td class="dhir-label-col"><b>Phone:</b></td>
                        <td><carlos:encode value="${page.submitter.phone}"/></td>
                    </tr>
                    </tbody>
                </table>
                <br/>
                <c:if test="${not empty page.validationErrors}">
                    <table class="dhir-errors-table">
                        <thead>
                        <tr>
                            <th scope="col" class="dhir-errors-heading">Validation Errors</th>
                        </tr>
                        </thead>
                        <tbody>
                        <c:forEach items="${page.validationErrors}" var="error">
                            <tr>
                                <td><carlos:encode value="${error}"/></td>
                            </tr>
                        </c:forEach>
                        </tbody>
                    </table>
                    <br/>
                </c:if>
            </c:if>

            <form action="${pageContext.request.contextPath}/dhir/submit" method="post">
                <input type="hidden" name="uuid" value="${carlos:forHtmlAttribute(page.bundleId)}"/>
                <input type="submit" value="Submit" ${page.submitDisabled ? 'disabled="disabled"' : ''}/>
                &nbsp;&nbsp;
                <input type="button" value="Edit Prevention"
                       data-on-click="prevention.edit"
                       data-url="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.editPreventionUrl)}"/>
                &nbsp;&nbsp;
                <input type="button" value="Cancel" data-on-click="close-window"/>
            </form>
        </td>
    </tr>
    <tr>
        <td class="MainTableBottomRowLeftColumn">&nbsp;</td>
        <td class="MainTableBottomRowRightColumn valign-top">&nbsp;</td>
    </tr>
</table>
</body>
</html>
