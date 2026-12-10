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

<%--
    Provider schedule landing view.

    Direct requests must arrive through ViewProviderControl2Action so the shared provider gate can
    verify an authenticated session and _appointment read privilege before this legacy JSP executes.
    Do not expose this file through a public filter or container welcome mapping.
--%>

<%@page import="io.github.carlos_emr.carlos.utility.MiscUtils" %>
<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ taglib uri="/WEB-INF/caisi-tag.tld" prefix="caisi" %>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ page import="io.github.carlos_emr.carlos.PMmodule.web.utils.UserRoleUtils" %>
<%@ page import="io.github.carlos_emr.carlos.managers.SecurityInfoManager" %>
<%@ page import="io.github.carlos_emr.carlos.providers.gate.ProviderAppointmentReadGate" %>
<%@ page import="io.github.carlos_emr.carlos.sec.SessionEndedDuringRequest" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SessionConstants" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="java.util.*, io.github.carlos_emr.carlos.util.*"
         errorPage="/WEB-INF/jsp/error/errorpage.jsp" buffer="64kb" %>
<%@ page import="io.github.carlos_emr.CarlosProperties" %>
<%@ page import="io.github.carlos_emr.carlos.util.UtilDict" %>

<caisi:isModuleLoad moduleName="caisi">
    <%
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (request.getParameter(SessionConstants.CURRENT_PROGRAM_ID) != null) {
            session.setAttribute(SessionConstants.CURRENT_PROGRAM_ID, request.getParameter(SessionConstants.CURRENT_PROGRAM_ID));
        }
    %>
</caisi:isModuleLoad>

<%
    SecurityInfoManager providerControlSecurityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
    LoggedInInfo providerControlLoggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    if (session.getAttribute("userrole") == null || providerControlLoggedInInfo == null
            || providerControlLoggedInInfo.getLoggedInProviderNo() == null) {
        if (SessionEndedDuringRequest.sessionEnded(request)) {
            // A logout (another tab, a teardown) ended the session after LoginFilter let this
            // request in, so the page was handed a new, empty one: an ordinary sign-out, not a fault.
            // Straight to the sign-in page, not /logoutPage: its logout POST would act on whatever
            // session the browser holds by then and end a sign-in made since in another tab.
            MiscUtils.getLogger().info("Session ended before the schedule rendered; sending the user to log in again");
            response.sendRedirect(request.getContextPath() + "/index");
        } else {
            MiscUtils.getLogger().error("userrole is null? logging user out");
            response.sendRedirect(request.getContextPath() + "/logoutPage");
        }
        return;
    }
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");

    if (OscarRoleObjectPrivilege.hasExactActiveRole(
            providerControlSecurityInfoManager, providerControlLoggedInInfo, UserRoleUtils.Roles.er_clerk.name())) {
        response.sendRedirect(request.getContextPath() + "/provider/ViewErClerk");
        return;
    }

    if (OscarRoleObjectPrivilege.hasExactActiveRole(
            providerControlSecurityInfoManager, providerControlLoggedInInfo, "Vaccine Provider")) {
        response.sendRedirect(request.getContextPath() + "/provider/ViewVaccineProvider");
        return;
    }

    if (!ProviderAppointmentReadGate.hasAccess(providerControlSecurityInfoManager, providerControlLoggedInInfo)) {
        MiscUtils.getLogger().error("missing appointment read privilege? logging user out");
        response.sendRedirect(request.getContextPath() + "/logoutPage");
        return;
    }
%>

<security:oscarSec roleName="<%=roleName$%>" objectName="_appointment" rights="r" reverse="<%=true%>">
    <%
        if (true) {
            MiscUtils.getLogger().error("wrong role? logging user out");
            response.sendRedirect(request.getContextPath() + "/logoutPage");
            return;
        }
    %>
</security:oscarSec>

