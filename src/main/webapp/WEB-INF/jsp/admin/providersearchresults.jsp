<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
  Page role: Renders `providersearchresults.jsp` for the administration area.
  Keep request setup in the paired action and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<!DOCTYPE html>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>

<fmt:setBundle basename="oscarResources"/>


<%@ page import="java.util.*" buffer="none" %>
<%@ page import="io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator" %>
<%@ page import="io.github.carlos_emr.carlos.admin.service.ProviderSearchNavigation" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.ProviderData" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.ProviderDataDao" %>

<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    // Deny by default: read on either object admits on its own, as ViewProviderSearchResults2Action
    // does before forwarding here. The former single check asked for the legacy "*" right,
    // which only full access holds, so the delegated user administrators that the gate and
    // the Administration menu admit were sent to the security error page.
    boolean authed = false;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin" rights="r">
    <%authed = true; %>
</security:oscarSec>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin.userAdmin" rights="r">
    <%authed = true; %>
</security:oscarSec>
<%
    if (!authed) {
        response.sendRedirect(request.getContextPath() + "/securityError?type=_admin&type=_admin.userAdmin");
        return;
    }
%>


<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="admin.providersearchresults.title"/></title>
        <link href="${pageContext.request.contextPath}/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css" rel="stylesheet">
        <link href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet" type="text/css">
        <!-- Bootstrap 2.3.1 -->

        <script src="${pageContext.request.contextPath}/library/jquery/jquery-3.7.1.min.js"></script>
        <script src="${pageContext.request.contextPath}/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js"></script>
        <script src="${pageContext.request.contextPath}/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js"></script>

        <script>
            function setfocus() {
                document.searchprovider.keyword.focus();
                document.searchprovider.keyword.select();
            }

            function onsub() {
                var keyword = document.searchprovider.keyword.value;
                var keywordLowerCase = keyword.toLowerCase();
                document.searchprovider.keyword.value = keywordLowerCase;

            }
        </script>
        <script>
            jQuery(document).ready(function () {
                jQuery('#tblResults').DataTable({
                    "language": {
                        "url": "<%=request.getContextPath() %>/library/DataTables/i18n/<fmt:message key="global.i18n.datatablescode"/>.json"
                    }
                });
            });
        </script>
    <link rel="stylesheet" href="<%=request.getContextPath() %>/css/fontawesome-all.min.css">

    </head>

    <%
        //Defaults
        String strOffset = "0";
        String strLimit = "10000";

        //OFFSET
        if (request.getParameter("limit1") != null)
            strOffset = request.getParameter("limit1");
        //LIMIT
        if (request.getParameter("limit2") != null)
            strLimit = request.getParameter("limit2");

        String keyword = request.getParameter("keyword") != null ? request.getParameter("keyword") : "";
        String orderBy = request.getParameter("orderby");
        String searchMode = request.getParameter("search_mode");
        if (searchMode == null)
            searchMode = "search_name";
        if (orderBy == null)
            orderBy = "last_name";

        String searchStatus = ("All".equalsIgnoreCase(request.getParameter("search_status")) ? null : request.getParameter("search_status"));

        int offset = Integer.parseInt(strOffset);
        int limit = Integer.parseInt(strLimit);
    %>
    <body onLoad="setfocus()">

    <h4>
        <i class="fa-solid fa-magnifying-glass" title="<fmt:message key='admin.providersearchresults.iconTitle'/>"></i>&nbsp;<fmt:message key="admin.providersearchresults.description"/></h4>

    <form method="post" action="${pageContext.request.contextPath}/admin/ViewProviderSearchResults" name="searchprovider" onsubmit="return onsub()">
        <div class="card card-body bg-body-tertiary">
            <table style="width:100%">
                <tr>
                    <td rowspan="2" style="text-align:right; vertical-align:middle">
                        <b class="blue-text"><i><fmt:message key="admin.search.formSearchCriteria"/></i>
                    </td>
                    <td style="white-space: nowrap;">
                        <input type="radio" <%=searchMode.equals("search_name")?"checked":""%> name="search_mode"
                               value="search_name" onclick="document.forms['searchprovider'].keyword.focus();">
                        <fmt:message key="admin.providersearch.formLastName"/>
                    </td>
                    <td style="white-space: nowrap;">
                        <input type="radio"    <%=searchMode.equals("search_providerno")?"checked":""%>
                               name="search_mode"
                               value="search_providerno" onclick="document.forms['searchprovider'].keyword.focus();">
                        <fmt:message key="admin.provider.formProviderNo"/>
                    </td>
                    <td style="white-space: nowrap;">
                        <input type="radio" name="search_status" value="All" <%=searchStatus == null ? "checked" : ""%>>
                        <fmt:message key="admin.providersearch.formAllStatus"/>
                        <br/>
                        <input type="radio" name="search_status"
                               value="1" <%="1".equals(searchStatus) ? "checked" : ""%>>
                        <fmt:message key="admin.providersearch.formActiveStatus"/>
                        <br/>
                        <input type="radio" name="search_status"
                               value="0" <%="0".equals(searchStatus) ? "checked" : ""%>>
                        <fmt:message key="admin.providersearch.formInactiveStatus"/>
                    </td>
                    <td style="vertical-align:middle; text-align:left" rowspan="2">
                        <div class="input-group">
                            <input type="text" name="keyword" class="form-control" maxlength="100"
                                   style="height:24px">
                            <button type="submit" name="button" class="btn btn-secondary" style="height:24px"><i
                                    class="fa-solid fa-magnifying-glass" title="<fmt:message key="admin.search.btnSubmit"/>"></i>
                            </button>
                        </div>
                        <input type="hidden" name="orderby" value="last_name">
                        <input type="hidden" name="limit1" value="0">
                        <input type="hidden" name="limit2" value="10000">

                    </td>
                </tr>
            </table>
        </div>
    </form>

    <table>
        <tr>
            <td style="text-align:left"><i><fmt:message key="admin.search.keywords"/></i>
                : <carlos:encode value='<%= keyword %>' context="html"/>
            </td>
        </tr>
    </table>

    <table id="tblResults" style="width:100%" class="table table-hover table-striped table-sm">
        <thead>
        <tr>
            <th style="text-align:center; width:10%">
                <fmt:message key="admin.providersearchresults.ID"/></th>
            <th style="text-align:center; width:20%; white-space: nowrap;">
                <fmt:message key="admin.provider.formLastName"/>,&nbsp;
                <fmt:message key="admin.provider.formFirstName"/></th>
            <th style="text-align:center; width:10%"><fmt:message key="admin.provider.formProviderNo"/></th>
            <th style="text-align:center; width:18%">
                <fmt:message key="admin.provider.formSpecialty"/></th>
            <th style="text-align:center; width:14%">
                <fmt:message key="admin.provider.formTeam"/></th>
            <th style="text-align:center; width:4%">
                <fmt:message key="admin.provider.formSex"/></th>
            <th style="text-align:center; width:14%">
                <fmt:message key="admin.providersearchresults.phone"/></th>
            <th style="text-align:center; width:10%">
                <fmt:message key="admin.provider.formStatus"/></th>
        </tr>
        </thead>
        <tbody>
        <%
            List<ProviderData> providerList = null;
            ProviderDataDao providerDao = SpringUtils.getBean(ProviderDataDao.class);
            UserAdminTargetValidator targetValidator = SpringUtils.getBean(UserAdminTargetValidator.class);
            LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
            boolean filterTargets = !targetValidator.isSuperAdmin(loggedInInfo);
            int scanOffset = offset;
            boolean hasMorePages = false;

            if (searchMode.equals("search_name") || searchMode.equals("search_providerno")) {
                if (!filterTargets) {
                    providerList = searchMode.equals("search_name")
                            ? providerDao.findByProviderName(keyword, searchStatus, limit, offset)
                            : providerDao.findByProviderNo(keyword, searchStatus, limit, offset);
                    hasMorePages = providerList != null && providerList.size() == limit;
                    scanOffset = offset + limit;
                } else {
                    List<ProviderData> filtered = new ArrayList<>();
                    int maxBatches = 10;
                    for (int batch = 0; batch < maxBatches && filtered.size() < limit; batch++) {
                        List<ProviderData> pageRows = searchMode.equals("search_name")
                                ? providerDao.findByProviderName(keyword, searchStatus, limit, scanOffset)
                                : providerDao.findByProviderNo(keyword, searchStatus, limit, scanOffset);
                        if (pageRows == null || pageRows.isEmpty()) {
                            hasMorePages = false;
                            break;
                        }
                        List<String> candidateIds = new ArrayList<>(pageRows.size());
                        for (ProviderData row : pageRows) {
                            candidateIds.add(row.getId());
                        }
                        Set<String> allowedIds = targetValidator.filterAdministrableProviderNos(loggedInInfo, candidateIds);
                        int consumed = 0;
                        for (ProviderData row : pageRows) {
                            consumed++;
                            if (allowedIds.contains(row.getId())) {
                                filtered.add(row);
                                if (filtered.size() == limit) {
                                    break;
                                }
                            }
                        }
                        scanOffset += consumed;
                        hasMorePages = consumed < pageRows.size() || pageRows.size() == limit;
                        if (pageRows.size() < limit) {
                            break;
                        }
                    }
                    providerList = filtered;
                }
            }

            if (providerList != null) {
                if (orderBy.equals("last_name")) {
                    Collections.sort(providerList, ProviderData.LastNameComparator);
                } else if (orderBy.equals("first_name")) {
                    Collections.sort(providerList, ProviderData.FirstNameComparator);
                } else if (orderBy.equals("provider_no")) {
                    Collections.sort(providerList, ProviderData.ProviderNoComparator);
                }
            }

            boolean toggleLine = false;
            int nItems = 0;

            if (providerList == null) {
                out.println("failed!!!");
            } else {

                for (ProviderData provider : providerList) {
                    toggleLine = !toggleLine;
                    nItems++;
        %>
        <!-- getPractionerNo() getPractitionerNoType() getFormattedName() getComments() getBillingNo() getTitle() getEmail() getOhipNo() getAddress() -->
        <tr>
            <td style="text-align:center"><a
                    href='${pageContext.request.contextPath}/admin/ViewProviderUpdateProvider?keyword=<carlos:encode value='<%= provider.getId() %>' context="uriComponent"/>'><carlos:encode value='<%= provider.getId() %>' context="html"/>
            </a></td>
            <td><carlos:encode value='<%= (provider.getLastName() == null ? "" : provider.getLastName()) + ", " + (provider.getFirstName() == null ? "" : provider.getFirstName()) %>' context="html"/>
            </td>
            <td style="text-align:center"><carlos:encode value='<%= provider.getOhipNo() == null ? "" : provider.getOhipNo() %>' context="html"/>
            </td>
            <td><carlos:encode value='<%= provider.getSpecialty() == null ? "" : provider.getSpecialty() %>' context="html"/>
            </td>
            <td><carlos:encode value='<%= provider.getTeam() == null ? "" : provider.getTeam() %>' context="html"/>
            </td>
            <td style="text-align:center"><carlos:encode value='<%= provider.getSex() == null ? "" : provider.getSex() %>' context="html"/>
            </td>
            <td><carlos:encode value='<%= provider.getPhone() == null ? "" : provider.getPhone() %>' context="html"/>
            </td>
            <td><%= (provider.getStatus() != null) ? ("1".equals(provider.getStatus()) ? "Active" : "Inactive") : "" %>
            </td>
        </tr>
        <%
                }
            }
        %>
        </tbody>
    </table>

    <br>
    <%
        ProviderSearchNavigation navigation = ProviderSearchNavigation.at(offset, limit, request.getParameter("pageStarts"));
        int nLastPage = navigation.previousOffset();
        String searchStatusQ = (searchStatus != null) ? "&search_status=" + SafeEncode.forUriComponent(searchStatus) : "";
        if (nLastPage >= 0) {
    %> <a
            href="${pageContext.request.contextPath}/admin/ViewProviderSearchResults?keyword=<carlos:encode value='<%= keyword %>' context="uriComponent"/>&search_mode=<carlos:encode value='<%= searchMode %>' context="uriComponent"/><%= searchStatusQ %>&orderby=<carlos:encode value='<%= orderBy %>' context="uriComponent"/>&limit1=<%=nLastPage%>&limit2=<%=limit%>&pageStarts=<%=SafeEncode.forUriComponent(navigation.previousHistory())%>"><fmt:message key="admin.providersearchresults.btnLastPage"/></a> | <%
        }
        if (hasMorePages && scanOffset > offset) {
    %> <a
            href="${pageContext.request.contextPath}/admin/ViewProviderSearchResults?keyword=<carlos:encode value='<%= keyword %>' context="uriComponent"/>&search_mode=<carlos:encode value='<%= searchMode %>' context="uriComponent"/><%= searchStatusQ %>&orderby=<carlos:encode value='<%= orderBy %>' context="uriComponent"/>&limit1=<%=scanOffset%>&limit2=<%=limit%>&pageStarts=<%=SafeEncode.forUriComponent(navigation.nextHistory())%>"><fmt:message key="admin.providersearchresults.btnNextPage"/></a> <%
        }
    %>
    <p><fmt:message key="admin.providersearchresults.msgClickForEditing"/></p>
    </center>
    </body>
</html>
