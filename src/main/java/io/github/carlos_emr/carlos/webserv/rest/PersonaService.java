/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.webserv.rest;
import io.github.carlos_emr.carlos.phone.MachinePhoneInput;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.ForbiddenException;
import jakarta.persistence.PersistenceException;
import org.springframework.dao.ConcurrencyFailureException;
import io.github.carlos_emr.carlos.email.core.EmailFooterService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;

import io.github.carlos_emr.carlos.utility.SafeEncode;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.QueryParam;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.CarlosProperties;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Dashboard;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.AppManager;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.managers.MessagingManager;
import io.github.carlos_emr.carlos.managers.PreferenceManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.webserv.rest.conversion.ProgramProviderConverter;
import io.github.carlos_emr.carlos.webserv.rest.conversion.SecobjprivilegeConverter;
import io.github.carlos_emr.carlos.webserv.rest.conversion.SecuserroleConverter;
import io.github.carlos_emr.carlos.webserv.rest.to.AbstractSearchResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.DashboardPreferences;
import io.github.carlos_emr.carlos.webserv.rest.to.RestResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.NavbarResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.PatientList;
import io.github.carlos_emr.carlos.webserv.rest.to.PersonaResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.PersonaRightsResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.model.MenuItemTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.MenuTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.NavBarMenuTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.PatientListConfigTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.ProgramProviderTo1;
import org.springframework.beans.factory.annotation.Autowired;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;


@Path("/persona")
@Consumes(MediaType.APPLICATION_JSON)
public class PersonaService extends AbstractServiceImpl {
    protected Logger logger = MiscUtils.getLogger();


    @Autowired
    private ProgramManager2 programManager2;

    @Autowired
    private MessagingManager messagingManager;

    @Autowired
    private SecurityInfoManager securityInfoManager;

    @Autowired
    private ConsultationManager consultationManager;

    @Autowired
    private PreferenceManager preferenceManager;

    @Autowired
    private AppManager appManager;

    @Autowired
    private DashboardManager dashboardManager;


    /*
     * Authorization-primitive endpoints (/rights, /hasRight, /hasRights,
     * /isAllowedAccessToPatientRecord) are intentionally NOT gated by hasPrivilege (#2798):
     * they are the privilege API the UI calls to decide what to render, and every one resolves
     * its subject from getLoggedInInfo() — they only ever report the *current* caller's own
     * roles/privileges, never another provider's. Gating them on a security object would be
     * circular ("need permission to ask whether you have permission") and would break the UI's
     * permission rendering, with no IDOR to defend against. They fail closed when unauthenticated
     * because getLoggedInInfo() throws with no LoggedInInfo.
     */
    @GET
    @Path("/rights")
    @Produces("application/json")
    public PersonaRightsResponse getMyRights() {
        PersonaRightsResponse response = new PersonaRightsResponse();

        SecuserroleConverter converter = new SecuserroleConverter();
        response.setRoles(converter.getAllAsTransferObjects(getLoggedInInfo(), securityInfoManager.getRoles(getLoggedInInfo())));

        SecobjprivilegeConverter converter2 = new SecobjprivilegeConverter();
        response.setPrivileges(converter2.getAllAsTransferObjects(getLoggedInInfo(), securityInfoManager.getSecurityObjects(getLoggedInInfo())));

        return response;
    }

    @GET
    @Path("/hasRight")
    @Produces("application/json")
    public RestResponse<String> hasRight(@QueryParam("objectName") String objectName, @QueryParam("privilege") String privilege, @QueryParam("demographicNo") String demographicNo) {
        boolean hasPrivilege = securityInfoManager.hasPrivilege(getLoggedInInfo(), objectName, privilege, demographicNo);
        if (hasPrivilege) {
            return RestResponse.successResponse(null);
        }
        return RestResponse.errorResponse("Access denied");
    }

