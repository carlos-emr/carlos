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

<%--
Purpose: Search the contact directory and return a selection to the opener.
Features: Punctuation-safe JSON handoff, with a legacy form fallback.
Parameters: form, elementId and elementName identify opener fields; keyword is the
            beginning of a last name, or "last name, first name".
@since 2026.08 punctuation-safe selection handoff
--%>

<%@ page import="io.github.carlos_emr.carlos.commn.model.Contact" %>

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
        <title><fmt:message key="demographic.contactSearch.title"/></title>
        <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>
        <script type="text/javascript">

            <!--
            function setfocus() {
                this.focus();
                document.forms[0].keyword.focus();
                document.forms[0].keyword.select();
            }

            function selectResult(data1, data2) {

                try {
                    serializePopupData(data1, data2);
                } catch (error) {
                    opener.document
                ['<carlos:encode value='<%= form %>' context="javaScriptBlock"/>'].
                    elements['<carlos:encode value='<%= elementId %>' context="javaScriptBlock"/>'].value = data1;
                    opener.document
                ['<carlos:encode value='<%= form %>' context="javaScriptBlock"/>'].
                    elements['<carlos:encode value='<%= elementName %>' context="javaScriptBlock"/>'].value = data2;
                    self.close();
                }

            }

            function serializePopupData(data1, data2) {
                var id1 = '<carlos:encode value='<%= elementId %>' context="javaScriptBlock"/>';
                var id2 = '<carlos:encode value='<%= elementName %>' context="javaScriptBlock"/>';
                var data = {};
                data[id1] = data1;
                data[id2] = data2;
                opener.popUpData(JSON.stringify(data));
                self.close();
            }

            -->

        </script>
    </head>
    <body onload="setfocus()">

    <form method="post" name="titlesearch" action="<%= request.getContextPath() %>/demographic/ViewContactSearch">
        <table bgcolor="#CCCCFF" width="100%">
            <tr>
                <td class="searchTitle" colspan="4"><fmt:message key="demographic.contactSearch.title"/></td>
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
        <table>
            <tr>
                <td align="left"><fmt:message key="demographic.contactSearch.resultsBasedOnKeywords"/> <%=keyword == null ? "" : SafeEncode.forHtml(keyword)%>
                </td>
            </tr>
        </table>
        <input type='hidden' name='form' value="<carlos:encode value='<%= form %>' context="htmlAttribute"/>"/>
        <input type='hidden' name='elementName' value="<carlos:encode value='<%= elementName %>' context="htmlAttribute"/>"/>
        <input type='hidden' name='elementId' value="<carlos:encode value='<%= elementId %>' context="htmlAttribute"/>"/>
    </form>

    <table bgcolor="#C0C0C0" width="100%">
        <tr class="title">
            <th><fmt:message key="demographic.contactSearch.specialty"/></th>
            <th><fmt:message key="demographic.contactSearch.lastName"/></th>
            <th><fmt:message key="demographic.contactSearch.firstName"/></th>
            <th><fmt:message key="demographic.contactSearch.phone"/></th>
        </tr>

        <c:forEach var="contact" items="${ contacts }" varStatus="i">
            <%
                Contact contact = (Contact) pageContext.getAttribute("contact");
                jakarta.servlet.jsp.jstl.core.LoopTagStatus i = (jakarta.servlet.jsp.jstl.core.LoopTagStatus) pageContext.getAttribute("i");
                String bgColor = i.getIndex() % 2 == 0 ? "#EEEEFF" : "ivory";

                String strOnClick;
                strOnClick = "selectResult('" + contact.getId() + "','" + SafeEncode.forJavaScript(contact.getLastName() + "," + contact.getFirstName()) + "')";

            %>
            <tr bgcolor="<%=bgColor%>"
                onMouseOver="this.style.cursor='hand';this.style.backgroundColor='pink';"
                onMouseout="this.style.backgroundColor='<%=bgColor%>';" onClick="<carlos:encode value='<%= strOnClick %>' context="htmlAttribute"/>">
                <td></td>
                <td>${carlos:forHtml(contact.lastName)}</td>
                <td>${carlos:forHtml(contact.firstName)}</td>
                <td>${carlos:forHtml(contact.residencePhone)}</td>
            </tr>
        </c:forEach>


    </table>

    <c:if test="${contacts != null and empty contacts}"><fmt:message key="demographic.search.noResultsWereFound"/></c:if>
    <br>
    <a href="<%= request.getContextPath() %>/demographic/Contact?method=addContact"><fmt:message key="demographic.contactSearch.addEditContact"/></a>
    </body>
</html>
