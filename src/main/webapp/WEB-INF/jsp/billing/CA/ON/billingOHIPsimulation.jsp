<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.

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
--%>
<%--
  Purpose: Display the Ontario billing simulation form in administration.
  Features: Provider/date selection, simulation options and fragment-local form
  submission without registering handlers on the administration shell's links.
  Parameters: simulationModel is supplied by the controller; the form submits
  provider, xml_vdate, xml_appointment_date and simulation options.
  Keep request setup in the controller and use CARLOS encoding helpers
  for dynamic output rendered by the page.
  @since 2026-09-17
--%>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">

<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="admin.admin.btnSimulationOHIPDiskette"/></title>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/library/flatpickr/flatpickr.min.css"/>
    <carlos:script src="/library/flatpickr/flatpickr.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/ON/billingOHIPsimulation.js" defer="defer"/>
    <style type="text/css">
        input[name=summaryView] {
            margin: 4px 4px 4px;
            margin-left: 20px;
        }

        select[name=provider] {
            margin-right: 20px;
        }

        input[name=submit] {
            margin-bottom: -60px;
        }

        .myLightBlue {
            background-color: #d9edf7;
        }
    </style>
</head>

<body>

<div class="container-fluid">
    <h3><fmt:message key="admin.admin.btnSimulationOHIPDiskette"/></h3>

    <form name="serviceform" id="serviceform" data-start="billing.ohipSimulation"
          action="${pageContext.request.contextPath}/billing/CA/ON/ViewBillingOHIPsimulationReport">
        <div class="row card card-body bg-body-tertiary d-print-none">

            Bill Center:
            <input type="hidden" name="billcenter" value="<carlos:encode value='${simulationModel.billCenter}' context='htmlAttribute'/>">
            <carlos:encode value="${simulationModel.healthOffice}" context="html"/>

            <button type='button' name='print' value='Print' class="btn float-end" data-on-click="print-page"><i
                    class="fa-solid fa-print"></i> Print
            </button>
            <br/>

            <input type="hidden" name="monthCode" value="<carlos:encode value='${simulationModel.monthCode}' context='htmlAttribute'/>">
            <input type="hidden" name="verCode" value="V03">
            <input type="hidden" name="curUser" value="<carlos:encode value='${simulationModel.userNo}' context='htmlAttribute'/>">
            <input type="hidden" name="curDate" value="<carlos:encode value='${simulationModel.nowDate}' context='htmlAttribute'/>">

            <div class="col-md-12" style="margin:4px;">

                <div class="col-md-3">
                    Select Provider<br>
                    <select name="providers">
                        <c:if test="${not empty simulationModel.providers}">
                            <c:choose>
                                <c:when test="${simulationModel.multisites}"><option value="all">Select Providers</option></c:when>
                                <c:otherwise><option value="all">All Providers</option></c:otherwise>
                            </c:choose>
                        </c:if>
                        <c:forEach var="opt" items="${simulationModel.providers}">
                            <c:set var="isSelected" value="${simulationModel.providerView eq opt.providerNo or fn:length(simulationModel.providers) == 1}"/>
                            <option value="<carlos:encode value='${opt.providerNo}' context='htmlAttribute'/>"
                                    ${isSelected ? 'selected' : ''}><carlos:encode value="${opt.lastName}" context="html"/>
                                ,
                                <carlos:encode value="${opt.firstName}" context="html"/>
                            </option>
                        </c:forEach>
                    </select>
                </div><!--span3-->

                <div class="col-md-2">
                    From:<br>
                    <div class="input-group">
                        <input type="text" name="xml_vdate" id="xml_vdate" class="form-control"
                               value="<carlos:encode value='${simulationModel.startDate}' context='htmlAttribute'/>" style="width:90px" autocomplete="off"/>
                        <span class="input-group-text"><i class="fa-solid fa-calendar"></i></span>
                    </div>
                </div>

                <div class="col-md-2">
                    To:<br>
                    <div class="input-group">
                        <input type="text" name="xml_appointment_date" id="xml_appointment_date"
                               class="form-control" value="<carlos:encode value='${simulationModel.endDate}' context='htmlAttribute'/>" style="width:90px"
                               autocomplete="off"/>
                        <span class="input-group-text"><i class="fa-solid fa-calendar"></i></span>
                    </div>
                </div>

                <c:if test="${not simulationModel.multisites}">
                <div class="col-md-2" style="min-width:140px"><br><input type="checkbox" name="summaryView"
                                                                      id="summaryView" ${simulationModel.summaryView ? 'checked' : ''} />Summary
                    View
                </div>
                </c:if>

                <div class="col-md-2">
                    <br>
                    <button class="btn btn-primary" type="submit"
                            <c:if test="${empty simulationModel.providers}">disabled</c:if>>Create Report
                    </button>
                </div>

            </div> <!--span12-->

            <div class="col-md-11">

                <br>

            </div><!--span12-->

        </div><!--form well-->
    </form>

