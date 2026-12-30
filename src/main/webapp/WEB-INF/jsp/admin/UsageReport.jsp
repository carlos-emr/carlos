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
    Provider usage report with patient demographics and activity counts for an inclusive date range.
    Parameters: providerNo, startDate, endDate. Access is restricted to administration.
    The Billing figure counts Ontario invoices and reads "n/a" on any other billing region.
    DAO-specific date boundaries include the entire selected end date; percentages use two decimals.
    @since 2026-10-02
--%>
<%@ page import="io.github.carlos_emr.carlos.report.UsageReportSupport" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin,_admin.reporting" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin&type=_admin.reporting");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.DemographicDao" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.Demographic" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.Provider" %>
<%@page import="io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="java.util.List" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao" %>
<%@page import="io.github.carlos_emr.carlos.util.*" %>
<%@page import="java.util.Date" %>
<%@page import="io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.BillingDao" %>

<%@page import="io.github.carlos_emr.carlos.commn.dao.DrugDao" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao" %>

<%@page import="io.github.carlos_emr.carlos.managers.TicklerManager" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.CustomFilter" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.DocumentDao" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao" %>
<%@ page import="io.github.carlos_emr.carlos.util.UtilDateUtilities" %>
<%@ include file="/taglibs.jsp" %>
<c:set var="ctx" value="${pageContext.request.contextPath}" scope="request"/>
<link href="${ctx}/library/flatpickr/flatpickr.min.css" rel="stylesheet">
<script src="${ctx}/library/flatpickr/flatpickr.min.js"></script>

<div class="pb-2 mt-4 mb-3 border-bottom">
    <h4><fmt:message key="admin.UsageReport.title"/></h4>
</div>

<%
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

    BillingONCHeader1Dao billingONCHeader1Dao = SpringUtils.getBean(BillingONCHeader1Dao.class);
    String providerNo = request.getParameter("providerNo");

    OscarAppointmentDao appointmentDao = (OscarAppointmentDao) SpringUtils.getBean(OscarAppointmentDao.class);
    CaseManagementNoteDAO caseManagementNoteDao = (CaseManagementNoteDAO) SpringUtils.getBean(CaseManagementNoteDAO.class);
    BillingDao billingDAO = (BillingDao) SpringUtils.getBean(BillingDao.class);
    DrugDao drugDao = (DrugDao) SpringUtils.getBean(DrugDao.class);
    ProviderInboxRoutingDao providerInboxRoutingDao = (ProviderInboxRoutingDao) SpringUtils.getBean(ProviderInboxRoutingDao.class);
    TicklerManager ticklerManager = SpringUtils.getBean(TicklerManager.class);
    DocumentDao documentDao = (DocumentDao) SpringUtils.getBean(DocumentDao.class);
    ProviderDao providerDao = (ProviderDao) SpringUtils.getBean(ProviderDao.class);

    List<Provider> providers = providerDao.getActiveProviders();
%>
<form class="card card-body bg-body-tertiary" action="${ctx}/admin/ViewUsageReport"
      id="usageForm">
    <fieldset>
        <h4>
            <fmt:message key="admin.UsageReport.heading"/> <br> <small><fmt:message key="admin.UsageReport.instructions"/></small>
        </h4>
        <div class="mb-3">
            <label class="form-label"><fmt:message key="admin.UsageReport.provider"/></label>
            <div>

                <select name="providerNo">
                    <%
                        for (Provider provider : providers) {
                            String selected = new String();
                            if (providerNo != null
                                    && providerNo.equals(provider.getProviderNo())) {
                                selected = " selected=\"selected\" ";
                            }
                    %>
                    <option value="<carlos:encode value='<%= provider.getProviderNo() == null ? "" : provider.getProviderNo() %>' context="htmlAttribute"/>" <%=selected%>><carlos:encode value='<%= provider.getFormattedName() == null ? "" : provider.getFormattedName() %>' context="html"/>
                    </option>
                    <%
                        }
                    %>
                </select>
            </div>
        </div>
        <div class="mb-3">
            <label class="form-label"><fmt:message key="admin.UsageReport.startDate"/></label>
            <div>
                <input type="text" id="startDate" name="startDate"
                       value="<carlos:encode value='<%= request.getParameter("startDate") != null ? request
					.getParameter("startDate") : "" %>' context="htmlAttribute"/>"/><%-- nosemgrep: java.jsp.jsp-scriptlet-xss.jsp-scriptlet-xss --%>
            </div>
        </div>
        <div class="mb-3">
            <label class="form-label"><fmt:message key="admin.UsageReport.endDate"/></label>
            <div>
                <input type="text" id="endDate" name="endDate"
                       value="<carlos:encode value='<%= request.getParameter("endDate") != null ? request
					.getParameter("endDate") : "" %>' context="htmlAttribute"/>"/><%-- nosemgrep: java.jsp.jsp-scriptlet-xss.jsp-scriptlet-xss --%>
            </div>
        </div>
        <div class="mb-3">
            <hr>
            <div>
                <button type="submit" class="btn btn-primary"><fmt:message key="admin.UsageReport.runReport"/></button>
            </div>
        </div>
    </fieldset>
