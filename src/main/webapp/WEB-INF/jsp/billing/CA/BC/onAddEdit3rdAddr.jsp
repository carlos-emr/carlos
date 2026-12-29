<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
  Page role: Renders `onAddEdit3rdAddr.jsp` for the British Columbia billing workflow.
  Keep request setup in the controller and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_billing" rights="w" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_billing");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>


<%
    if (session.getAttribute("user") == null) {
        response.sendRedirect(request.getContextPath() + "/logoutPage");
    }
    String user_no = (String) session.getAttribute("user");

%>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>

<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <title>Add/Edit Service Code</title>
        <link rel="stylesheet" type="text/css" href="billingON.css"/>
        <link rel="StyleSheet" type="text/css" href="<%= request.getContextPath() %>/web.css"/>
        <!-- calendar stylesheet -->
        <link rel="stylesheet" type="text/css" media="all"
              href="<%= request.getContextPath() %>/share/calendar/calendar.css" title="win2k-cold-1"/>
        <!-- main calendar program -->
        <script type="text/javascript" src="<%= request.getContextPath() %>/share/calendar/calendar.js"></script>
        <!-- language for the calendar -->
        <script type="text/javascript"
                src="<%= request.getContextPath() %>/share/calendar/lang/<fmt:message key="global.javascript.calendar"/>">
        </script>
        <!-- the following script defines the Calendar.setup helper function, which makes
               adding a calendar a matter of 1 or 2 lines of code. -->
        <script type="text/javascript"
                src="<%= request.getContextPath() %>/share/calendar/calendar-setup.js"></script>
        <fmt:message key="billing.billingOnFavourite.msgConfirmSave" var="confirmSaveMessage"/>
        <script language="JavaScript">

            <!--
            function setfocus() {
                // forms[0] is the saved-company <select> dropdown; forms[1]
                // is the company-name <input type="text"> on the add/edit
                // details form. Auto-focus and select-all so the user can
                // type-to-replace. (Was previously forms[0], which silently
                // threw because <select> has no .select().)
                document.forms[1].company_name.focus();
                document.forms[1].company_name.select();
            }

            // Search checks nothing on this page. The service-code checks it used to call came from the service-code
            // page this one was copied from, and read fields this page doesn't have, so every click threw (#4962).
            function onSearch() {
                return true;
            }

            function onSave() {
                return confirm('${carlos:forJavaScript(confirmSaveMessage)}');
            }

            function upCaseCtrl(ctrl) {
                ctrl.value = ctrl.value.toUpperCase();
            }

            //-->

        </script>
    </head>
    <body bgcolor="ivory" onLoad="setfocus()" topmargin="0" leftmargin="0"
          rightmargin="0">
        <%@ include file="/WEB-INF/jspf/carlos-phone-input.jspf" %>
    <center>
        <table BORDER="1" CELLPADDING="0" CELLSPACING="0" WIDTH="100%">
            <tr class="myDarkGreen">
                <th style="color:white"><carlos:encode value="${addrModel.message}" context="html"/></th>
            </tr>
        </table>
    </center>

    <table BORDER="0" CELLPADDING="0" CELLSPACING="0" WIDTH="100%"
           class="myYellow">
        <form method="post" name="baseur0" action="<%= request.getContextPath() %>/billing/CA/BC/OnAddEdit3rdAddr">

            <tr>
                <td align="right" width="50%"><select name="company_name"
                                                      id="company_name">
                    <option selected="selected" value="">- choose one -</option>
                    <c:forEach var="propT" items="${addrModel.companyOptions}">
                        <option value="<carlos:encode value='${propT["company_name"]}' context='htmlAttribute'/>"><carlos:encode value='${propT["company_name"]}' context='html'/></option>
                    </c:forEach>
                </select></td>
                <td><input type="hidden" name="submit" value="Search"> <input
                        type="submit" name="action" value=" Edit "></td>
            </tr>
        </form>
    </table>
    <table width="100%" border="0" cellspacing="2" cellpadding="2">
        <form method="post" name="baseurl" action="<%= request.getContextPath() %>/billing/CA/BC/OnAddEdit3rdAddr">
            <tr class="myGreen">
                <td align="right"><b>Company Name</b></td>
                <td><input type="text" name="company_name"
                           value="<carlos:encode value='${addrModel.companyName}' context='htmlAttribute'/>" size='40'
                           maxlength='50'/> <input type="submit" data-carlos-phone-skip name="submit" value="Search"
                                                   onclick="javascript:return onSearch();"></td>
            </tr>
            <tr class="myIvory">
                <td align="right"><b>Attention</b></td>
                <td><input type="text" name="attention"
                           value="<carlos:encode value='${addrModel.attention}' context='htmlAttribute'/>" size='40'
                           maxlength='50'/></td>
            </tr>
            <tr class="myGreen">
                <td align="right"><b>Address</b></td>
                <td><input type="text" name="address"
                           value="<carlos:encode value='${addrModel.address}' context='htmlAttribute'/>" size='40' maxlength='50'/>
                </td>
            </tr>
            <tr class="myIvory">
                <td align="right"><b>City</b></td>
                <td><input type="text" name="city"
                           value="<carlos:encode value='${addrModel.city}' context='htmlAttribute'/>" size='40' maxlength='50'/>
                </td>
            </tr>
            <tr class="myGreen">
                <td align="right"><b>Province</b></td>
                <td><input type="text" name="province"
                           value="<carlos:encode value='${addrModel.province}' context='htmlAttribute'/>" size='20'
                           maxlength='20'/></td>
            </tr>
            <tr class="myIvory">
                <td align="right"><b>postcode</b></td>
                <td><input type="text" name="postcode"
                           value="<carlos:encode value='${addrModel.postcode}' context='htmlAttribute'/>" size='10'
                           maxlength='10'/></td>
            </tr>
            <tr class="myGreen">
                <td align="right"><b><label for="telephone">Tel.</label></b></td>
                <td><input data-carlos-phone="phone" type="text" name="telephone" id="telephone"
                           value="<carlos:encode value='${addrModel.telephone}' context='htmlAttribute'/>" size='40'
                           maxlength='50'/><c:if test="${not empty phoneMessagesByInput.telephone}"><span role="alert"><c:out value="${phoneMessagesByInput.telephone}"/></span></c:if></td>
            </tr>
            <tr class="myIvory">
                <td align="right"><b><label for="fax">Fax</label></b></td>
                <td><input data-carlos-phone="fax" type="text" name="fax" id="fax"
                           value="<carlos:encode value='${addrModel.fax}' context='htmlAttribute'/>" size='40' maxlength='50'/>
                <c:if test="${not empty phoneMessagesByInput.fax}"><span role="alert"><c:out value="${phoneMessagesByInput.fax}"/></span></c:if></td>
            </tr>
            <tr>
                <td align="center" class="myGreen" colspan="2"><input
                        type="hidden" name="action" value="<carlos:encode value='${addrModel.action}' context='htmlAttribute'/>"> <%-- The controller saves when "submit" is "Save": the button always sends that value, and only its label is
                     translated (#4962). --%><button
                        type="submit" name="submit" value="Save"
                        onclick="javascript:return onSave();"><fmt:message key="admin.resourcebaseurl.btnSave"/></button> <input type="button"
                                                                      name="Cancel"
                                                                      value="<fmt:message key="admin.resourcebaseurl.btnExit"/>"
                                                                      onClick="window.close()"> <input type="hidden"
                                                                                                       name="id"
                                                                                                       value="<carlos:encode value='${addrModel.id}' context='htmlAttribute'/>"/>
                </td>
            </tr>
        </form>
    </table>
    </body>
    <script type="text/javascript">
        //Calendar.setup( { inputField : "billingservice_date", ifFormat : "%Y-%m-%d", showsTime :false, button : "billingservice_date_cal", singleClick : true, step : 1 } );
    </script>
</html>
