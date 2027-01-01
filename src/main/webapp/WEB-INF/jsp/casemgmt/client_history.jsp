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
<%--
    Purpose: Renders the legacy chart's patient profile history editor.
    Features: Edits social and family history, medical history, past medications,
    care-provider references, and support systems; preserves reminders and ongoing
    concerns while submitting profile saves or print-preview requests to the chart owner.
    Parameters: requestScope.cpp supplies the current patient's profile fields and
    last-update date; requestScope.messages supplies save feedback. The enclosing
    chart form supplies patient identity and chart context; each button names its address.
    @since 2006-12-16
--%>
<%@ taglib prefix="source" tagdir="/WEB-INF/tags" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>

<c:if test="${page.canReadChart()}">
<input type="hidden" name="reminders" value="${carlos:forHtmlAttribute(page.history().reminders())}"/>
<input type="hidden" name="ongoingConcerns" value="${carlos:forHtmlAttribute(page.history().ongoingConcerns())}"/>
<div>Risk factors: <source:cdsSourceFields demographicNo="${page.demographicNo()}" category="RiskFactors"/></div>
<table role="presentation" width="100%" border="0" cellpadding="0" cellspacing="1"
       bgcolor="#C0C0C0">
    <tr>
        <td bgcolor="white"><label for="primaryPhysician">Primary Health Care Provider</label></td>
        <td bgcolor="white"><input type="text" name="primaryPhysician" id="primaryPhysician" value="${carlos:forHtmlAttribute(page.history().primaryPhysician())}" /></td>
    </tr>
    <tr>
        <td bgcolor="white"><label for="primaryCounsellor">Primary Counsellor/Caseworker</label></td>
        <td bgcolor="white"><input type="text" name="primaryCounsellor" id="primaryCounsellor" value="${carlos:forHtmlAttribute(page.history().primaryCounsellor())}" /></td>
    </tr>
    <tr>
        <td bgcolor="white"><label for="otherFileNumber">Other File Number</label></td>
        <td bgcolor="white"><input type="text" name="otherFileNumber" id="otherFileNumber" value="${carlos:forHtmlAttribute(page.history().otherFileNumber())}" /></td>
    </tr>
    <tr height="10">
        <td bgcolor="white" colspan="2">&nbsp;</td>
    </tr>

    <tr>
        <td bgcolor="white">Updated Last</td>
        <td bgcolor="white"><carlos:encode value="${page.history().updateDate()}"/></td>
    </tr>

    <tr class="title">
        <td><label for="socialHistory">Social History</label> <source:cdsSourceFields demographicNo="${page.demographicNo()}" category="PersonalHistory"/></td>
        <td><label for="familyHistory">Family History</label> <source:cdsSourceFields demographicNo="${page.demographicNo()}" category="FamilyHistory"/></td>
    </tr>
    <tr>
        <td bgcolor="white"><textarea id="socialHistory" name="socialHistory" rows="5" cols="45"><carlos:encode value="${page.history().socialHistory()}"/></textarea></td>
        <td bgcolor="white"><textarea id="familyHistory" name="familyHistory" rows="5" cols="45"><carlos:encode value="${page.history().familyHistory()}"/></textarea></td>
    </tr>

    <tr class="title">
        <td><label for="medicalHistory">Medical History</label> <source:cdsSourceFields demographicNo="${page.demographicNo()}" category="PastHealth"/></td>
        <td><label for="pastMedications">Past Medications</label></td>
    </tr>
    <tr>
        <td bgcolor="white"><textarea id="medicalHistory" name="medicalHistory"
                                      rows="5" cols="45"><carlos:encode value="${page.history().medicalHistory()}"/></textarea></td>
        <td bgcolor="white"><textarea id="pastMedications" name="pastMedications"
                                      rows="5" cols="45"><carlos:encode value="${page.history().pastMedications()}"/></textarea></td>
    </tr>

    <tr class="title">
        <td colspan="2"><label for="otherSupportSystems">Other Support Systems</label></td>
    </tr>
    <tr>
        <td colspan="2" bgcolor="white"><textarea
                id="otherSupportSystems" name="otherSupportSystems" rows="2" cols="95"><carlos:encode value="${page.history().otherSupportSystems()}"/></textarea></td>
    </tr>
</table>
<input type="submit" value="Save" formaction="${pageContext.request.contextPath}/CaseManagementViewClientHistorySave"/>
<input type="submit" value="Print Preview" formaction="${pageContext.request.contextPath}/CaseManagementViewClientHistoryPrintPreview"/>
<c:if test="${not empty page.messages()}">
    <c:forEach var="message" items="${page.messages()}">
        <div style="color: blue"><I><carlos:encode value="${message}"/></I></div>
    </c:forEach>
</c:if>
</c:if>
