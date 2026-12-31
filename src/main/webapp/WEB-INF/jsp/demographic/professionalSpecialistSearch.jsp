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

<!--
/*
*
* This software is published under the GPL GNU General Public License.
* This program is free software; you can redistribute it and/or
* modify it under the terms of the GNU General Public License
* as published by the Free Software Foundation; either version 3
* of the License, or (at your option) any later version. *
* This program is distributed in the hope that it will be useful,
* but WITHOUT ANY WARRANTY; without even the implied warranty of
* MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
* GNU General Public License for more details.
* You should have received a copy of the GNU General Public License
* along with this program; if not, write to the Free Software
* Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA. *
*
* <OSCAR TEAM>
*/
-->
<%@ page import="io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist" %>

<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>

<%@ taglib uri="carlos" prefix="carlos" %>

<%@ include file="/taglibs.jsp" %>
<fmt:setBundle basename="oscarResources"/>

<%
    String form = request.getParameter("form") == null ? "" : request.getParameter("form");
    String elementName = request.getParameter("elementName") == null ? "" : request.getParameter("elementName");
    String elementId = request.getParameter("elementId") == null ? "" : request.getParameter("elementId");
    String keyword = request.getParameter("keyword");
%>

<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <title><fmt:message key="demographic.contactSearch.titleProfessional"/></title>
        <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>
        <script language="JavaScript">

            <!--
            function setfocus() {
                this.focus();
                document.forms[0].keyword.focus();
                document.forms[0].keyword.select();
            }

            function selectResult(data1, data2) {
                opener.document
            ['<carlos:encode value='<%= form %>' context="javaScriptBlock"/>'].
                elements['<carlos:encode value='<%= elementId %>' context="javaScriptBlock"/>'].value = data1;
                opener.document
            ['<carlos:encode value='<%= form %>' context="javaScriptBlock"/>'].
                elements['<carlos:encode value='<%= elementName %>' context="javaScriptBlock"/>'].value = data2;
                self.close();
            }

            -->

        </script>
    </head>
    <body bgcolor="white" onload="setfocus()" topmargin="0" leftmargin="0" rightmargin="0">

    <form method="post" name="titlesearch" action="<%= request.getContextPath() %>/demographic/ViewProfessionalSpecialistSearch">
        <table border="0" cellpadding="1" cellspacing="0" width="100%" bgcolor="#CCCCFF">
            <tr>
                <td class="searchTitle" colspan="4"><fmt:message key="demographic.contactSearch.titleProfessional"/></td>
            </tr>
            <tr>
                <td class="blueText" width="10%" nowrap>
                    <label for="keyword"><fmt:message key="demographic.contactSearch.searchByName"/></label>
                </td>
                <td valign="middle" rowspan="2" align="left">
                    <input type="text" id="keyword" name="keyword" value="" size="17" maxlength="100">
                    <input type="submit" value='<fmt:message key="demographic.contactSearch.search"/>'>
                </td>
            </tr>
        </table>
        <table width="95%" border="0">
            <tr>
                <td align="left"><fmt:message key="demographic.contactSearch.resultsBasedOnKeywords"/> <carlos:encode value='<%= keyword == null ? "" : keyword %>' context="html"/>
                </td>
            </tr>
        </table>
        <input type='hidden' name='form' value="<carlos:encode value='<%= form %>' context="htmlAttribute"/>"/>
        <input type='hidden' name='elementName' value="<carlos:encode value='<%= elementName %>' context="htmlAttribute"/>"/>
        <input type='hidden' name='elementId' value="<carlos:encode value='<%= elementId %>' context="htmlAttribute"/>"/>
    </form>

    <center>
        <table width="100%" border="0" cellpadding="0" cellspacing="2"
               bgcolor="#C0C0C0">
            <tr class="title">
                <th width="25%"><b><fmt:message key="demographic.contactSearch.lastName"/></b></th>
                <th width="20%"><b><fmt:message key="demographic.contactSearch.firstName"/></b></th>
                <th width="20%"><b><fmt:message key="demographic.contactSearch.phone"/></b></th>
            </tr>

            <c:forEach var="contact" items="${contacts}" varStatus="i">
                <%
                    ProfessionalSpecialist contact = (ProfessionalSpecialist) pageContext.getAttribute("contact");
                    jakarta.servlet.jsp.jstl.core.LoopTagStatus i = (jakarta.servlet.jsp.jstl.core.LoopTagStatus) pageContext.getAttribute("i");
                    String bgColor = i.getIndex() % 2 == 0 ? "#EEEEFF" : "ivory";

                    String strOnClick;
                    strOnClick = "selectResult('" + contact.getId() + "','" + SafeEncode.forJavaScript(contact.getLastName() + "," + contact.getFirstName()) + "')";

                %>
                <tr align="center" bgcolor="<%=bgColor%>" align="center"
                    onMouseOver="this.style.cursor='hand';this.style.backgroundColor='pink';"
                    onMouseout="this.style.backgroundColor='<%=bgColor%>';" onClick="<carlos:encode value='<%= strOnClick %>' context="htmlAttribute"/>">
                    <td>${carlos:forHtml(contact.lastName)}</td>
                    <td>${carlos:forHtml(contact.firstName)}</td>
                    <td>${carlos:forHtml(contact.phoneNumber)}</td>
                </tr>
            </c:forEach>


        </table>

        <c:if test="${contacts != null and empty contacts}"><fmt:message key="demographic.search.noResultsWereFound"/></c:if>
        <br>
        <a href="<%=request.getContextPath() %>/encounter/oscarConsultationRequest/config/ViewShowAllServices">Add/Edit
            Professional Specialist</a></center>
    </body>
</html>
