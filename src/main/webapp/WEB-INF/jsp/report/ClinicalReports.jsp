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
    Clinical Reports page rendered from ClinicalReportsViewModel prepared by
    ClinicalReportsViewModelAssembler. Formula-guarded CSV drafts are assembled server-side.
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
        <title><fmt:message key="report.ClinicalReports.title"/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/share/css/OscarStandardLayout.css"/>
        <carlos:stylesheet href="/share/calendar/calendar.css" media="all" title="win2k-cold-1"/>
        <carlos:stylesheet href="/css/report/clinicalReports.css"/>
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
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/report/clinicalReports.js" defer="defer"/>
        <%@ include file="/WEB-INF/jsp/common/carlosTableAssets.jspf" %>
    </head>
    <body class="BodyStyle" vlink="#0000FF">
    <fmt:message key="report.ClinicalReports.btnAddNumerator" var="btnAddNumeratorLabel"/>
    <fmt:message key="report.ClinicalReports.btnEvaluate" var="btnEvaluateLabel"/>
    <fmt:message key="report.ClinicalReports.msgExporttoCSV" var="btnExportCsvLabel"/>
    <fmt:message key="report.ClinicalReports.msgExporttoXLS" var="btnExportXlsLabel"/>
    <div id="clinicalReportsRoot"
         data-start="report.clinical"
         data-clinical-config="${carlos:forJsonAttribute(page.clientConfig)}">
    <table class="MainTable" id="scrollNumber1" name="encounterTable">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRowLeftColumn" width="100">
                <fmt:message key="report.ClinicalReports.title"/>
            </td>
            <td class="MainTableTopRowRightColumn">
                <table class="TopStatusBar">
                    <tr>
                        <td><carlos:encode value="${page.reportName}"/></td>
                        <td>&nbsp;</td>
                        <td style="text-align:right">
                            <a href="${pageContext.request.contextPath}/encounter/ViewAbout" target="_blank" rel="noopener"><fmt:message key="global.about"/></a>
                            | <a href="${pageContext.request.contextPath}/encounter/ViewLicense" target="_blank" rel="noopener"><fmt:message key="global.license"/></a>
                        </td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td class="MainTableLeftColumn" valign="top">
                &nbsp;
                <c:if test="${not empty page.historyItems}">
                <form method="post" action="${pageContext.request.contextPath}/report/RemoveAllClinicalReports" class="clinical-report-inline-form">
                    <button type="submit" class="clinical-report-action-link"><fmt:message key="report.ClinicalReports.msgClear"/></button>
                </form>
                <ul class="clinical-report-history-list">
                    <c:forEach var="historyItem" items="${page.historyItems}">
                    <li title="${carlos:forHtmlAttribute(historyItem.name)}"><carlos:encode value="${historyItem.numeratorCount}"/> / <carlos:encode value="${historyItem.denominatorCount}"/>&nbsp;
                        <a style="text-decoration:none;" target="_blank" rel="noopener"
                           href="${pageContext.request.contextPath}/report/ViewReportExport?key=${carlos:forUriComponent(historyItem.key)}"><fmt:message key="report.ClinicalReports.msgCSV"/></a>&nbsp;
                        <form method="post" action="${pageContext.request.contextPath}/report/RemoveClinicalReport" class="clinical-report-inline-form">
                            <input type="hidden" name="key" value="${carlos:forHtmlAttribute(historyItem.key)}"/>
                            <button type="submit" class="clinical-report-action-link"><fmt:message key="report.ClinicalReports.msgDel"/></button>
                        </form>
                    </li>
                    </c:forEach>
                </ul>
                <a style="text-decoration:none;" target="_blank" rel="noopener" href="${pageContext.request.contextPath}/report/ViewReportExport"><fmt:message key="report.ClinicalReports.msgCSV"/></a>
                </c:if>
            </td>
            <td valign="top" class="MainTableRightColumn">
                <div>
                    <c:if test="${page.unknownReport}">
                        <p class="clinical-report-unknown" role="alert"><fmt:message key="report.ClinicalReports.unknownReport"/></p>
                    </c:if>
                    <c:if test="${page.invalidValue}">
                        <p class="clinical-report-invalid-value" role="alert"><fmt:message key="report.ClinicalReports.invalidValue"/></p>
                    </c:if>
                    <fieldset>
                        <form action="${pageContext.request.contextPath}/RunClinicalReport" method="post">
                            <fieldset>
                                <legend><fmt:message key="report.ClinicalReports.msgNumerator"/></legend>
                                <select name="numerator" id="numerator" data-on-change="report.clinical.updateNumerator">
                                    <c:forEach var="opt" items="${page.numeratorOptions}">
                                        <option value="${carlos:forHtmlAttribute(opt.value)}"<c:if test="${opt.selected}"> selected</c:if>><carlos:encode value="${opt.label}"/></option>
                                    </c:forEach>
                                </select>
                                <select id="numerator_measurements" name="numerator_measurements">
                                    <c:forEach var="opt" items="${page.measurementOptions}">
                                        <option value="${carlos:forHtmlAttribute(opt.value)}"<c:if test="${opt.selected}"> selected</c:if>><carlos:encode value="${opt.label}"/></option>
                                    </c:forEach>
                                </select>
                                <div id="numerator_value">
                                    <fmt:message key="report.ClinicalReports.msgValue"/> :
                                    <input type="text" name="numerator_value" value="${carlos:forHtmlAttribute(page.primaryNumeratorValue)}"><br>
                                </div>
                                <div id="numerator_startDate">
                                    Start Date :
                                    <input type="text" name="numerator_startDate" value="${carlos:forHtmlAttribute(page.primaryNumeratorStartDate)}"><br>
                                </div>
                                <div id="numerator_endDate">
                                    End Date :
                                    <input type="text" name="numerator_endDate" value="${carlos:forHtmlAttribute(page.primaryNumeratorEndDate)}"><br>
                                </div>
                                <br/>
                            </fieldset>

                            <c:forEach var="extra" items="${page.extraNumerators}">
                            <fieldset class="clinical-report-extra-numerator" id="fieldNumerator${carlos:forHtmlAttribute(extra.index)}">
                                <legend><fmt:message key="report.ClinicalReports.msgNumerator"/></legend>
                                <select name="numerator${carlos:forHtmlAttribute(extra.index)}"
                                        id="numerator${carlos:forHtmlAttribute(extra.index)}"
                                        data-on-change="report.clinical.updateExtraNumerator"
                                        data-index="${carlos:forHtmlAttribute(extra.index)}">
                                    <option value=""><fmt:message key="report.ClinicalReports.selectBelow"/></option>
                                    <c:forEach var="opt" items="${extra.numeratorOptions}">
                                        <option value="${carlos:forHtmlAttribute(opt.value)}"<c:if test="${opt.selected}"> selected</c:if>><carlos:encode value="${opt.label}"/></option>
                                    </c:forEach>
                                </select>
                                <select id="numerator${carlos:forHtmlAttribute(extra.index)}_measurements"
                                        name="numerator${carlos:forHtmlAttribute(extra.index)}_measurements">
                                    <c:forEach var="opt" items="${extra.measurementOptions}">
                                        <option value="${carlos:forHtmlAttribute(opt.value)}"<c:if test="${opt.selected}"> selected</c:if>><carlos:encode value="${opt.label}"/></option>
                                    </c:forEach>
                                </select>
                                <div id="numerator${carlos:forHtmlAttribute(extra.index)}_value">
                                    <fmt:message key="report.ClinicalReports.msgValue"/> :
                                    <input type="text" name="numerator${carlos:forHtmlAttribute(extra.index)}_value"
                                           value="${carlos:forHtmlAttribute(extra.criteriaValue)}"><br>
                                </div>
                                <div id="numerator${carlos:forHtmlAttribute(extra.index)}_startDate">
                                    Start Date :
                                    <input type="text" name="numerator${carlos:forHtmlAttribute(extra.index)}_startDate"
                                           value="${carlos:forHtmlAttribute(extra.startDate)}"><br>
                                </div>
                                <div id="numerator${carlos:forHtmlAttribute(extra.index)}_endDate">
                                    End Date :
                                    <input type="text" name="numerator${carlos:forHtmlAttribute(extra.index)}_endDate"
                                           value="${carlos:forHtmlAttribute(extra.endDate)}"><br>
                                </div>
                                <br/>
                            </fieldset>
                            </c:forEach>

                            <input type="button" value="${carlos:forHtmlAttribute(btnAddNumeratorLabel)}"
                                   data-on-click="report.clinical.addNumerator" id="addNumeratorBtn"/>
                            <br/>
                            <br/>

                            <fieldset>
                                <legend><fmt:message key="report.ClinicalReports.msgDenominator"/></legend>
                                <select id="denominator" name="denominator" data-on-change="report.clinical.updateDenominator">
                                    <c:forEach var="opt" items="${page.denominatorOptions}">
                                        <option value="${carlos:forHtmlAttribute(opt.value)}"<c:if test="${opt.selected}"> selected</c:if>><carlos:encode value="${opt.label}"/></option>
                                    </c:forEach>
                                </select>
                                <select id="denominator_provider_no" name="denominator_provider_no">
                                    <c:forEach var="opt" items="${page.providerOptions}">
                                        <option value="${carlos:forHtmlAttribute(opt.value)}"<c:if test="${opt.selected}"> selected</c:if>><carlos:encode value="${opt.label}"/></option>
                                    </c:forEach>
                                </select>
                                <div id="denominator_patientSet" name="denominator_patientSet">
                                    <c:forEach var="opt" items="${page.patientSetOptions}">
                                        <input type="checkbox" name="denominator_patientSet"
                                               value="${carlos:forHtmlAttribute(opt.value)}"<c:if test="${opt.checked}"> checked="checked"</c:if>><carlos:encode value="${opt.label}"/>
                                        <br>
                                    </c:forEach>
                                </div>
                            </fieldset>

                            <fieldset>
                                <legend><fmt:message key="report.ClinicalReports.Fieldstoinclude"/></legend>
                                <input type="checkbox" name="showfields" value="lastName"<c:if test="${page.showLastName}"> checked</c:if>><fmt:message key="report.ClinicalReports.msgLastName"/>
                                <input type="checkbox" name="showfields" value="firstName"<c:if test="${page.showFirstName}"> checked</c:if>><fmt:message key="report.ClinicalReports.msgFirstName"/>
                                <input type="checkbox" name="showfields" value="sex"<c:if test="${page.showSex}"> checked</c:if>><fmt:message key="report.ClinicalReports.msgSex"/>
                                <input type="checkbox" name="showfields" value="phone"<c:if test="${page.showPhone}"> checked</c:if>><fmt:message key="report.ClinicalReports.msgPhone"/>
                                <input type="checkbox" name="showfields" value="address"<c:if test="${page.showAddress}"> checked</c:if>><fmt:message key="report.ClinicalReports.msgAddress"/>
                                <br/>
                                <select name="report_measurement0">
                                    <option value="-1"><fmt:message key="report.ClinicalReports.msgNoMeasurements"/></option>
                                    <c:forEach var="opt" items="${page.reportMeasurement0}">
                                        <option value="${carlos:forHtmlAttribute(opt.value)}"<c:if test="${opt.selected}"> selected</c:if>><carlos:encode value="${opt.label}"/></option>
                                    </c:forEach>
                                </select>
                                <select name="report_measurement1">
                                    <option value="-1"><fmt:message key="report.ClinicalReports.msgNoMeasurements"/></option>
                                    <c:forEach var="opt" items="${page.reportMeasurement1}">
                                        <option value="${carlos:forHtmlAttribute(opt.value)}"<c:if test="${opt.selected}"> selected</c:if>><carlos:encode value="${opt.label}"/></option>
                                    </c:forEach>
                                </select>
                                <select name="report_measurement2">
                                    <option value="-1"><fmt:message key="report.ClinicalReports.msgNoMeasurements"/></option>
                                    <c:forEach var="opt" items="${page.reportMeasurement2}">
                                        <option value="${carlos:forHtmlAttribute(opt.value)}"<c:if test="${opt.selected}"> selected</c:if>><carlos:encode value="${opt.label}"/></option>
                                    </c:forEach>
                                </select>
                            </fieldset>

                            <input type="checkbox" name="includeNonPositiveResults" id="includeNonPositiveResults"<c:if test="${page.includeNonPositiveResults}"> checked="checked"</c:if>/>&nbsp;Include All Results (includes results where numerator evaluates to false)
                            <br/>
                            <input type="submit" value="${carlos:forHtmlAttribute(btnEvaluateLabel)}"/>
                        </form>
                    </fieldset>
                </div>

                <c:if test="${page.hasSummary}">
                <div>
                    <h3><fmt:message key="report.ClinicalReports.msgResults"/></h3>
                    <ul>
                        <li><fmt:message key="report.ClinicalReports.msgNumerator"/>: <carlos:encode value="${page.summaryNumerator}"/></li>
                        <li><fmt:message key="report.ClinicalReports.msgDenominator"/>: <carlos:encode value="${page.summaryDenominator}"/></li>
                        <li><fmt:message key="report.ClinicalReports.msgPercentage"/>: <carlos:encode value="${page.summaryPercentage}"/> %</li>
                    </ul>
                    CSV:<input type="text" size="30" value="${carlos:forHtmlAttribute(page.summaryCsv)}"/>
                </div>
                </c:if>

                <c:if test="${page.hasResults}">
                    <c:if test="${page.restrictedPatientsOmitted}">
                    <div class="alert alert-warning" role="status" id="restrictedPatientsOmitted">
                        <fmt:message key="report.msgRestrictedPatientsOmitted"/>
                    </div>
                    </c:if>

                    <table data-carlos-table class="carlos-sort-arrows tabular_list results" id="results_table">
                        <thead>
                        <tr>
                            <c:forEach var="colHeader" items="${page.headers}">
                                <th scope="col"><span data-table-sort><carlos:encode value="${colHeader}"/></span></th>
                            </c:forEach>
                        </tr>
                        </thead>
                        <tbody>
                        <c:forEach var="resultRow" items="${page.resultRows}">
                            <tr<c:if test="${resultRow.failed}"> class="red"</c:if>>
                                <c:forEach var="cell" items="${resultRow.cells}">
                                    <c:choose>
                                        <c:when test="${cell.sortable}">
                                            <td data-sort-type="${carlos:forHtmlAttribute(cell.sortType)}"
                                                data-sort-value="${carlos:forHtmlAttribute(cell.sortValue)}"><carlos:encode value="${cell.text}"/></td>
                                        </c:when>
                                        <c:otherwise>
                                            <td><carlos:encode value="${cell.text}"/></td>
                                        </c:otherwise>
                                    </c:choose>
                                </c:forEach>
                            </tr>
                        </c:forEach>
                        </tbody>
                    </table>

                    <c:choose>
                        <c:when test="${not empty page.exportToken}">
                            <form method="post" action="${pageContext.request.contextPath}/report/ClinicalReportExportCsv">
                                <input type="hidden" name="exportToken" value="${carlos:forHtmlAttribute(page.exportToken)}">
                                <input type="submit" name="getCSV" value="${carlos:forHtmlAttribute(btnExportCsvLabel)}">
                                <input type="submit" name="getXLS"
                                       formaction="${pageContext.request.contextPath}/report/ClinicalReportExportSpreadsheet"
                                       value="${carlos:forHtmlAttribute(btnExportXlsLabel)}">
                            </form>
                        </c:when>
                        <c:when test="${page.exportOversized}">
                            <div class="alert alert-warning" role="alert">
                                Report export exceeds the configured download size limit. Narrow the report criteria to export.
                            </div>
                        </c:when>
                    </c:choose>
                </c:if>
            </td>
        </tr>
        <tr>
            <td class="MainTableBottomRowLeftColumn">&nbsp;</td>
            <td class="MainTableBottomRowRightColumn" valign="top">&nbsp;</td>
        </tr>
    </table>
    </div>
    </body>
</html>
