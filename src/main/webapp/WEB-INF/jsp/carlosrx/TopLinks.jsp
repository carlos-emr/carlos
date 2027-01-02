<%--
    SPDX-License-Identifier: GPL-3.0-or-later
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
    Modifications by CARLOS Contributors, 2026.

--%>
<%--
    Shared header for the current CARLOS Rx patient. The including page supplies title, tableId and
    patient display fields including demographicNo, patientName, age, sex, phone and mrp.

    @since 2026-12-26
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="provider.appointmentProviderAdminDay.msgMasterFile" var="masterFileTitle"/>

<carlos:script src="/carlosrx/js/rx-patient-context.js"
               data-demographic-no="${rxTopLinks.demographicNo}"
               data-chart-context="${rxTopLinks.chartContext}"/>
<carlos:script src="/js/carlosrx/topLinks.js" defer="defer"/>
<c:url var="url" value="/demographic/DemographicEdit">
    <c:param name="demographic_no" value="${param.demographicNo}"/>
    <c:param name="appointment" value=""/>
</c:url>

<table role="presentation" id="${carlos:forHtmlAttribute(not empty param.tableId ? param.tableId : 'topLink')}">
    <tr>
        <td id="topLinkLeftColumn">
            <h1><carlos:encode value="${param.title}"/></h1>
        </td>

        <td id="topLinkCenterColumn">

            <c:if test="${not empty param.patientName}">
                <a href="${carlos:forHtmlAttribute(url)}" data-rx-master-file-link="true"
                   title="${carlos:forHtmlAttribute(masterFileTitle)}">
                    <carlos:encode value="${param.patientName}"/>
                </a>
            </c:if>

            <c:if test="${not empty param.sex}">
                <span class="label">
                    sex
                </span>
                <span>
                    <carlos:encode value="${param.sex}"/>
                </span>
            </c:if>

            <c:if test="${not empty param.age}">
                <span class="label">
                    age
                </span>
                <span>
                    <carlos:encode value="${param.age}"/>
                </span>
            </c:if>

            <c:if test="${not empty param.phone}">
                <span class="label">
                    home
                </span>
                <span>
                    <carlos:encode value="${param.phone}"/>
                </span>
            </c:if>

            <c:if test="${not empty param.mrp}">
                <c:if test="${rxTopLinks.canViewMrp}">
                    <span class="label">
                        <fmt:message key="encounter.Index.msgMRP"/>
                    </span>
                    <span>
                        <carlos:encode value="${param.mrp}"/>
                    </span>
                </c:if>
            </c:if>
        </td>

        <td id="topLinkRightColumn">
            <span class="HelpAboutLogout" style="color:white;">
                <a style="color:white;" href="${pageContext.request.contextPath}/encounter/ViewAbout" target="_new">About</a>
            </span>
        </td>
    </tr>
</table>
