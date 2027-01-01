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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>CARLOS Billing Correction</title>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/BC/billingCorrection.js" defer="defer"/>
</head>
<body bgcolor="#FFFFFF" text="#000000" topmargin="5" leftmargin="0" rightmargin="0">
<table width="100%" border="0" cellspacing="0" cellpadding="0">
    <tr bgcolor="#000000">
        <td height="40" width="10%"></td>
        <td width="90%" align="left">
            <p><font face="Verdana, Arial, Helvetica, sans-serif" color="#FFFFFF"><b><font
                    face="Arial, Helvetica, sans-serif" size="4">CARLOS <font
                    size="3">Billing - Correction</font></font></b></font></p>
        </td>
    </tr>
</table>
<table width="100%" border="0" bgcolor="#FFFFFF">
    <tr>
        <td colspan="3">
            <form name="form1" method="post" action="${pageContext.request.contextPath}/billing/CA/BC/ViewBillingCorrection">
                <table width="100%" border="0">
                    <tr>
                        <td width="20%" align="left"><b><font
                                face="Arial, Helvetica, sans-serif" size="2" color="#000000">Enter
                            Invoice No </font></b></td>
                        <td width="20%"><font face="Arial, Helvetica, sans-serif" size="2"><input
                                type="text" name="billing_no"
                                value="${carlos:forHtmlAttribute(correctionPage.billNo)}"
                                maxlength="10" data-start="focus-and-select"/></font></td>
                        <td width="60%" align="left"><b><font
                                face="Arial, Helvetica, sans-serif" size="2" color="#000000">Last
                            update: <carlos:encode value="${correctionPage.updateDate}"/></font></b></td>
                    </tr>
                </table>
            </form>
        </td>
    </tr>
</table>

