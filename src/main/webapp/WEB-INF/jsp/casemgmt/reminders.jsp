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


<%@ taglib prefix="source" tagdir="/WEB-INF/tags" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>

<c:if test="${page.canReadNotes()}">
<input type="hidden" name="primaryPhysician" value="${carlos:forHtmlAttribute(page.history().primaryPhysician())}"/>
<input type="hidden" name="primaryCounsellor" value="${carlos:forHtmlAttribute(page.history().primaryCounsellor())}"/>
<input type="hidden" name="otherFileNumber" value="${carlos:forHtmlAttribute(page.history().otherFileNumber())}"/>
<input type="hidden" name="familyHistory" value="${carlos:forHtmlAttribute(page.history().familyHistory())}"/>
<input type="hidden" name="medicalHistory" value="${carlos:forHtmlAttribute(page.history().medicalHistory())}"/>
<input type="hidden" name="socialHistory" value="${carlos:forHtmlAttribute(page.history().socialHistory())}"/>
<input type="hidden" name="pastMedications" value="${carlos:forHtmlAttribute(page.history().pastMedications())}"/>
<input type="hidden" name="otherSupportSystems" value="${carlos:forHtmlAttribute(page.history().otherSupportSystems())}"/>
<input type="hidden" name="ongoingConcerns" value="${carlos:forHtmlAttribute(page.history().ongoingConcerns())}"/>

<table role="presentation" width="100%" border="0" cellpadding="0" cellspacing="1"
       bgcolor="#C0C0C0">
    <tr class="title">
        <td><label for="reminders">Reminders</label> <source:cdsSourceFields demographicNo="${page.demographicNo()}" category="AlertsAndSpecialNeeds"/></td>
    </tr>
    <tr>
        <td bgcolor="white"><textarea id="reminders" name="reminders" rows="4" cols="85"><carlos:encode value="${page.history().reminders()}"/></textarea></td>
    </tr>
</table>
<input type="submit" value="Save" formaction="${pageContext.request.contextPath}/CaseManagementViewClientHistorySave"/>
<c:if test="${not empty page.messages()}">
    <c:forEach var="message" items="${page.messages()}">
        <div style="color: blue"><I><carlos:encode value="${message}"/></I></div>
    </c:forEach>
</c:if>
</c:if>
