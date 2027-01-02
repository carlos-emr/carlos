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
    <title><fmt:message key="billing.bc.title"/></title>
    <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
    <carlos:stylesheet href="/share/css/extractedFromPages.css" media="all"/>
    <carlos:stylesheet href="/billing/billing.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/BC/billingView.js" defer="defer"/>
</head>
<body bgcolor="#FFFFFF" text="#000000" rightmargin="0" leftmargin="0" topmargin="10" marginwidth="0" marginheight="0">
<table width="100%" border="0" cellspacing="0" cellpadding="0">
    <tr bgcolor="#000000">
        <td height="40" width="10%"></td>
        <td width="90%" align="left">
            <p><font face="Verdana, Arial, Helvetica, sans-serif" color="#FFFFFF"><b><font
                    face="Arial, Helvetica, sans-serif" size="4"><fmt:message key="billing.bc.title"/></font></b></font></p>
        </td>
    </tr>
</table>

<table width="100%" border="0" cellspacing="0" cellpadding="0">
    <tr>
        <td valign="top" height="221">
            <table width="107%" border="0" cellspacing="2" cellpadding="2">
                <tr bgcolor="#EAEAFF">
                    <td colspan="6">Patient Information</td>
                </tr>
                <tr>
                    <td width="12%" height="16">Patient Name:</td>
                    <td width="12%"><carlos:encode value="${billView.patient.lastName}"/>, <carlos:encode value="${billView.patient.firstName}"/>&nbsp;</td>
                    <td width="16%">Patient PHN:</td>
                    <td width="17%"><carlos:encode value="${billView.healthNumber}"/></td>
                    <td width="19%">Health Card Type:</td>
                    <td width="24%"><carlos:encode value="${billView.patient.hcType}"/></td>
                </tr>
                <tr>
                    <td height="16">Patient DoB:</td>
                    <td><carlos:encode value="${billView.patient.formattedDob}"/></td>
                    <td>Patient Age:</td>
                    <td><carlos:encode value="${billView.patient.age}"/></td>
                    <td>Patient Sex:</td>
                    <td><carlos:encode value="${billView.patient.sex}"/></td>
                </tr>
                <tr>
                    <td height="16">Patient Address:</td>
                    <td><carlos:encode value="${billView.patient.address}"/></td>
                    <td>City:</td>
                    <td><carlos:encode value="${billView.patient.city}"/></td>
                    <td>Postal:</td>
                    <td><carlos:encode value="${billView.patient.postal}"/></td>
                </tr>
                <tr>
                    <td height="16">&nbsp;</td>
                    <td>&nbsp;</td>
                    <td>&nbsp;</td>
                    <td>&nbsp;</td>
                    <td>&nbsp;</td>
                    <td>&nbsp;</td>
                </tr>
            </table>

            <table width="107%" border="0" cellspacing="2" cellpadding="2">
                <tr bgcolor="#EAEAFF">
                    <td colspan="6">Billing Information</td>
                </tr>
                <tr>
                    <td width="12%" height="16">Billing Type:</td>
                    <td width="12%"><carlos:encode value="${billView.invoice.billingtype}"/></td>
                    <td width="16%">Visit Type:</td>
                    <td width="17%"><carlos:encode value="${billView.claim.serviceLocation}"/></td>
                    <td width="19%">Visit Location:</td>
                    <td width="24%"><carlos:encode value="${billView.claim.clarificationCode}"/></td>
                </tr>
                <tr>
                    <td height="16">Service Date:</td>
                    <td><carlos:encode value="${billView.serviceDate()}"/></td>
                    <td>StartTime: <carlos:encode value="${billView.claim.serviceStartTime}"/></td>
                    <td>EndTime: <carlos:encode value="${billView.claim.serviceEndTime}"/></td>
                    <td>Admission Date:</td>
                    <td><carlos:encode value="${billView.admissionDate()}"/></td>
                </tr>
                <tr>
                    <td height="16">Billing Provider:</td>
                    <td><carlos:encode value="${billView.names.billingProvider}"/></td>
                    <td>Appointment Provider:</td>
                    <td><carlos:encode value="${billView.names.practitioner}"/></td>
                    <td>Creator:</td>
                    <td><carlos:encode value="${billView.names.creator}"/></td>
                </tr>
                <tr>
                    <td height="16">Referral Doctor1:</td>
                    <td><carlos:encode value="${billView.claim.referralNo1}"/></td>
                    <td>Referral Type1: <carlos:encode value="${billView.claim.referralFlag1}"/></td>
                    <td>Referral Doctor 2:</td>
                    <td><carlos:encode value="${billView.claim.referralNo2}"/></td>
                    <td>Referral Type2:<carlos:encode value="${billView.claim.referralFlag2}"/></td>
                </tr>
            </table>

            <table width="100%" border="0" cellspacing="0" cellpadding="0" height="137">
                <tr>
                    <td valign="top">
                        <table width="100%" border="0" cellspacing="1" cellpadding="1">
                            <tr bgcolor="#EAEAFF">
                                <td><fmt:message key="billing.service.code"/></td>
                                <td><fmt:message key="billing.service.desc"/></td>
                                <td><fmt:message key="billing.service.unit"/></td>
                                <td><fmt:message key="billing.service.fee"/></td>
                                <td><fmt:message key="billing.service.total"/></td>
                            </tr>
                            <c:forEach var="line" items="${billView.lines}">
                                <tr>
                                    <td><carlos:encode value="${line.serviceCode}"/></td>
                                    <td><carlos:encode value="${line.description}"/></td>
                                    <td><carlos:encode value="${line.units}"/></td>
                                    <td><carlos:encode value="${line.shownPrice()}"/></td>
                                    <td><carlos:encode value="${line.shownAmount()}"/></td>
                                </tr>
                            </c:forEach>
                            <tr>
                                <td>&nbsp;</td>
                                <td>&nbsp;</td>
                                <td>&nbsp;</td>
                                <td>&nbsp;</td>
                                <td><carlos:encode value="${billView.shownTotal()}"/></td>
                            </tr>
                            <tr>
                                <td>&nbsp;</td>
                                <td>&nbsp;</td>
                                <td>&nbsp;</td>
                                <td>&nbsp;</td>
                                <td>&nbsp;</td>
                            </tr>
                        </table>
                        <table width="100%" border="0" cellspacing="1" cellpadding="1">
                            <tr bgcolor="#EAEAFF">
                                <td width="10%" height="14"><fmt:message key="billing.diagnostic.code"/></td>
                                <td width="39%"><fmt:message key="billing.diagnostic.desc"/></td>
                                <td width="37%">&nbsp;</td>
                                <td width="14%">&nbsp;</td>
                            </tr>
                            <tr>
                                <td><carlos:encode value="${billView.names.diagnoses[0].code}"/></td>
                                <td><carlos:encode value="${billView.names.diagnoses[0].description}"/></td>
                                <td>&nbsp;</td>
                                <td>&nbsp;</td>
                            </tr>
                            <tr>
                                <td><carlos:encode value="${billView.names.diagnoses[1].code}"/></td>
                                <td><carlos:encode value="${billView.names.diagnoses[1].description}"/></td>
                                <td>&nbsp;</td>
                                <td>&nbsp;</td>
                            </tr>
                            <tr>
                                <td><carlos:encode value="${billView.names.diagnoses[2].code}"/></td>
                                <td><carlos:encode value="${billView.names.diagnoses[2].description}"/></td>
                                <td>&nbsp;</td>
                                <td>&nbsp;</td>
                            </tr>
                            <tr bgcolor="#EAEAFF">
                                <td height="14" colspan="4">Correspondence Note</td>
                            </tr>
                            <tr>
                                <td height="14" colspan="4"><carlos:encode value="${billView.noteToMsp}"/></td>
                            </tr>
                            <tr bgcolor="#EAEAFF">
                                <td height="14" colspan="4">Messages</td>
                            </tr>
                            <tr>
                                <td height="14" colspan="4"><carlos:encode value="${billView.note}"/></td>
                            </tr>
                        </table>
                        <table width="100%" border="0">
                            <tr>
                                <td>&nbsp;</td>
                                <td>&nbsp;</td>
                                <td>&nbsp;</td>
                                <td align="right">
                                    <%-- Context-relative, never built from the Host header: behind a port-forward the
                                         server-side scheme/host/port are not the browser's origin. --%>
                                    <input type="button" name="Submit3" value="Print Receipt"
                                           data-on-click="billing.bc.view.printReceipt"
                                           data-receipt-url="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/billingViewReceipt?billing_no=${carlos:forUriComponent(billView.numbers[0])}"/>
                                    <input type="button" name="Submit" value="Print Bill" data-on-click="print-page"/>
                                    <input type="button" name="Submit2" value="Cancel" data-on-click="close-window"/>
                                </td>
                            </tr>
                        </table>
                    </td>
                </tr>
            </table>
        </td>
    </tr>
</table>
<p>&nbsp;</p>
</body>
</html>