</form>

<%
    if (providerNo != null) {
        DemographicDao demographicDao = (DemographicDao) SpringUtils
                .getBean(DemographicDao.class);
        List<Demographic> demoList = demographicDao
                .getDemographicByProvider(providerNo);

        int total = demoList.size();
        int a0to19 = 0;
        int a0to19m = 0;
        int a0to19f = 0;

        int a20to44 = 0;
        int a20to44m = 0;
        int a20to44f = 0;

        int a45to64 = 0;
        int a45to64m = 0;
        int a45to64f = 0;

        int a65to84 = 0;
        int a65to84m = 0;
        int a65to84f = 0;

        int a85plus = 0;
        int a85plusm = 0;
        int a85plusf = 0;

        for (Demographic demo : demoList) {
            int age = demo.getAgeInYears();
            String sex = demo.getSex();

            if (age <= 19) {
                a0to19++;
                a0to19m = checkMale(sex, a0to19m);
                a0to19f = checkFemale(sex, a0to19f);
            } else if (age >= 20 && age <= 44) {
                a20to44++;
                a20to44m = checkMale(sex, a20to44m);
                a20to44f = checkFemale(sex, a20to44f);
            } else if (age >= 45 && age <= 64) {
                a45to64++;
                a45to64m = checkMale(sex, a45to64m);
                a45to64f = checkFemale(sex, a45to64f);
            } else if (age >= 65 && age <= 84) {
                a65to84++;
                a65to84m = checkMale(sex, a65to84m);
                a65to84f = checkFemale(sex, a65to84f);
            } else {
                a85plus++;
                a85plusm = checkMale(sex, a85plusm);
                a85plusf = checkFemale(sex, a85plusf);
            }
        }

        Date startDate = null;
        Date endDate = null;

        try {
            startDate = UtilDateUtilities.StringToDate(request.getParameter("startDate"));
            endDate = UtilDateUtilities.StringToDate(request.getParameter("endDate"));
        } catch (Exception e) {
            startDate = null;
            endDate = null;
        }

        Date exclusiveEndDate = UsageReportSupport.exclusiveEnd(endDate);
        endDate = UsageReportSupport.inclusiveEnd(endDate);
        int scheduledAppts = appointmentDao.findByDateRangeAndProvider(startDate, exclusiveEndDate, providerNo).size();
        // Counted from the Ontario bill header, which only an Ontario schema has: null (shown as
        // not available) on any other billing region, where asking for it answered HTTP 500.
        Integer billing = UsageReportSupport.billedPatientCount(billingONCHeader1Dao, providerNo, startDate, endDate);
        int encounterNote = caseManagementNoteDao.getNoteCountForProviderForDateRange(providerNo, startDate, endDate);
        int problemList = caseManagementNoteDao.getNoteCountForProviderForDateRangeWithIssueId(providerNo, startDate, endDate, "Concerns");
        int storedDocuments = documentDao.getNumberOfDocumentsAttachedToAProviderDemographics(providerNo, startDate, endDate);
        int rxNewRenewals = drugDao.getNumberOfDemographicsWithRxForProvider(providerNo, startDate, endDate, true);
        int useOfRemindersAlerts = caseManagementNoteDao.getNoteCountForProviderForDateRangeWithIssueId(providerNo, startDate, endDate, "Reminders");
        CustomFilter customFilter = new CustomFilter();
        customFilter.setProvider(providerNo);
        customFilter.setStartDate(startDate);
        customFilter.setEndDate(endDate);
        useOfRemindersAlerts += ticklerManager.getTicklers(loggedInInfo, customFilter).size();

        long labs = providerInboxRoutingDao.countLabsReceivedByProvider(providerNo, startDate, exclusiveEndDate);
%>

<fieldset>
    <legend><fmt:message key="admin.UsageReport.practiceProfile"/></legend>

    <dl class="row">
        <dt><fmt:message key="admin.UsageReport.practiceSize"/></dt>
        <dd>
            <span class="badge text-bg-secondary"><%=demoList.size()%></span>
        </dd>
    </dl>

    <h5><fmt:message key="admin.UsageReport.ageGenderDistribution"/></h5>
    <table class="table table-bordered table-striped table-sm table-hover">
        <thead>
        <tr>
            <th><fmt:message key="admin.UsageReport.ageGroupYears"/></th>
            <th><fmt:message key="admin.UsageReport.percentage"/></th>
            <th><fmt:message key="admin.UsageReport.male"/></th>
            <th><fmt:message key="admin.UsageReport.female"/></th>
        </tr>
        </thead>
        <tbody>
        <tr>
            <td>0 -19</td>
            <td><%=divide(total, a0to19)%>%</td>
            <td><%=divide(a0to19, a0to19m)%>%</td>
            <td><%=divide(a0to19, a0to19f)%>%</td>
        </tr>
        <tr>
            <td>20-44</td>
            <td><%=divide(total, a20to44)%>%</td>
            <td><%=divide(a20to44, a20to44m)%>%</td>
            <td><%=divide(a20to44, a20to44f)%>%</td>
        </tr>
        <tr>
            <td>45-64</td>
            <td><%=divide(total, a45to64)%>%</td>
            <td><%=divide(a45to64, a45to64m)%>%</td>
            <td><%=divide(a45to64, a45to64f)%>%</td>
        </tr>
        <tr>
            <td>65-84</td>
            <td><%=divide(total, a65to84)%>%</td>
            <td><%=divide(a65to84, a65to84m)%>%</td>
            <td><%=divide(a65to84, a65to84f)%>%</td>
        </tr>
        <tr>
            <td>85+</td>
            <td><%=divide(total, a85plus)%>%</td>
            <td><%=divide(a85plus, a85plusm)%>%</td>
            <td><%=divide(a85plus, a85plusf)%>%</td>
        </tr>
        </tbody>
    </table>


    <h5><fmt:message key="admin.UsageReport.scheduledAppts"/></h5>

    <table class="table table-bordered table-striped table-sm table-hover tooltips">
        <thead>
        <tr>
            <th><fmt:message key="admin.UsageReport.scheduledAppts"/></th>
            <th><a data-bs-toggle="tooltip"
                   data-bs-title="<fmt:message key='admin.UsageReport.tip.billing'/>"><fmt:message key="admin.UsageReport.billing"/></a>
            </th>
            <th><a data-bs-toggle="tooltip"
                   data-bs-title="<fmt:message key='admin.UsageReport.tip.encounterNote'/>"><fmt:message key="admin.UsageReport.encounterNote"/></a></th>
            <th><a data-bs-toggle="tooltip"
                   data-bs-title="<fmt:message key='admin.UsageReport.tip.problemList'/>"><fmt:message key="admin.UsageReport.problemList"/></a></th>
            <th><a data-bs-toggle="tooltip"
                   data-bs-title="<fmt:message key='admin.UsageReport.tip.storedDocuments'/>"><fmt:message key="admin.UsageReport.storedDocuments"/></a></th>
            <th><fmt:message key="admin.UsageReport.rxNewRenewals"/></th>
            <th><a data-bs-toggle="tooltip"
                   data-bs-title="<fmt:message key='admin.UsageReport.tip.useOfRemindersAlerts'/>"><fmt:message key="admin.UsageReport.useOfRemindersAlerts"/></a></th>
            <th><a data-bs-toggle="tooltip"
                   data-bs-title="<fmt:message key='admin.UsageReport.tip.labs'/>"><fmt:message key="admin.UsageReport.labs"/></a>
            </th>
        </tr>
        </thead>
        <tbody>
        <tr>
            <td><%=scheduledAppts%>
            </td>
            <% if (billing != null) { %>
            <td><%=billing%>
            </td>
            <% } else { %>
            <fmt:message key="admin.UsageReport.tip.billingNotAvailable" var="billingNotAvailableTip"/>
            <td title="${carlos:forHtmlAttribute(billingNotAvailableTip)}"><fmt:message key="admin.UsageReport.billingNotAvailable"/>
            </td>
            <% } %>
            <td><%=encounterNote%>
            </td>
            <td><%=problemList%>
            </td>
            <td><%=storedDocuments%>
            </td>
            <td><%=rxNewRenewals%>
            </td>
            <td><%=useOfRemindersAlerts%>
            </td>
            <td><%=labs%>
            </td>
        </tr>
        </tbody>
    </table>
</fieldset>

<%
    }
%>

<script>
    flatpickr("#startDate", {dateFormat: "Y-m-d", allowInput: true});
    flatpickr("#endDate", {dateFormat: "Y-m-d", allowInput: true});
    $(document).ready(function () {
        $('#usageForm').validate({
            rules: {
                startDate: {
                    required: true,
                    oscarDate: true
                },
                endDate: {
                    required: true,
                    oscarDate: true
                }
            }
        });
    });

    // initialiaze toolstips
    document.querySelectorAll('.tooltips a[data-bs-toggle="tooltip"]').forEach(function(el) { new bootstrap.Tooltip(el); });

    registerFormSubmit('usageForm', 'dynamic-content');
</script>

<%!
    String divide(int total, int count) {
        return UsageReportSupport.percentage(total, count);
    }

    int checkMale(String sex, int count) {
        if ("M".equalsIgnoreCase(sex)) {
            return (1 + count);
        }
        return count;
    }

    int checkFemale(String sex, int count) {
        if ("F".equalsIgnoreCase(sex)) {
            return (1 + count);
        }
        return count;
    }
%>
