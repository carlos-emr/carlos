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
<%--
    TemplateFlowSheetPrint.jsp — custom print selection and print preview view for flowsheets.
    Rendered by FlowsheetWindowController#print using CarlosTemplateFlowsheetPrintViewModel.
    @since 2027-01-02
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
    <title><carlos:encode value="${page.patientNameAge}"/> - <carlos:encode value="${page.flowsheetName}"/> Custom Print</title>

    <meta name="viewport" content="width=device-width, initial-scale=1"/>

    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/library/flatpickr/flatpickr.min.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/css/encounter/flowsheet/carlosTemplateFlowsheetPrint.css"/>

    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>

    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
    <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
    <carlos:script src="/library/flatpickr/flatpickr.min.js" defer="defer"/>
    <carlos:script src="/share/javascript/carlos-tooltip.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/encounter/flowsheet/carlosTemplateFlowsheetPrint.js" defer="defer"/>
</head>

<body class="BodyStyle" id="printFlowsheetBody"
      data-start="flowsheetPrint.init"
      data-settings="${carlos:forJsonAttribute(page.settings)}">

<form action="${pageContext.request.contextPath}/encounter/oscarMeasurements/ViewTemplateFlowSheetPrint"
      id="flowsheetPrintForm" method="post" class="d-flex flex-wrap align-items-center gap-2"
      data-on-submit="flowsheetPrint.submit">
    <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(page.demographicNo)}"/>
    <input type="hidden" name="template" value="${carlos:forHtmlAttribute(page.templateName)}"/>
    <input type="hidden" name="printView" value="true"/>
    <c:if test="${page.trackerReturn.fromTracker}">
        <input type="hidden" name="htracker" value="${carlos:forHtmlAttribute(page.trackerReturn.trackerMode)}"/>
        <input type="hidden" name="appointmentNo" value="${carlos:forHtmlAttribute(page.trackerReturn.appointmentNo)}"/>
    </c:if>
    <c:if test="${page.lastOnly or page.outOfRange}">
        <input type="hidden" name="show" value="${carlos:forHtmlAttribute(page.viewMode)}"/>
    </c:if>

    <div id="wrapper-header">

        <div class="module-block DoNotPrint">
            <c:choose>
                <c:when test="${not page.printView}">
                    <%-- Return to Health Tracker when opened from there instead of the plain flowsheet view. --%>
                    <a href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.backUrl)}"
                       title="go back to ${carlos:forHtmlAttribute(page.templateName)}">&lt;&lt; <carlos:encode value="${page.flowsheetName}"/>
                    </a><br/>
                    <a href="#" class="back" data-on-click="flowsheetPrint.back"
                       title="go back to ${carlos:forHtmlAttribute(page.flowsheetName)}"></a>
                </c:when>
                <c:otherwise>
                    <a href="#" class="back" data-on-click="flowsheetPrint.back"
                       title="go back to custom print">&lt;&lt; <carlos:encode value="${page.flowsheetName}"/> - Print</a>
                </c:otherwise>
            </c:choose>
        </div>

        <div class="card card-body bg-body-tertiary header-card">
            <h3><carlos:encode value="${page.patientNameAge}"/></h3>
            <c:if test="${page.printView and (page.lastOnly or page.outOfRange)}">
                <%-- A value the view leaves out must not read as one that was never recorded. --%>
                <p id="print-view">
                    <c:choose>
                        <c:when test="${page.outOfRange}">
                            <fmt:message key="encounter.templateflowsheet.printOutOfRange"/>
                            <c:if test="${page.ownChoice}">
                                <fmt:message key="encounter.templateflowsheet.printOwnChoiceToo"/>
                            </c:if>
                        </c:when>
                        <c:otherwise>
                            <fmt:message key="encounter.templateflowsheet.printLastOnly"/>
                            <c:if test="${page.ownChoice}">
                                <fmt:message key="encounter.templateflowsheet.printOwnChoice"/>
                            </c:if>
                        </c:otherwise>
                    </c:choose>
                </p>
            </c:if>
        </div>

        <div class="card card-body bg-body-tertiary DoNotPrint view-control-bar">
            <c:if test="${not page.printView}">
                <div>
                    <input type="checkbox" name="select-all-chk" id="select-all-chk" class="css-checkbox"
                           value="select-all" data-on-click="flowsheetPrint.selectAll"/>
                    <label for="select-all-chk" class="css-label">Select All</label>
                </div>

                <div>
                    <input type="checkbox" name="print-comments-chk" id="print-comments-chk" class="css-checkbox"
                           value="print"/>
                    <label for="print-comments-chk" class="css-label">Print Comments <a href="#comments-list"><span
                            class="badge bg-info">view</span></a></label>
                </div>

                <div>
                    <input type="checkbox" name="print-recommendation-chk" id="print-recommendation-chk"
                           class="css-checkbox" value="print"/>
                    <label for="print-recommendation-chk" class="css-label">Print Recommendations <a
                            href="#recommendations-list"><span class="badge bg-info">view</span></a></label>
                </div>
            </c:if>

            <div class="DoNotPrint view-control-actions">
                <c:choose>
                    <c:when test="${page.printView}">
                        <a href="#" class="btn btn-sm back loading" title="Cancel"
                           data-bs-loading-text="cancelling..." data-on-click="flowsheetPrint.back">Cancel</a>
                        <button type="button" class="btn btn-sm btn-success DoNotPrint"
                                data-on-click="print-page"><i class="fa-solid fa-print"></i> Print
                        </button>
                    </c:when>
                    <c:otherwise>
                        view:
                        <div class="btn-group">
                            <a href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.allUrl)}"
                               id="all-btn" class="btn btn-sm loading" data-bs-loading-text="Loading..."
                               data-on-click="flowsheetPrint.loading">All</a>
                            <a href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.lastOnlyUrl)}"
                               id="lastOnly-btn" class="btn btn-sm loading" data-bs-loading-text="Loading..."
                               data-on-click="flowsheetPrint.loading">Last Only</a>
                            <a href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.outOfRangeUrl)}"
                               id="outOfRange-btn" class="btn btn-sm loading" data-bs-loading-text="Loading..."
                               data-on-click="flowsheetPrint.loading">Out of Range</a>
                        </div>

                        <button type="submit" class="btn btn-sm DoNotPrint loading-print preview"
                                data-bs-loading-text="Loading..."
                                data-on-click="flowsheetPrint.preview"><i class="fa-solid fa-print"></i> Preview
                        </button>
                    </c:otherwise>
                </c:choose>
            </div>
        </div>
    </div>

    <div id="wrapper-content">
        <div class="card card-body bg-body-tertiary" id="mtype-list">

            <c:forEach items="${page.itemRows}" var="row">
                <c:choose>
                    <c:when test="${row.measurementSection}">
                        <div class="preventionSection" style="${row.sectionHidden ? 'display:none;' : ''}">
                            <c:if test="${not page.printView}">
                                <div class="DoNotPrint print-checkbox-col">
                                    <input type="checkbox" name="printHP"
                                           id="printHP${carlos:forHtmlAttribute(row.measureCode)}"
                                           class="css-checkbox"
                                           value="${carlos:forHtmlAttribute(row.measureCode)}"
                                           data-on-click="flowsheetPrint.toggleItem"${row.selected ? ' checked="checked"' : ''}/>
                                    <label for="printHP${carlos:forHtmlAttribute(row.measureCode)}" class="css-label"></label>
                                </div>
                            </c:if>

                            <div class="headPrevention">
                                <p>
                                    <span><carlos:encode value="${row.heading}"/></span>
                                    <br/>
                                </p>

                                <div id="refine-results-${carlos:forHtmlAttribute(row.measureCode)}"
                                     style="display:none;position:relative;">
                                    <select name="printStyle${carlos:forHtmlAttribute(row.measureCode)}"
                                            id="refineSelect-${carlos:forHtmlAttribute(row.measureCode)}"
                                            class="refine-select"
                                            rel="${carlos:forHtmlAttribute(row.measureCode)}"
                                            data-measure="${carlos:forHtmlAttribute(row.measureCode)}"
                                            data-on-change="flowsheetPrint.changeStyle">
                                        <option value="all" selected="selected">all <carlos:encode value="${row.measureCode}"/></option>
                                        <option value="num"># Elements</option>
                                        <option value="range">date range</option>
                                    </select>

                                    <input type="text" name="numEle${carlos:forHtmlAttribute(row.measureCode)}"
                                           class="num-${carlos:forHtmlAttribute(row.measureCode)} refine-num"
                                           style="display:none;width:20px" placeholder=""/>

                                    <div class="range-${carlos:forHtmlAttribute(row.measureCode)}" style="display:none">
                                        <div class="input-group date"
                                             id="dp-startDate-${carlos:forHtmlAttribute(row.measureCode)}"
                                             data-date="${carlos:forHtmlAttribute(page.today)}"
                                             title="Start Date">
                                            <input class="refine-date-input"
                                                   name="sDate${carlos:forHtmlAttribute(row.measureCode)}"
                                                   id="sDate-${carlos:forHtmlAttribute(row.measureCode)}" size="16"
                                                   type="text" value="" placeholder="start" data-input="data-input"
                                                   pattern="^\d{4}-((0\d)|(1[012]))-(([012]\d)|3[01])$"/>
                                            <span class="input-group-text"><i class="fa-solid fa-calendar"></i></span>
                                        </div>

                                        <div class="input-group date"
                                             id="dp-endDate-${carlos:forHtmlAttribute(row.measureCode)}"
                                             data-date="${carlos:forHtmlAttribute(page.today)}"
                                             title="End Date">
                                            <input class="refine-date-input"
                                                   name="eDate${carlos:forHtmlAttribute(row.measureCode)}"
                                                   id="eDate-${carlos:forHtmlAttribute(row.measureCode)}" size="16"
                                                   type="text" value="" placeholder="end" data-input="data-input"
                                                   pattern="^\d{4}-((0\d)|(1[012]))-(([012]\d)|3[01])$"/>
                                            <span class="input-group-text"><i class="fa-solid fa-calendar"></i></span>
                                        </div>
                                    </div>
                                </div>
                            </div>

                            <div class="inner">
                                <c:forEach items="${row.entries}" var="entry">
                                    <div class="preventionProcedure"
                                         role="button" tabindex="0"
                                         style="${entry.hidden ? 'display:none;' : ''}"
                                         data-on-click="flowsheetPrint.openMeasurement"
                                         data-on-keydown="flowsheetPrint.openMeasurement"
                                         data-height="465" data-width="635" data-window="addMeasurementData"
                                         data-url="${pageContext.request.contextPath}${carlos:forHtmlAttribute(entry.popupUrl)}">
                                        <p<c:if test="${not empty entry.bgColour}"> style="background-color:${carlos:forHtmlAttribute(entry.bgColour)}"</c:if>
                                           title="${carlos:forHtmlAttribute(entry.titleText)}">
                                            <carlos:encode value="${row.valueName}"/>: <carlos:encode value="${entry.valueText}"/><br/>
                                            <carlos:encode value="${entry.dateText}"/>&nbsp;<carlos:encode value="${entry.monthsSinceText}"/>M
                                            <c:if test="${entry.commentNumber gt 0}">
                                                <span class="footnote"><carlos:encode value="${entry.commentNumber}"/></span>
                                            </c:if>
                                        </p>
                                    </div>
                                </c:forEach>
                            </div>
                        </div>
                    </c:when>
                    <c:otherwise>
                        <div class="preventionSection" style="${row.sectionHidden ? 'display:none;' : ''}">
                            <c:if test="${not page.printView}">
                                <div class="DoNotPrint print-checkbox-col">
                                    <input type="checkbox" name="printHP"
                                           id="printHP${carlos:forHtmlAttribute(row.measureCode)}"
                                           class="css-checkbox"
                                           value="${carlos:forHtmlAttribute(row.measureCode)}"
                                           data-on-click="flowsheetPrint.toggleItem"${row.selected ? ' checked="checked"' : ''}/>
                                    <label for="printHP${carlos:forHtmlAttribute(row.measureCode)}" class="css-label"></label>
                                </div>
                            </c:if>

                            <div class="headPrevention">
                                <p title="${carlos:forHtmlAttribute(row.displayName)}">
                                    <span title="${carlos:forHtmlAttribute(row.guideline)}"><carlos:encode value="${row.displayName}"/></span>
                                </p>
                            </div>

                            <c:if test="${row.preventionUnreadable}">
                                <div class="prevention-unreadable" role="alert">
                                    <p><fmt:message key="prevention.unreadable.message"/></p>
                                </div>
                            </c:if>

                            <c:forEach items="${row.entries}" var="entry">
                                <div class="preventionProcedure"
                                     role="button" tabindex="0"
                                     style="${entry.hidden ? 'display:none;' : ''}"
                                     data-on-click="flowsheetPrint.openPopup"
                                     data-on-keydown="flowsheetPrint.openPopup"
                                     data-height="465" data-width="635" data-window="addPreventionData"
                                     data-url="${pageContext.request.contextPath}${carlos:forHtmlAttribute(entry.popupUrl)}">
                                    <p<c:if test="${not empty entry.bgColour}"> style="background: ${carlos:forHtmlAttribute(entry.bgColour)};"</c:if>
                                       data-carlos-tooltip-header="${carlos:forHtmlAttribute(entry.tooltipHeader)}"
                                       data-carlos-tooltip-body="${carlos:forHtmlAttribute(entry.tooltipBody)}">
                                        Age: <carlos:encode value="${entry.valueText}"/><br/>
                                        Date: <carlos:encode value="${entry.dateText}"/>
                                        <c:if test="${entry.commentNumber gt 0}">
                                            <span class="footnote"><carlos:encode value="${entry.commentNumber}"/></span>
                                        </c:if>
                                    </p>
                                </div>
                            </c:forEach>
                        </div>
                    </c:otherwise>
                </c:choose>
            </c:forEach>

            <c:forEach items="${page.drugRows}" var="drug">
                <div class="preventionSection" style="${drug.sectionHidden ? 'display:none;' : ''}">
                    <c:if test="${not page.printView}">
                        <div class="DoNotPrint print-checkbox-col">
                            <input type="checkbox" name="printHP"
                                   id="printHP${carlos:forHtmlAttribute(drug.atcCode)}"
                                   class="css-checkbox"
                                   value="${carlos:forHtmlAttribute(drug.atcCode)}"
                                   data-on-click="flowsheetPrint.toggleItem"/>
                            <label for="printHP${carlos:forHtmlAttribute(drug.atcCode)}" class="css-label"></label>
                        </div>
                    </c:if>

                    <div class="headPrevention">
                        <p title="">
                            <span title=""><carlos:encode value="${drug.genericName}"/></span><br/>
                        </p>
                    </div>

                    <c:forEach items="${drug.entries}" var="entry">
                        <div class="preventionProcedure"
                             role="button" tabindex="0"
                             style="${entry.hidden ? 'display:none;' : ''}"
                             data-on-click="flowsheetPrint.openPopup"
                             data-on-keydown="flowsheetPrint.openPopup"
                             data-height="465" data-width="635" data-window="addPreventionData"
                             data-url="">
                            <p><carlos:encode value="${entry.brandName}"/><br/>
                                Date: <carlos:encode value="${entry.rxDate}"/>
                            </p>
                        </div>
                    </c:forEach>
                </div>
            </c:forEach>
        </div>

        <div class="card card-body bg-body-tertiary" id="comments-list"
             style="${page.showComments ? '' : 'display:none;'}">
            <h4>Comments</h4>
            <ol>
                <c:forEach items="${page.comments}" var="commentText">
                    <li><carlos:encode value="${commentText}"/></li>
                </c:forEach>
            </ol>
        </div>

        <c:if test="${not empty page.warnings or not empty page.recommendations or page.dsProblems}">
            <div class="card card-body bg-body-tertiary" id="recommendations-list"
                 style="${page.showRecommendations ? '' : 'display:none;'}">
                <h4><carlos:encode value="${page.flowsheetName}"/> Recommendations</h4>
                <ul id="recomList">
                    <c:forEach items="${page.warnings}" var="warnText">
                        <li><carlos:encode value="${warnText}"/></li>
                    </c:forEach>
                    <c:forEach items="${page.recommendations}" var="recText">
                        <li><carlos:encode value="${recText}"/></li>
                    </c:forEach>
                    <c:if test="${page.dsProblems}">
                        <li>Decision Support Had Errors Running.</li>
                    </c:if>
                </ul>
            </div>
        </c:if>
    </div>
</form>

<div id="scrollToTop" class="DoNotPrint"><a href="#printFlowsheetBody" class="DoNotPrint"><i
        class="fa-solid fa-arrow-up"></i>Top</a></div>

<div class="alert">
    <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
    <strong>Oops!</strong> You need to make a selection before you can generate a print preview.
</div>

</body>
</html>
