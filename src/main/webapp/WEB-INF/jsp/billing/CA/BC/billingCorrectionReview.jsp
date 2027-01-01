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
    <title>CARLOS Billing Correction Review</title>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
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
<table width="600" border="0">
    <tr>
        <td width="293"><b><font face="Arial, Helvetica, sans-serif"><u>Correction Review</u></font></b></td>
        <td width="297"><font size="2" face="Arial, Helvetica, sans-serif"><b>Last update: <carlos:encode value="${reviewPage.updateDate}"/></b></font></td>
    </tr>
</table>
<br>
<table width="600" border="0">
    <tr bgcolor="#CCCCFF">
        <td colspan="2" height="21"><font size="2" face="Arial, Helvetica, sans-serif"><b><font size="3">Patient Information</font></b></font></td>
    </tr>
    <tr>
        <td width="54%"><b><font face="Arial, Helvetica, sans-serif" size="2">Patient Name: <carlos:encode value="${reviewPage.demoName}"/></font></b></td>
        <td width="46%"><b><font face="Arial, Helvetica, sans-serif" size="2">Health# : <carlos:encode value="${reviewPage.hin}"/></font></b></td>
    </tr>
    <tr bgcolor="#EEEEFF">
        <td><font size="2" face="Arial, Helvetica, sans-serif"><b>Sex: <carlos:encode value="${reviewPage.sex}"/></b></font></td>
        <td><font size="2"><b><font face="Arial, Helvetica, sans-serif">D.O.B. : <carlos:encode value="${reviewPage.dob}"/></font></b></font></td>
    </tr>
    <tr>
        <td><b><font size="2" face="Arial, Helvetica, sans-serif">Address: <carlos:encode value="${reviewPage.address}"/></font></b></td>
        <td><b><font size="2" face="Arial, Helvetica, sans-serif">City: <carlos:encode value="${reviewPage.city}"/></font></b></td>
    </tr>
    <tr bgcolor="#EEEEFF">
        <td><b><font size="2" face="Arial, Helvetica, sans-serif">Province: <carlos:encode value="${reviewPage.province}"/></font></b></td>
        <td><b><font size="2" face="Arial, Helvetica, sans-serif">Postal Code: <carlos:encode value="${reviewPage.postal}"/></font></b></td>
    </tr>
    <tr>
        <td><b><font size="2" face="Arial, Helvetica, sans-serif">Referral: <carlos:encode value="${reviewPage.referralDoctor}"/></font></b></td>
        <td><b><font size="2" face="Arial, Helvetica, sans-serif">Referral #: <carlos:encode value="${reviewPage.referralDoctorOhip}"/></font></b></td>
    </tr>
</table>
<table width="600" border="0">
    <tr bgcolor="#CCCCFF">
        <td colspan="2"><font face="Arial, Helvetica, sans-serif"><strong>Additional Information</strong></font></td>
    </tr>
    <tr>
        <td width="320"><strong><font size="2" face="Arial, Helvetica, sans-serif">HC-Type: <carlos:encode value="${reviewPage.hcType}"/></font></strong></td>
        <td width="270"><strong><font size="2" face="Arial, Helvetica, sans-serif">Manual Review: <carlos:encode value="${reviewPage.manualReviewDisplay}"/></font></strong></td>
    </tr>
    <tr bgcolor="#EEEEFF">
        <td><strong><font size="2" face="Arial, Helvetica, sans-serif">Referral Doctor: <carlos:encode value="${reviewPage.referralDisplay}"/></font></strong></td>
        <td><strong><font size="2" face="Arial, Helvetica, sans-serif">Roster Status: <carlos:encode value="${reviewPage.rosterStatus}"/></font></strong></td>
    </tr>
