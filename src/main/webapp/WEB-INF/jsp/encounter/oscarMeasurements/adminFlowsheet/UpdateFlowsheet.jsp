<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
    SPDX-License-Identifier: GPL-3.0-or-later
--%>
<%--
    Edits flowsheet measurement warning rules and target colours for the selected scope.
    Rendered by FlowsheetWindowController#customizedMeasurement using CarlosUpdateFlowsheetViewModel.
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
    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
    <title>Update Flowsheet <carlos:encode value="${page.flowsheet}"/> <carlos:encode value="${page.patientNameAge}"/></title>

    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/css/encounter/flowsheet/carlosUpdateFlowsheet.css"/>

    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery.validate-1.21.0.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/encounter/flowsheet/carlosUpdateFlowsheet.js" defer="defer"/>
</head>

<body id="updateFlowsheetBody"
      data-start="updateFlowsheet.init"
      data-settings="${carlos:forJsonAttribute(page.settings)}">

<c:choose>
    <c:when test="${not page.hasDemographic}">
        <div class="navbar" id="demoHeader">
            <div class="container-fluid">
                <span class="navbar-brand">Update Flowsheet Measurement</span>
                <em>for <strong><carlos:encode value="${page.flowsheet}"/></strong> flowsheet</em>
            </div>
        </div>
    </c:when>
    <c:otherwise>
        <%@ include file="/WEB-INF/jsp/share/templates/patient.jspf" %>
        <div class="patient-header-spacer"></div>
    </c:otherwise>
</c:choose>

