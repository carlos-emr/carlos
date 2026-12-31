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

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ page import="java.util.*" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");

    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin,_admin.userAdmin,_admin.unlockAccount" rights="r"
                   reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin&type=_admin.userAdmin&type=_admin.unlockAccount");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>


<%
    @SuppressWarnings("unchecked")
    List<String> vec = (List<String>) request.getAttribute("lockList");
%>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<fmt:setBundle basename="oscarResources"/>

<!DOCTYPE html PUBLIC "-//W3C//DTD XHTML 1.0 Strict//EN" "http://www.w3.org/TR/xhtml1/DTD/xhtml1-strict.dtd">
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <link href="<%=request.getContextPath() %>/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet" type="text/css">
        <link rel="stylesheet" href="<%=request.getContextPath() %>/css/fontawesome-all.min.css">
        <title><fmt:message key="admin.admin.unlockAcct"/></title>
        <script type="text/javascript" language="JavaScript">

            <!--

            function onSearch() {
            }

            //-->

        </script>
    </head>
    <body>
    <div width="100%">
        <div id="header"><H4><i class="fa-solid fa-unlock"></i>&nbsp;<fmt:message key="admin.admin.unlockAcct"/></H4>
        </div>
    </div>

    <form method="post" name="baseurl" action="${pageContext.request.contextPath}/admin/UnLockAccount">
        <c:if test="${not empty result}">
        <div class="alert alert-success">
            <fmt:message key="${result}" var="resultText"><fmt:param value="${entry}"/></fmt:message>
            <carlos:encode value="${resultText}" context="html"/>
        </div>
        </c:if>
        <div class="card card-body bg-body-tertiary">
            <label for="locked-account"><fmt:message key="admin.providersearchresults.ID"/></label>
            <select id="locked-account" name="userName">
                <% for (int i = 0; i < vec.size(); i++) { %>
                <option value="<carlos:encode value='<%= vec.get(i) %>' context="htmlAttribute"/>"><carlos:encode value='<%= vec.get(i) %>' context="html"/>
                </option>
                <% } %>
            </select>
            <security:oscarSec roleName="<%=roleName$%>" objectName="_admin,_admin.userAdmin,_admin.unlockAccount" rights="w">
            <input type="submit" class="btn btn-primary"
                             value="<fmt:message key="admin.admin.unlockAcct"/>"/>
            </security:oscarSec>
        </div>


    </form>

    </body>
</html>