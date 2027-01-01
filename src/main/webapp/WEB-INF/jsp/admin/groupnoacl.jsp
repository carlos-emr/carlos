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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>

<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/admin/groupnoacl.js" defer="defer"/>
        <title><fmt:message key="admin.groupacl.title"/></title>
    </head>


    <body topmargin="0" leftmargin="0" rightmargin="0">

    <%-- The list of the groups stands between the boxes but belongs to this form: choosing a group only opens it. --%>
    <form id="chooseGroup" method="get" action="${pageContext.request.contextPath}/admin/GroupNoAcl"></form>

    <FORM id="myform" NAME="UPDATEPRE" METHOD="post" ACTION="${pageContext.request.contextPath}/admin/GroupNoAclSave">
        <%-- The group whose boxes are shown, also when another one is chosen in the list meanwhile. --%>
        <input type="hidden" name="chosen_group" value="<carlos:encode value='${chosenGroup}' context="htmlAttribute"/>"/>

        <table border=0 cellspacing=0 cellpadding=0 width="100%">
            <tr bgcolor="#486ebd">
                <th align=CENTER NOWRAP>
                    <font face="Helvetica" color="#FFFFFF">
                        <fmt:message key="admin.groupacl.description"/>
                    </font>
                </th>
            </tr>
        </table>

        <center>

            <table border="0" cellpadding="0" cellspacing="0" width="80%">
                <tr>
                    <td width="100%">

                        <table BORDER="0" CELLPADDING="0" CELLSPACING="1" WIDTH="100%" BGCOLOR="#C0C0C0">
                            <tr BGCOLOR="#CCFFFF">
                                <td ALIGN="center">
                                    <font face="arial">
                                        Select Group:
                                    </font>
                                </td>
                                <td ALIGN="center">
                                    <select id="chosen_group" name="chosen_group" form="chooseGroup" data-on-change="admin.chooseGroup">
                                        <option value=""></option>
                                        <c:forEach var="group" items="${access.groups}">
                                        <option value="<carlos:encode value='${group}' context="htmlAttribute"/>" ${group eq chosenGroup ? 'selected="selected"' : ''}><carlos:encode value='${group}'/>
                                        </option>
                                        </c:forEach>
                                        <c:forEach var="provider" items="${access.providers}">
                                        <option value="<carlos:encode value='${provider.providerNo}' context="htmlAttribute"/>" ${provider.providerNo eq chosenGroup ? 'selected="selected"' : ''}><carlos:encode value='${provider.formattedName}'/>
                                        </option>
                                        </c:forEach>
                                    </select>
                                </td>
                            </tr>
                            <c:forEach var="provider" items="${access.providers}" varStatus="row">
                            <tr BGCOLOR="${row.count % 2 == 0 ? 'ivory' : 'white'}">
                                <td>&nbsp; <carlos:encode value='${provider.lastName}'/>, <carlos:encode value='${provider.firstName}'/>
                                </td>
                                <td ALIGN="center">
                                    <input type="checkbox" name="data" ${access.restricted.contains(provider.providerNo) ? 'checked="checked"' : ''}
                                           value="<carlos:encode value='${provider.providerNo}' context="htmlAttribute"/>">
                                </td>
                            </tr>
                            </c:forEach>

                        </table>

                    </td>
                </tr>
            </table>

        </center>

        <table width="100%" BGCOLOR="#486ebd">
            <tr>
                <TD align="center">
                    <input type="submit" name="Submit" ${empty chosenGroup ? 'disabled="disabled"' : ''}
                           value="<fmt:message key="admin.adminnewgroup.btnSubmit"/>"/>
                    <INPUT TYPE="BUTTON" VALUE="<fmt:message key="global.btnClose"/>" data-on-click="admin.closeTopWindow">
                </TD>
            </tr>
        </TABLE>

    </FORM>

    <div align="center"><font size="1" face="Verdana" color="#0000FF"><B></B></font></div>

    </body>
</html>
