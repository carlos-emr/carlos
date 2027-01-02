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
    Patient letter and envelope generation page rendered from GenerateLettersViewModel
    prepared by PatientLettersController / PatientLetterTemplatesController.
    @since 2027-01-01
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <title><fmt:message key="report.GenerateLetters.title"/></title>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
        <carlos:stylesheet href="/share/css/OscarStandardLayout.css"/>
        <carlos:stylesheet href="/share/calendar/calendar.css" media="all" title="win2k-cold-1"/>
        <carlos:stylesheet href="/share/css/extractedFromPages.css" media="all"/>
        <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
        <c:choose>
            <c:when test="${page.calendarLang eq 'calendar-fr.js'}">
                <carlos:script src="/share/calendar/lang/calendar-fr.js" defer="defer"/>
            </c:when>
            <c:when test="${page.calendarLang eq 'calendar-es.js'}">
                <carlos:script src="/share/calendar/lang/calendar-es.js" defer="defer"/>
            </c:when>
            <c:when test="${page.calendarLang eq 'calendar-pl.js'}">
                <carlos:script src="/share/calendar/lang/calendar-pl.js" defer="defer"/>
            </c:when>
            <c:when test="${page.calendarLang eq 'calendar-pt.js'}">
                <carlos:script src="/share/calendar/lang/calendar-pt.js" defer="defer"/>
            </c:when>
            <c:otherwise>
                <carlos:script src="/share/calendar/lang/calendar-en.js" defer="defer"/>
            </c:otherwise>
        </c:choose>
        <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/report/generateLetters.js" defer="defer"/>
        <style type="text/css" media="print">
            .MainTable {
                display: none;
            }
            .hiddenInPrint {
                display: none;
            }
            .shownInPrint {
                display: block;
            }
        </style>
    </head>
    <body class="BodyStyle" vlink="#0000FF">
    <fmt:message key="report.GenerateLetters.noPatientsSelected" var="noPatientsSelectedMessage"/>
    <fmt:message key="report.GenerateLetters.btnGenerateLetters" var="btnGenerateLettersLabel"/>
    <fmt:message key="report.GenerateLetters.btnGenerateEnvelopes" var="btnGenerateEnvelopesLabel"/>
    <table class="MainTable" id="scrollNumber1">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRowLeftColumn" width="100"><fmt:message key="report.GenerateLetters.header.report"/></td>
            <td class="MainTableTopRowRightColumn">
                <table class="TopStatusBar">
                    <tr>
                        <td><fmt:message key="report.GenerateLetters.chooseLetter"/></td>
                        <td>
                            <c:if test="${page.canManageTemplates}">
                                &nbsp; <a href="${pageContext.request.contextPath}/report/ViewManageLetters"><fmt:message key="report.GenerateLetters.manage"/></a>
                            </c:if>
                        </td>
                        <td style="text-align: right">
                            <a href="${pageContext.request.contextPath}/encounter/ViewAbout" target="_blank" rel="noopener"><fmt:message key="global.about"/></a> |
                            <a href="${pageContext.request.contextPath}/encounter/ViewLicense" target="_blank" rel="noopener"><fmt:message key="global.license"/></a>
                        </td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td class="MainTableLeftColumn" valign="top">&nbsp;</td>
            <td valign="top" class="MainTableRightColumn">
                <form action="${pageContext.request.contextPath}/report/GenerateLetters" method="post"
                      id="listDemographic"
                      data-on-submit="report.letters.validateSubmit"
                      data-no-patients-message="${carlos:forHtmlAttribute(noPatientsSelectedMessage)}">

                    <c:if test="${requestScope.noPatientsSelected eq true}">
                        <div id="noPatientsSelected" role="alert" style="color:#b00020; font-weight:bold; margin-bottom:6px;">
                            <fmt:message key="report.GenerateLetters.noPatientsSelected"/>
                        </div>
                    </c:if>
                    <c:if test="${requestScope.envelopeGenerationFailed eq true}">
                        <div id="envelopeGenerationFailed" class="alert alert-danger" role="alert"><fmt:message key="report.GenerateLetters.envelopeFailed"/></div>
                    </c:if>
                    <c:if test="${requestScope.letterGenerationFailed eq true}">
                        <div id="letterGenerationFailed" class="alert alert-danger" role="alert"><fmt:message key="report.GenerateLetters.generationFailed"/></div>
                    </c:if>
                    <c:if test="${requestScope.letterGenerationUncertain eq true}">
                        <div id="letterGenerationUncertain" class="alert alert-danger" role="alert"><fmt:message key="report.GenerateLetters.generationUncertain"/></div>
                    </c:if>
                    <c:if test="${requestScope.letterSelectionIncomplete eq true}">
                        <div id="letterSelectionIncomplete" class="alert alert-danger" role="alert"><fmt:message key="report.GenerateLetters.selectionIncomplete"/></div>
                    </c:if>

                    <c:choose>
                        <c:when test="${not empty letterTemplates}">
                            <div>
                                <fmt:message key="report.GenerateLetters.selectLetter"/>
                                <select name="reportLetter">
                                    <c:forEach var="template" items="${letterTemplates}">
                                        <option value="${carlos:forHtmlAttribute(template.id)}"><carlos:encode value="${template.name}"/></option>
                                    </c:forEach>
                                </select>
                                <c:if test="${page.hasFollowUp}">
                                    <fmt:message key="report.GenerateLetters.markInPatientRecords"/>
                                    <input type="checkbox" name="addFollowUp" value="ON" checked/>
                                    <input type="hidden" name="followupType" value="${carlos:forHtmlAttribute(page.followUpType)}"/>
                                    <input type="hidden" name="followupValue" value="${carlos:forHtmlAttribute(page.followUpValue)}"/>
                                </c:if>
                            </div>
                            <input type="submit" value="${carlos:forHtmlAttribute(btnGenerateLettersLabel)}"/>
                        </c:when>
                        <c:otherwise>
                            <div><fmt:message key="report.GenerateLetters.noReportsLoaded"/></div>
                        </c:otherwise>
                    </c:choose>
                    <input type="button" value="${carlos:forHtmlAttribute(btnGenerateEnvelopesLabel)}"
                           data-on-click="report.letters.generateEnvelopes"
                           data-envelopes-url="${pageContext.request.contextPath}/report/GenerateEnvelopes"/>

                    <c:if test="${not empty page.patients}">
                        <table>
                            <c:forEach var="patient" items="${page.patients}">
                                <tr>
                                    <td><carlos:encode value="${patient.rowNumber}"/></td>
                                    <td><input type="checkbox" name="demos" value="${carlos:forHtmlAttribute(patient.demographicNo)}" checked/></td>
                                    <td><carlos:encode value="${patient.lastName}"/>, <carlos:encode value="${patient.firstName}"/></td>
                                    <td><carlos:encode value="${patient.sex}"/></td>
                                    <td><carlos:encode value="${patient.age}"/></td>
                                </tr>
                            </c:forEach>
                        </table>
                    </c:if>
                </form>
            </td>
        </tr>
        <tr>
            <td class="MainTableBottomRowLeftColumn">&nbsp;</td>
            <td class="MainTableBottomRowRightColumn" valign="top">&nbsp;</td>
        </tr>
    </table>
    </body>
</html>
