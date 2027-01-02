<%--

    Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:stylesheet href="/css/carlosPage.css"/>
<carlos:script src="/js/carlosPage.js" defer="defer"/>

<hr style="width:100%">
<table class="cell-spacing-0 cell-padding-0" style="border:0; width:100%" role="presentation">
    <tr>
        <td><button type="button" class="link-button" data-on-click="go-back">
            <img src="${pageContext.request.contextPath}/images/leftarrow.gif" alt="" class="valign-middle"
                 style="border:0; width:25px; height:20px"> <fmt:message key="demographic.zfooterbackclose.btnBack"/></button></td>
        <td class="align-right"><button type="button" class="link-button" data-on-click="close-window"><fmt:message key="demographic.zfooterbackclose.btnClose"/><img
                src="${pageContext.request.contextPath}/images/rightarrow.gif" alt="" class="valign-middle"
                style="border:0; width:25px; height:20px"></button></td>
    </tr>
</table>
