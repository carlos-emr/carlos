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
        <title><fmt:message key="form.dischargeSummary.title"/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/form/arStyle.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/form/carlosDischargeSummaryForm.js" defer="defer"/>
    </head>
    <body>
    <form action="${pageContext.request.contextPath}/form/SaveForm" method="post"
          data-start="discharge.form"
          data-settings="${carlos:forJsonAttribute(page.settings)}">
        <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(page.values.getOrDefault('demographic_no', '0'))}"/>
        <input type="hidden" name="formCreated" value="${carlos:forHtmlAttribute(page.values.formCreated)}"/>
        <input type="hidden" name="form_class" value="DischargeSummary"/>
        <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(page.link)}"/>
        <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
        <input type="hidden" name="submit" value="exit"/>

        <table width="100%">
            <tr>
                <td align="left">
                    <c:if test="${not page.viewOnly}">
                        <input type="submit" value="<fmt:message key='global.save'/>" data-on-click="discharge.save"/>
                        <input type="submit" value="<fmt:message key='global.saveExit'/>" data-on-click="discharge.save-exit"/>
                    </c:if>
                    <input type="button" value="<fmt:message key='global.btnExit'/>" data-on-click="discharge.exit"/>
                    <c:if test="${page.formId > 0}">
                        <input type="submit" value="<fmt:message key='form.dischargeSummary.printPreview'/>" data-on-click="discharge.print-preview"/>
                    </c:if>
                </td>
            </tr>
        </table>

        <table border="0" cellspacing="0" cellpadding="0" width="100%">
            <tr bgcolor="#486ebd">
                <th align="center"><span style="font-family: Arial, Helvetica, sans-serif; color: #FFFFFF;">${carlos:forHtmlContent(page.clinicName)}</span></th>
            </tr>
            <c:if test="${not empty page.clinicPhone}">
            <tr bgcolor="#486ebd">
                <th align="center"><span style="font-family: Arial, Helvetica, sans-serif; color: #FFFFFF;">(ph) ${carlos:forHtmlContent(page.clinicPhone)}</span></th>
            </tr>
            </c:if>
            <c:if test="${not empty page.clinicFax}">
            <tr bgcolor="#486ebd">
                <th align="center"><span style="font-family: Arial, Helvetica, sans-serif; color: #FFFFFF;">(fax) ${carlos:forHtmlContent(page.clinicFax)}</span></th>
            </tr>
            </c:if>
            <tr>
                <td align="center" bgcolor="#CCCCCC"><b><span style="font-family: Verdana, Arial, Helvetica, sans-serif;">MULTI-DISCIPLINARY TEAM DISCHARGE SUMMARY</span></b></td>
            </tr>
        </table>

        <br/>
        <table width="100%" border="1" cellspacing="0" cellpadding="0">
            <tr>
                <td width="10%" align="left">Client Name:</td>
                <td width="25%"><input type="text" name="clientName" readonly="readonly" style="width: 100%" size="30" maxlength="30" value="${carlos:forHtmlAttribute(page.values.clientName)}"/></td>
                <td width="15%" align="right">DOB<small>(yyyy/mm/dd)</small>:</td>
                <td width="15%"><input type="text" name="birthDate" readonly="readonly" style="width: 100%" size="20" maxlength="12" value="${carlos:forHtmlAttribute(page.values.birthDate)}"/></td>
                <td width="5%" align="right">OHIP#:</td>
                <td width="30%"><input type="text" name="ohip" readonly="readonly" style="width: 100%" size="20" maxlength="20" value="${carlos:forHtmlAttribute(page.values.ohip)}"/></td>
            </tr>

            <tr>
                <td width="5%" align="left">Admit Date:</td>
                <td width="10%"><input type="text" name="admitDate" readonly="readonly" style="width: 100%" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.admitDate)}"/></td>
                <td width="10%" align="right"><fmt:message key="form.dischargeSummary.dischargeDate"/><small>(yyyy/mm/dd):</small></td>
                <td width="5%"><input type="text" name="dischargeDate" style="width: 100%" size="10" maxlength="12" value="${carlos:forHtmlAttribute(page.values.dischargeDate)}"/></td>
                <td width="5%" align="right">Allergies:</td>
                <td width="25%"><input type="text" name="allergies" readonly="readonly" style="width: 100%" value="${carlos:forHtmlAttribute(page.values.allergies)}"/></td>
            </tr>
        </table>
        <br/>
        <table width="100%" border="1" cellspacing="0" cellpadding="0">
            <tr>
                <td colspan="3"><fmt:message key="form.dischargeSummary.admittingDiagnosis"/>: <textarea name="admissionNotes" style="width: 100%" cols="20" rows="3"><carlos:encode value="${page.values.admissionNotes}"/></textarea></td>
            </tr>
            <tr>
                <td colspan="3"><fmt:message key="form.dischargeSummary.problemList"/>: <textarea name="currentIssues" readonly="readonly" style="width: 100%" cols="20" rows="3"><carlos:encode value="${page.values.currentIssues}"/></textarea></td>
            </tr>
            <tr>
                <td colspan="3">Brief Summary of stay (special procedures/treatment/complications): <textarea name="briefSummary" style="width: 100%" cols="20" rows="3"><carlos:encode value="${page.values.briefSummary}"/></textarea></td>
            </tr>
            <tr>
                <td colspan="3">Discharge Plan of Care/Recommendations/Outstanding Issues: <textarea name="dischargePlan" style="width: 100%" cols="20" rows="3"><carlos:encode value="${page.values.dischargePlan}"/></textarea></td>
            </tr>
        </table>
        <br/>
        <table width="100%" border="1" cellspacing="0" cellpadding="0">
            <tr>
                <td colspan="4"><fmt:message key="form.dischargeSummary.followUpAppointments"/></td>
            </tr>
            <tr>
                <td align="left"><fmt:message key="form.dischargeSummary.agencyProvider"/></td>
                <td align="left"><fmt:message key="form.dischargeSummary.phoneNumber"/></td>
                <td align="left"><fmt:message key="form.dischargeSummary.dateTime"/></td>
                <td align="left"><fmt:message key="form.dischargeSummary.location"/></td>
            </tr>
            <tr>
                <td align="left"><input type="text" name="doctor1" style="width: 100%" size="30" maxlength="30" value="${carlos:forHtmlAttribute(page.values.doctor1)}"/></td>
                <td align="left"><input type="text" name="phoneNumber1" style="width: 100%" size="25" maxlength="30" value="${carlos:forHtmlAttribute(page.values.phoneNumber1)}"/></td>
                <td align="left"><input type="text" name="date1" style="width: 100%" size="20" maxlength="20" value="${carlos:forHtmlAttribute(page.values.date1)}"/></td>
                <td align="left"><input type="text" name="location1" style="width: 100%" size="45" maxlength="45" value="${carlos:forHtmlAttribute(page.values.location1)}"/></td>
            </tr>
            <tr>
                <td align="left"><input type="text" name="doctor2" style="width: 100%" size="30" maxlength="30" value="${carlos:forHtmlAttribute(page.values.doctor2)}"/></td>
                <td align="left"><input type="text" name="phoneNumber2" style="width: 100%" size="25" maxlength="30" value="${carlos:forHtmlAttribute(page.values.phoneNumber2)}"/></td>
                <td align="left"><input type="text" name="date2" style="width: 100%" size="20" maxlength="20" value="${carlos:forHtmlAttribute(page.values.date2)}"/></td>
                <td align="left"><input type="text" name="location2" style="width: 100%" size="45" maxlength="45" value="${carlos:forHtmlAttribute(page.values.location2)}"/></td>
            </tr>
            <tr>
                <td align="left"><input type="text" name="doctor3" style="width: 100%" size="30" maxlength="30" value="${carlos:forHtmlAttribute(page.values.doctor3)}"/></td>
                <td align="left"><input type="text" name="phoneNumber3" style="width: 100%" size="25" maxlength="30" value="${carlos:forHtmlAttribute(page.values.phoneNumber3)}"/></td>
                <td align="left"><input type="text" name="date3" style="width: 100%" size="20" maxlength="20" value="${carlos:forHtmlAttribute(page.values.date3)}"/></td>
                <td align="left"><input type="text" name="location3" style="width: 100%" size="35" maxlength="35" value="${carlos:forHtmlAttribute(page.values.location3)}"/></td>
            </tr>
            <tr>
                <td align="left"><input type="text" name="doctor4" style="width: 100%" size="30" maxlength="30" value="${carlos:forHtmlAttribute(page.values.doctor4)}"/></td>
                <td align="left"><input type="text" name="phoneNumber4" style="width: 100%" size="25" maxlength="30" value="${carlos:forHtmlAttribute(page.values.phoneNumber4)}"/></td>
                <td align="left"><input type="text" name="date4" style="width: 100%" size="20" maxlength="20" value="${carlos:forHtmlAttribute(page.values.date4)}"/></td>
                <td align="left"><input type="text" name="location4" style="width: 100%" size="35" maxlength="35" value="${carlos:forHtmlAttribute(page.values.location4)}"/></td>
            </tr>
        </table>
        <br/>
        <table width="100%" border="1" cellspacing="0" cellpadding="0">
            <tr>
                <td width="50%"><fmt:message key="form.dischargeSummary.currentMedications"/>
                    <textarea name="prescriptionSummary" readonly="readonly" style="width: 100%" cols="30" rows="4">Please see Attached Summary</textarea>
                </td>
                <td width="50%">
                    <table width="100%" border="1" cellspacing="0" cellpadding="0">
                        <tr>
                            <td><fmt:message key="form.dischargeSummary.prescriptionProvided"/></td>
                            <td align="right"><input type="radio" name="prescriptionProvided" value="1"${page.matchesValue('prescriptionProvided', '1') ? ' checked="checked"' : ''}/></td>
                            <td>Yes</td>
                            <td align="right"><input type="radio" name="prescriptionProvided" value="0"${page.matchesValue('prescriptionProvided', '0') ? ' checked="checked"' : ''}/></td>
                            <td>No</td>
                            <td></td>
                        </tr>
                        <tr>
                            <td><fmt:message key="form.dischargeSummary.changesInMedications"/></td>
                            <td align="right"><input type="radio" name="medicationProvided" value="1"${page.matchesValue('medicationProvided', '1') ? ' checked="checked"' : ''}/></td>
                            <td>Yes</td>
                            <td align="right"><input type="radio" name="medicationProvided" value="0"${page.matchesValue('medicationProvided', '0') ? ' checked="checked"' : ''}/></td>
                            <td>No</td>
                            <td></td>
                        </tr>
                        <tr>
                            <td colspan="6">
                                <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                    <tr>
                                        <td><textarea name="changeMedications" style="width: 100%" cols="30" rows="3"><carlos:encode value="${page.values.changeMedications}"/></textarea></td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                    </table>
                </td>
            </tr>
        </table>
        <br/>
        <table width="100%" border="1" cellspacing="0" cellpadding="0">
            <tr>
                <td colspan="3"><b><fmt:message key="form.dischargeSummary.referrals"/></b></td>
            </tr>
            <tr>
                <td><fmt:message key="form.dischargeSummary.program"/></td>
                <td><fmt:message key="form.dischargeSummary.referralMade"/></td>
                <td><fmt:message key="form.dischargeSummary.outcome"/></td>
            </tr>
            <tr>
                <td><input type="text" name="referralProgram1" style="width: 100%" size="255" maxlength="255" value="${carlos:forHtmlAttribute(page.values.referralProgram1)}"/></td>
                <td><input type="text" name="referralMade1" style="width: 100%" size="255" maxlength="255" value="${carlos:forHtmlAttribute(page.values.referralMade1)}"/></td>
                <td><input type="text" name="referralOutcome1" style="width: 100%" size="255" maxlength="255" value="${carlos:forHtmlAttribute(page.values.referralOutcome1)}"/></td>
            </tr>
            <tr>
                <td><input type="text" name="referralProgram2" style="width: 100%" size="255" maxlength="255" value="${carlos:forHtmlAttribute(page.values.referralProgram2)}"/></td>
                <td><input type="text" name="referralMade2" style="width: 100%" size="255" maxlength="255" value="${carlos:forHtmlAttribute(page.values.referralMade2)}"/></td>
                <td><input type="text" name="referralOutcome2" style="width: 100%" size="255" maxlength="255" value="${carlos:forHtmlAttribute(page.values.referralOutcome2)}"/></td>
            </tr>
            <tr>
                <td><input type="text" name="referralProgram3" style="width: 100%" size="255" maxlength="255" value="${carlos:forHtmlAttribute(page.values.referralProgram3)}"/></td>
                <td><input type="text" name="referralMade3" style="width: 100%" size="255" maxlength="255" value="${carlos:forHtmlAttribute(page.values.referralMade3)}"/></td>
                <td><input type="text" name="referralOutcome3" style="width: 100%" size="255" maxlength="255" value="${carlos:forHtmlAttribute(page.values.referralOutcome3)}"/></td>
            </tr>
            <tr>
                <td><input type="text" name="referralProgram4" style="width: 100%" size="255" maxlength="255" value="${carlos:forHtmlAttribute(page.values.referralProgram4)}"/></td>
                <td><input type="text" name="referralMade4" style="width: 100%" size="255" maxlength="255" value="${carlos:forHtmlAttribute(page.values.referralMade4)}"/></td>
                <td><input type="text" name="referralOutcome4" style="width: 100%" size="255" maxlength="255" value="${carlos:forHtmlAttribute(page.values.referralOutcome4)}"/></td>
            </tr>
            <tr>
                <td><input type="text" name="referralProgram5" style="width: 100%" size="255" maxlength="255" value="${carlos:forHtmlAttribute(page.values.referralProgram5)}"/></td>
                <td><input type="text" name="referralMade5" style="width: 100%" size="255" maxlength="255" value="${carlos:forHtmlAttribute(page.values.referralMade5)}"/></td>
                <td><input type="text" name="referralOutcome5" style="width: 100%" size="255" maxlength="255" value="${carlos:forHtmlAttribute(page.values.referralOutcome5)}"/></td>
            </tr>
        </table>
        <br/>
        <table width="100%" border="1" cellspacing="0" cellpadding="0">
            <tr>
                <td colspan="6"><fmt:message key="form.dischargeSummary.notes"/>: <textarea name="notes" style="width: 100%" cols="20" rows="3"><carlos:encode value="${page.values.notes}"/></textarea></td>
            </tr>

            <tr>
                <td align="left"><fmt:message key="form.dischargeSummary.infirmaryHealthCareProvider"/></td>
                <td><input type="text" name="providerName" readonly="readonly" style="width: 100%" size="30" maxlength="30" value="${carlos:forHtmlAttribute(page.values.providerName)}"/></td>
                <td><fmt:message key="form.dischargeSummary.providersSignature"/></td>
                <td><input type="text" name="signature" size="25" maxlength="25" value="${carlos:forHtmlAttribute(page.values.signature)}"/></td>
                <td><fmt:message key="form.dischargeSummary.date"/> (yyyy/mm/dd):</td>
                <td><input type="text" name="signatureDate" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.signatureDate)}"/></td>
            </tr>
        </table>

        <br/>
        <table>
            <tr>
                <td align="left">
                    <c:if test="${not page.viewOnly}">
                        <input type="submit" value="<fmt:message key='global.save'/>" data-on-click="discharge.save"/>
                        <input type="submit" value="<fmt:message key='global.saveExit'/>" data-on-click="discharge.save-exit"/>
                    </c:if>
                    <input type="button" value="<fmt:message key='global.btnExit'/>" data-on-click="discharge.exit"/>
                    <c:if test="${page.formId > 0}">
                        <input type="submit" value="<fmt:message key='form.dischargeSummary.printPreview'/>" data-on-click="discharge.print-preview"/>
                    </c:if>
                </td>
            </tr>
        </table>
    </form>
    </body>
</html>
