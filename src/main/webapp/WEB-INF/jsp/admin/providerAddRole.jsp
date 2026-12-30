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

<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>

<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin,_admin.userAdmin" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin&type=_admin.userAdmin");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<!DOCTYPE HTML>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="admin.admin.addRole"/></title>
        <script src="${pageContext.request.contextPath}/js/global.js"></script>
        <link href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet" type="text/css">
        <!-- Bootstrap -->

        <link href="${pageContext.request.contextPath}/library/jquery/jquery-ui-1.14.2.min.css" rel="stylesheet">

        <script src="${pageContext.request.contextPath}/library/jquery/jquery-3.7.1.min.js"></script>
        <script src="${pageContext.request.contextPath}/library/jquery/jquery-compat.js"></script>
        <script src="${pageContext.request.contextPath}/library/jquery/jquery-ui-1.14.2.min.js"></script>

        <script type="text/javascript" language="JavaScript">
            <!--
            function setfocus() {
                this.focus();
                document.forms[0].role_name.focus();
                document.forms[0].role_name.select();
            }

            function onSearch() {
                //document.forms[0].submit.value="Search";
                var ret = checkreferral_no();
                return ret;
            }

            function onSave() {
                //document.forms[0].submit.value="Save";
                var ret = checkreferral_no();
                if (ret == true) {
                    //ret = checkAllFields();
                }
                if (ret == true) {
                    ret = confirm("<fmt:message key='admin.provideraddrole.confirmSave'/>");
                }
                return ret;
            }

            function checkreferral_no() {
                var b = true;
                if (document.forms[0].role_name.value.length < 2) {
                    b = false;
                    alert("<fmt:message key="admin.provideraddrole.msgyoumusttype"/>");
                }
                return b;
            }

            function isreferral_no(s) {
                // temp for 0.
                if (s.length == 0) return true;
                if (s.length != 6) return false;
                var i;
                for (i = 0; i < s.length; i++) {
                    // Check that current character is number.
                    var c = s.charAt(i);
                    if (((c < "0") || (c > "9"))) return false;
                }
                return true;
            }

            function checkAllFields() {
                var b = true;
                if (document.forms[0].last_name.value.length <= 0) {
                    b = false;
                    alert("<fmt:message key='admin.provideraddrole.lastNameEmpty'/>");
                } else if (document.forms[0].first_name.value.length <= 0) {
                    b = false;
                    alert("<fmt:message key='admin.provideraddrole.firstNameEmpty'/>");
                }
                return b;
            }

            function isNumber(s) {
                var i;
                for (i = 0; i < s.length; i++) {
                    // Check that current character is number.
                    var c = s.charAt(i);
                    if (c == ".") continue;
                    if (((c < "0") || (c > "9"))) return false;
                }
                // All characters are numbers.
                return true;
            }

            //-->

            $(document).ready(function () {
                var currentRoles = [
                    <c:forEach items="${requestScope.roleNames}" var="role">
                    "<carlos:encode value="${role}" context="javaScriptBlock"/>",
                    </c:forEach>
                    ""
                ];
                $("#role_name").autocomplete({
                        source: currentRoles,
                        minLength: 2
                    }
                );


            });
        </script>
    </head>
    <body onLoad="setfocus()">
    <h4><fmt:message key="admin.admin.addRole"/></h4>

    <span style="display: inline-block; width:100%; margin:auto; text-align:center;" class="alert">
        <c:if test="${requestScope.roleSaved}"><c:out value="${requestScope.roleName}"/> </c:if>
        <fmt:message key="${requestScope.roleMessage}"/>
        <c:if test="${requestScope.roleSaved}"><br><fmt:message key="admin.provideraddrole.title2"/></c:if>
    </span>
    <br><br>
    <div class="card card-body bg-body-tertiary">
        <form method="post" name="baseurl" action="${pageContext.request.contextPath}/admin/ProviderAddRole" class="">
            <div class="mb-3">
                <label class="form-label" for="role_name"><fmt:message key="admin.provideraddrole.rolename"/></label>
                <div>
                    <input type="text" name="role_name" id="role_name"
                           value="<carlos:encode value="${requestScope.roleName}" context="htmlAttribute"/>"
                           maxlength='30'>
                    <%-- The posted value stays "Search" in every language: the action compares it.
                         Only the label is translated (issue #5140). --%>
                    <button type="submit" name="submit" value="Search" class="btn btn-secondary"
                            onclick="javascript:return onSearch();"><fmt:message key="admin.provideraddrole.search"/></button>
                </div>
            </div>
            <div class="mb-3">
                <div>
                    <input type="hidden" name="action" value='<carlos:encode value="${requestScope.roleOperation}" context="htmlAttribute"/>'/>
                    <c:if test="${requestScope.roleOperation ne 'search' and requestScope.canSaveRole}">
                    <button type="submit" name="submit" value="Save" class="btn btn-primary"
                            onclick="javascript:return onSave();"><fmt:message key="admin.resourcebaseurl.btnSave"/></button>
                    </c:if>
                </div>
            </div>
        </form>
    </div>

    </body>
</html>
