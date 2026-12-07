<%--


    Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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

    This software was written for
    Centre for Research on Inner City Health, St. Michael's Hospital,
    Toronto, Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_report" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_report");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@page import="org.apache.commons.lang3.time.DateFormatUtils" %>
<%@page import="java.text.SimpleDateFormat" %>
<%@page import="io.github.carlos_emr.carlos.PMmodule.model.Program" %>
<%@page import="java.util.HashSet" %>
<%@page import="org.apache.commons.lang3.StringUtils" %>
<%@page import="io.github.carlos_emr.carlos.PMmodule.service.ProgramManager" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.Provider" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="io.github.carlos_emr.carlos.managers.ProviderManager2" %>
<%@page import="java.util.Date" %>
<%@page import="java.util.List" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.CdsFormOption" %>
<%@page import="io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao" %>
<%@page import="io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO" %>
<%@page import="io.github.carlos_emr.carlos.PMmodule.service.ProgramFacilityScopeResolver" %>
<%@page import="io.github.carlos_emr.carlos.commn.IsPropertiesOn" %>
<%@page import="io.github.carlos_emr.carlos.commn.ProviderScopeResolver" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.ProviderDataDao" %>
<%@page import="io.github.carlos_emr.carlos.managers.SecurityInfoManager" %>
<%@page import="java.util.Optional" %>
<%@page import="java.util.Set" %>
<%@page import="io.github.carlos_emr.carlos.web.Cds4ReportUIBean" %>
<%
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    ProviderManager2 providerManager = (ProviderManager2) SpringUtils.getBean(ProviderManager2.class);
    ProgramManager programManager = (ProgramManager) SpringUtils.getBean(ProgramManager.class);
    ProgramDao programDao = SpringUtils.getBean(ProgramDao.class);
    ProgramProviderDAO programProviderDAO = SpringUtils.getBean(ProgramProviderDAO.class);
    SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    Integer currentFacilityId = ProgramFacilityScopeResolver.requireCurrentFacilityId(loggedInInfo);
    Set<Integer> authorizedProgramIds = ProgramFacilityScopeResolver.resolveAuthorizedProgramIds(
            loggedInInfo, programProviderDAO, programDao);
    Optional<Set<String>> allowedProviders = ProviderScopeResolver.resolveAllowedProviderNos(
            securityInfoManager,
            () -> SpringUtils.getBean(ProviderDataDao.class),
            loggedInInfo,
            false,
            IsPropertiesOn::isMultisitesEnable);

    SimpleDateFormat sdf = new SimpleDateFormat(DateFormatUtils.ISO_DATE_FORMAT.getPattern());
    Date startDate = sdf.parse(request.getParameter("startDate"));
    Date endDateInclusive = sdf.parse(request.getParameter("endDate"));


    String functionalCentreId = request.getParameter("functionalCentreId");

    // null for none selected, array of providerIds if selected
    String[] providerIdList = request.getParameterValues("providerIds");
    if (providerIdList != null) {
        for (String providerId : providerIdList) {
            if (!ProviderScopeResolver.isProviderInScope(allowedProviders, providerId)) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                return;
            }
        }
    }
    String[] programIdListTemp = request.getParameterValues("programIds");
    HashSet<Integer> programIds = null;
    if (programIdListTemp != null && programIdListTemp.length > 0) {
        programIds = new HashSet<Integer>();

        for (String s : programIdListTemp) {
            s = StringUtils.trimToNull(s);
            if (s != null) {
                Integer parsedProgramId = Integer.valueOf(s);
                Program requestedProgram = programDao.getProgram(parsedProgramId);
                if (!ProgramFacilityScopeResolver.isProgramAuthorized(requestedProgram, currentFacilityId, authorizedProgramIds)) {
                    response.sendError(HttpServletResponse.SC_FORBIDDEN);
                    return;
                }
                programIds.add(parsedProgramId);
            }
        }
    }

    Cds4ReportUIBean cds4ReportUIBean = new Cds4ReportUIBean(loggedInInfo, functionalCentreId, startDate, endDateInclusive, providerIdList, programIds);

    List<CdsFormOption> cdsFormOptions = Cds4ReportUIBean.getCdsFormOptions();

    StringBuilder providerNamesList = new StringBuilder();
    if (providerIdList != null && providerIdList.length > 0) {
        for (String providerId : providerIdList) {
            Provider provider = providerManager.getProvider(loggedInInfo, providerId);
            if (provider != null) {
                providerNamesList.append(provider.getFormattedName()).append(" (").append(provider.getProviderNo()).append("), ");
            }
        }
    }

    StringBuilder programNamesList = new StringBuilder();
    if (programIds != null) {
        for (Integer programId : programIds) {
            Program program = programManager.getProgram(programId);
            if (ProgramFacilityScopeResolver.isProgramAuthorized(program, currentFacilityId, authorizedProgramIds)) {
                programNamesList.append(program.getName()).append(" (").append(program.getType()).append("), ");
            }
        }
    }
%>

<h3>CDS Report</h3>
<span style="font-weight:bold">Functional Centre : </span><%=cds4ReportUIBean.getFunctionalCentreDescription()%>
<br/>
<span style="font-weight:bold">Dates : </span><%=cds4ReportUIBean.getDateRangeForDisplay()%>
<br/>

<%
    if (providerIdList != null) {
%>
<span style="font-weight:bold">Providers : </span><carlos:encode value='<%= providerNamesList.toString() %>' context="html"/>
<br/>
<%
    }

    if (programIds != null) {
%>
<span style="font-weight:bold">Programs : </span><carlos:encode value='<%= programNamesList.toString() %>' context="html"/>
<br/>
<%
    }
%>

<table class="table table-bordered table-striped table-hover">
    <thead>
    <tr>
        <th>CDS Category ID</th>
        <th>CDS Category Description</th>
        <th>Multi<br/>Admn</th>
        <%
            for (int i = 0; i < Cds4ReportUIBean.NUMBER_OF_COHORT_BUCKETS; i++) {
        %>
        <th>Coh<br/><%=i%>
        </th>
        <%
            }
        %>
        <th>Coh<br/>Total</th>
    </tr>
    </thead>
    <tbody>
    <%
        for (CdsFormOption cdsFormOption : cdsFormOptions) {
            int[] dataRow = cds4ReportUIBean.getDataRow(cdsFormOption);
    %>
    <tr>
        <td><carlos:encode value='<%= cdsFormOption.getCdsDataCategory() %>' context="html"/>
        </td>
        <td><carlos:encode value='<%= cdsFormOption.getCdsDataCategoryName() %>' context="html"/>
        </td>
        <%
            for (int dataElement : dataRow) {
        %>
        <td><%=dataElement == -1 ? "N/A" : String.valueOf(dataElement)%>
        </td>
        <%
            }
        %>
        <td><%=Cds4ReportUIBean.getCohortTotal(dataRow)%>
        </td>
    </tr>
    <%
        }
    %>
    </tbody>
</table>