    @POST
    @Path("/hasRights")
    @Consumes("application/json")
    @Produces("application/json")
    public AbstractSearchResponse<Boolean> hasRights(ObjectNode json) {
        AbstractSearchResponse<Boolean> response = new AbstractSearchResponse<Boolean>();

        ArrayNode ja = (ArrayNode) json.get("items");
        for (int x = 0; x < ja.size(); x++) {
            ObjectNode o = (ObjectNode) ja.get(x);
            String objectName = o.get("objectName") != null ? o.get("objectName").asText() : null;
            String privilege = o.get("privilege") != null ? o.get("privilege").asText() : null;
            Integer demographicNo = null;
            if (o.has("demographicNo")) {
                demographicNo = o.get("demographicNo") != null ? o.get("demographicNo").asInt() : null;
            }
            response.getContent().add(securityInfoManager.hasPrivilege(getLoggedInInfo(), objectName, privilege, (demographicNo != null) ? demographicNo.toString() : null));
        }
        response.setTotal(response.getContent().size());

        return response;
    }

    @POST
    @Path("/isAllowedAccessToPatientRecord")
    @Consumes("application/json")
    @Produces("application/json")
    public AbstractSearchResponse<Boolean> isAllowedAccessToPatientRecord(ObjectNode json) {
        AbstractSearchResponse<Boolean> response = new AbstractSearchResponse<Boolean>();

        Integer demographicNo = json.get("demographicNo") != null ? json.get("demographicNo").asInt() : null;

        response.getContent().add(securityInfoManager.isAllowedAccessToPatientRecord(getLoggedInInfo(), demographicNo));
        response.setTotal(response.getContent().size());

        return response;
    }

