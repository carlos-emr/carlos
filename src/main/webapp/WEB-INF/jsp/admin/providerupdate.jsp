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
<%@ page import="io.github.carlos_emr.carlos.util.StringUtils" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>

<fmt:setBundle basename="oscarResources"/>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin,_admin.userAdmin" rights="w" reverse="<%=true%>">
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin&type=_admin.userAdmin");%>
    <%authed = false; %>
</security:oscarSec>

<%
    if (!authed) {
        return;
    }
    if (!"POST".equals(request.getMethod())) {
        response.setHeader("Allow", "POST");
        response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
        return;
    }
%>
<%@ page
        import="java.sql.*, java.util.*, io.github.carlos_emr.*, io.github.carlos_emr.carlos.providers.data.ProviderBillCenter"
        errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>

<%@page import="io.github.carlos_emr.carlos.commn.dao.SiteDao" %>
<%@page import="org.springframework.web.context.support.WebApplicationContextUtils" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.Site" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.Provider" %>
<%@page import="io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao" %>
<%@page import="io.github.carlos_emr.carlos.admin.web.OneIdProviderChangeInterceptor" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.ProviderSite" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.ProviderSitePK" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.UserProperty" %>
<%@ page import="io.github.carlos_emr.carlos.commn.IsPropertiesOn" %>
<%@ page import="io.github.carlos_emr.carlos.log.LogAction,io.github.carlos_emr.carlos.log.LogConst" %>
<%@ page import="io.github.carlos_emr.CarlosProperties" %>
<%@ page import="io.github.carlos_emr.carlos.security.AccountAccessRevocationService" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.utility.MiscUtils" %>
<%@ page import="io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator" %>
<%
    ProviderDao providerDao = (ProviderDao) SpringUtils.getBean(ProviderDao.class);
    ProviderSiteDao providerSiteDao = SpringUtils.getBean(ProviderSiteDao.class);
    UserAdminTargetValidator targetValidator = SpringUtils.getBean(UserAdminTargetValidator.class);
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    String targetProviderNo = request.getParameter("provider_no");
    if (!targetValidator.mayAdministerProvider(loggedInInfo, targetProviderNo)) {
        throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
    }
    boolean siteScopedActor = IsPropertiesOn.isMultisitesEnable() && targetValidator.isSiteScoped(loggedInInfo);
    Set<Integer> allowedActorSiteIds = siteScopedActor
            ? targetValidator.assignedActiveSiteIds(loggedInInfo.getLoggedInProviderNo())
            : Collections.emptySet();
    if (siteScopedActor) {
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
    io.github.carlos_emr.carlos.admin.web.ProviderRecordPhoneForm phoneForm =
            io.github.carlos_emr.carlos.admin.web.ProviderRecordPhoneForm.check(request, false);
    if (phoneForm.refusal(request, response) != null) {
        pageContext.forward("/WEB-INF/jsp/common/phoneFormError.jsp");
        return;
    }
%>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <title><fmt:message key="admin.providerupdate.title"/></title>
    </head>
    <link rel="stylesheet" href="<%= request.getContextPath() %>/web.css"/>

    <body bgproperties="fixed" topmargin="0" leftmargin="0" rightmargin="0">
    <center>
        <table border="0" cellspacing="0" cellpadding="0" width="100%">
            <tr bgcolor="#486ebd">
                <th><font face="Helvetica" color="#FFFFFF"><fmt:message key="admin.providerupdate.description"/></font></th>
            </tr>
        </table>

        <%
            ProviderBillCenter billCenter = new ProviderBillCenter();
            billCenter.updateBillCenter(request.getParameter("provider_no"), request.getParameter("billcenter"));


//multi-office provide id formalize check, can be turn off on properties multioffice.formalize.providers.id
            boolean isProviderFormalize = true;
            String errMsgProviderFormalize = "admin.provideraddrecord.msgAdditionFailure";
            Integer min_value = 0;
            Integer max_value = 0;

            if (IsPropertiesOn.isProviderFormalizeEnable()) {

                String StrProviderId = request.getParameter("provider_no");
                CarlosProperties props = CarlosProperties.getInstance();

                String[] provider_sites = {};
                int effectiveSiteCount = 0;

                // get providers id ranger
                if (request.getParameter("provider_type").equalsIgnoreCase("doctor")) {
                    //providers is doctor, get providers id range from Property
                    min_value = new Integer(props.getProperty("multioffice.formalize.doctor.minimum.provider.id", ""));
                    max_value = new Integer(props.getProperty("multioffice.formalize.doctor.maximum.provider.id", ""));
                } else {
                    //non-doctor role: validate effective union of retained out-of-scope sites + submitted sites
                    provider_sites = request.getParameterValues("sites");
                    provider_sites = (provider_sites == null ? new String[]{} : provider_sites);
                    Set<Integer> effectiveSites = new LinkedHashSet<>();
                    if (siteScopedActor) {
                        for (ProviderSite existingPs : providerSiteDao.findByProviderNo(StrProviderId)) {
                            Integer existingSiteId = existingPs.getId().getSiteId();
                            if (!allowedActorSiteIds.contains(existingSiteId)) {
                                effectiveSites.add(existingSiteId);
                            }
                        }
                    }
                    for (String submittedSite : provider_sites) {
                        effectiveSites.add(Integer.valueOf(submittedSite.trim()));
                    }
                    effectiveSiteCount = effectiveSites.size();

                    if (effectiveSiteCount > 1) {
                        //non-doctor can only have one site
                        isProviderFormalize = false;
                        errMsgProviderFormalize = "admin.provideraddrecord.msgFormalizeProviderIdMultiSiteFailure";
                    } else {
                        if (effectiveSiteCount == 1) {
                            //get providers id range from site
                            Integer provider_site_id = effectiveSites.iterator().next();
                            SiteDao siteDao = (SiteDao) WebApplicationContextUtils.getWebApplicationContext(application).getBean(SiteDao.class);
                            Site provider_site = siteDao.getById(provider_site_id);
                            min_value = provider_site.getProviderIdFrom();
                            max_value = provider_site.getProviderIdTo();
                        }
                    }
                }

                if (isProviderFormalize) {
                    try {
                        Integer providerId = Integer.parseInt(StrProviderId);

                        if (request.getParameter("provider_type").equalsIgnoreCase("doctor") || effectiveSiteCount == 1) {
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
                Provider p = phoneForm.provider();
                if (p != null) {
                    String statusBefore = p.getStatus();
                    p.setLastName(request.getParameter("last_name"));
                    p.setFirstName(request.getParameter("first_name"));
                    p.setProviderType(request.getParameter("provider_type"));
                    p.setSpecialty(request.getParameter("specialty"));
                    p.setTeam(request.getParameter("team"));
                    p.setSex(request.getParameter("sex"));
                    p.setDob(phoneForm.dateOfBirth());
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
                    String supervisor = request.getParameter("supervisor");

                    if (supervisor == null || supervisor.equalsIgnoreCase("null") || supervisor.equals("")) {
                        p.setSupervisor(null);
                    } else {
                        p.setSupervisor(supervisor);
                    }

                    boolean providerUpdated = true;
                    try {
                        final String priorStatus = statusBefore;
                        final String updatedProviderNo = p.getProviderNo();
                        final String updatedStatus = p.getStatus();
                        final LoggedInInfo actingAdmin = LoggedInInfo.getLoggedInInfoFromSession(request);
                        final jakarta.servlet.http.HttpSession currentSession = session;
                        phoneForm.save(() -> SpringUtils.getBean(AccountAccessRevocationService.class).revokeIfDeactivated(
                                actingAdmin,
                                updatedProviderNo,
                                priorStatus,
                                updatedStatus,
                                currentSession));
                    } catch (RuntimeException updateFailure) {
                        providerUpdated = false;
                        MiscUtils.getLogger().error("Provider update rolled back: the save or its access revocation failed", updateFailure);
                    }

                    if (providerUpdated) {
                        LogAction.addLog((String) session.getAttribute("user"), LogConst.UPDATE, "adminUpdateUser",
                                p.getProviderNo(), request.getRemoteAddr());
                        if ("0".equals(statusBefore) != "0".equals(p.getStatus())) {
                            // Status toggle already triggered AccountAccessRevocationService inside phoneForm.save;
                            // withdraw the interceptor notice so ONE ID is not invalidated twice.
                            OneIdProviderChangeInterceptor.withdraw(request);
                        }
                        UserPropertyDAO userPropertyDAO = (UserPropertyDAO) SpringUtils.getBean(UserPropertyDAO.class);

                        String officialFirstName = request.getParameter("officialFirstName");
                        String officialSecondName = request.getParameter("officialSecondName");
                        String officialLastName = request.getParameter("officialLastName");

                        userPropertyDAO.saveProp(p.getProviderNo(), UserProperty.OFFICIAL_FIRST_NAME, officialFirstName);
                        userPropertyDAO.saveProp(p.getProviderNo(), UserProperty.OFFICIAL_SECOND_NAME, officialSecondName);
                        userPropertyDAO.saveProp(p.getProviderNo(), UserProperty.OFFICIAL_LAST_NAME, officialLastName);


                        if (IsPropertiesOn.isMultisitesEnable()) {
                            String[] sites = request.getParameterValues("sites");
                            String provider_no = request.getParameter("provider_no");
                            List<ProviderSite> pss = providerSiteDao.findByProviderNo(provider_no);
                            for (ProviderSite ps : pss) {
                                if (!siteScopedActor || allowedActorSiteIds.contains(ps.getId().getSiteId())) {
                                    providerSiteDao.remove(ps.getId());
                                }
                            }
                            if (sites != null) {
                                Set<Integer> persistedSites = new LinkedHashSet<>();
                                for (int i = 0; i < sites.length; i++) {
                                    Integer siteId = Integer.valueOf(sites[i].trim());
                                    if (siteScopedActor && !allowedActorSiteIds.contains(siteId)) {
                                        throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
                                    }
                                    if (persistedSites.add(siteId)) {
                                        ProviderSite ps = new ProviderSite();
                                        ps.setId(new ProviderSitePK(provider_no, siteId));
                                        providerSiteDao.persist(ps);
                                    }
                                }
                            }
                        }
        %>
        <p>
        <h2><fmt:message key="admin.providerupdate.msgUpdateSuccess"/>
            <a href="${pageContext.request.contextPath}/admin/ViewProviderUpdateProvider?keyword=<carlos:encode value='<%= request.getParameter("provider_no") != null ? request.getParameter("provider_no") : "" %>' context="uriComponent"/>"><carlos:encode value='<%= request.getParameter("provider_no") != null ? request.getParameter("provider_no") : "" %>' context="html"/><%-- nosemgrep: java.jsp.jsp-scriptlet-xss.jsp-scriptlet-xss --%>
            </a>
        </h2>
        <%
                    } else {
                        OneIdProviderChangeInterceptor.withdraw(request);
        %>
        <h1><fmt:message key="admin.providerupdate.msgUpdateFailure"/><carlos:encode value='<%= StringUtils.noNull(request.getParameter("provider_no")) %>' context="html"/>.</h1>
        <%
                    }
        } else {
            OneIdProviderChangeInterceptor.withdraw(request);
        %>
        <h1><fmt:message key="admin.providerupdate.msgUpdateFailure"/><carlos:encode value='<%= StringUtils.noNull(request.getParameter("provider_no")) %>' context="html"/>.</h1>
        <%
            }
        } else {
            OneIdProviderChangeInterceptor.withdraw(request);
            if (!isProviderFormalize) {
                //output ProviderFormalize error message
        %>
        <h1><fmt:message key="<%=errMsgProviderFormalize%>"/></h1>
        <fmt:message key="admin.providerupdate.msgProviderRange"/> <%=min_value %> <fmt:message key="admin.providerupdate.msgTo"/> <%=max_value %>
        <%
                }
            }
        %>
        <p></p>

    </center>
    </body>
</html>
