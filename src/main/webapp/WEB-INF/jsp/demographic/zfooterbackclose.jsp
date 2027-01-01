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

--%>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:stylesheet href="/css/carlosPage.css"/>
<carlos:script src="/js/carlosPage.js"/>

<hr width="100%">
<table border="0" cellspacing="0" cellpadding="0" width="100%" class="noprint" role="presentation">
    <tr>
        <td><button type="button" class="link-button" data-on-click="go-back">
            <img src="${pageContext.request.contextPath}/images/leftarrow.gif" alt="" border="0" width="25" height="20"
                 align="absmiddle"> <fmt:message key="demographic.zfooterbackclose.btnBack"/></button></td>
        <td align="right"><button type="button" class="link-button" data-on-click="close-window"><fmt:message key="demographic.zfooterbackclose.btnClose"/><img
                src="${pageContext.request.contextPath}/images/rightarrow.gif" alt="" border="0" width="25" height="20"
                align="absmiddle"></button></td>
    </tr>
</table>