    @GET
    @Path("/navbar")
    @Produces("application/json")
    public NavbarResponse getMyNavbar() {
        Provider provider = getCurrentProvider();
        ResourceBundle bundle = getResourceBundle();

        NavbarResponse result = new NavbarResponse();

        /* program domain, current program */
        List<ProgramProvider> ppList = programManager2.getProgramDomain(getLoggedInInfo(), provider.getProviderNo());
        ProgramProviderConverter ppConverter = new ProgramProviderConverter();
        List<ProgramProviderTo1> programDomain = new ArrayList<ProgramProviderTo1>();

        for (ProgramProvider pp : ppList) {
            programDomain.add(ppConverter.getAsTransferObject(getLoggedInInfo(), pp));
        }
        result.setProgramDomain(programDomain);

        ProgramProvider pp = programManager2.getCurrentProgramInDomain(getLoggedInInfo(), provider.getProviderNo());
        if (pp != null) {
            ProgramProviderTo1 ppTo = ppConverter.getAsTransferObject(getLoggedInInfo(), pp);
            result.setCurrentProgram(ppTo);
        } else {
            if (result.getProgramDomain() != null && result.getProgramDomain().size() > 0) {
                result.setCurrentProgram(result.getProgramDomain().get(0));
            }
        }

        /* counts */

        int messageCount = messagingManager.getMyInboxMessageCount(getLoggedInInfo(), provider.getProviderNo(), false);
        int ptMessageCount = messagingManager.getMyInboxMessageCount(getLoggedInInfo(), provider.getProviderNo(), true);
        MenuTo1 messengerMenu = new MenuTo1();
        int menuItemCounter = 0;
        messengerMenu.add(menuItemCounter++, bundle.getString("navbar.newOscarDemoMessages"), "" + messageCount, "classic");
        messengerMenu.add(menuItemCounter++, bundle.getString("navbar.newOscarMessages"), "" + ptMessageCount, "classic");


        /* this is manual right now. Need to have this generated from some kind
         * of user data
         */
        NavBarMenuTo1 navBarMenu = new NavBarMenuTo1();
        navBarMenu.setMessengerMenu(messengerMenu);

        MenuTo1 patientSearchMenu = new MenuTo1().add(0, bundle.getString("navbar.menu.newPatient"), null, "#/newpatient")
                .add(1, bundle.getString("navbar.menu.advancedSearch"), null, "#/search");
        navBarMenu.setPatientSearchMenu(patientSearchMenu);

        int idCounter = 0;

        MenuTo1 menu = new MenuTo1()
                .add(idCounter++, bundle.getString("navbar.menu.schedule"), null, "../provider/providercontrol")
                .add(idCounter++, bundle.getString("navbar.menu.inbox"), null, "../web/inboxhub/Inboxhub?method=displayInboxForm", "inbox");

        if (!consultationManager.isConsultResponseEnabled()) {
            menu.addWithState(idCounter++, bundle.getString("navbar.menu.consults"), null, "consultRequests");
        } else if (!consultationManager.isConsultRequestEnabled()) {
            menu.addWithState(idCounter++, bundle.getString("navbar.menu.consultResponses"), null, "consultResponses");
        }

        //consult menu
        if (consultationManager.isConsultRequestEnabled() && consultationManager.isConsultResponseEnabled()) {
            MenuItemTo1 consultMenu = new MenuItemTo1(idCounter++, bundle.getString("navbar.menu.consults"), null);
            consultMenu.setDropdown(true);
            MenuTo1 consultMenuList = new MenuTo1()
                    .addWithState(idCounter++, bundle.getString("navbar.menu.consultRequests"), null, "consultRequests")
                    .addWithState(idCounter++, bundle.getString("navbar.menu.consultResponses"), null, "consultResponses");
            consultMenu.setDropdownItems(consultMenuList.getItems());
            menu.getItems().add(consultMenu);
        }
        String billingRegion = CarlosProperties.getInstance().getProperty("billregion", "");
        menu.add(idCounter++, bundle.getString("navbar.menu.billing"), null, "../billing/CA/" + billingRegion + "/ViewBillingReportCenter?displaymode=billreport", "billing")
                .addWithState(idCounter++, bundle.getString("navbar.menu.tickler"), null, "ticklers")

                //.add(0,"K2A",null,"#/k2a")
                .add(idCounter++, bundle.getString("navbar.menu.admin"), null, "../administration", "admin");

        MenuItemTo1 moreMenu = new MenuItemTo1(idCounter++, bundle.getString("navbar.menu.more"), null);
        moreMenu.setDropdown(true);

        MenuTo1 moreMenuList = new MenuTo1()
                .addWithState(idCounter++, bundle.getString("navbar.menu.reports"), null, "reports")
                .add(idCounter++, bundle.getString("navbar.menu.documents"), null, "../documentManager/ViewDocumentReport?function=providers&functionid=" + SafeEncode.forUriComponent(String.valueOf(provider.getPractitionerNo())), "edocView");


        List<Dashboard> dashboards = dashboardManager.getActiveDashboards(getLoggedInInfo());

        if (dashboards != null) {
            if (!dashboards.isEmpty()) {
                for (Dashboard dashboard : dashboards) {
                    moreMenuList.add(dashboard.getId(), "Dashboard - " + dashboard.getName(), null, "dashboard/display/DashboardDisplay?method=getDashboard&dashboardId=" + dashboard.getId(), "dashboard" + dashboard.getId());
                }
            }

        }

        moreMenu.setDropdownItems(moreMenuList.getItems());
        menu.getItems().add(moreMenu);
        navBarMenu.setMenu(menu);

        MenuTo1 userMenu = new MenuTo1()
                .addWithState(0, bundle.getString("navbar.menu.settings"), null, "settings")
                .addWithState(1, bundle.getString("navbar.menu.support"), null, "support")
                .addWithState(2, bundle.getString("navbar.menu.help"), null, "help");
        navBarMenu.setUserMenu(userMenu);

        result.setMenus(navBarMenu);

        return result;
    }

    @POST
    @Path("/setDefaultProgramInDomain")
    @Consumes("application/x-www-form-urlencoded")
    @Produces(MediaType.APPLICATION_JSON)
    /**
     * Sets the default program for the logged-in provider.
     */
    public RestResponse<String> setDefaultProgram(@FormParam("programId") Integer programId) {
        // Self-scoped: switches the caller's OWN current program (own providerNo), and
        // setCurrentProgramInDomain already rejects a programId outside the provider's domain.
        // No additional security object applies — the program admin secobjs (_pmm_management /
        // _program* / _programEdit) govern administering programs, not a provider choosing which
        // of their own assigned programs is active, so gating with one would wrongly block the
        // navbar program switcher (#2798).
        programManager2.setCurrentProgramInDomain(getLoggedInInfo().getLoggedInProviderNo(), programId);
        return RestResponse.successResponse(null);
    }

