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

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>



<%@ page  errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ page import="io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.MyGroup" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.MyGroupPrimaryKey" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.MyGroupDao" %>
<%
    if (!"POST".equalsIgnoreCase(request.getMethod())) {
        response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
        return;
    }
    MyGroupDao myGroupDao = SpringUtils.getBean(MyGroupDao.class);
    UserAdminTargetValidator targetValidator = SpringUtils.getBean(UserAdminTargetValidator.class);
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
%>

<!DOCTYPE html>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>

        <script>
            <!--
            function start() {
                this.focus();
            }

            //-->
        </script>

        <link href="<%=request.getContextPath() %>/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">


    </head>

    <body onload="start()">

    <br>
    <%
        int rowsAffected = 0;
        String[] nums = request.getParameterValues("data");

        if (nums != null) {
            if (targetValidator.isSiteScoped(loggedInInfo)) {
                for (String datano : nums) {
                    String targetProviderNo = request.getParameter("provider_no" + datano);
                    if (!targetValidator.sharesActiveSiteWith(loggedInInfo, targetProviderNo)) {
                        throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
                    }
                }
            }
            for (String datano : nums) {
                MyGroup myGroup = new MyGroup();
                myGroup.setId(new MyGroupPrimaryKey());
                myGroup.getId().setMyGroupNo(request.getParameter("mygroup_no"));
                myGroup.getId().setProviderNo(request.getParameter("provider_no" + datano));
                myGroup.setFirstName(request.getParameter("first_name" + datano));
                myGroup.setLastName(request.getParameter("last_name" + datano));
                if (myGroupDao.find(myGroup.getId()) == null) {
                    myGroupDao.persist(myGroup);
                }
                rowsAffected++;
            }
        }

        if (rowsAffected > 0) {
    %>

    <div class="alert alert-success">
        <fmt:message key="admin.adminsavemygroup.msgAdditionSuccess"/>
    </div>
    <%
    } else {
    %>
    <div class="alert alert-danger">
        <fmt:message key="admin.adminsavemygroup.msgAdditionFailure"/>
    </div>
    <%
        }
    %>


    <a href="${pageContext.request.contextPath}/admin/ViewAdminDisplayMyGroup" class="btn btn-primary"><fmt:message key="admin.admindisplaymygroup.btnViewGroupList"/></a>

    <a href="${pageContext.request.contextPath}/admin/AdminNewGroup" class="btn btn-secondary"><fmt:message key="admin.admindisplaymygroup.btnSubmit2"/></a>

    <script type="text/javascript" src="<%=request.getContextPath() %>/library/jquery/jquery-3.7.1.min.js"></script>
    <script src="<%=request.getContextPath() %>/library/jquery/jquery-compat.js"></script>

    <script>
        $(document).ready(function () {
            // resizeIframe lives on the admin shell that frames this page. A page opened
            // standalone, or framed by a different shell, has no such function, and an
            // unguarded call throws out of the jQuery ready callback as
            // "parent.parent.resizeIframe is not a function" (reported on alpha10).
            if (parent && parent.parent && typeof parent.parent.resizeIframe === 'function') {
                parent.parent.resizeIframe($('html').height());
            }
        });
    </script>

    </body>
</html>
