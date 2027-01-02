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
  Purpose: Render the clinical measurement-entry popup for an authorized demographic.
  Features: Displays measurement groups, prior values, validation feedback, and calculator/history links.
  Parameters: demographicNo (numeric patient identifier); groupName (configured measurement group).
  @since 2016-06-28
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">

    <head>
        <meta charset="UTF-8"/>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><c:if test="${not empty page.groupName}"><carlos:encode value="${page.groupName}"/> </c:if><fmt:message key="encounter.Index.measurements"/></title>
        <base href="${pageContext.request.contextPath}/">
        <carlos:stylesheet href="/css/carlosPage.css"/>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
        <carlos:stylesheet href="/share/calendar/calendar.css"/>
        <carlos:stylesheet href="/css/encounter/measurements.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
        <c:choose>
            <c:when test="${page.calendarLang == 'calendar-es.js'}">
                <carlos:script src="/share/calendar/lang/calendar-es.js" defer="defer"/>
            </c:when>
            <c:when test="${page.calendarLang == 'calendar-fr.js'}">
                <carlos:script src="/share/calendar/lang/calendar-fr.js" defer="defer"/>
            </c:when>
            <c:when test="${page.calendarLang == 'calendar-pl.js'}">
                <carlos:script src="/share/calendar/lang/calendar-pl.js" defer="defer"/>
            </c:when>
            <c:when test="${page.calendarLang == 'calendar-pt.js'}">
                <carlos:script src="/share/calendar/lang/calendar-pt.js" defer="defer"/>
            </c:when>
            <c:otherwise>
                <carlos:script src="/share/calendar/lang/calendar-en.js" defer="defer"/>
            </c:otherwise>
        </c:choose>
        <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
        <carlos:script src="/library/dompurify/purify.min.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/encounter/measurements/carlosMeasurementEntry.js" defer="defer"/>
    </head>
    <body class="BodyStyle">
    <form action="${pageContext.request.contextPath}/encounter/Measurements" method="post" id="theForm" name="theForm"
          data-start="measurements.entry"
          data-settings="${carlos:forJsonAttribute(page.settings)}">
        <input type="hidden" name="carlosFormSubmission" value="${carlos:forHtmlAttribute(page.measurementToken)}">

        <table class="MainTable" id="scrollNumber1" role="presentation">
            <tr class="MainTableTopRow">
                <td class="MainTableTopRowLeftColumn">
                    <c:if test="${not empty page.groupName}">
                        <h4><carlos:encode value="${page.groupName}"/></h4>
                    </c:if>
                </td>
                <td class="MainTableTopRowRightColumn" style="padding:0;">
                    <table class="TopStatusBar" style="width:100%; height:100%;" role="presentation">
                        <tr>
                            <td class="Header"><h3><carlos:encode value="${page.patientNameAge}"/></h3></td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td class="MainTableLeftColumn">
                    <table role="presentation">
                        <tr>
                            <td><a href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.calculatorUrl)}"
                                   data-on-click="measurements.popup"
                                   data-popup-height="150"
                                   data-popup-width="200"><fmt:message key="encounter.Index.calculators"/></a></td>
                        </tr>
                    </table>
                </td>
                <td class="MainTableRightColumn">

                    <%-- Clinic decision-support template HTML sanitized via carlosPage.clean() in the browser. --%>
                    <c:if test="${not empty page.dsHtml}">
                        <div id="measurementDsHtml" data-ds-html="${carlos:forHtmlAttribute(page.dsHtml)}"></div>
                    </c:if>
                    <div id="errorDiv" class="measurement-error-box">
                        <strong>Error:</strong>
                        <ul id="errors_list">
                        </ul>
                    </div>

                    <table role="presentation">
                        <tr>
                            <td>
                                <table role="presentation">
                                    <tr>
                                        <td>
                                            <div class="card card-body bg-body-tertiary">
                                                <c:if test="${not empty actionErrors}">
                                                    <div class="action-errors">
                                                        <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
                                                    </div>
                                                </c:if>
                                                <table class="table table-striped">
                                                    <tr class="Header">
                                                        <th scope="col" style="width:120px"><fmt:message key="encounter.oscarMeasurements.Measurements.headingType"/></th>
                                                        <th scope="col" style="width:160px"><fmt:message key="encounter.oscarMeasurements.Measurements.headingMeasuringInstrc"/></th>
                                                        <th scope="col" style="width:80px"><fmt:message key="encounter.oscarMeasurements.Measurements.headingValue"/></th>
                                                        <th scope="col" style="width:120px"><fmt:message key="encounter.oscarMeasurements.Measurements.headingObservationDate"/></th>
                                                        <th scope="col" style="width:240px"><fmt:message key="encounter.oscarMeasurements.Measurements.headingComments"/></th>
                                                        <th scope="col" style="width:10px"></th>
                                                    </tr>
                                                    <c:forEach var="measurementType" items="${page.rows}" varStatus="ctr">
                                                        <tr class="data" id="row-${carlos:forHtmlAttribute(measurementType.type)}">
                                                            <td>
                                                                <span title="${carlos:forHtmlAttribute(measurementType.typeDesc)}"><carlos:encode value="${measurementType.typeDisplayName}"/></span>
                                                            </td>
                                                            <td>
                                                                <c:forEach var="mInstrc" items="${measurementType.instructions}" varStatus="instructionStatus">
                                                                    <input type="radio" name="inputMInstrc-${ctr.index}" id="inputMInstrc-${ctr.index}-${instructionStatus.index}" value="${carlos:forHtmlAttribute(mInstrc)}" checked/>
                                                                    <label for="inputMInstrc-${ctr.index}-${instructionStatus.index}"><carlos:encode value="${mInstrc}"/></label><br>
                                                                </c:forEach>
                                                            </td>

                                                            <c:choose>
                                                                <c:when test="${measurementType.radioValue}">
                                                                    <td>
                                                                        <c:forEach var="option" items="${measurementType.radioOptions}" varStatus="optionStatus">
                                                                            <input type="radio" name="inputValue-${ctr.index}" id="inputValue-${ctr.index}-${optionStatus.index}" value="${carlos:forHtmlAttribute(option)}">
                                                                            <label for="inputValue-${ctr.index}-${optionStatus.index}"><carlos:encode value="${option}"/></label>&nbsp;
                                                                        </c:forEach>
                                                                    </td>
                                                                </c:when>
                                                                <c:otherwise>
                                                                    <td><input type="text" class="form-control form-control-sm" name="inputValue-${ctr.index}" id="inputValue-${ctr.index}" aria-label="${carlos:forHtmlAttribute(measurementType.typeDisplayName)}"/></td>
                                                                </c:otherwise>
                                                            </c:choose>

                                                            <td><input type="text" class="form-control" name="date-${ctr.index}" id="date-${ctr.index}" aria-label="<fmt:message key='encounter.oscarMeasurements.Measurements.headingObservationDate'/>"/></td>

                                                            <td><input type="text" class="form-control" name="comments-${ctr.index}" id="comments-${ctr.index}" aria-label="<fmt:message key='encounter.oscarMeasurements.Measurements.headingComments'/>"/></td>
                                                            <td>
                                                                <input type="hidden" name="inputType-${ctr.index}" value="${carlos:forHtmlAttribute(measurementType.type)}"/>
                                                                <input type="hidden" name="inputTypeDisplayName-${ctr.index}" value="${carlos:forHtmlAttribute(measurementType.typeDisplayName)}"/>
                                                                <input type="hidden" name="validation-${ctr.index}" value="${carlos:forHtmlAttribute(measurementType.validation)}"/>
                                                            </td>
                                                        </tr>

                                                        <c:if test="${not empty measurementType.lastData}">
                                                            <tr class="note">
                                                                <td><fmt:message key="oscarEncoutner.oscarMeasurements.msgTheLastValue"/>:</td>
                                                                <td>&nbsp;<carlos:encode value="${measurementType.lastMInstrc}"/></td>
                                                                <td>&nbsp;<carlos:encode value="${measurementType.lastData}"/></td>
                                                                <td>&nbsp;<carlos:encode value="${measurementType.lastDateEntered}"/></td>
                                                                <td>&nbsp;<carlos:encode value="${measurementType.lastComments}"/></td>
                                                                <td>
                                                                    <button type="button" class="plain-button"
                                                                            title="<fmt:message key='encounter.Index.oldMeasurements'/>"
                                                                            aria-label="<fmt:message key='encounter.Index.oldMeasurements'/>"
                                                                            data-on-click="measurements.popup"
                                                                            data-popup-height="300"
                                                                            data-popup-width="800"
                                                                            data-popup-url="${pageContext.request.contextPath}${carlos:forHtmlAttribute(measurementType.historyUrl)}">
                                                                        <i class="fa-solid fa-clock fa-lg" aria-hidden="true"></i>
                                                                    </button>
                                                                </td>
                                                            </tr>
                                                        </c:if>
                                                    </c:forEach>
                                                </table>

                                                <input type="hidden" name="numType" value="${fn:length(page.rows)}"/>
                                                <input type="hidden" name="groupName" value="${carlos:forHtmlAttribute(page.groupName)}"/>
                                                <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(page.demo)}"/>
                                                <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(page.demo)}"/>
                                                <input type="hidden" name="css" value="${carlos:forHtmlAttribute(page.css)}"/>
                                            </div>
                                            <table role="presentation">
                                                <tr>
                                                    <td><input type="button" name="Button" class="btn btn-secondary"
                                                               value="<fmt:message key='global.btnCancel'/>"
                                                               data-on-click="close-window"></td>
                                                    <td><input type="button" name="Button" id="measurementSubmit" class="btn btn-primary"
                                                               value="<fmt:message key='global.btnSubmit'/>"
                                                               data-on-click="measurements.submit"/></td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td class="MainTableBottomRowLeftColumn"></td>
                <td class="MainTableBottomRowRightColumn"></td>
            </tr>
        </table>
    </form>
    </body>
</html>
