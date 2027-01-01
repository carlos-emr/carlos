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
  Purpose: Supports billingONDisplay in the Ontario billing workflow.
  Expected request model data includes: displayModel.
  Keep request setup in the controller and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
    <meta charset="UTF-8">
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="billing.billingCorrection.title"/></title>
        <carlos:stylesheet href="/billing/CA/ON/billingON.css" type="text/css"/>
        <carlos:stylesheet href="/css/carlosPage.css"/>
        <!-- calendar stylesheet -->
        <carlos:stylesheet href="/share/calendar/calendar.css" type="text/css" media="all" title="win2k-cold-1"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <!-- main calendar program -->
        <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
        <!-- language for the calendar -->
        <carlos:script src="/share/calendar/lang/calendar-en.js" defer="defer"/>
        <!-- the following script defines the Calendar.setup helper function, which makes
               adding a calendar a matter of 1 or 2 lines of code. -->
        <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/billing/CA/ON/billingONDisplay.js" defer="defer"/>
    </head>

    <body bgcolor="ivory" text="#000000" topmargin="0" leftmargin="0" rightmargin="0">

    <table width="100%" border="0" class="myYellow">
        <form name="form1" method="post" action="${pageContext.request.contextPath}/billing/CA/ON/ViewBillingONDisplay">
            <tr>
                <th width="30%" align="left"><fmt:message key="billing.billingCorrection.formInvoiceNo"/></th>
                <th width="10%"><input type="text" name="billing_no"
                                       value="<carlos:encode value='${displayModel.billingNo}' context='htmlAttribute'/>" maxsize="10"></th>
                <th width="50%" align="left"><fmt:message key="billing.billingCorrection.msgLastUpdate"/>: <carlos:encode value="${displayModel.updateDate}"/>
                </th>
                <th><input type="button" name="submit" value="Exit"
                           data-on-click="close-window"/></th>
            </tr>
        </form>
    </table>

    <!-- RA error -->
    <c:if test="${displayModel.billPresent}">
        <table width="100%" border="0" class="myIvory">
            <c:forEach var="err" items="${displayModel.errorCodes}">
                <tr>
                    <th width="10%"><b><carlos:encode value="${err.code}"/></b></th>
                    <td align="left"><carlos:encode value="${err.description}"/></td>
                </tr>
            </c:forEach>
        </table>
    </c:if>

    <form name="serviceform" method="post"
          action=""
          data-start="billing.display"
          data-on-submit="billing.display.validateAll"
          data-diag-search-url="${pageContext.request.contextPath}/billing/CA/ON/ViewBillingDigSearch"
          data-ref-doc-search-url="${pageContext.request.contextPath}/billing/CA/ON/ViewSearchRefDoc"
          data-code-search-url="${pageContext.request.contextPath}/billing/CA/ON/ViewBillingCodeSearch"><input type="hidden"
                                                      name="xml_billing_no" value="<carlos:encode value='${displayModel.billingNo}' context='htmlAttribute'/>"/> <input type="hidden"
                                                                                                         name="update_date"
                                                                                                         value="<carlos:encode value='${displayModel.updateDate}' context='htmlAttribute'/>"/>

        <table width="600" border="0">
            <tr class="myGreen">
                <th align="left" colspan="2"><b><fmt:message key="billing.billingCorrection.msgPatientInformation"/></b></th>
            </tr>
            <tr>
                <td width="54%"><b><fmt:message key="billing.billingCorrection.msgPatientName"/>: <a href="${pageContext.request.contextPath}/demographic/DemographicEdit?demographic_no=${carlos:forUriComponent(displayModel.demoNo)}"
                                                                             data-on-click="open-window"
                                                                             data-window="billcorrection"
                                                                             data-window-size="860x720">
                    <carlos:encode value="${displayModel.demoName}"/>
                </a> <input type="hidden" name="demo_name"
                            value="<carlos:encode value='${displayModel.demoName}' context='htmlAttribute'/>"> </b></td>
                <td width="46%"><b><fmt:message key="billing.billingCorrection.formHealth"/>: <carlos:encode value="${displayModel.hin}"/> <input
                        type="hidden" name="xml_hin" value="<carlos:encode value='${displayModel.hin}' context='htmlAttribute'/>"> </b></td>
            </tr>
            <tr>
                <td><b><fmt:message key="billing.billingCorrection.msgSex"/>:
                    <carlos:encode value="${displayModel.demoSex}"/> <input type="hidden" name="demo_sex" value="<carlos:encode value='${displayModel.demoSex}' context='htmlAttribute'/>">
                    <input type="hidden" name="hc_sex" value="<carlos:encode value='${displayModel.HCSex}' context='htmlAttribute'/>"> </b></td>
                <td><b><fmt:message key="billing.billingCorrection.formDOB"/>:
                    <input type="hidden" name="xml_dob" value="<carlos:encode value='${displayModel.demoDOB}' context='htmlAttribute'/>"> <carlos:encode value="${displayModel.demoDOB}"/>
                </b></td>
            </tr>
            <tr>
                <td><strong><fmt:message key="billing.billingCorrection.msgDoctor"/>: <input type="text"
                                                                            name="rd" value="<carlos:encode value='${displayModel.RDoctor}' context='htmlAttribute'/>" size="20"
                                                                            readonly></strong></td>
                <td><strong><fmt:message key="billing.billingCorrection.msgDoctorNo"/>: <input type="text"
                                                                              name="rdohip" value="<carlos:encode value='${displayModel.RDoctorOhip}' context='htmlAttribute'/>"
                                                                              size="8" readonly/></strong> <button type="button" class="link-button"
                        data-on-click="billing.display.searchReferral" data-param="rdohip" data-param2="rd">Search</button></td>
            </tr>
        </table>

        <table width="600" border="0">
            <tr class="myGreen">
                <td colspan="2"><strong><fmt:message key="billing.billingCorrection.msgAditInfo"/></strong></td>
            </tr>
            <tr class="myIvory">
                <td width="320"><strong><fmt:message key="billing.billingCorrection.formHCType"/>:</strong> <select
                        name="hc_type" style="font-size: 80%;">
                    <option value="ON" ${displayModel.HCTYPE eq 'ON' ? 'selected' : ''}>ON-Ontario</option>
                    <option value="AB" ${displayModel.HCTYPE eq 'AB' ? 'selected' : ''}>AB-Alberta</option>
                    <option value="BC" ${displayModel.HCTYPE eq 'BC' ? 'selected' : ''}>BC-British
                        Columbia
                    </option>
                    <option value="MB" ${displayModel.HCTYPE eq 'MB' ? 'selected' : ''}>MB-Manitoba</option>
                    <option value="NL" ${displayModel.HCTYPE eq 'NL' ? 'selected' : ''}>NL-Newfoundland</option>
                    <option value="NB" ${displayModel.HCTYPE eq 'NB' ? 'selected' : ''}>NB-New
                        Brunswick
                    </option>
                    <option value="YT" ${displayModel.HCTYPE eq 'YT' ? 'selected' : ''}>YT-Yukon</option>
                    <option value="NS" ${displayModel.HCTYPE eq 'NS' ? 'selected' : ''}>NS-Nova
                        Scotia
                    </option>
                    <option value="PE" ${displayModel.HCTYPE eq 'PE' ? 'selected' : ''}>PE-Prince
                        Edward Island
                    </option>
                    <option value="SK" ${displayModel.HCTYPE eq 'SK' ? 'selected' : ''}>SK-Saskatchewan</option>
                </select></td>
                <td width="270"><strong><fmt:message key="billing.billingCorrection.formManualReview"/>: <input
                        type="checkbox" name="m_review" value="Y"
                        ${displayModel.MReview eq 'Y' ? 'checked' : ''}> </strong></td>
            </tr>
        </table>

        <table width="600" border="0">
            <tr class="myGreen">
                <td><b><fmt:message key="billing.billingCorrection.msgBillingInf"/></b></td>
                <td width="46%"><fmt:message key="billing.billingCorrection.btnBillingDate"/><img
                        src="${pageContext.request.contextPath}/images/cal.gif" id="xml_appointment_date_cal"/>: <input
                        type="text" id="xml_appointment_date" name="xml_appointment_date"
                        value="<carlos:encode value='${displayModel.billDate}' context='htmlAttribute'/>" size="10"/></td>
            </tr>
            <tr>
                <td width="54%"><b><fmt:message key="billing.billingCorrection.formBillingType"/>: </b> <input
                        type="hidden" name="xml_status" value="<carlos:encode value='${displayModel.billType}' context='htmlAttribute'/>"> <select
                        style="font-size: 80%;" name="status">
                    <option value=""><fmt:message key="billing.billingCorrection.formSelectBillType"/></option>
                    <option value="H" ${displayModel.billType eq 'H' ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formBillTypeH"/></option>
                    <option value="O" ${displayModel.billType eq 'O' ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formBillTypeO"/></option>
                    <option value="P" ${displayModel.billType eq 'P' ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formBillTypeP"/></option>
                    <option value="N" ${displayModel.billType eq 'N' ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formBillTypeN"/></option>
                    <option value="W" ${displayModel.billType eq 'W' ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formBillTypeW"/></option>
                    <option value="B" ${displayModel.billType eq 'B' ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formBillTypeB"/></option>
                    <option value="S" ${displayModel.billType eq 'S' ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formBillTypeS"/></option>
                    <option value="X" ${displayModel.billType eq 'X' ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formBillTypeX"/></option>
                    <option value="D" ${displayModel.billType eq 'D' ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formBillTypeD"/></option>
                </select></td>
                <td width="46%"><b> Pay Program:</b> <input type="hidden"
                                                            name="xml_payProgram" value="<carlos:encode value='${displayModel.billDate}' context='htmlAttribute'/>"/><select
                        style="font-size: 80%;" name="payProgram">
                    <c:forEach var="pt" items="${displayModel.paymentTypes}">
                        <option value="<carlos:encode value='${pt.value}' context='htmlAttribute'/>"
                                ${displayModel.payProgram eq pt.value ? 'selected' : ''}><carlos:encode value="${pt.label}"/>
                        </option>
                    </c:forEach>
                </select></td>
            </tr>
            <tr class="myGreen">
                <td width="54%"><b><c:choose><c:when test="${displayModel.rmaEnabled}">Clinic Nbr</c:when><c:otherwise><fmt:message key="billing.billingCorrection.formVisitType"/></c:otherwise></c:choose>:</b>
                    <input type="hidden"
                           name="xml_clinic_ref_code" value="<carlos:encode value='${displayModel.location}' context='htmlAttribute'/>"> <select
                            name="clinic_ref_code">
                        <option value=""><fmt:message key="billing.billingCorrection.msgSelectLocation"/></option>
                        <c:forEach var="loc" items="${displayModel.locations}">
                            <option value="<carlos:encode value='${loc.number}' context='htmlAttribute'/>"
                                    ${displayModel.location eq loc.number ? 'selected' : ''}><carlos:encode value="${loc.number}"/>
                                | <carlos:encode value="${loc.label}"/>
                            </option>
                        </c:forEach>
                    </select></td>
                <td width="46%"><b><fmt:message key="billing.billingCorrection.formBillingPhysician"/>: </b> <select
                        style="font-size: 80%;" name="provider_no">
                    <option value=""><fmt:message key="billing.billingCorrection.msgSelectProvider"/></option>
                    <c:forEach var="p" items="${displayModel.providers}">
                        <option value="<carlos:encode value='${p.providerNo}' context='htmlAttribute'/>"
                                ${displayModel.provider eq p.providerNo ? 'selected' : ''}><carlos:encode value="${p.providerNo}"/> |
                            <carlos:encode value="${p.lastName}"/>, <carlos:encode value="${p.firstName}"/>
                        </option>
                    </c:forEach>
                </select> <input type="hidden" name="xml_provider_no" value="<carlos:encode value='${displayModel.provider}' context='htmlAttribute'/>"></td>
            </tr>
            <tr>
                <td width="54%"><b> <fmt:message key="billing.billingCorrection.formVisitType"/>: </b> <input
                        type="hidden" name="xml_visittype" value="<carlos:encode value='${displayModel.visitType}' context='htmlAttribute'/>"> <select
                        style="font-size: 80%;" name="visittype">
                    <option value=""><fmt:message key="billing.billingCorrection.msgSelectVisitType"/></option>
                    <c:choose>
                        <c:when test="${displayModel.rmaEnabled}">
                            <c:forEach var="cn" items="${displayModel.clinicNbrs}">
                                <option value="<carlos:encode value='${cn.valueString}' context='htmlAttribute'/>" ${fn:startsWith(displayModel.visitType, cn.value) ? 'selected' : ''}><carlos:encode value="${cn.valueString}"/>
                                </option>
                            </c:forEach>
                        </c:when>
                        <c:otherwise>
                            <option value="00" ${displayModel.visitType eq '00' ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formClinicVisit"/></option>
                            <option value="01" ${displayModel.visitType eq '01' ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formOutpatientVisit"/></option>
                            <option value="02" ${displayModel.visitType eq '02' ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formHospitalVisit"/></option>
                            <option value="03" ${displayModel.visitType eq '03' ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formER"/></option>
                            <option value="04" ${displayModel.visitType eq '04' ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formNursingHome"/></option>
                            <option value="05" ${displayModel.visitType eq '05' ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formHomeVisit"/></option>
                        </c:otherwise>
                    </c:choose>
                </select></td>
                <td width="46%"><b> <input type="hidden" name="xml_visitdate"
                                           value="<carlos:encode value='${displayModel.visitDate}' context='htmlAttribute'/>"/> <fmt:message key="billing.billingCorrection.btnAdmissionDate"/><img
                        src="${pageContext.request.contextPath}/images/cal.gif" id="xml_vdate_cal"/>: <input
                        type="text" id="xml_vdate" name="xml_vdate" value="<carlos:encode value='${displayModel.visitDate}' context='htmlAttribute'/>"
                        size="10"/></b></td>
            </tr>
        </table>

        <table width="600" border="0" cellspacing="1" cellpadding="0">
            <tr class="myYellow">
                <td width="30%" colspan="2"><b><fmt:message key="billing.billingCorrection.formServiceCode"/></b></td>
                <th width="50%"><b><fmt:message key="billing.billingCorrection.formDescription"/></b></th>
                <th width="3%"><b><fmt:message key="billing.billingCorrection.formUnit"/></b></th>
                <th width="13%" align="right"><b><fmt:message key="billing.billingCorrection.formFee"/></b></th>
                <th><font size="-1">Settle</font></th>
            </tr>
            <c:forEach var="row" items="${displayModel.serviceRows}">
                <tr>
                    <th width="25%"><input type="hidden"
                                           name="xml_service_code${carlos:forHtmlAttribute(row.rowIndex)}" value="<carlos:encode value='${row.serviceCode}' context='htmlAttribute'/>">
                        <input type="text" style="width: 100%"
                               name="servicecode${carlos:forHtmlAttribute(row.rowIndex - 1)}" value="<carlos:encode value='${row.serviceCode}' context='htmlAttribute'/>"></th>
                    <td><button type="button" class="link-button" data-on-click="billing.display.searchServiceCode" data-field="servicecode${carlos:forHtmlAttribute(row.rowIndex - 1)}">Search</button></td>
                    <th><font size="-1"><carlos:encode value="${row.serviceDesc}"/></font>
                    </th>
                    <th><input type="hidden" name="xml_billing_unit${carlos:forHtmlAttribute(row.rowIndex)}"
                               value="<carlos:encode value='${row.billingUnit}' context='htmlAttribute'/>"> <input type="text"
                                                                style="width: 100%" name="billingunit${carlos:forHtmlAttribute(row.rowIndex - 1)}"
                                                                value="<carlos:encode value='${row.billingUnit}' context='htmlAttribute'/>" size="5" maxlength="5"></th>
                    <th align="right"><input type="hidden"
                                             name="xml_billing_amount${carlos:forHtmlAttribute(row.rowIndex)}" value="<carlos:encode value='${row.billAmount}' context='htmlAttribute'/>">
                        <input type="text" style="width: 100%" size="5" maxlength="6"
                               id="billingamount${carlos:forHtmlAttribute(row.rowIndex - 1)}" name="billingamount${carlos:forHtmlAttribute(row.rowIndex - 1)}"
                               value="<carlos:encode value='${row.billAmount}' context='htmlAttribute'/>" data-on-change="billing.display.validateNum"></th>
                    <td align="center"><input type="checkbox"
                                              name="itemStatus${carlos:forHtmlAttribute(row.rowIndex - 1)}" id="itemStatus${carlos:forHtmlAttribute(row.rowIndex - 1)}"
                                              value="S" ${row.settled ? 'checked' : ''}></td>
                </tr>
            </c:forEach>
            <c:if test="${displayModel.billPresent}">
                <tr>
                    <td><input type="text" style="width: 100%"
                               name="servicecode${carlos:forHtmlAttribute(displayModel.trailingRowIndex - 1)}" value=""></td>
                    <td><button type="button" class="link-button"
                           data-on-click="billing.display.searchServiceCode" data-field="servicecode${carlos:forHtmlAttribute(displayModel.trailingRowIndex - 1)}">Search</button></td>
                    <td>&nbsp;</td>
                    <td><input type="text" style="width: 100%"
                               name="billingunit${carlos:forHtmlAttribute(displayModel.trailingRowIndex - 1)}" value="" size="5" maxlength="5"></td>
                    <td align="right"><input type="text" style="width: 100%"
                                             name="billingamount${carlos:forHtmlAttribute(displayModel.trailingRowIndex - 1)}" id="billingamount${carlos:forHtmlAttribute(displayModel.trailingRowIndex - 1)}"
                                             value="" size="5" maxlength="5"></td>
                </tr>
            </c:if>

            <tr class="myGreen">
                <td colspan="5"><b> <fmt:message key="billing.billingCorrection.formDiagnosticCode"/></b></td>
            </tr>
            <tr>
                <td colspan="4"><input type="hidden" name="xml_diagnostic_code"
                                       value="<carlos:encode value='${displayModel.diagCode}' context='htmlAttribute'/>"> <input type="text"
                                                                     style="font-size: 80%;"
                                                                     name="xml_diagnostic_detail"
                                                                     value="<carlos:encode value='${displayModel.diagCode}' context='htmlAttribute'/>" size="50"> <input
                        type="hidden"
                        name="xml_dig_search1"> <button type="button" class="link-button" data-on-click="billing.display.searchDx"><fmt:message key="billing.billingCorrection.btnDXSearch"/></button></td>
            </tr>
            <tr>
                <td colspan="4"><input type="button" name="submit" value="Exit"
                                       data-on-click="close-window"/></td>
            </tr>
            <tr>
                <td colspan="4">Billing Notes:<br>
                    <textarea name="comment" cols="60" rows="4"><carlos:encode value="${displayModel.comment}"/></textarea>
                </td>
            </tr>
        </table>
    </form>
    </body>

</html>
