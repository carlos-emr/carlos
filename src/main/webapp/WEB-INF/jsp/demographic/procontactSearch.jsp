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
    Search popup for professional contacts, opened by the Contacts editor
    (ManageContacts.jsp) and by the Health Care Team panel (manageHealthCareTeam.jsp).
    Features: name search over external professional contacts (or, with list=all,
    professional specialists too), paging, and "Add/Edit Professional Contact".
    Parameters: form, elementName and elementId name the opener's fields that a
    picked result fills (or the popUpData callback when the opener has one);
    keyword and contactRole prefill the add form; contactType is the kind of
    contact the opener is choosing: 2 (DemographicContact.TYPE_CONTACT) from the
    Contacts editor's External row, which creates an external professional contact;
    anything else, including no value, is treated as 3
    (TYPE_PROFESSIONALSPECIALIST), the Health Care Team panel's choice.
    The Add link hands form/elementName/elementId on to the add form as
    parentForm/parentElementName/parentElementId so it can fill the row.
    @since 2026.08 (#4987)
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
<%@ page import="java.util.*" %>

<%@ page import="io.github.carlos_emr.carlos.util.StringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.commn.service.ContactDirectoryService" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.ProfessionalContact" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Contact" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.DemographicContact" %>

<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>

<%@ taglib uri="carlos" prefix="carlos" %>

<%@ include file="/taglibs.jsp" %>
<fmt:setBundle basename="oscarResources"/>

<%
    if (session.getAttribute("user") == null) {
        response.sendRedirect(request.getContextPath() + "/logoutPage");
    }
    String strLimit1 = "0";
    String strLimit2 = "10";
    if (request.getParameter("limit1") != null) strLimit1 = request.getParameter("limit1");
    if (request.getParameter("limit2") != null) strLimit2 = request.getParameter("limit2");

    int nItems = 0;
    Properties prop = null;
    String form = request.getParameter("form") == null ? "" : request.getParameter("form");
    String elementName = request.getParameter("elementName") == null ? "" : request.getParameter("elementName");
    String elementId = request.getParameter("elementId") == null ? "" : request.getParameter("elementId");
    String keyword = request.getParameter("keyword");
    String contactRole = request.getParameter("contactRole") == null ? "" : request.getParameter("contactRole");
    // The type of contact the opener is choosing. The Contacts editor's External row asks for an external
    // professional contact (TYPE_CONTACT), which is the only kind its search lists, so "Add/Edit Professional
    // Contact" must create that kind. The Health Care Team panel sends no type and adds professional specialists
    // (TYPE_PROFESSIONALSPECIALIST). Anything else is treated as the panel's request (#4987).
    String contactType = String.valueOf(DemographicContact.TYPE_CONTACT).equals(request.getParameter("contactType"))
            ? String.valueOf(DemographicContact.TYPE_CONTACT)
            : String.valueOf(DemographicContact.TYPE_PROFESSIONALSPECIALIST);

    // Every button here sends its label, which is translated: any submit is a request to search.
    if (request.getParameter("submit") != null) {

        String search_mode = request.getParameter("search_mode") == null ? "search_name" : request.getParameter("search_mode");
        String orderBy = request.getParameter("orderby") == null ? "c.lastName,c.firstName" : request.getParameter("orderby");
        String list = request.getParameter("list");
        List<?> contacts;

        if ("all".equalsIgnoreCase(list)) {
            contacts = SpringUtils.getBean(ContactDirectoryService.class).searchAllContacts(search_mode, orderBy, keyword);
            pageContext.setAttribute("toggleSearchTool", list);
        } else {
            contacts = SpringUtils.getBean(ContactDirectoryService.class).searchProContacts(search_mode, orderBy, keyword);
        }

        nItems = contacts.size();
        pageContext.setAttribute("contacts", contacts);
    }


%>

<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <title><fmt:message key="demographic.contactSearch.titleProfessional"/></title>
        <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>
        <link rel="stylesheet" type="text/css" href="<%= request.getContextPath() %>/share/css/OscarStandardLayout.css"/>
        <script type="text/javascript">

            //<!--
            function setfocus() {
                var toggleSearchTool = "${carlos:forJavaScript(toggleSearchTool)}";
                if (toggleSearchTool) {
                    document.getElementById("procontactSearch_searchTools").style.display = "none";
                }

                this.focus();
                document.forms[0].keyword.focus();
                document.forms[0].keyword.select();
            }

            function check() {
                document.forms[0].submit.value = "Search";
                return true;
            }

            function selectResult(data1, data2) {

                try {
                    serializePopupData(data1, data2);
                } catch (error) {
                    // split contact type [0] from contact id [1]
                    data1 = data1.split("_")[1].trim();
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
                var contactType = data1.split("_")[0].trim();
                var contactId = data1.split("_")[1].trim();

                var data = '{"' +
                    id1 + '":"' + contactId +
                    '","' + id2 + '":"' + data2 +
                    '","contactRole":"' +
                    '","demographicContactId":"0' +
                    '","method":"saveManage' +
                    '","contactType":"' + contactType + '"}';

                opener.popUpData(data);
                self.close();
            }

            //-->

        </script>
    </head>
    <body onload="setfocus()" class="BodyStyle">

    <form method="post" name="titlesearch" action="<%= request.getContextPath() %>/demographic/ViewProContactSearch" onSubmit="return check();">

        <table class="MainTable">

            <tr class="MainTableTopRow">
                <td class="MainTableTopRowLeftColumn" width="20%"><fmt:message key="demographic.contactSearch.titleProfessional"/></td>
                <td class="MainTableTopRowRightColumn">
                    <table class="TopStatusBar">
                        <tr>
                            <td>&nbsp;</td>
                            <td>&nbsp;</td>
                            <td style="text-align: right"><a
                                    href="<%=request.getContextPath()%>/encounter/ViewAbout" target="_blank" rel="noopener"><fmt:message key="global.about"/></a> | <a
                                    href="<%=request.getContextPath()%>/encounter/ViewLicense" target="_blank" rel="noopener"><fmt:message key="global.license"/></a></td>
                        </tr>
                    </table>
                </td>
            </tr>

            <!--  tr>
                <td class="searchTitle" colspan="4"><fmt:message key="demographic.contactSearch.titleProfessional"/></td>
            </tr-->
            <tr id="procontactSearch_searchTools">
                <td class="blueText">
                    <input type="radio" name="search_mode" value="search_name" checked="checked"> <label
                        for="search_mode"><fmt:message key="demographic.contactSearch.searchByName"/></label>
                </td>
                <td valign="middle" rowspan="2" align="left">
                    <input type="text" name="keyword" value="" size="17" maxlength="100">
                    <input type="hidden" name="orderby" value="c.lastName, c.firstName">
                    <input type="hidden" name="limit1" value="0">
                    <input type="hidden" name="limit2" value="10">
                    <input type="hidden" name="submit" value='Search'>
                    <input type="submit" value='<fmt:message key="demographic.contactSearch.search"/>'>
                </td>
            </tr>
        </table>

        <!-- table width="95%" border="0">
	<tr>
		<td align="left"><fmt:message key="demographic.contactSearch.resultsBasedOnKeywords"/> <carlos:encode value='<%= keyword == null ? "" : keyword %>' context="html"/></td>
	</tr>
</table  -->

        <input type='hidden' name='form' value="<carlos:encode value='<%= form %>' context="htmlAttribute"/>"/>
        <input type='hidden' name='elementName' value="<carlos:encode value='<%= elementName %>' context="htmlAttribute"/>"/>
        <input type='hidden' name='elementId' value="<carlos:encode value='<%= elementId %>' context="htmlAttribute"/>"/>
        <input type='hidden' name='contactType' value="<carlos:encode value='<%= contactType %>' context="htmlAttribute"/>"/>
        <c:if test="${not empty toggleSearchTool}"><input type='hidden' name='list' value="all"/></c:if>

    </form>

    <table width="100%" style="text-align:left;"
           cellpadding="2" cellspacing="1"
           bgcolor="#ABABAB">

        <tr style="background-color:white;border:white;">
            <td colspan="3">
                <strong><fmt:message key="demographic.contactSearch.resultsBasedOnKeywords"/></strong> <carlos:encode value='<%= keyword == null ? "" : keyword %>' context="html"/>
            </td>
        </tr>

        <tr class="title">
            <th><strong><fmt:message key="demographic.contactSearch.lastName"/></strong></th>
            <th><strong><fmt:message key="demographic.contactSearch.firstName"/></strong></th>
            <th><strong><fmt:message key="demographic.contactSearch.phone"/></strong></th>
        </tr>

        <c:forEach var="contact" items="${contacts}" varStatus="i">
            <%
                ProfessionalContact contact = (ProfessionalContact) pageContext.getAttribute("contact");
                jakarta.servlet.jsp.jstl.core.LoopTagStatus i = (jakarta.servlet.jsp.jstl.core.LoopTagStatus) pageContext.getAttribute("i");
                String bgColor = i.getIndex() % 2 == 0 ? "#EEEEFF" : "ivory";
                String strOnClick;
                strOnClick = "selectResult('" + SafeEncode.forJavaScript(contact.getSystemId() + "_" + contact.getId()) + "','" + SafeEncode.forJavaScript(contact.getLastName() + "," + contact.getFirstName()) + "')";

            %>
            <tr bgcolor="<%=bgColor%>"
                onMouseOver="this.style.cursor='pointer';this.style.backgroundColor='pink';"
                onMouseout="this.style.backgroundColor='<%=bgColor%>';" onClick="<carlos:encode value='<%= strOnClick %>' context="htmlAttribute"/>">
                <td>${carlos:forHtml(contact.lastName)}</td>
                <td>${carlos:forHtml(contact.firstName)}</td>
                <td>${carlos:forHtml(contact.residencePhone)}</td>
            </tr>
        </c:forEach>

        <%
            int nLastPage = 0, nNextPage = 0;
            nNextPage = Integer.parseInt(strLimit2) + Integer.parseInt(strLimit1);
            nLastPage = Integer.parseInt(strLimit1) - Integer.parseInt(strLimit2);
        %>
        <%
            if (nItems == 0 && nLastPage <= 0) {
        %>
        <tr>
            <td colspan="3"><fmt:message key="demographic.search.noResultsWereFound"/></td>
        </tr>
        <% } %>

        <tr>
            <form method="post" name="nextform" action="<%= request.getContextPath() %>/demographic/ViewProContactSearch">
                <%
                    if (nLastPage >= 0) {
                %>
                <td><input type="submit" class="mbttn" name="submit"
                           value="<fmt:message key="demographic.demographicsearch2apptresults.btnPrevPage"/>"
                           onClick="last()"></td>
                <%
                    }
                    if (nItems == Integer.parseInt(strLimit2)) {
                %>
                <td><input type="submit" class="mbttn" name="submit"
                           value="<fmt:message key="demographic.demographicsearch2apptresults.btnNextPage"/>"
                           onClick="next()"></td>
                <%
                    }
                %>
            </form>
        </tr>

    </table>
    <table>

        <tr>
            <td>
                <a href="<%= request.getContextPath() %>/demographic/Contact?method=addProContact&keyword=<carlos:encode value='<%= StringUtils.noNull(keyword) %>' context="uriComponent"/>&contactRole=<carlos:encode value='<%= contactRole %>' context="uriComponent"/>&contactType=<carlos:encode value='<%= contactType %>' context="uriComponent"/>&parentForm=<carlos:encode value='<%= form %>' context="uriComponent"/>&parentElementName=<carlos:encode value='<%= elementName %>' context="uriComponent"/>&parentElementId=<carlos:encode value='<%= elementId %>' context="uriComponent"/>"
                   style="font:inherit;display:block;margin:10px;">
                    Add/Edit Professional Contact
             <c:set var="__enc_1"><carlos:encode value='<%= form %>' context="uriComponent"/></c:set>
            <c:set var="__enc_2"><carlos:encode value='<%= elementName %>' context="uriComponent"/></c:set>
            <c:set var="__enc_3"><carlos:encode value='<%= elementId %>' context="uriComponent"/></c:set>
            <c:set var="__enc_4"><carlos:encode value='<%= StringUtils.noNull(request.getParameter("keyword")) %>' context="uriComponent"/></c:set>
            <c:set var="__enc_5"><carlos:encode value='<%= StringUtils.noNull(request.getParameter("search_mode")) %>' context="uriComponent"/></c:set>
            <c:set var="__enc_6"><carlos:encode value='<%= StringUtils.noNull(request.getParameter("orderby")) %>' context="uriComponent"/></c:set>
               </a>
            </td>
        </tr>
    </table>


    <script type="text/javascript">
        //<!--
        function last() {
            <c:set var="__enc_1"><carlos:encode value='<%= form %>' context="uriComponent"/></c:set>
            <c:set var="__enc_2"><carlos:encode value='<%= elementName %>' context="uriComponent"/></c:set>
            <c:set var="__enc_3"><carlos:encode value='<%= elementId %>' context="uriComponent"/></c:set>
            <c:set var="__enc_4"><carlos:encode value='<%= StringUtils.noNull(request.getParameter("keyword")) %>' context="uriComponent"/></c:set>
            <c:set var="__enc_5"><carlos:encode value='<%= StringUtils.noNull(request.getParameter("search_mode")) %>' context="uriComponent"/></c:set>
            <c:set var="__enc_6"><carlos:encode value='<%= StringUtils.noNull(request.getParameter("orderby")) %>' context="uriComponent"/></c:set>
            document.nextform.action = "<%= request.getContextPath() %>/demographic/ViewProContactSearch?form=<carlos:encode value='${__enc_1}' context="javaScript"/>&elementName=<carlos:encode value='${__enc_2}' context="javaScript"/>&elementId=<carlos:encode value='${__enc_3}' context="javaScript"/>&keyword=<carlos:encode value='${__enc_4}' context="javaScript"/>&search_mode=<carlos:encode value='${__enc_5}' context="javaScript"/>&orderby=<carlos:encode value='${__enc_6}' context="javaScript"/>&contactType=<carlos:encode value='<%= contactType %>' context="javaScript"/>&limit1=<%=nLastPage%>&limit2=<carlos:encode value='<%= strLimit2 %>' context="javaScript"/><c:if test="${not empty toggleSearchTool}">&list=all</c:if>";
            document.nextform.submit();
        }

        function next() {
            <c:set var="__enc_7"><carlos:encode value='<%= form %>' context="uriComponent"/></c:set>
            <c:set var="__enc_8"><carlos:encode value='<%= elementName %>' context="uriComponent"/></c:set>
            <c:set var="__enc_9"><carlos:encode value='<%= elementId %>' context="uriComponent"/></c:set>
            <c:set var="__enc_10"><carlos:encode value='<%= StringUtils.noNull(request.getParameter("keyword")) %>' context="uriComponent"/></c:set>
            <c:set var="__enc_11"><carlos:encode value='<%= StringUtils.noNull(request.getParameter("search_mode")) %>' context="uriComponent"/></c:set>
            <c:set var="__enc_12"><carlos:encode value='<%= StringUtils.noNull(request.getParameter("orderby")) %>' context="uriComponent"/></c:set>
            document.nextform.action = "<%= request.getContextPath() %>/demographic/ViewProContactSearch?form=<carlos:encode value='${__enc_7}' context="javaScript"/>&elementName=<carlos:encode value='${__enc_8}' context="javaScript"/>&elementId=<carlos:encode value='${__enc_9}' context="javaScript"/>&keyword=<carlos:encode value='${__enc_10}' context="javaScript"/>&search_mode=<carlos:encode value='${__enc_11}' context="javaScript"/>&orderby=<carlos:encode value='${__enc_12}' context="javaScript"/>&contactType=<carlos:encode value='<%= contactType %>' context="javaScript"/>&limit1=<%=nNextPage%>&limit2=<carlos:encode value='<%= strLimit2 %>' context="javaScript"/><c:if test="${not empty toggleSearchTool}">&list=all</c:if>";
            document.nextform.submit();
        }

        //-->
    </script>

    </body>
</html>
