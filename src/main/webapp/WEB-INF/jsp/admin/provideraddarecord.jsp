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
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    String curProvider_no = (String) session.getAttribute("user");

    boolean isSiteAccessPrivacy = false;
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin,_admin.userAdmin" rights="w" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin&type=_admin.userAdmin");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>


<security:oscarSec objectName="_site_access_privacy" roleName="<%=roleName$%>" rights="r" reverse="false">
    <%isSiteAccessPrivacy = true; %>
</security:oscarSec>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>

<%@ page import="java.sql.*, java.util.*, io.github.carlos_emr.*" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ page import="io.github.carlos_emr.carlos.log.LogAction,io.github.carlos_emr.carlos.log.LogConst" %>
<%@ page import="io.github.carlos_emr.carlos.log.*" %>

<%@page import="io.github.carlos_emr.carlos.commn.dao.SiteDao" %>
<%@page import="org.springframework.web.context.support.WebApplicationContextUtils" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.Site" %>

<%@ page import="io.github.carlos_emr.carlos.providers.data.ProviderBillCenter" %>

<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Provider" %>
<%@ page import="io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.ProviderSite" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.ProviderSitePK" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.IsPropertiesOn" %>
<%@ page import="io.github.carlos_emr.MyDateFormat" %>
<%@ page import="io.github.carlos_emr.CarlosProperties" %>
<%@ page import="io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator" %>
<%@ page import="io.github.carlos_emr.carlos.admin.web.ProviderAddSubmission" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%
    if (!"POST".equals(request.getMethod())) {
        response.setHeader("Allow", "POST");
        response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
        return;
    }
    ProviderDao providerDao = (ProviderDao) SpringUtils.getBean(ProviderDao.class);
    ProviderSiteDao providerSiteDao = SpringUtils.getBean(ProviderSiteDao.class);
    UserAdminTargetValidator targetValidator = SpringUtils.getBean(UserAdminTargetValidator.class);
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    if (IsPropertiesOn.isMultisitesEnable() && targetValidator.isSiteScoped(loggedInInfo)) {
        String[] requestedSites = request.getParameterValues("sites");
        if (requestedSites != null) {
            List<Integer> requestedSiteIds = new ArrayList<>();
            for (String rawSite : requestedSites) {
                requestedSiteIds.add(Integer.valueOf(rawSite.trim()));
            }
            if (!targetValidator.mayAssignSites(loggedInInfo, requestedSiteIds)) {
                throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
            }
        }
    }
    boolean alreadyExists = false;
    io.github.carlos_emr.carlos.admin.web.ProviderRecordPhoneForm phoneForm =
            io.github.carlos_emr.carlos.admin.web.ProviderRecordPhoneForm.check(request, true);
    if (phoneForm.refusal(request, response) != null) {
        pageContext.forward("/WEB-INF/jsp/common/phoneFormError.jsp");
        return;
    }
%>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <title><fmt:message key="admin.provideraddrecord.title"/></title>
        <link rel="stylesheet" href="<%= request.getContextPath() %>/web.css">
    </head>

    <body bgproperties="fixed" topmargin="0" leftmargin="0" rightmargin="0">
    <center>
        <table border="0" cellspacing="0" cellpadding="0" width="100%">
            <tr bgcolor="#486ebd">
                <th><font face="Helvetica" color="#FFFFFF">
                    <fmt:message key="admin.provideraddrecord.description"/>
                </font></th>
            </tr>
        </table>
        <%
            boolean isOk = false;
            int retry = 0;
            String curUser_no = (String) session.getAttribute("user");

            Provider p = phoneForm.provider();
            p.setProviderNo(request.getParameter("provider_no"));
            p.setLastName(request.getParameter("last_name"));
            p.setFirstName(request.getParameter("first_name"));
            p.setProviderType(request.getParameter("provider_type"));
            p.setSpecialty(request.getParameter("specialty"));
            p.setTeam(request.getParameter("team"));
            p.setSex(request.getParameter("sex"));
            p.setDob(MyDateFormat.getSysDate(request.getParameter("dob")));
            p.setAddress(request.getParameter("address"));
            p.setEmail(request.getParameter("email"));
            p.setOhipNo(request.getParameter("ohip_no"));
            p.setRmaNo(request.getParameter("rma_no"));
            p.setBillingNo(request.getParameter("billing_no"));
            p.setHsoNo(request.getParameter("hso_no"));
            p.setStatus(request.getParameter("status"));
            p.setProviderActivity(request.getParameter("provider_activity"));
            p.setPractitionerNo(request.getParameter("practitionerNo"));
            p.setPractitionerNoType(request.getParameter("practitionerNoType"));
            p.setLastUpdateUser((String) session.getAttribute("user"));
            p.setLastUpdateDate(new java.util.Date());
            p.setSupervisor(request.getParameter("supervisor"));