<div class="container-fluid" id="container-main">
    <div class="col-md-8">
        <form action="${pageContext.request.contextPath}/encounter/oscarMeasurements/adminFlowsheet/FlowSheetCustomUpdateMeasurement"
              method="post" data-on-submit="updateFlowsheet.validate">
            <c:if test="${page.trackerReturn.fromTracker}">
                <input type="hidden" name="htracker" value="${carlos:forHtmlAttribute(page.trackerReturn.trackerMode)}"/>
                <input type="hidden" name="appointmentNo" value="${carlos:forHtmlAttribute(page.trackerReturn.appointmentNo)}"/>
            </c:if>
            <input type="hidden" name="flowsheet" value="${carlos:forHtmlAttribute(page.flowsheet)}"/>
            <input type="hidden" name="measurement" value="${carlos:forHtmlAttribute(page.measurement)}"/>
            <c:if test="${page.hasDemographic}">
                <input type="hidden" name="demographic" value="${carlos:forHtmlAttribute(page.demographic)}"/>
            </c:if>
            <c:if test="${page.hasScope}">
                <input type="hidden" name="scope" value="${carlos:forHtmlAttribute(page.scope)}"/>
            </c:if>

            <fieldset>
                <input type="hidden" name="prevention_type" value="${carlos:forHtmlAttribute(page.preventionType)}"/>
                <input type="hidden" name="measurement_type" value="${carlos:forHtmlAttribute(page.measurementType)}"/>

                <div class="card card-body bg-body-tertiary">
                    <h4>Measurement Details</h4>

                    <div class="mtype-details">
                        <label for="itemDisplayName">Display Name:</label><br/>
                        <input type="text" name="display_name" id="itemDisplayName"
                               value="${carlos:forHtmlAttribute(page.displayName)}"/>
                    </div>

                    <div class="mtype-details">
                        <label for="itemGuideline">Guideline:</label><br/>
                        <input type="text" name="guideline" id="itemGuideline"
                               value="${carlos:forHtmlAttribute(page.guideline)}"/>
                    </div>

                    <div class="mtype-details">
                        Graphable:<br/>
                        <select name="graphable" class="graphable-select">
                            <option value="yes"${page.graphable eq 'yes' ? ' selected="selected"' : ''}>YES</option>
                            <option value="no"${page.graphable eq 'no' ? ' selected="selected"' : ''}>NO</option>
                        </select>
                    </div>

                    <div class="mtype-details">
                        <label for="itemValueName">Value Name:</label><br/>
                        <input type="text" name="value_name" id="itemValueName"
                               value="${carlos:forHtmlAttribute(page.valueName)}"/>
                    </div>
                </div>

                <div class="card card-body bg-body-tertiary">
                    <h4>Rule</h4>
                    <table class="table table-striped">
                        <c:forEach items="${page.ruleRows}" var="rule">
                            <tr>
                                <td>
                                    <div class="mtype-details">
                                        Strength:<br/>
                                        <select name="strength${carlos:forHtmlAttribute(rule.rowIndex)}">
                                            <c:forEach items="${rule.strengthOptions}" var="opt">
                                                <option value="${carlos:forHtmlAttribute(opt.optionValue)}"${opt.selected ? ' selected="selected"' : ''}><carlos:encode value="${opt.label}"/></option>
                                            </c:forEach>
                                        </select>
                                    </div>

                                    <div class="mtype-details">
                                        Text:<br/>
                                        <input type="text" name="text${carlos:forHtmlAttribute(rule.rowIndex)}"
                                               value="${carlos:forHtmlAttribute(rule.ruleText)}"/>
                                    </div>

                                    <c:forEach items="${rule.conditions}" var="cond">
                                        <br/>
                                        <div class="mtype-details">
                                            <br/>
                                            <select name="type${carlos:forHtmlAttribute(rule.rowIndex)}c${carlos:forHtmlAttribute(cond.condIndex)}">
                                                <c:forEach items="${cond.typeOptions}" var="opt">
                                                    <option value="${carlos:forHtmlAttribute(opt.optionValue)}"${opt.selected ? ' selected="selected"' : ''}><carlos:encode value="${opt.label}"/></option>
                                                </c:forEach>
                                            </select>
                                        </div>

                                        <div class="mtype-details">
                                            Param:<br/>
                                            <input type="text"
                                                   name="param${carlos:forHtmlAttribute(rule.rowIndex)}c${carlos:forHtmlAttribute(cond.condIndex)}"
                                                   value="${carlos:forHtmlAttribute(cond.paramText)}"/>
                                        </div>

                                        <div class="mtype-details">
                                            Value:<br/>
                                            <input type="text" class="ruleValue"
                                                   name="value${carlos:forHtmlAttribute(rule.rowIndex)}c${carlos:forHtmlAttribute(cond.condIndex)}"
                                                   value="${carlos:forHtmlAttribute(cond.valueText)}"
                                                   placeholder="e.g. 5-10, &gt;5, &lt;10, 7"/>
                                            <br/><div class="errorRuleValue"></div>
                                        </div>
                                    </c:forEach>

                                    <br/>
                                    <div class="mtype-details">
                                        <br/>
                                        <select name="type${carlos:forHtmlAttribute(rule.rowIndex)}c${carlos:forHtmlAttribute(rule.nextConditionIndex)}">
                                            <c:forEach items="${rule.nextTypeOptions}" var="opt">
                                                <option value="${carlos:forHtmlAttribute(opt.optionValue)}"${opt.selected ? ' selected="selected"' : ''}><carlos:encode value="${opt.label}"/></option>
                                            </c:forEach>
                                        </select>
                                    </div>

                                    <div class="mtype-details">
                                        Param:<br/>
                                        <input type="text"
                                               name="param${carlos:forHtmlAttribute(rule.rowIndex)}c${carlos:forHtmlAttribute(rule.nextConditionIndex)}"/>
                                    </div>

                                    <div class="mtype-details">
                                        Value:<br/>
                                        <input type="text" class="ruleValue"
                                               name="value${carlos:forHtmlAttribute(rule.rowIndex)}c${carlos:forHtmlAttribute(rule.nextConditionIndex)}"
                                               placeholder="e.g. 5-10, &gt;5, &lt;10, 7"/>
                                        <br/><div class="errorRuleValue"></div>
                                    </div>
                                    <br/>
                                </td>
                            </tr>
                        </c:forEach>
                    </table>
                </div>

                <div class="card card-body bg-body-tertiary">
                    <%-- The rules file of an item has no rows here, so the page says that it is there. --%>
                    <c:if test="${page.hasShippedMarks}">
                        <p id="shipped-marks"><fmt:message key="flowsheet.rule.shippedMarks"/></p>
                    </c:if>
                    <table class="table table-striped">
                        <c:forEach items="${page.targetRows}" var="target">
                            <tr>
                                <td>
                                    <h4>Target <carlos:encode value="${target.rowIndex}"/></h4>

                                    <c:forEach items="${target.conditions}" var="cond">
                                        <div class="mtype-details">
                                            <br/>
                                            <select name="targettype${carlos:forHtmlAttribute(target.rowIndex)}c${carlos:forHtmlAttribute(cond.condIndex)}">
                                                <c:forEach items="${cond.typeOptions}" var="opt">
                                                    <option value="${carlos:forHtmlAttribute(opt.optionValue)}"${opt.selected ? ' selected="selected"' : ''}><carlos:encode value="${opt.label}"/></option>
                                                </c:forEach>
                                            </select>
                                        </div>

                                        <div class="mtype-details">
                                            Param:<br/>
                                            <input type="text"
                                                   name="targetparam${carlos:forHtmlAttribute(target.rowIndex)}c${carlos:forHtmlAttribute(cond.condIndex)}"
                                                   value="${carlos:forHtmlAttribute(cond.paramText)}"/>
                                        </div>

                                        <div class="mtype-details">
                                            Value:<br/>
                                            <input type="text"
                                                   name="targetvalue${carlos:forHtmlAttribute(target.rowIndex)}c${carlos:forHtmlAttribute(cond.condIndex)}"
                                                   value="${carlos:forHtmlAttribute(cond.valueText)}"/>
                                        </div>
                                        <br/>
                                    </c:forEach>

                                    <div class="mtype-details">
                                        <br/>
                                        <select name="targettype${carlos:forHtmlAttribute(target.rowIndex)}c${carlos:forHtmlAttribute(target.nextConditionIndex)}">
                                            <c:forEach items="${target.nextTypeOptions}" var="opt">
                                                <option value="${carlos:forHtmlAttribute(opt.optionValue)}"${opt.selected ? ' selected="selected"' : ''}><carlos:encode value="${opt.label}"/></option>
                                            </c:forEach>
                                        </select>
                                    </div>

                                    <div class="mtype-details">
                                        Param:<br/>
                                        <input type="text"
                                               name="targetparam${carlos:forHtmlAttribute(target.rowIndex)}c${carlos:forHtmlAttribute(target.nextConditionIndex)}"
                                               value=""/>
                                    </div>

                                    <div class="mtype-details">
                                        Value:<br/>
                                        <input type="text"
                                               name="targetvalue${carlos:forHtmlAttribute(target.rowIndex)}c${carlos:forHtmlAttribute(target.nextConditionIndex)}"
                                               value=""/>
                                    </div>
                                    <br/>

                                    <ul class="colour-list">
                                        <c:forEach items="${target.colourOptions}" var="colour">
                                            <li class="colour-list-item"
                                                style="background-color:${carlos:forHtmlAttribute(colour.safeColour)};">
                                                <input type="radio"
                                                       name="col${carlos:forHtmlAttribute(target.rowIndex)}"
                                                       value="${carlos:forHtmlAttribute(colour.keyName)}"${colour.checked ? ' checked="checked"' : ''}/><carlos:encode value="${colour.keyName}"/>
                                            </li>
                                        </c:forEach>
                                    </ul>
                                </td>
                            </tr>
                        </c:forEach>
                    </table>
                </div>

                <div class="form-actions">
                    <a href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.cancelUrl)}"
                       class="btn btn-secondary">Cancel</a>
                    <input type="submit" class="btn btn-primary" value="Update"/>
                </div>
            </fieldset>
        </form>
    </div>
</div>

<div id="scrollToTop"><a href="#updateFlowsheetBody"><i class="fa-solid fa-arrow-up"></i>Top</a></div>
</body>
</html>