</div><!--container-->

<c:set var="preview" value="${simulationModel.preview}"/>
<c:if test="${preview.present}">
    <c:if test="${not empty preview.errorMessages}">
        <div class="text-danger">
            <c:forEach var="message" items="${preview.errorMessages}">
                <carlos:encode value="${message}" context="html"/><br/>
            </c:forEach>
        </div>
    </c:if>

    <c:choose>
        <c:when test="${preview.multisite}">
            <c:forEach var="section" items="${preview.sections}">
                <table width="100%" border="0" cellspacing="0" cellpadding="2" class="myIvory">
                    <tr>
                        <td colspan="4" class="myGreen">OHIP Invoice for OHIP No.<carlos:encode value="${section.providerRegNum}" context="html"/></td>
                        <td colspan="5" class="myGreen">Payment date of <carlos:encode value="${section.paymentDate}" context="html"/></td>
                    </tr>
                    <tr>
                        <td class="myGreen">ACCT NO</td>
                        <td width="25%" class="myGreen">NAME</td>
                        <td class="myGreen">HEALTH #</td>
                        <td class="myGreen">BILLDATE</td>
                        <td class="myGreen">CODE</td>
                        <td align="right" class="myGreen">BILLED</td>
                        <td align="right" class="myGreen">DX</td>
                        <td align="right" class="myGreen">Comment</td>
                        <td align="center" class="myGreen">SITE</td>
                    </tr>
                    <c:forEach var="row" items="${section.rows}">
                        <tr>
                            <c:choose>
                                <c:when test="${row.firstOfClaim}">
                                    <td class="myIvory"><a href="${pageContext.request.contextPath}/billing/CA/ON/BillingONCorrection?billing_no=${carlos:forUriComponent(row.billId)}" data-on-click="open-window" data-window="billcorrection" data-window-size="720x740"><carlos:encode value="${row.billId}" context="html"/></a></td>
                                    <td class="myIvory"><a href="${pageContext.request.contextPath}/demographic/DemographicEdit?demographic_no=${carlos:forUriComponent(row.demoNo)}" data-on-click="open-window" data-window="billcorrection" data-window-size="720x740"><carlos:encode value="${row.demoName}" context="html"/></a></td>
                                    <td class="myIvory"><carlos:encode value="${row.hinVer}" context="html"/></td>
                                    <td class="myIvory"><carlos:encode value="${row.billDate}" context="html"/></td>
                                </c:when>
                                <c:otherwise>
                                    <td class="myIvory">&nbsp;</td>
                                    <td class="myIvory">&nbsp;</td>
                                    <td class="myIvory">&nbsp;</td>
                                    <td class="myIvory">&nbsp;</td>
                                </c:otherwise>
                            </c:choose>
                            <td class="myIvory"><carlos:encode value="${row.serviceCode}" context="html"/></td>
                            <td align="right" class="myIvory"><carlos:encode value="${row.fee}" context="html"/></td>
                            <td align="right" class="myIvory"><carlos:encode value="${row.dx}" context="html"/></td>
                            <td class="myIvory"><c:if test="${row.firstOfClaim}">&nbsp;&nbsp;<carlos:encode value="${row.flags}" context="html"/></c:if><c:if test="${not row.firstOfClaim}">&nbsp;</c:if></td>
                            <td bgcolor="${carlos:forHtmlAttribute(row.siteBgColor)}"><carlos:encode value="${row.siteName}" context="html"/></td>
                        </tr>
                    </c:forEach>
                    <tr><td colspan="9" class="myIvory">&nbsp;</td></tr>
                    <tr>
                        <td colspan="4" class="myIvory">OHIP No: <carlos:encode value="${section.providerRegNum}" context="html"/>: <carlos:encode value="${section.recordCount}" context="html"/> RECORDS PROCESSED</td>
                        <td colspan="5" class="myIvory">TOTAL: <carlos:encode value="${section.total}" context="html"/></td>
                    </tr>
                </table>
                <c:choose>
                    <c:when test="${section.verdict.passed}">
                        <table border="0" width="100%" bgcolor="green"><tr><td>Pass</td></tr></table>
                    </c:when>
                    <c:otherwise>
                        <table border="0" width="100%" style="border: 1px dashed red">
                            <tr style="background-color: #CCCCCC;"><td>FAIL - Please correct the errors and run this simulation again!</td></tr>
                            <tr><td>
                                <c:forEach var="err" items="${section.verdict.initialErrors}"><carlos:encode value="${err}" context="html"/><br/></c:forEach>
                            </td></tr>
                            <c:if test="${not empty section.verdict.remainingErrors}">
                                <tr><td>
                                    <button type="button" data-on-click="billing.simulation.showRemainingErrors">Click here to see remaining <carlos:encode value="${fn:length(section.verdict.remainingErrors)}" context="html"/> results.</button>
                                    <div style="display:none;">
                                        <c:forEach var="err" items="${section.verdict.remainingErrors}"><carlos:encode value="${err}" context="html"/><br/></c:forEach>
                                    </div>
                                </td></tr>
                            </c:if>
                        </table>
                    </c:otherwise>
                </c:choose>
            </c:forEach>
        </c:when>
        <c:otherwise>
            <table class="table table-hover table-sm">
                <thead>
                <c:choose>
                    <c:when test="${preview.summaryView}">
                        <tr><th>OHIP NO</th><th>Number of Records</th><th>Total Billed</th><th colspan="9"></th></tr>
                    </c:when>
                    <c:otherwise>
                        <tr><th>OHIP NO</th><th>Acct NO</th><th>Name</th><th>RO</th><th>DOB</th><th>Sex</th>
                            <th>Health #</th><th>Billdate</th><th>Code</th><th>Billed</th><th>DX</th>
                            <th align="right">Comment</th></tr>
                    </c:otherwise>
                </c:choose>
                </thead>
                <tbody>
                <c:forEach var="section" items="${preview.sections}">
                    <c:if test="${section.summaryView}">
                        <tr>
                            <td class="myIvory"><carlos:encode value="${section.ohipNo}" context="html"/></td>
                            <td class="myIvory"><carlos:encode value="${section.recordCount}" context="html"/></td>
                            <td class="myIvory"><carlos:encode value="${section.total}" context="html"/></td>
                            <td class="myIvory" colspan="6">
                                <button type="button" id="recordShowButton${carlos:forHtmlAttribute(section.providerDomToken)}"
                                        data-on-click="billing.simulation.showRecords"
                                        data-row-class="record${carlos:forHtmlAttribute(section.providerDomToken)}"
                                        data-hide-id="recordHideButton${carlos:forHtmlAttribute(section.providerDomToken)}">Show record details.</button>
                                <button type="button" id="recordHideButton${carlos:forHtmlAttribute(section.providerDomToken)}"
                                        style="display:none;"
                                        data-on-click="billing.simulation.hideRecords"
                                        data-row-class="record${carlos:forHtmlAttribute(section.providerDomToken)}"
                                        data-show-id="recordShowButton${carlos:forHtmlAttribute(section.providerDomToken)}">Hide record details.</button>
                            </td>
                        </tr>
                        <tr style="display:none;" class="record${carlos:forHtmlAttribute(section.providerDomToken)}">
                            <td class="myGreen">OHIP NO</td><td class="myGreen">ACCT NO</td>
                            <td width="25%" class="myGreen">NAME</td><td class="myGreen">RO</td><td class="myGreen">DOB</td><td class="myGreen">Sex</td><td class="myGreen">HEALTH #</td>
                            <td class="myGreen">BILLDATE</td><td class="myGreen">CODE</td>
                            <td align="right" class="myGreen">BILLED</td>
                            <td align="right" class="myGreen">DX</td><td align="right" class="myGreen">Comment</td>
                        </tr>
                    </c:if>
                    <c:forEach var="row" items="${section.rows}">
                        <tr class="<c:if test='${section.summaryView}'>record${carlos:forHtmlAttribute(section.providerDomToken)}</c:if>"
                            style="${section.summaryView ? 'display:none;' : ''}">
                            <c:choose>
                                <c:when test="${row.firstOfClaim}">
                                    <td class="${carlos:forHtmlAttribute(row.styleClass)}"><carlos:encode value="${row.ohipNo}" context="html"/></td>
                                    <td class="${carlos:forHtmlAttribute(row.styleClass)}"><a href="${pageContext.request.contextPath}/billing/CA/ON/BillingONCorrection?billing_no=${carlos:forUriComponent(row.billId)}" data-on-click="open-window" data-window="billcorrection" data-window-size="1000x800"><carlos:encode value="${row.billId}" context="html"/></a></td>
                                    <td class="${carlos:forHtmlAttribute(row.styleClass)}"><a href="${pageContext.request.contextPath}/demographic/DemographicEdit?demographic_no=${carlos:forUriComponent(row.demoNo)}" data-on-click="open-window" data-window="billcorrection" data-window-size="720x740"><carlos:encode value="${row.demoName}" context="html"/></a></td>
                                    <td class="${carlos:forHtmlAttribute(row.styleClass)}"><carlos:encode value="${row.roster}" context="html"/></td>
                                    <td class="${carlos:forHtmlAttribute(row.styleClass)}"><carlos:encode value="${row.dob}" context="html"/></td>
                                    <td class="${carlos:forHtmlAttribute(row.styleClass)}"><carlos:encode value="${row.sex}" context="html"/></td>
                                    <td class="${carlos:forHtmlAttribute(row.styleClass)}"><carlos:encode value="${row.hinVer}" context="html"/></td>
                                    <td class="${carlos:forHtmlAttribute(row.styleClass)}"><carlos:encode value="${row.billDate}" context="html"/></td>
                                </c:when>
                                <c:otherwise>
                                    <td class="${carlos:forHtmlAttribute(row.styleClass)}">&nbsp;</td>
                                    <td class="${carlos:forHtmlAttribute(row.styleClass)}">&nbsp;</td>
                                    <td class="${carlos:forHtmlAttribute(row.styleClass)}">&nbsp;</td>
                                    <td class="${carlos:forHtmlAttribute(row.styleClass)}">&nbsp;</td>
                                    <td class="${carlos:forHtmlAttribute(row.styleClass)}">&nbsp;</td>
                                    <td class="${carlos:forHtmlAttribute(row.styleClass)}">&nbsp;</td>
                                    <td class="${carlos:forHtmlAttribute(row.styleClass)}">&nbsp;</td>
                                    <td class="${carlos:forHtmlAttribute(row.styleClass)}">&nbsp;</td>
                                </c:otherwise>
                            </c:choose>
                            <td class="${carlos:forHtmlAttribute(row.styleClass)}"><carlos:encode value="${row.serviceCode}" context="html"/></td>
                            <td align="right" class="${carlos:forHtmlAttribute(row.styleClass)}"><carlos:encode value="${row.fee}" context="html"/></td>
                            <td align="right" class="${carlos:forHtmlAttribute(row.styleClass)}"><carlos:encode value="${row.dx}" context="html"/></td>
                            <td class="${carlos:forHtmlAttribute(row.styleClass)}"><c:if test="${row.firstOfClaim}">&nbsp;&nbsp;<carlos:encode value="${row.flags}" context="html"/></c:if><c:if test="${not row.firstOfClaim}">&nbsp;</c:if></td>
                        </tr>
                    </c:forEach>
                    <tr>
                        <td colspan="12" style="${section.verdict.passed ? '' : 'padding:2px;'}">
                            <c:choose>
                                <c:when test="${section.verdict.passed}">
                                    <table border="0" width="100%" bgcolor="green"><tr><td>Pass</td></tr></table>
                                </c:when>
                                <c:otherwise>
                                    <table border="0" width="100%" style="border: 1px dashed red">
                                        <tr style="background-color: #CCCCCC;"><td>FAIL - Please correct the errors and run this simulation again!</td></tr>
                                        <tr><td colspan="12">
                                            <c:forEach var="err" items="${section.verdict.initialErrors}"><carlos:encode value="${err}" context="html"/><br/></c:forEach>
                                        </td></tr>
                                        <c:if test="${not empty section.verdict.remainingErrors}">
                                            <tr><td colspan="12">
                                                <button type="button" data-on-click="billing.simulation.showRemainingErrors">Click here to see remaining <carlos:encode value="${fn:length(section.verdict.remainingErrors)}" context="html"/> results.</button>
                                                <div style="display:none;">
                                                    <c:forEach var="err" items="${section.verdict.remainingErrors}"><carlos:encode value="${err}" context="html"/><br/></c:forEach>
                                                </div>
                                            </td></tr>
                                        </c:if>
                                    </table>
                                </c:otherwise>
                            </c:choose>
                        </td>
                    </tr>
                    <tr><td colspan="12">&nbsp;</td></tr>
                </c:forEach>
                <tr><td colspan="12">&nbsp;</td></tr>
                <tr><td colspan="4">
                    <carlos:encode value="${preview.recordCount}" context="html"/> RECORDS PROCESSED, <carlos:encode value="${preview.errorCount}" context="html"/> ERROR<c:if test="${preview.errorCount gt 1}">S</c:if>
                </td><td colspan="8">TOTAL: <carlos:encode value="${preview.total}" context="html"/></td></tr>
                </tbody>
            </table>
        </c:otherwise>
    </c:choose>
</c:if>

</body>
</html>
