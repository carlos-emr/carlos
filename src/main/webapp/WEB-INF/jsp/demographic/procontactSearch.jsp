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
    professional specialists too) and "Add/Edit Professional Contact".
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
<%@ page import="io.github.carlos_emr.carlos.util.StringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.ProfessionalContact" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Contact" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.DemographicContact" %>

<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>

<%@ taglib uri="carlos" prefix="carlos" %>

<%@ include file="/taglibs.jsp" %>
<fmt:setBundle basename="oscarResources"/>

<%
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
                this.focus();
                document.forms[0].keyword.focus();
                document.forms[0].keyword.select();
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

    <form method="post" name="titlesearch" action="<%= request.getContextPath() %>/demographic/ViewProContactSearch">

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
            <tr id="procontactSearch_searchTools"${param.list eq 'all' ? ' hidden' : ''}>
                <td class="blueText">
                    <label for="keyword"><fmt:message key="demographic.contactSearch.searchByName"/></label>
                </td>
                <td valign="middle" rowspan="2" align="left">
                    <input type="text" id="keyword" name="keyword" value="" size="17" maxlength="100">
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
        <c:if test="${param.list eq 'all'}"><input type='hidden' name='list' value="all"/></c:if>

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

        <c:if test="${contacts != null and empty contacts}">
        <tr>
            <td colspan="3"><fmt:message key="demographic.search.noResultsWereFound"/></td>
        </tr>
        </c:if>

    </table>
    <table>

        <tr>
            <td>
                <a href="<%= request.getContextPath() %>/demographic/Contact?method=addProContact&keyword=<carlos:encode value='<%= StringUtils.noNull(keyword) %>' context="uriComponent"/>&contactRole=<carlos:encode value='<%= contactRole %>' context="uriComponent"/>&contactType=<carlos:encode value='<%= contactType %>' context="uriComponent"/>&parentForm=<carlos:encode value='<%= form %>' context="uriComponent"/>&parentElementName=<carlos:encode value='<%= elementName %>' context="uriComponent"/>&parentElementId=<carlos:encode value='<%= elementId %>' context="uriComponent"/>"
                   style="font:inherit;display:block;margin:10px;">
                    Add/Edit Professional Contact
               </a>
            </td>
        </tr>
    </table>


    </body>
</html>