    @GET
    @Path("/patientLists")
    @Produces("application/json")
    public PersonaResponse getMyPatientLists() {
        Provider provider = getCurrentProvider();
        ResourceBundle bundle = getResourceBundle();

        String itemsToReturn = "8";
        String recentPatients = preferenceManager.getProviderPreference(getLoggedInInfo(), "recentPatients");
        if (recentPatients != null) {
            itemsToReturn = recentPatients;
        }

        PersonaResponse response = new PersonaResponse();

        response.getPatientListTabItems().add(new PatientList(0, bundle.getString("patientList.tab.appts"), "../ws/rs/schedule/day/today", "patientlist/patientList1.jsp", "GET"));

        if (!CarlosProperties.getInstance().getBooleanProperty("disable.patientList.tab.recent", "true")) {
            response.getPatientListTabItems().add(new PatientList(1, bundle.getString("patientList.tab.recent"), "../ws/rs/providerService/getRecentDemographicsViewed?startIndex=0&itemsToReturn=" + itemsToReturn, "patientlist/recent.jsp", "GET"));
        }
        response.getPatientListMoreTabItems().add(new PatientList(0, bundle.getString("patientList.tab.patientSets"), "../ws/rs/reporting/demographicSets/patientList", "patientlist/demographicSets.jsp", "POST"));
        return response;
    }

    @GET
    @Path("/patientList/config")
    @Produces("application/json")
    public PatientListConfigTo1 getMyPatientListConfig() {
        Provider provider = getCurrentProvider();
        PatientListConfigTo1 patientListConfigTo1 = new PatientListConfigTo1();
        UserPropertyDAO propDao = (UserPropertyDAO) SpringUtils.getBean(UserPropertyDAO.class);
        String numberOfApptsToShow = propDao.getStringValue(provider.getProviderNo(), "patientListConfig.numberOfApptsToShow");
        if (numberOfApptsToShow != null) {
            try {
                patientListConfigTo1.setNumberOfApptstoShow(Integer.parseInt(numberOfApptsToShow));
            } catch (Exception e) {
                logger.error("numberOfAppts is not a number" + numberOfApptsToShow, e);
            }
        }

        String showReason = propDao.getStringValue(provider.getProviderNo(), "patientListConfig.showReason");
        if (showReason != null) {
            try {
                patientListConfigTo1.setShowReason(Boolean.parseBoolean(showReason));
            } catch (Exception e) {
                logger.error("showReason is not a boolean" + showReason, e);
            }
        }

        return patientListConfigTo1;
    }

