<%--


    Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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

    This software was written for
    Centre for Research on Inner City Health, St. Michael's Hospital,
    Toronto, Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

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
        <title><fmt:message key="form.dischargeSummaryPrint.title"/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
        <style type="text/css" media="print">
            .header {
                display: none;
            }

            .header INPUT {
                display: none;
            }

            .header A {
                display: none;
            }
        </style>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
    </head>
    <body>
    <table width="100%" class="header">
        <tr>
            <td align="left">
                <input type="button" value="<fmt:message key='global.btnExit'/>" data-on-click="close-window"/>
                <input type="button" value="<fmt:message key='global.btnPrint'/>" data-on-click="print-page"/>
            </td>
        </tr>
    </table>

    <table border="0" cellspacing="0" cellpadding="0" width="100%">
        <tr>
            <td align="center"><b>${carlos:forHtmlContent(page.clinicName)}</b></td>
        </tr>
        <c:if test="${not empty page.clinicPhone}">
        <tr>
            <td align="center"><b>(ph) ${carlos:forHtmlContent(page.clinicPhone)}</b></td>
        </tr>
        </c:if>
        <c:if test="${not empty page.clinicFax}">
        <tr>
            <td align="center"><b>(fax) ${carlos:forHtmlContent(page.clinicFax)}</b></td>
        </tr>
        </c:if>
        <tr>
            <td>&nbsp;</td>
        </tr>
        <tr>
            <td align="center"><b><fmt:message key="form.dischargeSummaryPrint.heading"/></b></td>
        </tr>
        <tr>
            <td>&nbsp;</td>
        </tr>
    </table>

    <table width="100%" border="0" cellspacing="0" cellpadding="0">
        <tr>
            <td align="left"><b><fmt:message key="form.dischargeSummaryPrint.clientName"/>:</b> <carlos:encode value="${page.values.clientName}"/></td>
            <td align="left"><b><fmt:message key="form.dischargeSummaryPrint.dob"/> <small>(yyyy/mm/dd)</small>: </b> <carlos:encode value="${page.values.birthDate}"/></td>
            <td align="left"><b><fmt:message key="form.dischargeSummaryPrint.ohip"/>: </b> <carlos:encode value="${page.values.ohip}"/></td>
        </tr>
        <tr>
            <td align="left"><b><fmt:message key="form.dischargeSummaryPrint.admitDate"/>:</b> <carlos:encode value="${page.values.admitDate}"/></td>
            <td align="left"><b><fmt:message key="form.dischargeSummaryPrint.dischargeDate"/> <small>(yyyy/mm/dd):</small></b> <carlos:encode value="${page.values.dischargeDate}"/></td>
            <td align="left"><b><fmt:message key="form.dischargeSummaryPrint.allergies"/>: </b> <carlos:encode value="${page.values.allergies}"/></td>
        </tr>
    </table>
    <br/>
    <table width="100%" border="0" cellspacing="0" cellpadding="0">
        <tr>
            <th align="left"><fmt:message key="form.dischargeSummaryPrint.admittingDiagnosis"/>:</th>
        </tr>
        <tr>
            <td><carlos:encode value="${page.values.admissionNotes}"/></td>
        </tr>
        <tr>
            <td>&nbsp;</td>
        </tr>
        <tr>
            <th align="left"><fmt:message key="form.dischargeSummaryPrint.problemList"/>:</th>
        </tr>
        <tr>
            <td><carlos:encode value="${page.values.currentIssues}"/></td>
        </tr>
        <tr>
            <td>&nbsp;</td>
        </tr>
        <tr>
            <th align="left"><fmt:message key="form.dischargeSummaryPrint.briefSummary"/>:</th>
        </tr>
        <tr>
            <td><carlos:encode value="${page.values.briefSummary}"/></td>
        </tr>
        <tr>
            <td>&nbsp;</td>
        </tr>
        <tr>
            <th align="left"><fmt:message key="form.dischargeSummaryPrint.dischargePlan"/>:</th>
        </tr>
        <tr>
            <td><carlos:encode value="${page.values.dischargePlan}"/></td>
        </tr>
        <tr>
            <td>&nbsp;</td>
        </tr>
    </table>

    <table width="100%" border="0" cellspacing="0" cellpadding="0">
        <tr>
            <th align="left"><fmt:message key="form.dischargeSummaryPrint.followUpAppointments"/>:</th>
        </tr>
    </table>
    <table width="100%" border="1" cellspacing="0" cellpadding="0">
        <tr>
            <th><fmt:message key="form.dischargeSummaryPrint.agencyProvider"/></th>
            <th><fmt:message key="form.dischargeSummaryPrint.phoneNo"/></th>
            <th><fmt:message key="form.dischargeSummaryPrint.dateTime"/></th>
            <th><fmt:message key="form.dischargeSummaryPrint.location"/></th>
        </tr>
        <tr>
            <td><carlos:encode value="${page.values.doctor1}"/>&nbsp;</td>
            <td><carlos:encode value="${page.values.phoneNumber1}"/>&nbsp;</td>
            <td><carlos:encode value="${page.values.date1}"/>&nbsp;</td>
            <td><carlos:encode value="${page.values.location1}"/>&nbsp;</td>
        </tr>
        <tr>
            <td><carlos:encode value="${page.values.doctor2}"/>&nbsp;</td>
            <td><carlos:encode value="${page.values.phoneNumber2}"/>&nbsp;</td>
            <td><carlos:encode value="${page.values.date2}"/>&nbsp;</td>
            <td><carlos:encode value="${page.values.location2}"/>&nbsp;</td>
        </tr>
        <tr>
            <td><carlos:encode value="${page.values.doctor3}"/>&nbsp;</td>
            <td><carlos:encode value="${page.values.phoneNumber3}"/>&nbsp;</td>
            <td><carlos:encode value="${page.values.date3}"/>&nbsp;</td>
            <td><carlos:encode value="${page.values.location3}"/>&nbsp;</td>
        </tr>
        <tr>
            <td><carlos:encode value="${page.values.doctor4}"/>&nbsp;</td>
            <td><carlos:encode value="${page.values.phoneNumber4}"/>&nbsp;</td>
            <td><carlos:encode value="${page.values.date4}"/>&nbsp;</td>
            <td><carlos:encode value="${page.values.location4}"/>&nbsp;</td>
        </tr>
    </table>
    <br/>
    <table width="100%" border="1" cellspacing="0" cellpadding="0">
        <tr>
            <td>
                <table width="100%" border="0" cellspacing="0" cellpadding="0">
                    <tr>
                        <th><fmt:message key="form.dischargeSummaryPrint.currentMedications"/>:</th>
                    </tr>
                    <tr>
                        <td><fmt:message key="form.dischargeSummaryPrint.seeAttachedSummary"/></td>
                    </tr>
                </table>
            </td>
            <td>
                <table width="100%" border="0" cellspacing="0" cellpadding="0">
                    <tr>
                        <th align="left"><fmt:message key="form.dischargeSummaryPrint.prescriptionProvided"/>:</th>
                        <td align="left"><input type="radio" name="prescriptionProvided" value="1"${page.matchesValue('prescriptionProvided', '1') ? ' checked="checked"' : ''}/><fmt:message key="global.yes"/></td>
                        <td align="left"><input type="radio" name="prescriptionProvided" value="0"${page.matchesValue('prescriptionProvided', '0') ? ' checked="checked"' : ''}/><fmt:message key="global.no"/></td>
                    </tr>
                    <tr>
                        <th align="left"><fmt:message key="form.dischargeSummaryPrint.changesInMedications"/>:</th>
                        <td align="left"><input type="radio" name="medicationProvided" value="1"${page.matchesValue('medicationProvided', '1') ? ' checked="checked"' : ''}/><fmt:message key="global.yes"/></td>
                        <td align="left"><input type="radio" name="medicationProvided" value="0"${page.matchesValue('medicationProvided', '0') ? ' checked="checked"' : ''}/><fmt:message key="global.no"/></td>
                    </tr>
                    <tr>
                        <td colspan="3"><carlos:encode value="${page.values.changeMedications}"/></td>
                    </tr>
                </table>
            </td>
        </tr>
    </table>
    <br/>
    <table>
        <tr>
            <th align="left"><fmt:message key="form.dischargeSummaryPrint.referrals"/>:</th>
        </tr>
    </table>
    <table width="100%" border="1" cellspacing="0" cellpadding="0">
        <tr>
            <th><fmt:message key="form.dischargeSummaryPrint.program"/></th>
            <th><fmt:message key="form.dischargeSummaryPrint.referralMade"/></th>
            <th><fmt:message key="form.dischargeSummaryPrint.outcome"/></th>
        </tr>
        <tr>
            <td><carlos:encode value="${page.values.referralProgram1}"/>&nbsp;</td>
            <td><carlos:encode value="${page.values.referralMade1}"/>&nbsp;</td>
            <td><carlos:encode value="${page.values.referralOutcome1}"/>&nbsp;</td>
        </tr>
        <tr>
            <td><carlos:encode value="${page.values.referralProgram2}"/>&nbsp;</td>
            <td><carlos:encode value="${page.values.referralMade2}"/>&nbsp;</td>
            <td><carlos:encode value="${page.values.referralOutcome2}"/>&nbsp;</td>
        </tr>
        <tr>
            <td><carlos:encode value="${page.values.referralProgram3}"/>&nbsp;</td>
            <td><carlos:encode value="${page.values.referralMade3}"/>&nbsp;</td>
            <td><carlos:encode value="${page.values.referralOutcome3}"/>&nbsp;</td>
        </tr>
        <tr>
            <td><carlos:encode value="${page.values.referralProgram4}"/>&nbsp;</td>
            <td><carlos:encode value="${page.values.referralMade4}"/>&nbsp;</td>
            <td><carlos:encode value="${page.values.referralOutcome4}"/>&nbsp;</td>
        </tr>
        <tr>
            <td><carlos:encode value="${page.values.referralProgram5}"/>&nbsp;</td>
            <td><carlos:encode value="${page.values.referralMade5}"/>&nbsp;</td>
            <td><carlos:encode value="${page.values.referralOutcome5}"/>&nbsp;</td>
        </tr>
    </table>
    <br/>
    <table width="100%" border="0" cellspacing="0" cellpadding="0">
        <tr>
            <th align="left"><fmt:message key="form.dischargeSummaryPrint.notes"/>:</th>
        </tr>
        <tr>
            <td><carlos:encode value="${page.values.notes}"/></td>
        </tr>
    </table>
    <br/>
    <table>
        <tr>
            <th align="left"><fmt:message key="form.dischargeSummaryPrint.infirmaryProvider"/>:</th>
            <td><carlos:encode value="${page.values.providerName}"/>&nbsp;</td>
        </tr>
        <tr>
            <th align="left"><fmt:message key="form.dischargeSummaryPrint.providerSignature"/>:</th>
            <td><carlos:encode value="${page.values.signature}"/>&nbsp;</td>
        </tr>
        <tr>
            <th align="left"><fmt:message key="form.dischargeSummaryPrint.date"/> (yyyy/mm/dd):</th>
            <td><carlos:encode value="${page.values.signatureDate}"/>&nbsp;</td>
        </tr>
    </table>
    <br/>
    </body>
</html>