</table>
<table width="600" border="0">
    <tr bgcolor="#CCCCFF">
        <td colspan="2"><font size="2" face="Arial, Helvetica, sans-serif"><b><font size="3">Billing Information</font></b></font></td>
    </tr>
    <tr>
        <td width="54%"><b><font face="Arial, Helvetica, sans-serif" size="2">Billing Type: <carlos:encode value="${reviewPage.status}"/></font></b></td>
        <td width="46%"><b><font face="Arial, Helvetica, sans-serif" size="2">Billing Date: <carlos:encode value="${reviewPage.billingDate}"/></font></b></td>
    </tr>
    <tr bgcolor="#EEEEFF">
        <td width="54%"><b><font face="Arial, Helvetica, sans-serif" size="2">Visit Location: <carlos:encode value="${reviewPage.clinicRefCode}"/></font></b></td>
        <td width="46%"><b><font face="Arial, Helvetica, sans-serif" size="2">Billing Physician#: <carlos:encode value="${reviewPage.providerNo}"/></font></b></td>
    </tr>
    <tr>
        <td width="54%"><b><font face="Arial, Helvetica, sans-serif" size="2">Visit Type: <carlos:encode value="${reviewPage.visitType}"/></font></b></td>
        <td width="46%"><b><font face="Arial, Helvetica, sans-serif" size="2">Visit Date: <carlos:encode value="${reviewPage.visitDate}"/></font></b></td>
    </tr>
</table>
<table width="600" border="0">
    <tr bgcolor="#CCCCFF">
        <td width="25%"><b><font face="Arial, Helvetica, sans-serif" size="2">Service Code</font></b></td>
        <td width="50%"><b><font face="Arial, Helvetica, sans-serif" size="2">Description</font></b></td>
        <td width="12%"><b><font face="Arial, Helvetica, sans-serif" size="2">Quantity</font></b></td>
        <td width="13%">
            <div align="right"><b><font face="Arial, Helvetica, sans-serif" size="2">$ Fee</font></b></div>
        </td>
    </tr>
    <c:forEach var="line" items="${reviewPage.lines}">
        <tr>
            <td width="25%"><font face="Arial, Helvetica, sans-serif" size="2"><carlos:encode value="${line.serviceCode}"/></font></td>
            <td width="50%"><font face="Arial, Helvetica, sans-serif" size="2"><carlos:encode value="${line.desc}"/></font></td>
            <td width="12%"><font face="Arial, Helvetica, sans-serif" size="2"><carlos:encode value="${line.quantity}"/></font></td>
            <td width="13%">
                <div align="right"><font face="Arial, Helvetica, sans-serif" size="2"><carlos:encode value="${line.formattedFee}"/></font></div>
            </td>
        </tr>
    </c:forEach>
    <tr bgcolor="#CCCCFF">
        <td colspan="4"><font face="Arial, Helvetica, sans-serif" size="2"><b>Diagnostic Code</b></font></td>
    </tr>
    <tr>
        <td colspan="4"><font face="Arial, Helvetica, sans-serif" size="2"><carlos:encode value="${reviewPage.diagCode}"/></font></td>
    </tr>
    <tr>
        <td width="25%">&nbsp;</td>
        <td width="50%">&nbsp;</td>
        <td width="12%">
            <div align="right"><font face="Arial, Helvetica, sans-serif" size="2">Total: </font></div>
        </td>
        <td width="13%">
            <div align="right"><font face="Arial, Helvetica, sans-serif" size="2"><carlos:encode value="${reviewPage.formattedTotal}"/></font></div>
        </td>
    </tr>
</table>
<form action="${pageContext.request.contextPath}/billing/CA/BC/BillingCorrectionSubmit" method="post">
    <%-- Which staged correction this page applies, and its once-only token (FormSubmissionGuard.PARAMETER). --%>
    <input type="hidden" name="correctionKey" value="${carlos:forHtmlAttribute(correctionKey)}"/>
    <input type="hidden" name="carlosFormSubmission" value="${carlos:forHtmlAttribute(formSubmissionToken)}"/>
    <input type="submit" name="submit" value="Submit">
    <input type="button" name="cancel" value="Cancel" data-on-click="go-back">
</form>
</body>
</html>