//multi-office provide id formalize check, can be turn off on properties multioffice.formalize.providers.id
            boolean isProviderFormalize = true;
            String errMsgProviderFormalize = "admin.provideraddrecord.msgAdditionFailure";
            Integer min_value = 0;
            Integer max_value = 0;

            if (IsPropertiesOn.isProviderFormalizeEnable()) {

                String StrProviderId = request.getParameter("provider_no");
                CarlosProperties props = CarlosProperties.getInstance();

                String[] provider_sites = {};

                // get providers id ranger
                if (request.getParameter("provider_type").equalsIgnoreCase("doctor")) {
                    //providers is doctor, get providers id range from Property
                    min_value = new Integer(props.getProperty("multioffice.formalize.doctor.minimum.provider.id", ""));
                    max_value = new Integer(props.getProperty("multioffice.formalize.doctor.maximum.provider.id", ""));
                } else {
                    //non-doctor role
                    provider_sites = request.getParameterValues("sites");
                    provider_sites = (provider_sites == null ? new String[]{} : provider_sites);

                    if (provider_sites.length > 1) {
                        //non-doctor can only have one site
                        isProviderFormalize = false;
                        errMsgProviderFormalize = "admin.provideraddrecord.msgFormalizeProviderIdMultiSiteFailure";
                    } else {
                        if (provider_sites.length == 1) {
                            //get providers id range from site
                            String provider_site_id = provider_sites[0];
                            SiteDao siteDao = (SiteDao) WebApplicationContextUtils.getWebApplicationContext(application).getBean(SiteDao.class);
                            Site provider_site = siteDao.getById(new Integer(provider_site_id));
                            min_value = provider_site.getProviderIdFrom();
                            max_value = provider_site.getProviderIdTo();
                        }
                    }
                }
                if (isProviderFormalize) {
                    try {
                        Integer providerId = Integer.parseInt(StrProviderId);
                        if (request.getParameter("provider_type").equalsIgnoreCase("doctor") || provider_sites.length == 1) {
                            if (!(providerId >= min_value && providerId <= max_value)) {
                                // providerId is not in the range
                                isProviderFormalize = false;
                                errMsgProviderFormalize = "admin.provideraddrecord.msgFormalizeProviderIdFailure";
                            }
                        }
                    } catch (NumberFormatException e) {
                        //providerId is not a number
                        isProviderFormalize = false;
                        errMsgProviderFormalize = "admin.provideraddrecord.msgFormalizeProviderIdFailure";
                    }
                }
            }

            if (!IsPropertiesOn.isProviderFormalizeEnable() || isProviderFormalize) {

                // check if the providers no need to be auto generated
                if (CarlosProperties.getInstance().isProviderNoAuto()) {
                    String providerNo;
                    do {
                        providerNo = Misc.getRandomNumber(6);
                    } while (providerNo == null || providerNo.startsWith("0") || providerDao.providerExists(providerNo));
                    p.setProviderNo(providerNo);
                }

                if (providerDao.providerExists(p.getProviderNo())) {
                    isOk = false;
                    alreadyExists = true;
                } else {
                    phoneForm.save(() -> ProviderAddSubmission.storageStarted(request));
                    isOk = true;
                }

                if (isOk && IsPropertiesOn.isMultisitesEnable()) {
                    String[] sites = request.getParameterValues("sites");
                    if (sites != null) {
                        Set<Integer> persistedSites = new LinkedHashSet<>();
                        for (int i = 0; i < sites.length; i++) {
                            Integer siteId = Integer.valueOf(sites[i].trim());
                            if (!targetValidator.mayAssignSite(loggedInInfo, siteId)) {
                                throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
                            }
                            if (persistedSites.add(siteId)) {
                                ProviderSite ps = new ProviderSite();
                                ps.setId(new ProviderSitePK(p.getProviderNo(), siteId));
                                providerSiteDao.persist(ps);
                            }
                        }
                    }
                }

                if (isOk) {
                    String proId = p.getPractitionerNo();
                    String ip = request.getRemoteAddr();
                    LogAction.addLog(curUser_no, LogConst.ADD, "adminAddUser", proId, ip);

                    // File the bill centre under the number the provider was saved with, never the
                    // posted one: with AUTO_GENERATE_PROVIDER_NO the form posts the placeholder "-new-"
                    // and the number is assigned above, so the posted value keyed the row to "-new-"
                    // and the next auto-numbered add failed on that primary key after the provider
                    // had been saved. The number is new (providerExists was false), so a bill-centre
                    // row already under it is an orphan of a deleted provider: replace it, do not fail.
                    ProviderBillCenter billCenter = new ProviderBillCenter();
                    billCenter.updateBillCenter(p.getProviderNo(), request.getParameter("billcenter"));
                    ProviderAddSubmission.saved(request);

        %>
        <h1><fmt:message key="admin.provideraddrecord.msgAdditionSuccess"/>
        </h1>
        <%
        } else {
        %>
        <h1><fmt:message key="admin.provideraddrecord.msgAdditionFailure"/></h1>
        <%
            if (alreadyExists) {
        %><h2><fmt:message key="admin.provideraddrecord.msgAlreadyExists"/></h2><%
            }

        }
    } else {
        if (!isProviderFormalize) {
    %>
        <h1><fmt:message key="<%=errMsgProviderFormalize%>"/></h1>
        <fmt:message key="admin.providerupdate.msgProviderRange"/> <%=min_value %> <fmt:message key="admin.providerupdate.msgTo"/> <%=max_value %>
        <%
                }
            }
        %>
    </center>
    </body>
</html>