    @POST
    @Path("/patientList/config")
    @Produces("application/json")
    @Consumes("application/json")
    public PatientListConfigTo1 saveMyPatientListConfig(PatientListConfigTo1 patientListConfigTo1) {
        Provider provider = getCurrentProvider();

        // Persists the caller's own provider preferences (patientListConfig.*), the same
        // UserProperty mechanism guarded by updatePreference/updatePreferences below — gate it
        // with the same _pref/u privilege for parity (#2798).
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), "_pref", "u", null)) {
            throw new SecurityException("missing required sec object (_pref)");
        }

        UserPropertyDAO propDao = (UserPropertyDAO) SpringUtils.getBean(UserPropertyDAO.class);
        Integer numberOfApptsToShow = patientListConfigTo1.getNumberOfApptstoShow();

        if (numberOfApptsToShow != null && numberOfApptsToShow > 0) {
            UserProperty prop = propDao.getProp(provider.getProviderNo(), "patientListConfig.numberOfApptsToShow");
            if (prop != null) {
                prop.setValue(String.valueOf(numberOfApptsToShow));
            } else {
                prop = new UserProperty();
                prop.setName("patientListConfig.numberOfApptsToShow");
                prop.setProviderNo(provider.getProviderNo());
                prop.setValue(String.valueOf(numberOfApptsToShow));
            }
            propDao.saveProp(prop);
        }

        boolean showReason = patientListConfigTo1.isShowReason();
        UserProperty prop = propDao.getProp(provider.getProviderNo(), "patientListConfig.showReason");
        if (prop != null) {
            prop.setValue(Boolean.toString(showReason));
        } else {
            prop = new UserProperty();
            prop.setName("patientListConfig.showReason");
            prop.setProviderNo(provider.getProviderNo());
            prop.setValue(Boolean.toString(showReason));
        }
        propDao.saveProp(prop);


        return patientListConfigTo1;
    }

    /**
     * REST endpoint for retrieving groups of provider preferences.
     *
     * @param obj ObjectNode JSON object. May contain a "type" field for future preference
     *            group filtering, but this is currently unused -- all calls return dashboard preferences.
     * @return PersonaResponse containing dashboard preferences
     * @since 2026-02-10
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @POST
    @Path("/preferences")
    @Produces("application/json")
    @Consumes("application/json")
    public PersonaResponse getPreferences(ObjectNode obj) {
        Provider provider = getCurrentProvider();

        //not yet used..need a way to just load specific groups of properties.
        String type = obj.get("type") != null ? obj.get("type").asText() : null;

        PersonaResponse response = new PersonaResponse();
        DashboardPreferences prefs = new DashboardPreferences();

        //this needs to be more structured after the alpha. Create a manager a way to load with defaults
        UserPropertyDAO propDao = (UserPropertyDAO) SpringUtils.getBean(UserPropertyDAO.class);
        String strVal = propDao.getStringValue(provider.getProviderNo(), "dashboard.expiredTicklersOnly");
        if (strVal == null) {
            prefs.setExpiredTicklersOnly(true);
        } else if (strVal != null && "true".equalsIgnoreCase(strVal)) {
            prefs.setExpiredTicklersOnly(true);
        }

        response.setDashboardPreferences(prefs);

        return response;
    }

    @POST
    @Path("/updatePreference")
    @Produces("application/json")
    @Consumes("application/json")
    public RestResponse<String> updatePreference(ObjectNode json) {
        Provider provider = getCurrentProvider();

        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), "_pref", "u", null)) {
            throw new RuntimeException("Access Denied");
        }

        String key = json.get("key") != null ? json.get("key").asText() : null;
        boolean personalFooter = "email_footer".equals(key);
        if (personalFooter && !securityInfoManager.hasPrivilege(getLoggedInInfo(), "_email",
                SecurityInfoManager.WRITE, null)) {
            throw new ForbiddenException("Access Denied");
        }
        UserPropertyDAO userPropertyDao = SpringUtils.getBean(UserPropertyDAO.class);
        UserProperty up = userPropertyDao.getProp(provider.getProviderNo(), key);
        if (up != null) {
            // Classify the actual resolved row with DB collation, including request and stored-name
            // aliases. A client key's spelling cannot decide which permission governs the write.
            personalFooter = userPropertyDao.isPersonalEmailFooterRow(provider.getProviderNo(), up.getId());
            if (personalFooter && !securityInfoManager.hasPrivilege(getLoggedInInfo(), "_email",
                    SecurityInfoManager.WRITE, null)) {
                throw new ForbiddenException("Access Denied");
            }
            // This legacy preference alias must use the same permission, limits and owner mutex
            // as the personal editor. The request never supplies an authoritative provider.
            if (personalFooter) {
                var value = json.get("value");
                if (value == null || !value.isTextual()) {
                    return RestResponse.errorResponse("Personal footer value is required");
                }
                try {
                    SpringUtils.getBean(EmailFooterService.class)
                            .saveOwnFooter(provider.getProviderNo(), value.textValue(),
                                    json.hasNonNull("personalFooterRevision")
                                            ? json.get("personalFooterRevision").asText() : null);
                } catch (EmailFooterService.StaleFooterException failure) {
                    return RestResponse.errorResponse("Personal footer changed; open your personal footer and review it before saving");
                } catch (EmailFooterService.FooterTooLongException failure) {
                    return RestResponse.errorResponse("Personal footer is too long");
                } catch (ConcurrencyFailureException | PersistenceException failure) {
                    return RestResponse.errorResponse("Personal footer could not be saved; try again");
                }
                LogAction.addLog(provider.getProviderNo(),
                        LogConst.UPDATE, "emailFooterOwn", "", getLoggedInInfo().getIp());
                return RestResponse.successResponse(null);
            }
            String value = json.hasNonNull("value") ? json.get("value").asText() : null;
            if (io.github.carlos_emr.carlos.phone.PhoneFields.isContactKey("property", up.getName())) {
                var input = MachinePhoneInput.read("property", up.getName(), up.storedValue(), value);
                if (input.changed()) {
                    var tx = new TransactionTemplate(SpringUtils.getBean(PlatformTransactionManager.class));
                    tx.executeWithoutResult(status -> {
                        up.setValue(input.normalized());
                        userPropertyDao.merge(up);
                        var originals = new ArrayList<PhoneOriginalRow>();
                        input.archive(originals, up.getId(), up.storedValue(), false);
                        if (!originals.isEmpty()) SpringUtils.getBean(PhoneOriginalDao.class)
                                .save(originals, up.getId().toString());
                    });
                }
            } else {
                up.setValue(value);
                userPropertyDao.merge(up);
            }
            return RestResponse.successResponse(null);
        }

        return RestResponse.errorResponse("Preference not found");
    }

    @POST
    @Path("/updatePreferences")
    @Produces("application/json")
    @Consumes("application/json")
    public RestResponse<String> updatePreferences(ObjectNode json) {
        Provider provider = getCurrentProvider();

        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), "_pref", "u", null)) {
            throw new RuntimeException("Access Denied");
        }

        Boolean value = null;

        if (json.has("expiredTicklersOnly")) {
            value = json.get("expiredTicklersOnly").asBoolean();
        }

        if (value != null) {

            UserPropertyDAO propDao = (UserPropertyDAO) SpringUtils.getBean(UserPropertyDAO.class);
            UserProperty prop = propDao.getProp(provider.getProviderNo(), "dashboard.expiredTicklersOnly");
            if (prop != null) {
                prop.setValue(String.valueOf(value));
            } else {
                prop = new UserProperty();
                prop.setName("dashboard.expiredTicklersOnly");
                prop.setProviderNo(provider.getProviderNo());
                prop.setValue(String.valueOf(value));
            }

            propDao.saveProp(prop);

            return RestResponse.successResponse(null);
        }

        return RestResponse.errorResponse("No preference value provided");

    }


    @GET
    @Path("/dashboardMenu")
    @Produces("application/json")
    public NavbarResponse getDashboardMenu() {

        List<Dashboard> dashboards = dashboardManager.getActiveDashboards(getLoggedInInfo());

        ResourceBundle bundle = getResourceBundle();

        NavbarResponse result = new NavbarResponse();

        if (dashboards != null) {
            NavBarMenuTo1 navBarMenu = new NavBarMenuTo1();

            MenuTo1 dashboardMenu = new MenuTo1();
            dashboardMenu.add(null, bundle.getString("navbar.menu.dashboard"), null, "dashboard");

            if (!dashboards.isEmpty()) {

                MenuItemTo1 dashboardDropdownMenu = new MenuItemTo1(null, bundle.getString("navbar.menu.dashboard"), null);
                MenuTo1 dashboardDropdownList = new MenuTo1();

                for (Dashboard dashboard : dashboards) {
                    dashboardDropdownList.addWithState(dashboard.getId(),
                            dashboard.getName(), dashboard.getName(), "DashboardDisplay/" + dashboard.getId());
                }

                dashboardDropdownMenu.setDropdown(Boolean.TRUE);
                dashboardDropdownMenu.setDropdownItems(dashboardDropdownList.getItems());

                dashboardMenu.getItems().add(dashboardDropdownMenu);

            }

            navBarMenu.setMenu(dashboardMenu);

            result.setMenus(navBarMenu);
        }

        return result;

    }
}
