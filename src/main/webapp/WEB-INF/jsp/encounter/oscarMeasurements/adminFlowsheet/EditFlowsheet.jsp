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
    Flowsheet customization editor: lists, adds, hides and restores measurements for
    clinic, provider or patient scope.
    Rendered using CarlosEditFlowsheetViewModel.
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
    <title>Edit Flowsheet</title>

    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/css/encounter/flowsheet/carlosEditFlowsheet.css"/>

    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>

    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js" defer="defer"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery.validate-1.21.0.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/encounter/flowsheet/carlosEditFlowsheet.js" defer="defer"/>
</head>

<body id="editFlowsheetBody"
      data-start="editFlowsheet.init"
      data-context-path="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"
      data-settings="${carlos:forJsonAttribute(page.settings)}">

<c:choose>
    <c:when test="${page.invalidDemographic}">
        <div class="container-fluid mt-3">
            <div class="alert alert-danger" role="alert">Invalid demographic number. Please enter a valid number.</div>
        </div>
    </c:when>
    <c:otherwise>
        <c:if test="${not page.hasDemographic}">
            <div class="navbar" id="demoHeader">
                <div class="container-fluid">
                    <span class="navbar-brand">Edit Flowsheet</span>
                </div>
            </div>
        </c:if>
        <c:if test="${page.hasDemographic}">
            <%@ include file="/WEB-INF/jsp/share/templates/patient.jspf" %>
            <div class="patient-header-spacer"></div>
        </c:if>

        <div class="container-fluid" id="container-main">
            <div class="row">
                <h4 style="display:inline;">
                    <c:if test="${page.hasDemographic}">
                        <a href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.backUrl)}"
                           class="btn btn-sm"
                           title="go back to ${carlos:forHtmlAttribute(page.flowsheet)} flowsheet"><i
                                class="fa-solid fa-backward"></i></a>
                    </c:if>
                    Flowsheet: <span style="font-weight:normal"><carlos:encode value="${page.displayName}"/>(<carlos:encode value="${page.flowsheet}"/>)</span>
                </h4>

                <span class="mode-toggle">
                    <c:choose>
                        <c:when test="${empty page.scope}">
                            <c:choose>
                                <c:when test="${page.hasDemographic}">
                                    Patient
                                    <c:if test="${page.forYourPatients}">
                                        | <a href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.yourPatientsUrl)}">Your Patients</a>
                                    </c:if>
                                    <c:if test="${page.forAllPatients}">
                                        | <a href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.allPatientsUrl)}">All Patients</a>
                                    </c:if>
                                </c:when>
                                <c:otherwise>
                                    <a href="#" data-on-click="editFlowsheet.pickPatient"
                                       data-flowsheet="${carlos:forHtmlAttribute(page.flowsheet)}">Patient</a>
                                    | Your Patients
                                    <c:if test="${page.forAllPatients}">
                                        | <a href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.allPatientsUrl)}">All Patients</a>
                                    </c:if>
                                </c:otherwise>
                            </c:choose>
                        </c:when>
                        <c:otherwise>
                            <a href="#" data-on-click="editFlowsheet.pickPatient"
                               data-flowsheet="${carlos:forHtmlAttribute(page.flowsheet)}">Patient</a>
                            | <a href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.yourPatientsUrl)}">Your Patients</a>
                            | All Patients
                        </c:otherwise>
                    </c:choose>
                </span>
            </div>

            <div class="row">
                <div class="col-md-12">
                    <ul class="nav nav-tabs" id="myTab">
                        <li class="list-title">Measurements:</li>
                        <li class="nav-item"><a class="nav-link active" href="#home" data-bs-toggle="tab">All</a></li>
                        <li class="nav-item"><a class="nav-link" href="#custom" data-bs-toggle="tab">Custom</a></li>
                        <li class="nav-item"><a class="nav-link" href="#add" data-bs-toggle="tab"><i
                                class="fa-solid fa-circle-plus"></i> Add</a></li>
                    </ul>

                    <c:if test="${not empty page.errorMessage}">
                        <div class="alert alert-danger">
                            <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
                            <carlos:encode value="${page.errorMessage}"/>
                        </div>
                    </c:if>

                    <c:choose>
                        <c:when test="${empty page.scope}">
                            <c:choose>
                                <c:when test="${page.hasDemographic}">
                                    <div class="alert alert-info">
                                        Any changes made to this flowsheet will be applied to this patient
                                        <strong><carlos:encode value="${page.patientLastName}"/>
                                            , <carlos:encode value="${page.patientFirstName}"/>
                                        </strong> for you only.
                                    </div>
                                </c:when>
                                <c:otherwise>
                                    <div class="alert">
                                        Any changes made to this flowsheet will be applied to all <u>your</u> patients.
                                    </div>
                                </c:otherwise>
                            </c:choose>
                        </c:when>
                        <c:otherwise>
                            <div class="alert alert-success">
                                Any changes made to this flowsheet will be applied to <u>all</u> clinic patients.
                            </div>
                        </c:otherwise>
                    </c:choose>

                    <div class="tab-content">
                        <div class="tab-pane show active" id="home">
                            <table class="table table-striped table-bordered table-sm" id="measurementTbl">
                                <thead>
                                <tr>
                                    <th style="min-width:60px;max-width:80px;"></th>
                                    <th style="min-width:60px;max-width:80px;">Position</th>
                                    <th style="min-width:100px;max-width:120px">Measurement</th>
                                    <th style="min-width:100px;max-width:140px">Display Name</th>
                                    <th style="min-width:200px;max-width:500px">Guideline</th>
                                </tr>
                                </thead>
                                <tbody>
                                <c:forEach items="${page.measurementRows}" var="row">
                                    <tr>
                                        <td>
                                            <c:choose>
                                                <c:when test="${row.preventionItem}">
                                                    <i class="fa-solid fa-lock action-icon action-icon-locked"
                                                       title="Prevention item - managed in Prevention module"></i>
                                                </c:when>
                                                <c:otherwise>
                                                    <a href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(row.editUrl)}"
                                                       title="Edit" class="action-icon"><i class="fa-solid fa-pencil"></i></a>
                                                </c:otherwise>
                                            </c:choose>

                                            <c:choose>
                                                <c:when test="${row.hidden and row.inheritedHide}">
                                                    <i class="fa-solid fa-eye-slash action-icon action-icon-inherited"
                                                       title="Hidden at clinic or provider level"></i>
                                                </c:when>
                                                <c:when test="${row.hidden}">
                                                    <a href="#" class="action-icon"
                                                       title="Show this measurement"
                                                       data-on-click="editFlowsheet.customAction"
                                                       data-action="FlowSheetCustomRestoreMeasurement"
                                                       data-flowsheet="${carlos:forHtmlAttribute(page.flowsheet)}"
                                                       data-measurement="${carlos:forHtmlAttribute(row.code)}"
                                                       data-demographic="${carlos:forHtmlAttribute(page.demographic)}"
                                                       data-scope="${carlos:forHtmlAttribute(page.scope)}"><i
                                                            class="fa-solid fa-eye-slash"></i></a>
                                                </c:when>
                                                <c:otherwise>
                                                    <a href="#" class="action-icon"
                                                       title="Hide this measurement"
                                                       data-on-click="editFlowsheet.customAction"
                                                       data-action="FlowSheetCustomHideMeasurement"
                                                       data-flowsheet="${carlos:forHtmlAttribute(page.flowsheet)}"
                                                       data-measurement="${carlos:forHtmlAttribute(row.code)}"
                                                       data-demographic="${carlos:forHtmlAttribute(page.demographic)}"
                                                       data-scope="${carlos:forHtmlAttribute(page.scope)}"><i
                                                            class="fa-solid fa-eye"></i></a>
                                                </c:otherwise>
                                            </c:choose>

                                            <c:if test="${row.hasUpdate}">
                                                <a href="#" class="action-icon"
                                                   title="Revert to settings from higher scope"
                                                   data-on-click="editFlowsheet.customAction"
                                                   data-action="FlowSheetCustomRevertMeasurement"
                                                   data-confirm="${carlos:forHtmlAttribute(page.settings.revertConfirmMessage)}"
                                                   data-flowsheet="${carlos:forHtmlAttribute(page.flowsheet)}"
                                                   data-measurement="${carlos:forHtmlAttribute(row.code)}"
                                                   data-demographic="${carlos:forHtmlAttribute(page.demographic)}"
                                                   data-scope="${carlos:forHtmlAttribute(page.scope)}"><i
                                                        class="fa-solid fa-arrows-rotate"></i></a>
                                            </c:if>
                                        </td>
                                        <td><carlos:encode value="${row.position}"/></td>
                                        <td><carlos:encode value="${row.code}"/></td>
                                        <td title="${carlos:forHtmlAttribute(row.code)}"><carlos:encode value="${row.displayName}"/></td>
                                        <td title="${carlos:forHtmlAttribute(row.code)}"><carlos:encode value="${row.guideline}"/></td>
                                    </tr>
                                </c:forEach>
                                </tbody>
                            </table>
                        </div>

                        <div class="tab-pane" id="custom">
                            <div class="col-md-4">
                                <div class="card card-body bg-body-tertiary custom-list-card">
                                    <h4>Custom List:</h4>
                                    <c:choose>
                                        <c:when test="${empty page.customRows}">
                                            <p class="text-muted">No custom measurements</p>
                                        </c:when>
                                        <c:otherwise>
                                            <table class="table table-striped table-sm">
                                                <tbody>
                                                <c:forEach items="${page.customRows}" var="cust">
                                                    <tr>
                                                        <td>
                                                            <c:choose>
                                                                <c:when test="${cust.higherScope}">
                                                                    <i class="fa-solid fa-lock action-icon action-icon-inherited"
                                                                       title="Cannot remove - created at ${carlos:forHtmlAttribute(cust.level)} level"></i>
                                                                </c:when>
                                                                <c:otherwise>
                                                                    <a href="#" class="action-icon"
                                                                       data-on-click="editFlowsheet.customAction"
                                                                       data-action="FlowSheetCustomRemoveChange"
                                                                       data-id="${carlos:forHtmlAttribute(cust.id)}"
                                                                       data-flowsheet="${carlos:forHtmlAttribute(page.flowsheet)}"
                                                                       data-demographic="${carlos:forHtmlAttribute(page.demographic)}"
                                                                       data-scope="${carlos:forHtmlAttribute(page.scope)}"><i
                                                                            class="fa-solid fa-trash"></i></a>
                                                                </c:otherwise>
                                                            </c:choose>
                                                        </td>
                                                        <td>
                                                            <carlos:encode value="${cust.action}"/>
                                                            <c:if test="${cust.higherScope}">
                                                                <span class="badge bg-info"
                                                                      title="Inherited from ${carlos:forHtmlAttribute(cust.level)} level">Inherited</span>
                                                            </c:if>
                                                        </td>
                                                        <td>
                                                            <c:choose>
                                                                <c:when test="${cust.action eq 'add'}">
                                                                    <carlos:encode value="${cust.measurementType}"/>
                                                                    <c:if test="${not empty cust.measurement}">
                                                                        after <em><carlos:encode value="${cust.measurement}"/></em>
                                                                    </c:if>
                                                                </c:when>
                                                                <c:otherwise>
                                                                    <carlos:encode value="${cust.measurement}"/>
                                                                </c:otherwise>
                                                            </c:choose>
                                                        </td>
                                                        <td><carlos:encode value="${cust.providerNo}"/></td>
                                                        <td>
                                                            <c:choose>
                                                                <c:when test="${cust.level eq 'clinic'}">
                                                                    All patients
                                                                </c:when>
                                                                <c:when test="${cust.level eq 'provider'}">
                                                                    Your patients
                                                                </c:when>
                                                                <c:otherwise>
                                                                    <a href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(cust.demographicUrl)}"
                                                                       target="_blank"><carlos:encode value="${cust.demographicNo}"/></a>
                                                                </c:otherwise>
                                                            </c:choose>
                                                        </td>
                                                    </tr>
                                                </c:forEach>
                                                </tbody>
                                            </table>
                                        </c:otherwise>
                                    </c:choose>
                                </div>
                            </div>
                        </div>

                        <div class="tab-pane" id="add">
                            <form name="FlowSheetCustomActionForm" id="FlowSheetCustomActionForm"
                                  class="card card-body bg-body-tertiary"
                                  action="${pageContext.request.contextPath}/encounter/oscarMeasurements/adminFlowsheet/FlowSheetCustomAddMeasurement"
                                  method="post">
                                <c:if test="${page.trackerReturn.fromTracker}">
                                    <input type="hidden" name="htracker"
                                           value="${carlos:forHtmlAttribute(page.trackerReturn.trackerMode)}"/>
                                    <input type="hidden" name="appointmentNo"
                                           value="${carlos:forHtmlAttribute(page.trackerReturn.appointmentNo)}"/>
                                </c:if>
                                <input type="hidden" name="flowsheet" value="${carlos:forHtmlAttribute(page.flowsheet)}"/>
                                <c:if test="${page.hasDemographic}">
                                    <input type="hidden" name="demographic"
                                           value="${carlos:forHtmlAttribute(page.demographic)}"/>
                                </c:if>
                                <c:if test="${not empty page.scope}">
                                    <input type="hidden" name="scope" value="${carlos:forHtmlAttribute(page.scope)}"/>
                                </c:if>

                                <h4><label for="measurementToAdd">Select a Measurement</label></h4>
                                <select name="measurement" id="measurementToAdd" class="measurement-select"
                                        required="required" data-on-change="editFlowsheet.selectMeasurement">
                                    <option value="">choose:</option>
                                    <c:forEach items="${page.addMeasurementTypes}" var="mt">
                                        <option value="${carlos:forHtmlAttribute(mt.code)}"><carlos:encode value="${mt.displayName}"/> (<carlos:encode value="${mt.code}"/>)</option>
                                    </c:forEach>
                                </select>

                                <h4>Customize Measurement</h4>
                                <table>
                                    <tr>
                                        <td>Display Name:</td>
                                        <td><input type="text" name="display_name" id="display_name" required="required"/></td>
                                    </tr>
                                    <tr>
                                        <td>Guideline:</td>
                                        <td><input type="text" name="guideline"/></td>
                                    </tr>
                                    <tr>
                                        <td>Graphable:</td>
                                        <td><select name="graphable">
                                            <option value="yes">YES</option>
                                            <option value="no">NO</option>
                                        </select></td>
                                    </tr>
                                    <tr>
                                        <td>Value Name:</td>
                                        <td><input type="text" name="value_name" id="value_name"/></td>
                                    </tr>
                                </table>

                                <div>
                                    <h4>Create Rule</h4>
                                    <table class="rule">
                                        <tr>
                                            <td>Month Range:</td>
                                            <td>Strength:</td>
                                            <td>Text:</td>
                                        </tr>
                                        <tr>
                                            <td><input type="text" name="monthrange1" class="month-range"/></td>
                                            <td><select name="strength1">
                                                <option value="recommendation">Recommendation</option>
                                                <option value="warning">Warning</option>
                                            </select></td>
                                            <td><input type="text" name="text1" class="rule-text"/></td>
                                        </tr>
                                        <tr>
                                            <td><input type="text" name="monthrange2" class="month-range"/></td>
                                            <td><select name="strength2">
                                                <option value="recommendation">Recommendation</option>
                                                <option value="warning">Warning</option>
                                            </select></td>
                                            <td><input type="text" name="text2" class="rule-text"/></td>
                                        </tr>
                                        <tr>
                                            <td><input type="text" name="monthrange3" class="month-range"/></td>
                                            <td><select name="strength3">
                                                <option value="recommendation">Recommendation</option>
                                                <option value="warning">Warning</option>
                                            </select></td>
                                            <td><input type="text" name="text3" class="rule-text"/></td>
                                        </tr>
                                    </table>
                                </div>

                                <div>
                                    <h4>Display Position</h4>
                                    Position:
                                    <select id="count" name="count" required="required">
                                        <c:forEach items="${page.positionOptions}" var="pos">
                                            <option value="${carlos:forHtmlAttribute(pos)}"><carlos:encode value="${pos}"/></option>
                                        </c:forEach>
                                        <option value="0" selected="selected">Last</option>
                                    </select>
                                </div>

                                <legend></legend>
                                <input type="submit" class="btn btn-lg btn-primary" value="Save"/>
                            </form>
                        </div>
                    </div>
                </div>
            </div>

            <div id="scrollToTop"><a href="#editFlowsheetBody"><i class="fa-solid fa-arrow-up"></i>Top</a></div>

            <textarea class="flowsheet-xml-export" cols="200" rows="200"><carlos:encode value="${page.exportXml}"/></textarea>
        </div>
    </c:otherwise>
</c:choose>
</body>
</html>
