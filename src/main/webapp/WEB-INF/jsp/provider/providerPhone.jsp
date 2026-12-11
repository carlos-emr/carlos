<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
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

<%@ page language="java" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>


<%@ page import="io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.UserProperty" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>

<%
    if (session.getAttribute("user") == null) response.sendRedirect(request.getContextPath() + "/logout.htm");
    String curUser_no = (String) session.getAttribute("user");
%>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>

        <base href="<%= request.getScheme() + "://" + request.getServerName() + ":" + request.getServerPort() + request.getContextPath() + "/" %>">
        <link rel="stylesheet" type="text/css"
              href="<%= request.getContextPath() %>/encounter/encounterStyles.css">

        <title><fmt:message key="provider.editRxPhone.title"/></title>

        <script type="text/javascript">
            function validate() {
                var msg = "<fmt:message key="provider.editRxFax.msgPhoneFormat"/>";
                var strnum = document.forms[0].elements[0].value;
                if (strnum.length > 0) {
                    if (!strnum.match(/^\d{3}-\d{3}-\d{4}$/)) {
                        alert(msg);
                        return false;
                    }
                }

                return true;
            }
        </script>

    </head>

    <body class="BodyStyle" vlink="#0000FF">
        <%@ include file="/WEB-INF/jspf/carlos-phone-input.jspf" %>

    <table class="MainTable" id="scrollNumber1" name="encounterTable">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRowLeftColumn"><fmt:message key="provider.editRxFax.msgPrefs"/></td>
            <td style="color: white" class="MainTableTopRowRightColumn"><fmt:message key="provider.editRxPhone.msgProviderPhoneNumber"/></td>
        </tr>
        <tr>
            <td class="MainTableLeftColumn">&nbsp;</td>
            <td class="MainTableRightColumn">
                <%
                    UserPropertyDAO propertyDao = (UserPropertyDAO) SpringUtils.getBean(UserPropertyDAO.class);
                    UserProperty prop = propertyDao.getProp(curUser_no, "rxPhone");
                    String phoneNum = "";
                    if (prop != null) {
                        phoneNum = prop.getValue();
                    }
                    if (request.getAttribute("status") == null) {

                %>
                <% if (Boolean.TRUE.equals(request.getAttribute("phoneError"))) { %>
                    <span style="color:red">Invalid phone/fax number. Use only digits, spaces, and the characters + - ( ) . x (max 40).</span><br/>
                <% } %>
                <form action="${pageContext.request.contextPath}/EditPhoneNum" method="post">

			
				<span style="color:blue"><fmt:message key='provider.editRxPhone.msgInstructions'/>
			<ul>
			<li><fmt:message key='provider.editRxPhone.msgOverridePrescription'/></li>
			<li><fmt:message key='provider.editRxPhone.msgOverrideConsult'/>
			</li>
			</ul>
			</span>
                <br/>


                <%-- Labelled explicitly: the field previously had no label at all, so a screen
                     reader announced only "edit text" with no indication of what to enter. The
                     surrounding blue instruction block is not programmatically associated with the
                     input, so it does not serve as one. Reuses the existing
                     provider.editRxFax.msgProviderFaxNumber key, which is present in all five
                     locale bundles. --%>
                <label for="faxNumber"><fmt:message key='provider.editRxFax.msgProviderFaxNumber'/></label>
                <input data-carlos-phone="phone" type="text" id="faxNumber" name="faxNumber" value="<%= SafeEncode.forHtmlAttribute(phoneNum) %>" size="40"/>
                <br>

                <input type="submit" onclick="return validate();"
                       value="<fmt:message key='provider.editRxFax.btnSubmit'/>"/>
            </form> <%
            } else if (((String) request.getAttribute("status")).equals("complete")) {
            %> <fmt:message key="provider.editRxPhone.msgSuccess"/> <br>
                <%= SafeEncode.forHtmlContent(phoneNum) %> <%
                }
            %>
            </td>
        </tr>
        <tr>
            <td class="MainTableBottomRowLeftColumn"></td>
            <td class="MainTableBottomRowRightColumn"></td>
        </tr>
    </table>
    </body>
</html>
