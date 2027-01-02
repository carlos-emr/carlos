<%--

    SPDX-License-Identifier: GPL-3.0-or-later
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


<%-- Updated by Eugene Petruhin on 16 dec 2008 while fixing #2434234 --%>

<%@ taglib prefix="source" tagdir="/WEB-INF/tags" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:script src="/js/carlosPage.js" defer="defer"/>
<carlos:script src="/js/casemgmt/classicChart.js" defer="defer"/>

<c:if test="${page.canReadRx()}">
Prescriptions
<div><source:cdsSourceFields demographicNo="${page.demographicNo()}" category="MedicationsAndTreatments"/></div>
<table width="100%" border="0" cellpadding="0" cellspacing="1" bgcolor="#C0C0C0">
    <tr class="title">
        <td>Start Date</td>
        <td>Prescription Details</td>
    </tr>
    <c:forEach var="prescription" items="${page.prescriptions()}">
        <tr>
            <td bgcolor="white">
                <c:if test="${prescription.expired()}">*</c:if>
                <carlos:encode value="${prescription.dateLabel()}"/>
            </td>
            <td bgcolor="white">
                <c:choose>
                    <c:when test="${not empty prescription.linkUrl()}">
                        <a style="${carlos:forHtmlAttribute(prescription.cssStyle())}" target="_blank"
                           href="${carlos:forHtmlAttribute(prescription.linkUrl())}"><carlos:encode value="${prescription.special()}"/></a>
                    </c:when>
                    <c:otherwise>
                        <span style="${carlos:forHtmlAttribute(prescription.cssStyle())}"><carlos:encode value="${prescription.special()}"/></span>
                    </c:otherwise>
                </c:choose>
            </td>
        </tr>
    </c:forEach>
</table>
<c:if test="${not page.expiredPrescriptionsShown()}">
    <span style="text-decoration: underline;cursor:pointer;color: blue"
          data-on-click="casemgmt.chart.rxView" data-view="all">show all</span>
</c:if>
<c:if test="${page.expiredPrescriptionsShown()}">
    <span style="text-decoration: underline;cursor:pointer;color: blue"
          data-on-click="casemgmt.chart.rxView" data-view="current">show current</span>
</c:if>
<br>
<span> *expired medications in blue,</span><span style="color:red">current medications in red </span>
</c:if>