<%
    if (session.getAttribute("user") == null) {
        MiscUtils.getLogger().error("missing session user? logging user out");
        response.sendRedirect(request.getContextPath() + "/logoutPage");
        return;
    }

    //preserving context for new ui this is temp until schedule is created in new ui
    String router = "";
    String record = "";
    String module = "";
    //retained date as well

    if (request.getParameter("record") != null) {
        record = "record=" + request.getParameter("record");
    }

    if (request.getParameter("module") != null) {
        module = "module=" + request.getParameter("module");
    }

    if (!record.equals("") && !module.equals("")) {
        router = "&" + record + "&" + module;
    } else if (record.equals("") && !module.equals("")) {
        router = "&" + module;
    }
    //preserving context ---end

    if (request.getParameter("year") == null && request.getParameter("month") == null && request.getParameter("day") == null && request.getParameter("displaymode") == null && request.getParameter("dboperation") == null) {
        GregorianCalendar now = new GregorianCalendar();
        int nowYear = now.get(Calendar.YEAR);
        int nowMonth = now.get(Calendar.MONTH) + 1; //be care for the month +-1
        int nowDay = now.get(Calendar.DAY_OF_MONTH);
        CarlosProperties props = CarlosProperties.getInstance();
        String caisiView = null;
        caisiView = request.getParameter("GoToCaisiViewFromOscarView");
        boolean viewAll_bool = true;  // false, restore original schedule view on appointment screen

        if (props.getProperty("default_schedule_viewall", "").startsWith("false"))
            viewAll_bool = false;

        if (caisiView != null && "true".equals(caisiView)) {
            if (viewAll_bool) {
                response.sendRedirect(request.getContextPath() + "/provider/providercontrol?GoToCaisiViewFromOscarView=true&year=" + nowYear + "&month=" + (nowMonth) + "&day=" + (nowDay) + "&view=0&displaymode=day&dboperation=searchappointmentday&viewall=1");
                return;
            } else {
                response.sendRedirect(request.getContextPath() + "/provider/providercontrol?GoToCaisiViewFromOscarView=true&year=" + nowYear + "&month=" + (nowMonth) + "&day=" + (nowDay) + "&view=0&displaymode=day&dboperation=searchappointmentday&viewall=0");
                return;
            }
        }
        if (viewAll_bool) {

            response.sendRedirect(request.getContextPath() + "/provider/providercontrol?year=" + nowYear + "&month=" + (nowMonth) + "&day=" + (nowDay) + "&view=0&displaymode=day&dboperation=searchappointmentday&viewall=1" + router);
            return;
        } else {
            response.sendRedirect(request.getContextPath() + "/provider/providercontrol?year=" + nowYear + "&month=" + (nowMonth) + "&day=" + (nowDay) + "&view=0&displaymode=day&dboperation=searchappointmentday&viewall=0" + router);
            return;
        }

    }

    //associate each operation with an output JSP file - displaymode
    // RequestDispatcher.include() below takes paths relative to the servlet
    // context root — do NOT prepend request.getContextPath() here.
    String[][] opToFile = new String[][]{
            {"day", "/WEB-INF/jsp/provider/appointmentprovideradminday.jsp"},
            {"month", "/WEB-INF/jsp/provider/appointmentprovideradminmonth.jsp"},
            {"addstatus", "/provider/AddStatus"},
            {"updatepreference", "/provider/ViewProviderUpdatePreference"},
            {"displaymygroup", "/provider/ViewProviderDisplayMyGroup"},
            {"encounter", "providerencounter.jsp"},
            {"encountersingle", "/provider/ViewProviderEncounterSingle"},
            {"saveencounter", "providersaveencounter.jsp"},
            {"savebill", "providersavebill.jsp"},
            {"savedemographicaccessory", "/provider/SaveDemographicAccessory"},
            {"savedeletetemplate", "providertemplate.jsp"},
            {"ar1", "formar1_99_12.jsp"},
            {"ar2", "formar2_99_08.jsp"},
            // Read-only views. Saving and deleting group members are POSTed straight to
            // provider/SaveMyGroup and provider/DeleteMyGroupMembers: a redirect issued from an
            // included page is ignored, so the former savemygroup mode left a blank page (#4515).
            {"newgroup", "/provider/ViewProviderNewGroup"}

    };

    // create an operation-to-file dictionary
    UtilDict opToFileDict = new UtilDict();
    opToFileDict.setDef(opToFile);

    // create a request parameter name-to-value dictionary
    UtilDict requestParamDict = new UtilDict();
    requestParamDict.setDef(request);

    // get operation name from request
    String operation = requestParamDict.getDef("displaymode", "");

    // Day/month stay as WEB-INF JSP includes because Struts action includes render empty
    // under the response-buffering filter chain; keep the shared appointment gate above.
    String includeTarget = opToFileDict.getDef(operation, "");
    // Only fixed, supported display modes may reach a server-side include.
    // The retired history/vary modes and unknown values must not fall back to
    // an empty dispatcher target or include a path supplied by the request.
    if (includeTarget.isEmpty()) {
        response.sendError(404);
        return;
    }
    boolean statusRequest = "addstatus".equals(operation);
    // RequestNegotiation.isAjax, not an exact match: CSRFGuard's client script appends its own
    // marker to whatever jQuery set, so the real header is "XMLHttpRequest, OWASP CSRFGuard
    // Project". Missing it left this reply as text/html, which the response-decorating filters
    // then append their script blocks to — the caller renders the body as the status text.
    boolean ajaxStatusRequest = statusRequest
      && io.github.carlos_emr.carlos.utility.RequestNegotiation.isAjax(request);
    if (ajaxStatusRequest) {
        response.setContentType("text/plain;charset=UTF-8");
    }
    request.getRequestDispatcher(includeTarget).include(request, response);
    if (statusRequest) {
        Object status = request.getAttribute("providerAddStatusHttpStatus");
        if (status instanceof Integer) {
            response.sendError((Integer) status);
        } else if (ajaxStatusRequest) {
            response.setContentType("text/plain;charset=UTF-8");
        } else {
            Object redirectTarget = request.getAttribute("providerAddStatusRedirectTarget");
            if (redirectTarget instanceof String) {
                response.sendRedirect((String) redirectTarget);
            }
        }
    }
%>
