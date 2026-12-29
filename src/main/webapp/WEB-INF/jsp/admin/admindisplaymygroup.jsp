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

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>

<%@ page import="java.util.*" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.MyGroup" %>

<%@ page import="io.github.carlos_emr.carlos.commn.dao.MyGroupDao" %>

<%
    MyGroupDao myGroupDao = SpringUtils.getBean(MyGroupDao.class);

    String curProvider_no = (String) session.getAttribute("user");
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");

    boolean isSiteAccessPrivacy = false;
%>

<security:oscarSec objectName="_site_access_privacy" roleName="<%=roleName$%>" rights="r" reverse="false">
    <%isSiteAccessPrivacy = io.github.carlos_emr.carlos.commn.IsPropertiesOn.isMultisitesEnable(); %>
</security:oscarSec>

<%@ page import="java.util.*" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>

<!DOCTYPE html>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>

        <title><fmt:message key="admin.admindisplaymygroup.title"/></title>

        <link href="<%=request.getContextPath() %>/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">
    </head>


    <body>
    <FORM NAME="UPDATEPRE" id="groupForm" METHOD="post" ACTION="${pageContext.request.contextPath}/admin/AdminNewGroup">

        <h3><fmt:message key="admin.admin.btnSearchGroupNoRecords"/></h3>


        <table class="table table-sm table-hover">
            <thead>
            <tr class="btn-inverse">
                <th></th>
                <th>
                    <fmt:message key="admin.adminmygroup.formGroupNo"/>
                </th>
                <th>
                    <fmt:message key="admin.admindisplaymygroup.formProviderName"/>
                </th>
            </tr>
            </thead>

            <tbody>
            <%

                String oldNumber = "";
                boolean toggleLine = false;

                List<MyGroup> groupList;
                if (isSiteAccessPrivacy) {
                    groupList = myGroupDao.getProviderGroups(curProvider_no);
                } else {
                    groupList = myGroupDao.findAll();
                    groupList.sort(MyGroup.MyGroupNoComparator);
                }


                for (MyGroup myGroup : groupList) {

                    if (!myGroup.getId().getMyGroupNo().equals(oldNumber)) {
                        toggleLine = !toggleLine;
                        oldNumber = myGroup.getId().getMyGroupNo();
                    }
            %>
            <tr class="<%=toggleLine?"":"table-info"%>">
                <td width="20px">
                    <%-- AdminNewGroupController reads a membership from this pair: the name is
                         <mygroup_no><provider_no> and the value <mygroup_no> (see
                         MyGroupMembershipService). Encoding keeps both exact for any group name. --%>
                    <input type="checkbox"
                           name="<carlos:encode value='<%= myGroup.getId().getMyGroupNo() + myGroup.getId().getProviderNo() %>' context="htmlAttribute"/>"
                           value="<carlos:encode value='<%= myGroup.getId().getMyGroupNo() %>' context="htmlAttribute"/>">
                </td>
                <td><carlos:encode value='<%= myGroup.getId().getMyGroupNo() %>'/>
                </td>
                <td><carlos:encode value='<%= myGroup.getLastName() + "," + myGroup.getFirstName() %>'/>
                </td>
            </tr>
            <%
                }
            %>
            </tbody>
        </table>


        <INPUT TYPE="submit" name="submit" class="btn btn-danger"
               VALUE="<fmt:message key="admin.admindisplaymygroup.btnSubmit1"/>"
               SIZE="7">

        <a href="${pageContext.request.contextPath}/admin/AdminNewGroup" class="btn btn-primary"><fmt:message key="admin.admindisplaymygroup.btnSubmit2"/></a>

    </FORM>

    <script type="text/javascript" src="<%=request.getContextPath() %>/library/jquery/jquery-3.7.1.min.js"></script>
    <script src="<%=request.getContextPath() %>/library/jquery/jquery-compat.js"></script>

    <script>
        function anyChecks() {
            if ($("#groupForm input:checkbox:checked").length > 0) {
                // any one is checked
                return true;
            } else {
                // none is checked
                alert('please select provider(s)');
                return false;
            }
        }

        $('#groupForm').submit(anyChecks);


        $(document).ready(function () {
            if (parent && parent.parent && typeof parent.parent.resizeIframe === 'function') {
                parent.parent.resizeIframe($('html').height());
            }
        });

    </script>
    </body>
</html>
