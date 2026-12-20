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

    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%@page  errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@taglib uri="/WEB-INF/rewrite-tag.tld" prefix="rewrite" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin.billing,_admin" rights="w" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin&type=_admin.billing");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<!DOCTYPE html PUBLIC "-//W3C//DTD XHTML 1.0 Transitional//EN" "http://www.w3.org/TR/xhtml1/DTD/xhtml1-transitional.dtd">
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>
        <script>
            //Global variables


            function popup(height, width, url, windowName) {
                var page = url;
                windowprops = "height=" + height + ",width=" + width + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0";
                var popup = window.open(url, windowName, windowprops);
                if (popup != null) {
                    if (popup.opener == null) {
                        popup.opener = self;
                    }
                }
                popup.focus();
                return false;
            }

            function popFeeItemList(form, field) {
                var width = 575;
                var height = 400;
                var str = document.forms[form].elements[field].value;
                var url = '<rewrite:reWrite jspPage="/billing/CA/BC/support/BillingFeeItem" context="javaScriptBlock"/>'
                    + '?form=' + encodeURIComponent(form)
                    + '&field=' + encodeURIComponent(field)
                    + '&searchStr=' + encodeURIComponent(str);
                var windowName = field;
                popup(height, width, url, windowName);
            }

            function setMode(mode) {
                document.forms[0].actionMode.value = mode;
            }

            function editAssociation(primary, secondary) {
                var frm = document.forms[0];
                frm.primaryCode.value = primary;
                frm.secondaryCode.value = secondary;
            }

            function deleteAssociation(id) {
                var frm = document.forms[0];
                if (confirm("Do you really want to delete this entry?")) {
                    frm.actionMode.value = "delete";
                    frm.id.value = id;
                    frm.submit();
                }
            }
        </script>
        <title>Manage Procedure and Tray Fee Associations</title>
    <%@ include file="/WEB-INF/jsp/common/carlosTableAssets.jspf" %>
</head>
    <body>
    <%-- Validation messages echo the submitted service codes, so every one goes through the
         null-safe CARLOS encoder. This is the only error renderer on the page: the raw
         scriptlet loop and the Struts <s:actionerror/> tag that both used to live here were
         removed so a message cannot reach the browser unencoded or twice. --%>
    <c:if test="${not empty actionErrors}">
        <div class="action-errors">
            <ul class="errorMessage">
                <c:forEach items="${actionErrors}" var="error">
                    <li><carlos:encode value="${error}"/></li>
                </c:forEach>
            </ul>
        </div>
    </c:if>
    <form id="supServiceCodeAssocActionForm" name="supServiceCodeAssocActionForm" action="${pageContext.request.contextPath}/billing/CA/BC/supServiceCodeAssocAction" method="post">
        <input type="hidden" name="actionMode" id="actionMode"/>
        <input type="hidden" name="id" id="id"/>
        <fieldset>
            <legend> Edit Procedure/Tray Fee
                Associations
            </legend>
            <p><label for="primaryCode"> Procedure Fee Code: </label>
                <input type="text" name="primaryCode" id="primaryCode"/> <a href="#"
                                                                      onClick="popFeeItemList('supServiceCodeAssocActionForm','primaryCode'); return false;">Search</a>
            </p>
            <p><label for="secondaryCode"> Tray Fee Code: </label>
                <input type="text" name="secondaryCode" id="secondaryCode"/> <a href="#"
                                                                          onClick="popFeeItemList('supServiceCodeAssocActionForm','secondaryCode'); return false;">Search</a>
            </p>
            <input type="submit" name="submitButton" value="Save Association"
                   onclick="setMode('edit');"/> <input type="reset" value="Clear"/></fieldset>
    </form>
    <%-- Navigation replaces results only, preserving unsaved fee codes. Sorting remains within each page. --%>
    <div id="serverTableRegion" data-server-page-region>
    <p/><c:if test="${not empty list}">
<table class="displayGrid" data-carlos-table data-page-size="0" data-default-sort="1" data-default-order="descending">
<thead><tr>
        <th scope="col">Procedure Fee Code</th>
        <th scope="col">Tray Fee Code</th>
        <th scope="col">Options</th>
    </tr></thead>
<tbody><c:forEach var="tableRow" items="${list}" varStatus="tableRowStatus"><tr class="${tableRowStatus.count % 2 == 0 ? 'even' : 'odd'}">
        <td data-sort-value="${carlos:forHtmlAttribute(carlos:tableSortValue(tableRow.billingServiceNo))}" data-sort-type="${carlos:tableSortType(tableRow.billingServiceNo)}">${carlos:forHtml(tableRow.billingServiceNo)}</td>
        <td data-sort-value="${carlos:forHtmlAttribute(carlos:tableSortValue(tableRow.billingServiceTrayNo))}" data-sort-type="${carlos:tableSortType(tableRow.billingServiceTrayNo)}">${carlos:forHtml(tableRow.billingServiceTrayNo)}</td>
        <td><a href="#" onClick="editAssociation('${carlos:forJavaScriptAttribute(tableRow.billingServiceNo)}','${carlos:forJavaScriptAttribute(tableRow.billingServiceTrayNo)}'); return false;">Edit</a><br /><a href="#" onClick="deleteAssociation('${carlos:forJavaScriptAttribute(tableRow.id)}'); return false;">Delete</a></td> <%-- NOSONAR Web:S6844 - the link markup displaytag rendered for this row action, kept as it looked --%>
    </tr></c:forEach></tbody>
</table>
</c:if>
<c:if test="${empty list}">Nothing found to display.</c:if>
<%@ include file="/WEB-INF/jspf/server-table-page.jspf" %>
</div>
    </body>
</html>