<br>
<form name="serviceform" method="post" action="${pageContext.request.contextPath}/billing/CA/BC/ViewBillingCorrectionValid">
    <input type="hidden" name="xml_billing_no" value="${carlos:forHtmlAttribute(correctionPage.billNo)}">
    <input type="hidden" name="update_date" value="${carlos:forHtmlAttribute(correctionPage.updateDate)}">
    <%-- The invoice's state as this page read it (issue #7114); the submit refuses the correction if it changes. --%>
    <input type="hidden" name="correctionRowState" value="${carlos:forHtmlAttribute(correctionRowState)}">
    <table width="600" border="0">
        <tr bgcolor="#CCCCFF">
            <td height="21" colspan="2"><font size="2" face="Arial, Helvetica, sans-serif"><b><font size="3">Patient
                Information</font></b></font></td>
        </tr>
        <tr>
            <td width="54%"><b><font face="Arial, Helvetica, sans-serif" size="2">Patient Name:
                <carlos:encode value="${correctionPage.demoName}"/>
                <input type="hidden" name="demo_name" value="${carlos:forHtmlAttribute(correctionPage.demoName)}">
            </font></b></td>
            <td width="46%"><b><font face="Arial, Helvetica, sans-serif" size="2">Health# :
                <input type="text" style="font-size: 80%;" name="hin" value="${carlos:forHtmlAttribute(correctionPage.hin)}">
                <input type="hidden" name="xml_hin" value="${carlos:forHtmlAttribute(correctionPage.hin)}">
            </font></b></td>
        </tr>
        <tr bgcolor="#EEEEFF">
            <td><font size="2" face="Arial, Helvetica, sans-serif"><b>Sex:
                <carlos:encode value="${correctionPage.demoSex}"/>
                <input type="hidden" name="demo_sex" value="${carlos:forHtmlAttribute(correctionPage.demoSex)}">
                <input type="hidden" name="hc_sex" value="${carlos:forHtmlAttribute(correctionPage.hcSex)}">
            </b></font></td>
            <td><font size="2"><b><font face="Arial, Helvetica, sans-serif">D.O.B. :
                <input type="hidden" name="xml_dob" value="${carlos:forHtmlAttribute(correctionPage.demoDob)}">
                <input type="text" style="font-size: 80%;" name="dob" value="${carlos:forHtmlAttribute(correctionPage.demoDob)}">
            </font></b></font></td>
        </tr>
        <tr>
            <td><b><font size="2" face="Arial, Helvetica, sans-serif">Address:
                <carlos:encode value="${correctionPage.demoAddress}"/>
                <input type="hidden" name="demo_address" value="${carlos:forHtmlAttribute(correctionPage.demoAddress)}">
            </font></b></td>
            <td><b><font size="2" face="Arial, Helvetica, sans-serif">City:
                <carlos:encode value="${correctionPage.demoCity}"/>
                <input type="hidden" name="demo_city" value="${carlos:forHtmlAttribute(correctionPage.demoCity)}">
            </font></b></td>
        </tr>
        <tr bgcolor="#EEEEFF">
            <td><b><font size="2" face="Arial, Helvetica, sans-serif">Province:
                <carlos:encode value="${correctionPage.demoProvince}"/>
                <input type="hidden" name="demo_province" value="${carlos:forHtmlAttribute(correctionPage.demoProvince)}">
            </font></b></td>
            <td><b><font size="2" face="Arial, Helvetica, sans-serif">Postal Code:
                <carlos:encode value="${correctionPage.demoPostal}"/>
                <input type="hidden" name="demo_postal" value="${carlos:forHtmlAttribute(correctionPage.demoPostal)}">
            </font></b></td>
        </tr>
        <tr bgcolor="#FFFFFF">
            <td><font size="2" face="Arial, Helvetica, sans-serif"><strong>Referral Doctor:
                <carlos:encode value="${correctionPage.referralDoctor}"/>
                <input type="hidden" name="rd" value="${carlos:forHtmlAttribute(correctionPage.referralDoctor)}">
            </strong></font></td>
            <td><font size="2" face="Arial, Helvetica, sans-serif"><strong>Referral Doctor #:
                <carlos:encode value="${correctionPage.referralDoctorOhip}"/>
                <input type="hidden" name="rdohip" value="${carlos:forHtmlAttribute(correctionPage.referralDoctorOhip)}">
            </strong></font></td>
        </tr>
    </table>
    <table width="600" border="0">
        <tr bgcolor="#CCCCFF">
            <td width="320"><font face="Arial, Helvetica, sans-serif"><strong>Additional Information</strong></font></td>
            <td width="270"><font face="Arial, Helvetica, sans-serif"><strong>Specialty</strong></font>
                <select name="specialty" style="font-size: 80%;">
                    <option value="none">None</option>
                    <option value="flu" ${correctionPage.specialty eq 'flu' ? 'selected="selected"' : ''}>FLU</option>
                </select>
            </td>
        </tr>
        <tr>
            <td width="320"><strong><font size="2" face="Arial, Helvetica, sans-serif">HC-Type:
                <select name="hc_type" style="font-size: 80%;">
                    <option value="ON" ${correctionPage.hcType eq 'ON' ? 'selected="selected"' : ''}>ON-Ontario</option>
                    <option value="AB" ${correctionPage.hcType eq 'AB' ? 'selected="selected"' : ''}>AB-Alberta</option>
                    <option value="BC" ${correctionPage.hcType eq 'BC' ? 'selected="selected"' : ''}>BC-British Columbia</option>
                    <option value="MB" ${correctionPage.hcType eq 'MB' ? 'selected="selected"' : ''}>MB-Manitoba</option>
                    <option value="NF" ${correctionPage.hcType eq 'NF' ? 'selected="selected"' : ''}>NF-Newfoundland</option>
                    <option value="NB" ${correctionPage.hcType eq 'NB' ? 'selected="selected"' : ''}>NB-New Brunswick</option>
                    <option value="YT" ${correctionPage.hcType eq 'YT' ? 'selected="selected"' : ''}>YT-Yukon</option>
                    <option value="NS" ${correctionPage.hcType eq 'NS' ? 'selected="selected"' : ''}>NS-Nova Scotia</option>
                    <option value="PE" ${correctionPage.hcType eq 'PE' ? 'selected="selected"' : ''}>PE-Prince Edward Island</option>
                    <option value="SK" ${correctionPage.hcType eq 'SK' ? 'selected="selected"' : ''}>SK-Saskatchewan</option>
                </select>
            </font></strong></td>
            <td width="270"><strong><font size="2" face="Arial, Helvetica, sans-serif">Manual Review:
                <input type="checkbox" name="m_review" value="checkbox"<c:if test="${correctionPage.manualReview eq 'checked'}"> checked="checked"</c:if>>
            </font></strong></td>
        </tr>
        <tr bgcolor="#EEEEFF">
            <td><strong><font size="2" face="Arial, Helvetica, sans-serif">Referral Doctor:
                <input type="checkbox" name="referral" value="checkbox"<c:if test="${correctionPage.referralStatus eq 'checked'}"> checked="checked"</c:if>>
            </font></strong></td>
            <td><strong><font size="2" face="Arial, Helvetica, sans-serif">Roster Status:
                <input type="hidden" name="roster" value="${carlos:forHtmlAttribute(correctionPage.rosterStatus)}">
                <carlos:encode value="${correctionPage.rosterStatus}"/>
            </font></strong></td>
        </tr>
    </table>
    <table width="600" border="0">
        <tr bgcolor="#CCCCFF">
            <td colspan="2"><font size="2" face="Arial, Helvetica, sans-serif"><b><font size="3">Billing Information</font></b></font></td>
        </tr>
        <tr>
            <td width="54%"><b><font face="Arial, Helvetica, sans-serif" size="2">Billing Type:
                <input type="hidden" name="xml_status" value="${carlos:forHtmlAttribute(correctionPage.billType)}">
                <select style="font-size: 80%;" name="status">
                    <option value="">--- Select Bill Type ---</option>
                    <option value="H" ${correctionPage.billType eq 'H' ? 'selected="selected"' : ''}>H | Capitated</option>
                    <option value="O" ${correctionPage.billType eq 'O' ? 'selected="selected"' : ''}>O | Bill OHIP</option>
                    <option value="P" ${correctionPage.billType eq 'P' ? 'selected="selected"' : ''}>P | Bill Patient</option>
                    <option value="N" ${correctionPage.billType eq 'N' ? 'selected="selected"' : ''}>N | Do Not Bill</option>
                    <option value="W" ${correctionPage.billType eq 'W' ? 'selected="selected"' : ''}>W | Bill Worker's Compensation Board</option>
                    <option value="B" ${correctionPage.billType eq 'B' ? 'selected="selected"' : ''}>B | Submitted OHIP</option>
                    <option value="S" ${correctionPage.billType eq 'S' ? 'selected="selected"' : ''}>S | Settled/Paid by OHIP</option>
                    <option value="X" ${correctionPage.billType eq 'X' ? 'selected="selected"' : ''}>X | Bad Debt</option>
                    <option value="D" ${correctionPage.billType eq 'D' ? 'selected="selected"' : ''}>D | Deleted Bill</option>
                </select>
            </font></b></td>
            <td width="46%"><b><font face="Arial, Helvetica, sans-serif" size="2">
                <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/ViewBillingCalendarPopup?year=${carlos:forUriComponent(correctionPage.curYear)}&amp;month=${carlos:forUriComponent(correctionPage.curMonth)}&amp;type=service"
                   data-on-click="open-window" data-window="billingcalendar" data-window-size="380x300">Billing Date: </a>
                <input type="text" style="font-size: 80%;" name="xml_appointment_date" value="${carlos:forHtmlAttribute(correctionPage.billDate)}">
            </font></b></td>
        </tr>
        <tr bgcolor="#EEEEFF">
            <td width="54%"><b><font face="Arial, Helvetica, sans-serif" size="2">Visit:
                <input type="hidden" name="xml_clinic_ref_code" value="${carlos:forHtmlAttribute(correctionPage.location)}">
                <select style="font-size: 80%;" name="clinic_ref_code">
                    <option value="">--- Select Visit Location ---</option>
                    <c:forEach var="clinicLocation" items="${correctionPage.clinicLocations}">
                        <option value="${carlos:forHtmlAttribute(clinicLocation.locationNo)}" ${clinicLocation.locationNo eq correctionPage.location ? 'selected="selected"' : ''}>
                            <carlos:encode value="${clinicLocation.locationNo}"/> | <carlos:encode value="${clinicLocation.locationName}"/>
                        </option>
                    </c:forEach>
                </select>
            </font></b></td>
            <td width="46%"><b><font face="Arial, Helvetica, sans-serif" size="2">Billing Physician#:
                <select style="font-size: 80%;" name="provider_no">
                    <option value="">--- Select Provider ---</option>
                    <c:forEach var="prov" items="${correctionPage.providers}">
                        <option value="${carlos:forHtmlAttribute(prov.providerNo)}" ${prov.providerNo eq correctionPage.provider ? 'selected="selected"' : ''}>
                            <carlos:encode value="${prov.providerNo}"/> | <carlos:encode value="${prov.lastName}"/>, <carlos:encode value="${prov.firstName}"/>
                        </option>
                    </c:forEach>
                </select>
                <input type="hidden" name="xml_provider_no" value="${carlos:forHtmlAttribute(correctionPage.provider)}">
            </font></b></td>
        </tr>
        <tr>
            <td width="54%"><b><font face="Arial, Helvetica, sans-serif" size="2">Visit Type:
                <input type="hidden" name="xml_visittype" value="${carlos:forHtmlAttribute(correctionPage.visitType)}">
                <select style="font-size: 80%;" name="visittype">
                    <option value="">--- Select Visit Type ---</option>
                    <option value="00" ${correctionPage.visitType eq '00' ? 'selected="selected"' : ''}>00 | Clinic Visit</option>
                    <option value="01" ${correctionPage.visitType eq '01' ? 'selected="selected"' : ''}>01 | Outpatient Visit</option>
                    <option value="02" ${correctionPage.visitType eq '02' ? 'selected="selected"' : ''}>02 | Hospital Visit</option>
                    <option value="03" ${correctionPage.visitType eq '03' ? 'selected="selected"' : ''}>03 | ER</option>
                    <option value="04" ${correctionPage.visitType eq '04' ? 'selected="selected"' : ''}>04 | Nursing Home</option>
                    <option value="05" ${correctionPage.visitType eq '05' ? 'selected="selected"' : ''}>05 | Home Visit</option>
                </select>
            </font></b></td>
            <td width="46%"><b><font face="Arial, Helvetica, sans-serif" size="2">
                <input type="hidden" name="xml_visitdate" value="${carlos:forHtmlAttribute(correctionPage.visitDate)}">
                <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/ViewBillingCalendarPopup?year=${carlos:forUriComponent(correctionPage.curYear)}&amp;month=${carlos:forUriComponent(correctionPage.curMonth)}&amp;type=admission"
                   data-on-click="open-window" data-window="billingcalendar" data-window-size="380x300">Admission Date:</a>
                <input type="text" style="font-size: 80%;" name="xml_vdate" value="${carlos:forHtmlAttribute(correctionPage.visitDate)}">
            </font></b></td>
        </tr>
    </table>

    <table width="600">
        <tr bgcolor="#CCCCFF">
            <td width="25%"><b><font face="Arial, Helvetica, sans-serif" size="2">Service Code</font></b></td>
            <td width="50%"><b><font face="Arial, Helvetica, sans-serif" size="2">Description</font></b></td>
            <td width="12%"><b><font face="Arial, Helvetica, sans-serif" size="2">Unit</font></b></td>
            <td width="13%">
                <div align="right"><b><font face="Arial, Helvetica, sans-serif" size="2">$ Fee</font></b></div>
            </td>
        </tr>
        <c:forEach var="line" items="${correctionPage.existingLines}">
            <tr>
                <td width="25%"><font face="Arial, Helvetica, sans-serif" size="2">
                    <input type="hidden" name="xml_service_code${carlos:forHtmlAttribute(line.rowNumber)}" value="${carlos:forHtmlAttribute(line.serviceCode)}">
                    <input type="text" style="font-size: 80%;" name="servicecode${carlos:forHtmlAttribute(line.rowIndex)}" value="${carlos:forHtmlAttribute(line.serviceCode)}">
                </font></td>
                <td width="50%"><font face="Arial, Helvetica, sans-serif" size="1"><carlos:encode value="${line.serviceDesc}"/></font></td>
                <td width="12%"><font face="Arial, Helvetica, sans-serif" size="2">
                    <input type="hidden" name="xml_billing_unit${carlos:forHtmlAttribute(line.rowNumber)}" value="${carlos:forHtmlAttribute(line.billingUnit)}">
                    <input type="text" style="font-size: 80%;" name="billingunit${carlos:forHtmlAttribute(line.rowIndex)}" value="${carlos:forHtmlAttribute(line.billingUnit)}" size="5" maxlength="5">
                </font></td>
                <td width="13%">
                    <div align="right"><font face="Arial, Helvetica, sans-serif" size="2">
                        <input type="hidden" name="xml_billing_amount${carlos:forHtmlAttribute(line.rowNumber)}" value="${carlos:forHtmlAttribute(line.formattedAmount)}">
                        <input type="text" style="font-size: 80%;" size="8" maxlength="8"
                               name="billingamount${carlos:forHtmlAttribute(line.rowIndex)}"
                               value="${carlos:forHtmlAttribute(line.formattedAmount)}"
                               data-on-change="billing.bc.correction.validateNum">
                    </font></div>
                </td>
            </tr>
        </c:forEach>
        <c:forEach var="idx" items="${correctionPage.blankLineIndices}">
            <tr>
                <td width="25%"><font face="Arial, Helvetica, sans-serif" size="2">
                    <input type="text" style="font-size: 80%;" name="servicecode${carlos:forHtmlAttribute(idx)}" value="">
                </font></td>
                <td width="50%"><font face="Arial, Helvetica, sans-serif" size="2">&nbsp;</font></td>
                <td width="12%"><font face="Arial, Helvetica, sans-serif" size="2">
                    <input type="text" style="font-size: 80%;" name="billingunit${carlos:forHtmlAttribute(idx)}" value="" size="5" maxlength="5">
                </font></td>
                <td width="13%">
                    <div align="right"><font face="Arial, Helvetica, sans-serif" size="2">
                        <input type="text" style="font-size: 80%;" name="billingamount${carlos:forHtmlAttribute(idx)}" value="" size="8" maxlength="8"
                               data-on-change="billing.bc.correction.validateNum">
                    </font></div>
                </td>
            </tr>
        </c:forEach>
        <tr bgcolor="#CCCCFF">
            <td colspan="4"><font face="Arial, Helvetica, sans-serif" size="2"><b>Diagnostic Code</b></font></td>
        </tr>
        <tr>
            <td colspan="4"><font face="Arial, Helvetica, sans-serif" size="2">
                <input type="hidden" name="xml_diagnostic_code" value="${carlos:forHtmlAttribute(correctionPage.diagCode)}">
                <input type="text" style="font-size: 80%;" name="xml_diagnostic_detail" value="${carlos:forHtmlAttribute(correctionPage.diagCode)}" size="50">
                <input type="hidden" name="xml_dig_search1">
                <a href="#" data-on-click="billing.bc.correction.dxSearch"
                   data-search-url="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/ViewBillingDigSearch">DX Search</a>
            </font></td>
        </tr>
        <tr>
            <td colspan="4"><font face="Arial, Helvetica, sans-serif" size="2">
                <input type="submit" name="submit" value="Submit">
            </font></td>
        </tr>
    </table>
</form>
</body>
</html>
