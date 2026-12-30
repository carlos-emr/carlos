/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.provider.web;

import java.util.Comparator;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageAttribute;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.appointment.AppointmentCardContact;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.commn.service.ProviderDocumentQueueService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.util.RxProfileViews;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.EctConsultationFormRequestUtil;

import jakarta.annotation.PostConstruct;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.util.*;

import java.io.IOException;
import com.fasterxml.jackson.databind.ObjectMapper;
/**
 * ProviderPropertyController
 *
 * Purpose:
 *     Struts2 action class managing provider-specific preferences and settings.
 *     Provides method-based routing to handle viewing and saving various provider
 *     configuration options including lab macros, prevention warnings, and HL7
 *     lab result delivery preferences.
 *
 * Architecture:
 *     - Implements Struts2 ActionSupport for MVC pattern integration
 *     - Uses method-based action routing via methodMap for flexibility
 *     - Delegates to Spring-managed service/DAO layers for business logic
 *     - Supports multiple provider preference types through single action class
 *
 * Key Methods (focus of this documentation):
 *     - viewLabMacroPrefs(): Display lab macro configuration form
 *     - saveLabMacroPrefs(): Persist lab macro JSON to database with validation
 *
 * Security Model:
 *     - All methods require a valid session (centralized null-session guard in execute())
 *     - Lab-related methods enforce role-based access control via SecurityInfoManager with the "_lab" security object
 *     - Enforces _pref READ/WRITE privileges centrally in execute() and _lab READ/WRITE for lab preference methods
 *     - Throws SecurityException on missing session or privilege violations
 *
 * Data Flow:
 *     - Request parameters parsed and validated by action methods
 *     - Spring-managed DAOs handle database operations
 *     - Preferences stored as UserProperty records keyed by name
 *     - JSP layer receives status attributes for user feedback
 *
 * Lab Macro Workflow:
 *     1. Provider navigates to setLabMacroPrefs.jsp via method=viewLabMacroPrefs
 *     2. JSP renders existing macros from database
 *     3. Provider fills form fields or edits raw JSON directly
 *     4. Form submission calls method=saveLabMacroPrefs
 *     5. Action validates JSON and persists to UserProperty table
 *     6. JSP displays success or error status
 *
 * Exception Handling:
 *     - Invalid JSON triggers validation error (not exception throw)
 *     - Null session checks and privilege violations throw SecurityException
 *     - Database errors propagate to framework (transactional)
 *
 * Internationalization:
 *     - Status attributes use simple flag strings ("success", "error") that the JSP maps to localized messages
 *     - JSP layer uses JSTL fmt:message tags for localization
 *     - Currently supports English and Portuguese Brazilian
 *
 * @since 2007-12-21 (Migrated to Struts2 2024-12-06, lab macro methods enhanced 2026-02-17)
 */

import io.github.carlos_emr.carlos.util.LabelValueBean;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@PageController
@RequiresPrivilege("_pref")
public class ProviderPropertyController extends PageSupport {
    private static final Logger logger = MiscUtils.getLogger();
    private static final String TICKLER_DEFAULT = "default";
    private static final String TICKLER_PROVIDER = "provider";
    private static final String PROVIDER_CLOSE_LABEL = "providerbtnClose";

    // These selectors share the dispatch map, but only the tickler page has assignee outcomes.
    private static final Set<String> TICKLER_OPERATIONS = Set.of("viewTicklerTaskAssignee", "saveTicklerTaskAssignee");
    // Neither page has an old chart link form. A save used to change the preference before failing.
    private static final Set<String> CHART_LINK_OPERATIONS = Set.of(
            "viewHideOldEchartLinkInAppt", "saveHideOldEchartLinkInAppt");

    /** Shared, thread-safe ObjectMapper (safe after configuration). */
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    /**
     * Characters {@code property.value} can hold. The packaged database runs without strict SQL mode and would cut
     * a longer value without an error.
     */
    private static final int PROPERTY_VALUE_LENGTH = 4000;

    private final ProviderManager2 providerManager2;
    private final SecurityInfoManager securityInfoManager;

    private final UserPropertyDAO userPropertyDAO;
    private final ProviderDocumentQueueService providerDocumentQueueService;
    private final QueueDao queueDao;
    private final CtlBillingServiceDao ctlBillingServiceDao;
    private final ProviderDao providerDao;
    private final ProviderSiteDao providerSiteDao;

    public ProviderPropertyController(ProviderManager2 providerManager2, SecurityInfoManager securityInfoManager,
            UserPropertyDAO userPropertyDAO, ProviderDocumentQueueService providerDocumentQueueService,
            QueueDao queueDao, CtlBillingServiceDao ctlBillingServiceDao, ProviderDao providerDao,
            ProviderSiteDao providerSiteDao) {
        this.providerManager2 = providerManager2;
        this.securityInfoManager = securityInfoManager;
        this.userPropertyDAO = userPropertyDAO;
        this.providerDocumentQueueService = providerDocumentQueueService;
        this.queueDao = queueDao;
        this.ctlBillingServiceDao = ctlBillingServiceDao;
        this.providerDao = providerDao;
        this.providerSiteDao = providerSiteDao;
    }

    @GetOrPostMapping("/setProviderStaleDate")
    @Outcome(name = "phoneError", view = "/WEB-INF/jsp/common/phoneFormError.jsp")
    @Outcome(view = "/WEB-INF/jsp/provider/setNoteStaleDate.jsp")
    @Outcome(name = "gen", view = "/WEB-INF/jsp/provider/setGenProperty.jsp")
    @Outcome(name = "genRxPageSize", view = "/WEB-INF/jsp/provider/setGenRxPageSizeProperty.jsp")
    @Outcome(name = "genHl7LabResultPrefs", view = "/WEB-INF/jsp/provider/setHl7LabResultPrefs.jsp")
    @Outcome(name = "genRxDefaultQuantity", view = "/WEB-INF/jsp/provider/setGenRxDefaultQuantityProperty.jsp")
    @Outcome(name = "genRxProfileView", view = "/WEB-INF/jsp/provider/setGenRxProfileViewProperty.jsp")
    @Outcome(name = "genDefaultDocQueue", view = "/WEB-INF/jsp/provider/setDocDefaultQueue.jsp")
    @Outcome(name = "genShowPatientDOB", view = "/WEB-INF/jsp/provider/setShowPatientDOB.jsp")
    @Outcome(name = "genCppSingleLine", view = "/WEB-INF/jsp/provider/setCppSingleLine.jsp")
    @Outcome(name = "genAckCommentLab", view = "/WEB-INF/jsp/provider/setLabAckComment.jsp")
    @Outcome(name = "genLabRecallPrefs", view = "/WEB-INF/jsp/provider/setLabRecallPrefs.jsp")
    @Outcome(name = "genEncounterWindowSize", view = "/WEB-INF/jsp/provider/setEncounterWindowSize.jsp")
    @Outcome(name = "genQuickChartSize", view = "/WEB-INF/jsp/provider/setQuickChartSize.jsp")
    @Outcome(name = "genEDocBrowserInDocumentReport", view = "/WEB-INF/jsp/provider/setEDocBrowserInDocumentReport.jsp")
    @Outcome(name = "genEDocBrowserInMasterFile", view = "/WEB-INF/jsp/provider/setEDocBrowserInMasterFile.jsp")
    @Outcome(name = "genPatientNameLength", view = "/WEB-INF/jsp/provider/setPatientNameLength.jsp")
    @Outcome(name = "genDisplayDocumentAs", view = "/WEB-INF/jsp/provider/setDisplayDocumentAs.jsp")
    @Outcome(name = "genAppointmentCardPrefs", view = "/WEB-INF/jsp/provider/setAppointmentCardPrefs.jsp")
    @Outcome(name = "genDashboardPrefs", view = "/WEB-INF/jsp/provider/setDashboardPrefs.jsp")
    @Outcome(name = "genPreventionPrefs", view = "/WEB-INF/jsp/provider/setPreventionPrefs.jsp")
    @Outcome(name = "genLabMacroPrefs", view = "/WEB-INF/jsp/provider/setLabMacroPrefs.jsp")
    public String setProviderStaleDate(HttpServletRequest request, HttpServletResponse response, PageMessages messages) {
        String[] operations = request.getParameterValues("method");
        if (operations != null && Arrays.stream(operations).anyMatch(operation ->
                CHART_LINK_OPERATIONS.contains(operation) || TICKLER_OPERATIONS.contains(operation))) {
            return rejectMisplacedPreference(request, response, operations);
        }
        return execute(request, response, messages);
    }

    @GetOrPostMapping("/setTicklerPreferences")
    @Outcome(view = "/WEB-INF/jsp/provider/setTicklerPreferences.jsp")
    @Outcome(name = "complete", view = "/WEB-INF/jsp/provider/setTicklerPreferences.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/provider/setTicklerPreferences.jsp?error")
    public String setTicklerPreferences(HttpServletRequest request, HttpServletResponse response, PageMessages messages) {
        String[] operations = request.getParameterValues("method");
        if (operations == null || operations.length != 1 || !TICKLER_OPERATIONS.contains(operations[0])) {
            return rejectMisplacedPreference(request, response, operations);
        }
        return execute(request, response, messages);
    }

    /** A recognized save still requires POST, even on a page that cannot perform it. */
    private String rejectMisplacedPreference(HttpServletRequest request, HttpServletResponse response, String[] operations) {
        if (operations != null && operations.length == 1 && changesPreference(operations[0])
                && refuseUnlessPost(request, response)) {
            return NONE;
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }

    private boolean changesPreference(String method) {
        return method != null && methodMap.containsKey(method) && !method.startsWith("view");
    }

    /**
     * Dispatches to the appropriate preference method based on the "method" request parameter.
     *
     * <p>Routes to method implementations registered in {@link #init()}. Falls back to
     * {@link #view} when the method parameter is null or unrecognized.</p>
     *
     * <p>Validates the provider session before dispatching. All routed methods can safely
     * assume a valid, non-null {@link LoggedInInfo} with a non-null provider number.</p>
     *
     * @return String the Struts2 result name from the dispatched method
     * @throws SecurityException if no valid session or provider number is found
     */
    public String execute(HttpServletRequest request, HttpServletResponse response, PageMessages messages) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        String method = request.getParameter("method");
        boolean isMutating = changesPreference(method);
        if (isMutating && refuseUnlessPost(request, response)) {
            return NONE;
        }
        String requiredRight = isMutating ? SecurityInfoManager.WRITE : SecurityInfoManager.READ;
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_pref", requiredRight, null)) {
            throw new SecurityException("missing required sec object (_pref)");
        }

        return methodMap.getOrDefault(method, (_, _, _) -> view(request)).handle(request, response, messages);
    }

    /**
     * Answers 405 with {@code Allow: POST} unless the request is a POST. Every method in {@link #methodMap}
     * that writes or removes a preference starts with this, because each one is reached only from its
     * page's POST form or POST request; the view methods stay open to GET.
     *
     * @return {@code true} when the request was refused and the caller must return {@link #NONE}
     */
    /**
     * Resolves the authenticated session for this request, failing closed with
     * {@link SecurityException} when no session or provider number is bound.
     *
     * @param req HttpServletRequest the active request
     * @return LoggedInInfo non-null authenticated session with a non-null provider number
     * @throws SecurityException when the request has no valid provider session
     */
    private static LoggedInInfo requireLoggedInInfo(HttpServletRequest req) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(req);
        if (loggedInInfo == null || loggedInInfo.getLoggedInProviderNo() == null) {
            throw new SecurityException("No valid session found");
        }
        return loggedInInfo;
    }

    private boolean refuseUnlessPost(HttpServletRequest request, HttpServletResponse response) {
        if ("POST".equals(request.getMethod())) {
            return false;
        }
        response.setHeader("Allow", "POST");
        response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        return true;
    }

    /**
     * Removes the stale-note-date and stale-format user properties for the logged-in provider.
     *
     * @return {@link #SUCCESS} after deletion, with {@code status} request attribute set to {@code "success"}
     * @throws SecurityException if no valid session is found
     */
    public String remove(HttpServletRequest request, HttpServletResponse response) {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || loggedInInfo.getLoggedInProviderNo() == null) {
            throw new SecurityException("No valid session found");
        }
        String provider = loggedInInfo.getLoggedInProviderNo();

        UserProperty prop = this.userPropertyDAO.getProp(provider, UserProperty.STALE_NOTEDATE);
        if (prop != null) {
            this.userPropertyDAO.delete(prop);
        }

        UserProperty prop2 = this.userPropertyDAO.getProp(provider, UserProperty.STALE_FORMAT);
        if (prop2 != null) {
            this.userPropertyDAO.delete(prop2);
        }

        request.setAttribute("status", "success");
        return SUCCESS;
    }

    /**
     * Displays the provider property configuration form with stale-note-date and stale-format options.
     *
     * <p>Loads the current property values from the database (or creates defaults)
     * and populates dropdown option lists for the JSP view.</p>
     *
     * @return {@link #SUCCESS} to forward to the property configuration JSP
     * @throws SecurityException if no valid session is found
     */
    public String view(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || loggedInInfo.getLoggedInProviderNo() == null) {
            throw new SecurityException("No valid session found");
        }
        String provider = loggedInInfo.getLoggedInProviderNo();
        request.setAttribute("providerNo", provider);

        UserProperty prop = this.userPropertyDAO.getProp(provider, UserProperty.STALE_NOTEDATE);
        if (prop == null) {
            prop = new UserProperty();
            prop.setProviderNo(provider);
            prop.setName(UserProperty.STALE_NOTEDATE);
        }
        this.setDateProperty(prop);

        UserProperty prop2 = this.userPropertyDAO.getProp(provider, UserProperty.STALE_FORMAT);
        if (prop2 == null) {
            prop2 = new UserProperty();
            prop2.setProviderNo(provider);
            prop2.setName(UserProperty.STALE_FORMAT);
        }
        this.setSingleViewProperty(prop2);

        List<LabelValueBean> staleOptions = new ArrayList<>();
        staleOptions.add(new LabelValueBean("All", "A"));
        for (int i = 0; i <= 36; i++) {
            staleOptions.add(new LabelValueBean(String.valueOf(i), "-" + i));
        }
        request.setAttribute("staleDateOptions", staleOptions);

        List<LabelValueBean> viewOptions = new ArrayList<>();
        viewOptions.add(new LabelValueBean("No", "no"));
        viewOptions.add(new LabelValueBean("Yes", "yes"));
        request.setAttribute("viewOptions", viewOptions);

        return SUCCESS;
    }


    /**
     * Saves user stale note date and single view format preferences.
     *
     * @return SUCCESS constant for Struts navigation
     * @throws SecurityException if no valid session is found
     */
    public String save(HttpServletRequest request, HttpServletResponse response) {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || loggedInInfo.getLoggedInProviderNo() == null) {
            throw new SecurityException("No valid session found");
        }
        String provider = loggedInInfo.getLoggedInProviderNo();

        String staleDateValue = request.getParameter("dateProperty.value");
        String singleViewValue = request.getParameter("singleViewProperty.value");

        UserProperty prop = this.userPropertyDAO.getProp(provider, UserProperty.STALE_NOTEDATE);
        if (prop == null) {
            prop = new UserProperty();
            prop.setProviderNo(provider);
            prop.setName(UserProperty.STALE_NOTEDATE);
        }
        prop.setValue(staleDateValue);
        userPropertyDAO.saveProp(prop);

        UserProperty prop2 = this.userPropertyDAO.getProp(provider, UserProperty.STALE_FORMAT);
        if (prop2 == null) {
            prop2 = new UserProperty();
            prop2.setProviderNo(provider);
            prop2.setName(UserProperty.STALE_FORMAT);
        }
        prop2.setValue(singleViewValue);
        userPropertyDAO.saveProp(prop2);

        request.setAttribute("status", "success");
        return SUCCESS;
    }

    /**
     * typically set from inside the JSP class providerupdatepreference.jsp
     *
     * @param request
     */
    public void updateOrCreateProviderProperties(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        List<UserProperty> userProperties = new ArrayList<>();
        String propertyValue;
        UserProperty property;

        propertyValue = StringUtils.trimToNull(request.getParameter(UserProperty.SCHEDULE_WEEK_VIEW_WEEKENDS));
        property = userPropertyDAO.getProp(providerNo, UserProperty.SCHEDULE_WEEK_VIEW_WEEKENDS);
        if (property == null) {
            property = new UserProperty();
            property.setProviderNo(providerNo);
            property.setName(UserProperty.SCHEDULE_WEEK_VIEW_WEEKENDS);
        }
        property.setValue(String.valueOf(Boolean.parseBoolean(propertyValue)));
        userPropertyDAO.saveProp(property);

    }

    public String viewDefaultSex(HttpServletRequest request) {

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserProperty prop = this.userPropertyDAO.getProp(providerNo, UserProperty.DEFAULT_SEX);

        if (prop == null) {
            prop = new UserProperty();
        }

        ArrayList<LabelValueBean> serviceList = new ArrayList<LabelValueBean>();
        serviceList.add(new LabelValueBean("M", "M"));
        serviceList.add(new LabelValueBean("F", "F"));

        request.setAttribute("dropOpts", serviceList);

        request.setAttribute("dateProperty", prop);

        request.setAttribute("providertitle", "provider.setDefaultSex.title");
        request.setAttribute("providermsgPrefs", "provider.setDefaultSex.msgPrefs");
        request.setAttribute("providermsgProvider", "provider.setDefaultSex.msgDefaultSex");
        request.setAttribute("providermsgEdit", "provider.setDefaultSex.msgEdit");
        request.setAttribute("providerbtnSubmit", "provider.setDefaultSex.btnSubmit");
        request.setAttribute("providermsgSuccess", "provider.setDefaultSex.msgSuccess");
        request.setAttribute("method", "saveDefaultSex");

        this.setDateProperty(prop);
        return "gen";
    }

    public String saveDefaultSex(HttpServletRequest request, HttpServletResponse response) {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();


        UserProperty prop = this.getDateProperty();
        String fmt = prop != null ? prop.getValue() : "";
        UserProperty saveProperty = this.userPropertyDAO.getProp(providerNo, UserProperty.DEFAULT_SEX);

        if (saveProperty == null) {
            saveProperty = new UserProperty();
            saveProperty.setProviderNo(providerNo);
            saveProperty.setName(UserProperty.DEFAULT_SEX);
        }

        saveProperty.setValue(fmt);
        this.userPropertyDAO.saveProp(saveProperty);

        request.setAttribute("status", "success");
        request.setAttribute("providertitle", "provider.setDefaultSex.title");
        request.setAttribute("providermsgPrefs", "provider.setDefaultSex.msgPrefs");
        request.setAttribute("providermsgProvider", "provider.setDefaultSex.msgDefaultSex");
        request.setAttribute("providermsgEdit", "provider.setDefaultSex.msgEdit");
        request.setAttribute("providerbtnSubmit", "provider.setDefaultSex.btnSubmit");
        request.setAttribute("providermsgSuccess", "provider.setDefaultSex.msgSuccess");
        request.setAttribute("method", "saveDefaultSex");

        return "gen";
    }
    /////

    public String viewHCType(HttpServletRequest request) {

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();


        UserProperty prop = this.userPropertyDAO.getProp(providerNo, UserProperty.HC_TYPE);

        if (prop == null) {
            prop = new UserProperty();
        }

        // Add all provinces / states to serviceList
        ArrayList<LabelValueBean> serviceList = constructProvinceList();

        request.setAttribute("dropOpts", serviceList);

        request.setAttribute("dateProperty", prop);

        request.setAttribute("providertitle", "provider.setHCType.title");
        request.setAttribute("providermsgPrefs", "provider.setHCType.msgPrefs");
        request.setAttribute("providermsgProvider", "provider.setHCType.msgHCType");
        request.setAttribute("providermsgEdit", "provider.setHCType.msgEdit");
        request.setAttribute("providerbtnSubmit", "provider.setHCType.btnSubmit");
        request.setAttribute("providermsgSuccess", "provider.setHCType.msgSuccess");
        request.setAttribute("method", "saveHCType");

        this.setDateProperty(prop);
        return "gen";
    }

    public String saveHCType(HttpServletRequest request, HttpServletResponse response) {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }


        UserProperty prop = this.getDateProperty();
        String fmt = prop != null ? prop.getValue() : "";
        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserProperty saveProperty = this.userPropertyDAO.getProp(providerNo, UserProperty.HC_TYPE);

        if (saveProperty == null) {
            saveProperty = new UserProperty();
            saveProperty.setProviderNo(providerNo);
            saveProperty.setName(UserProperty.HC_TYPE);
        }

        saveProperty.setValue(fmt);
        this.userPropertyDAO.saveProp(saveProperty);

        request.setAttribute("status", "success");
        request.setAttribute("providertitle", "provider.setHCType.title");
        request.setAttribute("providermsgPrefs", "provider.setHCType.msgPrefs");
        request.setAttribute("providermsgProvider", "provider.setHCType.msgHCType");
        request.setAttribute("providermsgEdit", "provider.setHCType.msgEdit");
        request.setAttribute("providerbtnSubmit", "provider.setHCType.btnSubmit");
        request.setAttribute("providermsgSuccess", "provider.setHCType.msgSuccess");
        request.setAttribute("method", "saveHCType");

        return "gen";
    }


    /////


    public String viewRxPageSize(HttpServletRequest request) {

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserProperty prop = this.userPropertyDAO.getProp(providerNo, UserProperty.RX_PAGE_SIZE);

        if (prop == null) {
            prop = new UserProperty();
        }

        request.setAttribute("providertitle", "provider.setRxPageSize.title");
        request.setAttribute("providermsgPrefs", "provider.setRxPageSize.msgPrefs");
        request.setAttribute("providermsgProvider", "provider.setRxPageSize.msgPageSize");
        request.setAttribute("providermsgEdit", "provider.setRxPageSize.msgEdit");
        request.setAttribute("providerbtnSubmit", "provider.setRxPageSize.btnSubmit");
        request.setAttribute("providermsgSuccess", "provider.setRxPageSize.msgSuccess");
        request.setAttribute("method", "saveRxPageSize");

        this.setRxPageSizeProperty(prop);
        return "genRxPageSize";
    }

    public String saveRxPageSize(HttpServletRequest request, HttpServletResponse response) {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();


        UserProperty UPageSize = getRxPageSizeProperty();
        String rxPageSize = "";
        if (UPageSize != null)
            rxPageSize = UPageSize.getValue();
        UserProperty prop = this.userPropertyDAO.getProp(providerNo, UserProperty.RX_PAGE_SIZE);
        if (prop == null) {
            prop = new UserProperty();
            prop.setName(UserProperty.RX_PAGE_SIZE);
            prop.setProviderNo(providerNo);
        }
        prop.setValue(rxPageSize);
        this.userPropertyDAO.saveProp(prop);

        request.setAttribute("status", "success");
        request.setAttribute("rxPageSizeProperty", prop);
        request.setAttribute("providertitle", "provider.setRxPageSize.title");
        request.setAttribute("providermsgPrefs", "provider.setRxPageSize.msgPrefs");
        request.setAttribute("providermsgProvider", "provider.setRxPageSize.msgPageSize");
        request.setAttribute("providermsgEdit", "provider.setRxPageSize.msgEdit");
        request.setAttribute("providerbtnSubmit", "provider.setRxPageSize.btnSubmit");
        request.setAttribute("providermsgSuccess", "provider.setRxPageSize.msgSuccess");
        request.setAttribute("method", "saveRxPageSize");
        return "genRxPageSize";
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String saveDefaultDocQueue(HttpServletRequest request, HttpServletResponse response) {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }
        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();


        UserProperty existingQ = this.getExistingDefaultDocQueueProperty();
        UserProperty newQ = this.getNewDefaultDocQueueProperty();
        String mode = request.getParameter("chooseMode");
        boolean createsQueue = "new".equalsIgnoreCase(mode);
        String defaultQ;
        if (createsQueue && newQ != null)
            defaultQ = newQ.getValue();
        else if ("existing".equalsIgnoreCase(mode) && existingQ != null)
            defaultQ = existingQ.getValue();
        else {
            return defaultDocQueueNotSaved(request);
        }
        if (createsQueue && (defaultQ == null || defaultQ.isBlank())) {
            return defaultDocQueueNotSaved(request);
        }
        UserProperty prop;
        try {
            prop = createsQueue ? providerDocumentQueueService.createDefaultQueue(providerNo, defaultQ)
                    : providerDocumentQueueService.selectDefaultQueue(providerNo, defaultQ);
        } catch (RuntimeException e) {
            logger.error("Unable to save default document queue ({})", e.getClass().getSimpleName());
            return defaultDocQueueNotSaved(request);
        }
        request.setAttribute("status", "success");
        request.setAttribute("defaultDocQueueProperty", prop);
        request.setAttribute("providertitle", "provider.setDefaultDocumentQueue.title");
        request.setAttribute("providermsgPrefs", "provider.setDefaultDocumentQueue.msgPrefs");
        request.setAttribute("providermsgProvider", "provider.setDefaultDocumentQueue.msgProfileView");
        request.setAttribute("providermsgSuccess", "provider.setDefaultDocumentQueue.msgSuccess");
        request.setAttribute("method", "saveDefaultDocQueue");
        return "genDefaultDocQueue";
    }

    private String defaultDocQueueNotSaved(HttpServletRequest request) {
        request.setAttribute("status", "error");
        request.setAttribute("providertitle", "provider.setDefaultDocumentQueue.title");
        request.setAttribute("providermsgPrefs", "provider.setDefaultDocumentQueue.msgPrefs");
        request.setAttribute("providermsgProvider", "provider.setDefaultDocumentQueue.msgProfileView");
        request.setAttribute("providermsgSuccess", "provider.setDefaultDocumentQueue.msgNotSaved");
        request.setAttribute("method", "saveDefaultDocQueue");
        return "genDefaultDocQueue";
    }

    //public String viewDefaultDocQueue(){
    //    return "genDefaultDocQueue";
    //}
    public String viewDefaultDocQueue(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();


        UserProperty prop = this.userPropertyDAO.getProp(providerNo, UserProperty.DOC_DEFAULT_QUEUE);
        UserProperty propNew = new UserProperty();

        if (prop == null) {
            prop = new UserProperty();
        }
        List<Hashtable> queues = queueDao.getQueues();
        Collection<LabelValueBean> viewChoices = new ArrayList<LabelValueBean>();
        viewChoices.add(new LabelValueBean("None", "-1"));
        for (Hashtable ht : queues) {
            viewChoices.add(new LabelValueBean((String) ht.get("queue"), ht.get("id").toString()));
        }
        request.setAttribute("viewChoices", viewChoices);
        request.setAttribute("providertitle", "provider.setDefaultDocumentQueue.title");
        request.setAttribute("providermsgPrefs", "provider.setDefaultDocumentQueue.msgPrefs");
        request.setAttribute("providermsgProvider", "provider.setDefaultDocumentQueue.msgProfileView");
        request.setAttribute("providermsgEditFromExisting", "provider.setDefaultDocumentQueue.msgEditFromExisting");
        request.setAttribute("providermsgEditSaveNew", "provider.setDefaultDocumentQueue.msgEditSaveNew");
        request.setAttribute("providerbtnSubmit", "provider.setDefaultDocumentQueue.btnSubmit");
        request.setAttribute("providermsgSuccess", "provider.setDefaultDocumentQueue.msgSuccess");
        request.setAttribute("method", "saveDefaultDocQueue");
        this.setExistingDefaultDocQueueProperty(prop);
        this.setNewDefaultDocQueueProperty(propNew);
        return "genDefaultDocQueue";
    }

    public String viewRxProfileView(HttpServletRequest request) {

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();


        UserProperty prop = this.userPropertyDAO.getProp(providerNo, UserProperty.RX_PROFILE_VIEW);

        if (prop == null) {
            prop = new UserProperty();
        }
        // The page ticks the boxes whose viewChoices value is in this array.
        prop.setValueArray(RxProfileViews.shown(prop.getValue()).toArray(String[]::new));
        Collection<LabelValueBean> viewChoices = new ArrayList<LabelValueBean>();
        viewChoices.add(new LabelValueBean("Current", "show_current"));
        viewChoices.add(new LabelValueBean("All", "show_all"));
        viewChoices.add(new LabelValueBean("Active", "active"));
        viewChoices.add(new LabelValueBean("Expired", "inactive"));
        viewChoices.add(new LabelValueBean("Longterm/Acute", "longterm_acute"));
        viewChoices.add(new LabelValueBean("Longterm/Acute/Inactive/External", "longterm_acute_inactive_external"));
        request.setAttribute("viewChoices", viewChoices);
        request.setAttribute("providertitle", "provider.setRxProfileView.title");
        request.setAttribute("providermsgPrefs", "provider.setRxProfileView.msgPrefs");
        request.setAttribute("providermsgProvider", "provider.setRxProfileView.msgProfileView");
        request.setAttribute("providermsgEdit", "provider.setRxProfileView.msgEdit");
        request.setAttribute("providerbtnSubmit", "provider.setRxProfileView.btnSubmit");
        request.setAttribute("providermsgSuccess", "provider.setRxProfileView.msgSuccess");
        request.setAttribute("method", "saveRxProfileView");


        this.setRxProfileViewProperty(prop);

        return "genRxProfileView";
    }

    public String saveRxProfileView(HttpServletRequest request, HttpServletResponse response) {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }

        try {
            LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
            String providerNo = loggedInInfo.getLoggedInProviderNo();


            UserProperty UProfileView = this.getRxProfileViewProperty();
            String[] va = null;
            if (UProfileView != null)
                va = UProfileView.getValueArray();
            UserProperty prop = this.userPropertyDAO.getProp(providerNo, UserProperty.RX_PROFILE_VIEW);
            if (prop == null) {
                prop = new UserProperty();
                prop.setName(UserProperty.RX_PROFILE_VIEW);
                prop.setProviderNo(providerNo);
            }

            String rxProfileView = "";
            if (va != null) {
                for (int i = 0; i < va.length; i++) {
                    rxProfileView += " " + va[i] + " ";
                }
            }
            prop.setValue(rxProfileView);
            this.userPropertyDAO.saveProp(prop);

            request.setAttribute("status", "success");
            request.setAttribute("defaultDocQueueProperty", prop);
            request.setAttribute("providertitle", "provider.setRxProfileView.title");
            request.setAttribute("providermsgPrefs", "provider.setRxProfileView.msgPrefs");
            request.setAttribute("providermsgProvider", "provider.setRxProfileView.msgProfileView");
            request.setAttribute("providermsgEdit", "provider.setRxProfileView.msgEdit");
            request.setAttribute("providerbtnSubmit", "provider.setRxProfileView.btnSubmit");
            request.setAttribute("providermsgSuccess", "provider.setRxProfileView.msgSuccess");
            request.setAttribute("method", "saveRxProfileView");
        } catch (Exception e) {
            MiscUtils.getLogger().error("Failed to save Rx profile view preference", e);
            request.setAttribute("status", "error");
        }

        return "genRxProfileView";
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String viewShowPatientDOB(HttpServletRequest request) {

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();


        UserProperty prop = this.userPropertyDAO.getProp(providerNo, UserProperty.RX_SHOW_PATIENT_DOB);

        String propValue = "";
        if (prop == null) {
            prop = new UserProperty();
        } else {
            propValue = prop.getValue();
        }

        //String [] propertyArray= new String[7];
        boolean checked;
        if (propValue.equalsIgnoreCase("yes"))
            checked = true;
        else
            checked = false;

        prop.setChecked(checked);
        request.setAttribute("rxShowPatientDOBProperty", prop);
        request.setAttribute("providertitle", "provider.setShowPatientDOB.title");
        request.setAttribute("providermsgPrefs", "provider.setShowPatientDOB.msgPrefs");
        request.setAttribute("providermsgProvider", "provider.setShowPatientDOB.msgProfileView");
        request.setAttribute("providermsgEdit", "provider.setShowPatientDOB.msgEdit");
        request.setAttribute("providerbtnSubmit", "provider.setShowPatientDOB.btnSubmit");
        request.setAttribute("providermsgSuccess", "provider.setShowPatientDOB.msgSuccess");
        request.setAttribute("method", "saveShowPatientDOB");

        this.setRxShowPatientDOBProperty(prop);
        return "genShowPatientDOB";
    }

    public String saveShowPatientDOB(HttpServletRequest request, HttpServletResponse response) {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }
        String checkboxValue = request.getParameter("rxShowPatientDOBProperty.checked");

        UserProperty UShowPatientDOB = this.getRxShowPatientDOBProperty();

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserProperty prop = this.userPropertyDAO.getProp(providerNo, UserProperty.RX_SHOW_PATIENT_DOB);
        if (prop == null) {
            prop = new UserProperty();
            prop.setName(UserProperty.RX_SHOW_PATIENT_DOB);
            prop.setProviderNo(providerNo);
        }
        boolean checked = checkboxValue != null;
        String showPatientDOB = "no";
        if (checked)
            showPatientDOB = "yes";
        prop.setValue(showPatientDOB);
        this.userPropertyDAO.saveProp(prop);

        request.setAttribute("status", "success");
        request.setAttribute("rxShowPatientDOBProperty", prop);
        request.setAttribute("providertitle", "provider.setShowPatientDOB.title");
        request.setAttribute("providermsgPrefs", "provider.setShowPatientDOB.msgPrefs");
        request.setAttribute("providermsgProvider", "provider.setShowPatientDOB.msgProfileView");
        request.setAttribute("providermsgEdit", "provider.setShowPatientDOB.msgEdit");
        request.setAttribute("providerbtnSubmit", "provider.setShowPatientDOB.btnSubmit");
        if (checked)
            request.setAttribute("providermsgSuccess", "provider.setShowPatientDOB.msgSuccess_selected");
        else
            request.setAttribute("providermsgSuccess", "provider.setShowPatientDOB.msgSuccess_unselected");
        request.setAttribute("method", "saveShowPatientDOB");
        return "genShowPatientDOB";
    }





    public String viewDefaultQuantity(HttpServletRequest request) {

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserProperty quantity = this.userPropertyDAO.getProp(providerNo, "rxDefaultQuantityProperty");

        if (quantity == null) {
            quantity = new UserProperty();
        }

        //request.setAttribute("propert", propertyToSet);
        request.setAttribute("quantity", quantity);
        request.setAttribute("providertitle", "provider.setRxDefaultQuantity.title");
        request.setAttribute("providermsgPrefs", "provider.setRxDefaultQuantity.msgPrefs");
        request.setAttribute("providermsgProvider", "provider.setRxDefaultQuantity.msgDefaultQuantity");
        request.setAttribute("providermsgEdit", "provider.setRxDefaultQuantity.msgEdit");
        request.setAttribute("providerbtnSubmit", "provider.setRxDefaultQuantity.btnSubmit");
        request.setAttribute("providermsgSuccess", "provider.setRxDefaultQuantity.msgSuccess");
        request.setAttribute("method", "saveDefaultQuantity");

        this.setRxDefaultQuantityProperty(quantity);

        return "genRxDefaultQuantity";
    }

    public String saveDefaultQuantity(HttpServletRequest request, HttpServletResponse response) {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }
        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserProperty UDefaultQuantity = this.getRxDefaultQuantityProperty();
        String quantity = UDefaultQuantity != null ? UDefaultQuantity.getValue() : "";

        UserProperty prop = this.userPropertyDAO.getProp(providerNo, "rxDefaultQuantityProperty");
        if (prop == null) {
            prop = new UserProperty();
            prop.setName("rxDefaultQuantityProperty");
            prop.setProviderNo(providerNo);
        }
        prop.setValue(quantity);
        this.userPropertyDAO.saveProp(prop);

        request.setAttribute("status", "success");
        request.setAttribute("quantity", quantity);
        request.setAttribute("providertitle", "provider.setRxDefaultQuantity.title");
        request.setAttribute("providermsgPrefs", "provider.setRxDefaultQuantity.msgPrefs");
        request.setAttribute("providermsgProvider", "provider.setRxDefaultQuantity.msgDefaultQuantity");
        request.setAttribute("providermsgEdit", "provider.setRxDefaultQuantity.msgEdit");
        request.setAttribute("providerbtnSubmit", "provider.setRxDefaultQuantity.btnSubmit");
        request.setAttribute("providermsgSuccess", "provider.setRxDefaultQuantity.msgSuccess");
        request.setAttribute("method", "saveDefaultQuantity");
        return "genRxDefaultQuantity";
    }

    /////


    /*ontario md*/
    public String viewOntarioMDId(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserProperty prop = this.userPropertyDAO.getProp(providerNo, UserProperty.ONTARIO_MD_USERNAME);
        UserProperty prop2 = this.userPropertyDAO.getProp(providerNo, UserProperty.ONTARIO_MD_PASSWORD);

        if (prop == null) {
            prop = new UserProperty();
        }

        if (prop2 == null) {
            prop2 = new UserProperty();
        }

        //request.setAttribute("propert", propertyToSet);
        request.setAttribute("dateProperty", prop);
        request.setAttribute("dateProperty2", prop2);


        request.setAttribute("providertitle", "provider.setOntarioMD.title"); //=Set Configuration
        request.setAttribute("providermsgPrefs", "provider.setOntarioMD.msgPrefs"); //=Preferences"); //
        request.setAttribute("providermsgProvider", "provider.setOntarioMD.msgProvider"); //=Configuration ID
        request.setAttribute("providermsgEdit", "provider.setOntarioMD.msgEdit"); //=Enter configuration value
        request.setAttribute("providerbtnSubmit", "provider.setOntarioMD.btnSubmit"); //=Save
        request.setAttribute("providermsgSuccess", "provider.setOntarioMD.msgSuccess"); //=Configuration saved
        request.setAttribute("method", "saveOntarioMDId");

        this.setDateProperty(prop);
        return "gen";
    }


    public String saveOntarioMDId(HttpServletRequest request, HttpServletResponse response) {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();


        UserProperty UdrugrefId = this.getDateProperty();
        String drugrefId = "";

        if (UdrugrefId != null) {
            drugrefId = UdrugrefId.getValue();
        }

        UserProperty prop = this.userPropertyDAO.getProp(providerNo, UserProperty.ONTARIO_MD_USERNAME);

        if (prop == null) {
            prop = new UserProperty();
            prop.setName(UserProperty.ONTARIO_MD_USERNAME);
            prop.setProviderNo(providerNo);
        }
        prop.setValue(drugrefId);

        this.userPropertyDAO.saveProp(prop);


        UserProperty UdrugrefId2 = this.getDateProperty2();
        String drugrefId2 = "";

        if (UdrugrefId2 != null) {
            drugrefId2 = UdrugrefId2.getValue();
        }

        // The password box always opens empty (the stored password is never sent to the browser), so an empty
        // box means "keep the stored password": saving only the username must not clear it.
        if (drugrefId2 != null && !drugrefId2.isEmpty()) {
            UserProperty prop2 = this.userPropertyDAO.getProp(providerNo, UserProperty.ONTARIO_MD_PASSWORD);

            if (prop2 == null) {
                prop2 = new UserProperty();
                prop2.setName(UserProperty.ONTARIO_MD_PASSWORD);
                prop2.setProviderNo(providerNo);
            }
            prop2.setValue(drugrefId2);

            this.userPropertyDAO.saveProp(prop2);
        }


        request.setAttribute("status", "success");
        request.setAttribute("dateProperty", prop);
        request.setAttribute("providertitle", "provider.setOntarioMD.title"); //=Set Configuration
        request.setAttribute("providermsgPrefs", "provider.setOntarioMD.msgPrefs"); //=Preferences"); //
        request.setAttribute("providermsgProvider", "provider.setOntarioMD.msgProvider"); //=Configuration ID
        request.setAttribute("providermsgEdit", "provider.setOntarioMD.msgEdit"); //=Enter configuration value
        request.setAttribute("providerbtnSubmit", "provider.setOntarioMD.btnSubmit"); //=Save
        request.setAttribute("providermsgSuccess", "provider.setOntarioMD.msgSuccess"); //=Configuration saved
        request.setAttribute("method", "saveOntarioMDId");
        return "gen";
    }
    /*ontario md*/

    public String viewConsultationRequestCuffOffDate(HttpServletRequest request) {

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserProperty prop = this.userPropertyDAO.getProp(providerNo, UserProperty.CONSULTATION_TIME_PERIOD_WARNING);

        if (prop == null) {
            prop = new UserProperty();
        }

        request.setAttribute("dateProperty", prop);

        request.setAttribute("providertitle", "provider.setConsultationCutOffDate.title"); //=Set Configuration
        request.setAttribute("providermsgPrefs", "provider.setConsultationCutOffDate.msgPrefs"); //=Preferences"); //
        request.setAttribute("providermsgProvider", "provider.setConsultationCutOffDate.msgProvider"); //=Configuration ID
        request.setAttribute("providermsgEdit", "provider.setConsultationCutOffDate.msgEdit"); //=Enter configuration value
        request.setAttribute("providerbtnSubmit", "provider.setConsultationCutOffDate.btnSubmit"); //=Save
        request.setAttribute("providermsgSuccess", "provider.setConsultationCutOffDate.msgSuccess"); //=Configuration saved
        request.setAttribute("method", "saveConsultationRequestCuffOffDate");

        this.setDateProperty(prop);
        return "gen";
    }


    public String saveConsultationRequestCuffOffDate(HttpServletRequest request, HttpServletResponse response, PageMessages messages) {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserProperty UdrugrefId = this.getDateProperty();
        String drugrefId = "";

        if (UdrugrefId != null) {
            drugrefId = UdrugrefId.getValue();
        }

        if (!io.github.carlos_emr.carlos.utility.ConsultationWarningPeriod.isValid(drugrefId)) {
            messages.addError("provider.consultationWarning.invalid");
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            viewConsultationRequestCuffOffDate(request);
            this.setDateProperty(UdrugrefId);
            request.setAttribute("dateProperty", UdrugrefId);
            request.setAttribute("preferenceValidationError", messages.text("provider.consultationWarning.invalid"));
            return "gen";
        }
        drugrefId = io.github.carlos_emr.carlos.utility.ConsultationWarningPeriod.normalized(drugrefId);

        UserProperty prop = this.userPropertyDAO.getProp(providerNo, UserProperty.CONSULTATION_TIME_PERIOD_WARNING);

        if (prop == null) {
            prop = new UserProperty();
            prop.setName(UserProperty.CONSULTATION_TIME_PERIOD_WARNING);
            prop.setProviderNo(providerNo);
        }
        prop.setValue(drugrefId);

        this.userPropertyDAO.saveProp(prop);

        request.setAttribute("status", "success");
        request.setAttribute("dateProperty", prop);
        request.setAttribute("providertitle", "provider.setConsultationCutOffDate.title"); //=Set Configuration
        request.setAttribute("providermsgPrefs", "provider.setConsultationCutOffDate.msgPrefs"); //=Preferences"); //
        request.setAttribute("providermsgProvider", "provider.setConsultationCutOffDate.msgProvider"); //=Configuration ID
        request.setAttribute("providermsgEdit", "provider.setConsultationCutOffDate.msgEdit"); //=Enter configuration value
        request.setAttribute("providerbtnSubmit", "provider.setConsultationCutOffDate.btnSubmit"); //=Save
        request.setAttribute("providermsgSuccess", "provider.setConsultationCutOffDate.msgSuccess"); //=Configuration saved
        request.setAttribute("method", "saveConsultationRequestCuffOffDate");
        return "gen";
    }


    //// CONSULT TEAM

    public String viewConsultationRequestTeamWarning(HttpServletRequest request) {

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserProperty prop = this.userPropertyDAO.getProp(providerNo, UserProperty.CONSULTATION_TEAM_WARNING);

        if (prop == null) {
            prop = new UserProperty();
        }

        EctConsultationFormRequestUtil conUtil = new EctConsultationFormRequestUtil();
        conUtil.estTeams();
        Vector<String> vect = conUtil.teamVec;

        ArrayList<LabelValueBean> serviceList = new ArrayList<LabelValueBean>();
        serviceList.add(new LabelValueBean("All", "-1"));
        for (String s : vect) {
            serviceList.add(new LabelValueBean(s, s));
        }
        serviceList.add(new LabelValueBean("None", ""));


        //conUtil.teamVec.add("All");
        //conUtil.teamVec.add("None");

        request.setAttribute("dropOpts", serviceList);

        request.setAttribute("dateProperty", prop);

        request.setAttribute("providertitle", "provider.setConsultationTeamWarning.title"); //=Set Configuration
        request.setAttribute("providermsgPrefs", "provider.setConsultationTeamWarning.msgPrefs"); //=Preferences"); //
        request.setAttribute("providermsgProvider", "provider.setConsultationTeamWarning.msgProvider"); //=Configuration ID
        request.setAttribute("providermsgEdit", "provider.setConsultationTeamWarning.msgEdit"); //=Enter configuration value
        request.setAttribute("providerbtnSubmit", "provider.setConsultationTeamWarning.btnSubmit"); //=Save
        request.setAttribute("providermsgSuccess", "provider.setConsultationTeamWarning.msgSuccess"); //=Configuration saved
        request.setAttribute("method", "saveConsultationRequestTeamWarning");

        this.setDateProperty(prop);
        return "gen";
    }


    public String saveConsultationRequestTeamWarning(HttpServletRequest request, HttpServletResponse response) {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserProperty UdrugrefId = this.getDateProperty();
        String drugrefId = "";

        if (UdrugrefId != null) {
            drugrefId = UdrugrefId.getValue();
        }

        UserProperty prop = this.userPropertyDAO.getProp(providerNo, UserProperty.CONSULTATION_TEAM_WARNING);

        if (prop == null) {
            prop = new UserProperty();
            prop.setName(UserProperty.CONSULTATION_TEAM_WARNING);
            prop.setProviderNo(providerNo);
        }
        prop.setValue(drugrefId);

        this.userPropertyDAO.saveProp(prop);


        EctConsultationFormRequestUtil conUtil = new EctConsultationFormRequestUtil();
        conUtil.estTeams();
        Vector<String> vect = conUtil.teamVec;

        ArrayList<LabelValueBean> serviceList = new ArrayList<LabelValueBean>();
        serviceList.add(new LabelValueBean("All", "-1"));
        for (String s : vect) {
            serviceList.add(new LabelValueBean(s, s));
        }
        serviceList.add(new LabelValueBean("None", ""));
        request.setAttribute("dropOpts", serviceList);


        request.setAttribute("status", "success");
        request.setAttribute("dateProperty", prop);
        request.setAttribute("providertitle", "provider.setConsultationTeamWarning.title"); //=Set Configuration
        request.setAttribute("providermsgPrefs", "provider.setConsultationTeamWarning.msgPrefs"); //=Preferences"); //
        request.setAttribute("providermsgProvider", "provider.setConsultationTeamWarning.msgProvider"); //=Configuration ID
        request.setAttribute("providermsgEdit", "provider.setConsultationTeamWarning.msgEdit"); //=Enter configuration value
        request.setAttribute("providerbtnSubmit", "provider.setConsultationTeamWarning.btnSubmit"); //=Save
        request.setAttribute("providermsgSuccess", "provider.setConsultationTeamWarning.msgSuccess"); //=Configuration saved
        request.setAttribute("method", "saveConsultationRequestTeamWarning");
        return "gen";
    }


    //WORKLOAD MANAGEMENT SCREEN PROPERTY
    public String viewWorkLoadManagement(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserProperty UdrugrefId = this.userPropertyDAO.getProp(providerNo, "dateProperty");

        if (UdrugrefId == null)
            UdrugrefId = new UserProperty();

        ArrayList<LabelValueBean> serviceList = new ArrayList<LabelValueBean>();
        for (io.github.carlos_emr.carlos.billings.ca.on.dto.UniqueServiceTypeRow service : ctlBillingServiceDao.getUniqueServiceTypes())
            serviceList.add(new LabelValueBean(service.serviceType(), service.serviceTypeName()));
        serviceList.add(new LabelValueBean("None", ""));

        request.setAttribute("dropOpts", serviceList);

        request.setAttribute("UdrugrefId", UdrugrefId);

        request.setAttribute("providertitle", "provider.setWorkLoadManagement.title"); //=Set Configuration
        request.setAttribute("providermsgPrefs", "provider.setWorkLoadManagement.msgPrefs"); //=Preferences"); //
        request.setAttribute("providermsgProvider", "provider.setWorkLoadManagement.msgProvider"); //=Configuration ID
        request.setAttribute("providermsgEdit", "provider.setWorkLoadManagement.msgEdit"); //=Enter configuration value
        request.setAttribute("providerbtnSubmit", "provider.setWorkLoadManagement.btnSubmit"); //=Save
        request.setAttribute("providermsgSuccess", "provider.setWorkLoadManagement.msgSuccess"); //=Configuration saved
        request.setAttribute("method", "saveWorkLoadManagement");

        this.setDateProperty(UdrugrefId);
        return "gen";
    }

    public String saveWorkLoadManagement(HttpServletRequest request, HttpServletResponse response) {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserProperty prop = this.getDateProperty();
        String UdrugrefId = prop != null ? prop.getValue() : "";
        UserProperty saveProperty = this.userPropertyDAO.getProp(providerNo, "dateProperty");

        if (saveProperty == null) {
            saveProperty = new UserProperty();
            saveProperty.setName("dateProperty");
            saveProperty.setProviderNo(providerNo);
        }
        saveProperty.setValue(UdrugrefId);
        this.userPropertyDAO.saveProp(saveProperty);

        ArrayList<LabelValueBean> serviceList = new ArrayList<LabelValueBean>();
        for (io.github.carlos_emr.carlos.billings.ca.on.dto.UniqueServiceTypeRow service : ctlBillingServiceDao.getUniqueServiceTypes())
            serviceList.add(new LabelValueBean(service.serviceType(), service.serviceTypeName()));

        request.setAttribute("dropOpts", serviceList);

        request.setAttribute("status", "success");
        request.setAttribute("dateProperty", prop);
        request.setAttribute("providertitle", "provider.setWorkLoadManagement.title"); //=Set Configuration
        request.setAttribute("providermsgPrefs", "provider.setWorkLoadManagement.msgPrefs"); //=Preferences"); //
        request.setAttribute("providermsgProvider", "provider.setWorkLoadManagement.msgProvider"); //=Configuration ID
        request.setAttribute("providermsgEdit", "provider.setWorkLoadManagement.msgEdit"); //=Enter configuration value
        request.setAttribute("providerbtnSubmit", "provider.setWorkLoadManagement.btnSubmit"); //=Save
        request.setAttribute("providermsgSuccess", "provider.setWorkLoadManagement.msgSuccess"); //=Configuration saved
        request.setAttribute("method", "saveWorkLoadManagement");
        return "gen";
    }

    //How does cpp paste into consult request property
    public String viewConsultPasteFmt(HttpServletRequest request) {

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserProperty prop = this.userPropertyDAO.getProp(providerNo, UserProperty.CONSULTATION_REQ_PASTE_FMT);

        if (prop == null) {
            prop = new UserProperty();
        }

        ArrayList<LabelValueBean> serviceList = new ArrayList<LabelValueBean>();
        serviceList.add(new LabelValueBean("Single Line", "single"));
        serviceList.add(new LabelValueBean("Multi Line", "multi"));

        request.setAttribute("dropOpts", serviceList);

        request.setAttribute("dateProperty", prop);

        request.setAttribute("providertitle", "provider.setConsulReqtPasteFmt.title");
        request.setAttribute("providermsgPrefs", "provider.setConsulReqtPasteFmt.msgPrefs");
        request.setAttribute("providermsgProvider", "provider.setConsulReqtPasteFmt.msgProvider");
        request.setAttribute("providermsgEdit", "provider.setConsulReqtPasteFmt.msgEdit");
        request.setAttribute("providerbtnSubmit", "provider.setConsulReqtPasteFmt.btnSubmit");
        request.setAttribute("providermsgSuccess", "provider.setConsulReqtPasteFmt.msgSuccess");
        request.setAttribute("method", "saveConsultPasteFmt");

        this.setDateProperty(prop);
        return "gen";
    }

    public String saveConsultPasteFmt(HttpServletRequest request, HttpServletResponse response) {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();


        UserProperty prop = this.getDateProperty();
        String fmt = prop != null ? prop.getValue() : "";

        UserProperty saveProperty = this.userPropertyDAO.getProp(providerNo, UserProperty.CONSULTATION_REQ_PASTE_FMT);

        if (saveProperty == null) {
            saveProperty = new UserProperty();
            saveProperty.setProviderNo(providerNo);
            saveProperty.setName(UserProperty.CONSULTATION_REQ_PASTE_FMT);
        }

        saveProperty.setValue(fmt);
        this.userPropertyDAO.saveProp(saveProperty);

        request.setAttribute("status", "success");
        request.setAttribute("providertitle", "provider.setConsulReqtPasteFmt.title");
        request.setAttribute("providermsgPrefs", "provider.setConsulReqtPasteFmt.msgPrefs");
        request.setAttribute("providermsgProvider", "provider.setConsulReqtPasteFmt.msgProvider");
        request.setAttribute("providermsgEdit", "provider.setConsulReqtPasteFmt.msgEdit");
        request.setAttribute("providerbtnSubmit", "provider.setConsulReqtPasteFmt.btnSubmit");
        request.setAttribute("providermsgSuccess", "provider.setConsulReqtPasteFmt.msgSuccess");
        request.setAttribute("method", "saveConsultPasteFmt");

        return "gen";
    }

    // Constructs a list of LabelValueBeans, to be used as the dropdown list
    // when viewing a HCType preference
    public ArrayList<LabelValueBean> constructProvinceList() {

        ArrayList<LabelValueBean> provinces = new ArrayList<LabelValueBean>();

        provinces.add(new LabelValueBean("AB-Alberta", "AB"));
        provinces.add(new LabelValueBean("BC-British Columbia", "BC"));
        provinces.add(new LabelValueBean("MB-Manitoba", "MB"));
        provinces.add(new LabelValueBean("NB-New Brunswick", "NB"));
        provinces.add(new LabelValueBean("NL-Newfoundland", "NL"));
        provinces.add(new LabelValueBean("NT-Northwest Territory", "NT"));
        provinces.add(new LabelValueBean("NS-Nova Scotia", "NS"));
        provinces.add(new LabelValueBean("NU-Nunavut", "NU"));
        provinces.add(new LabelValueBean("ON-Ontario", "ON"));
        provinces.add(new LabelValueBean("PE-Prince Edward Island", "PE"));
        provinces.add(new LabelValueBean("QC-Quebec", "QC"));
        provinces.add(new LabelValueBean("SK-Saskatchewan", "SK"));
        provinces.add(new LabelValueBean("YT-Yukon", "YK"));
        provinces.add(new LabelValueBean("US resident", "US"));
        provinces.add(new LabelValueBean("US-AK-Alaska", "US-AK"));
        provinces.add(new LabelValueBean("US-AL-Alabama", "US-AL"));
        provinces.add(new LabelValueBean("US-AR-Arkansas", "US-AR"));
        provinces.add(new LabelValueBean("US-AZ-Arizona", "US-AZ"));
        provinces.add(new LabelValueBean("US-CA-California", "US-CA"));
        provinces.add(new LabelValueBean("US-CO-Colorado", "US-CO"));
        provinces.add(new LabelValueBean("US-CT-Connecticut", "US-CT"));
        provinces.add(new LabelValueBean("US-CZ-Canal Zone", "US-CZ"));
        provinces.add(new LabelValueBean("US-DC-District of Columbia", "US-DC"));
        provinces.add(new LabelValueBean("US-DE-Delaware", "US-DE"));
        provinces.add(new LabelValueBean("US-FL-Florida", "US-FL"));
        provinces.add(new LabelValueBean("US-GA-Georgia", "US-GA"));
        provinces.add(new LabelValueBean("US-GU-Guam", "US-GU"));
        provinces.add(new LabelValueBean("US-HI-Hawaii", "US-HI"));
        provinces.add(new LabelValueBean("US-IA-Iowa", "US-IA"));
        provinces.add(new LabelValueBean("US-ID-Idaho", "US-ID"));
        provinces.add(new LabelValueBean("US-IL-Illinois", "US-IL"));
        provinces.add(new LabelValueBean("US-IN-Indiana", "US-IN"));
        provinces.add(new LabelValueBean("US-KS-Kansas", "US-KS"));
        provinces.add(new LabelValueBean("US-KY-Kentucky", "US-KY"));
        provinces.add(new LabelValueBean("US-LA-Louisiana", "US-LA"));
        provinces.add(new LabelValueBean("US-MA-Massachusetts", "US-MA"));
        provinces.add(new LabelValueBean("US-MD-Maryland", "US-MD"));
        provinces.add(new LabelValueBean("US-ME-Maine", "US-ME"));
        provinces.add(new LabelValueBean("US-MI-Michigan", "US-MI"));
        provinces.add(new LabelValueBean("US-MN-Minnesota", "US-MN"));
        provinces.add(new LabelValueBean("US-MO-Missouri", "US-MO"));
        provinces.add(new LabelValueBean("US-MS-Mississippi", "US-MS"));
        provinces.add(new LabelValueBean("US-MT-Montana", "US-MT"));
        provinces.add(new LabelValueBean("US-NC-North Carolina", "US-NC"));
        provinces.add(new LabelValueBean("US-ND-North Dakota", "US-ND"));
        provinces.add(new LabelValueBean("US-NE-Nebraska", "US-NE"));
        provinces.add(new LabelValueBean("US-NH-New Hampshire", "US-NH"));
        provinces.add(new LabelValueBean("US-NJ-New Jersey", "US-NJ"));
        provinces.add(new LabelValueBean("US-NM-New Mexico", "US-NM"));
        provinces.add(new LabelValueBean("US-NU-Nunavut", "US-NU"));
        provinces.add(new LabelValueBean("US-NV-Nevada", "US-NV"));
        provinces.add(new LabelValueBean("US-NY-New York", "US-NY"));
        provinces.add(new LabelValueBean("US-OH-Ohio", "US-OH"));
        provinces.add(new LabelValueBean("US-OK-Oklahoma", "US-OK"));
        provinces.add(new LabelValueBean("US-OR-Oregon", "US-OR"));
        provinces.add(new LabelValueBean("US-PA-Pennsylvania", "US-PA"));
        provinces.add(new LabelValueBean("US-PR-Puerto Rico", "US-PR"));
        provinces.add(new LabelValueBean("US-RI-Rhode Island", "US-RI"));
        provinces.add(new LabelValueBean("US-SC-South Carolina", "US-SC"));
        provinces.add(new LabelValueBean("US-SD-South Dakota", "US-SD"));
        provinces.add(new LabelValueBean("US-TN-Tennessee", "US-TN"));
        provinces.add(new LabelValueBean("US-TX-Texas", "US-TX"));
        provinces.add(new LabelValueBean("US-UT-Utah", "US-UT"));
        provinces.add(new LabelValueBean("US-VA-Virginia", "US-VA"));
        provinces.add(new LabelValueBean("US-VI-Virgin Islands", "US-VI"));
        provinces.add(new LabelValueBean("US-VT-Vermont", "US-VT"));
        provinces.add(new LabelValueBean("US-WA-Washington", "US-WA"));
        provinces.add(new LabelValueBean("US-WI-Wisconsin", "US-WI"));
        provinces.add(new LabelValueBean("US-WV-West Virginia", "US-WV"));
        provinces.add(new LabelValueBean("US-WY-Wyoming", "US-WY"));

        return provinces;
    }


    public String viewFavouriteEformGroup(HttpServletRequest request) {

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserProperty prop = this.userPropertyDAO.getProp(providerNo, UserProperty.EFORM_FAVOURITE_GROUP);

        if (prop == null) {
            prop = new UserProperty();
        }

        this.setDateProperty(prop);
        ArrayList<HashMap<String, String>> groups = EFormUtil.getEFormGroups();
        ArrayList<LabelValueBean> groupList = new ArrayList<LabelValueBean>();
        String name;
        groupList.add(new LabelValueBean("None", ""));
        for (HashMap<String, String> h : groups) {
            name = h.get("groupName");
            groupList.add(new LabelValueBean(name, name));
        }

        request.setAttribute("dropOpts", groupList);

        request.setAttribute("dateProperty", prop);

        request.setAttribute("providertitle", "provider.setFavEfrmGrp.title"); //=Set Favourite Eform Group
        request.setAttribute("providermsgPrefs", "provider.setFavEfrmGrp.msgPrefs"); //=Preferences"); //
        request.setAttribute("providermsgProvider", "provider.setFavEfrmGrp.msgProvider"); //=Default Eform Group
        request.setAttribute("providermsgEdit", "provider.setFavEfrmGrp.msgEdit"); //=Select your favourite Eform Group
        request.setAttribute("providerbtnSubmit", "provider.setFavEfrmGrp.btnSubmit"); //=Save
        request.setAttribute("providermsgSuccess", "provider.setFavEfrmGrp.msgSuccess"); //=Favourite Eform Group saved
        request.setAttribute("method", "saveFavouriteEformGroup");
        return "gen";
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String saveFavouriteEformGroup(HttpServletRequest request, HttpServletResponse response) {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserProperty prop = this.getDateProperty();
        String group = prop != null ? prop.getValue() : "";

        UserProperty saveProperty = this.userPropertyDAO.getProp(providerNo, UserProperty.EFORM_FAVOURITE_GROUP);

        if (saveProperty == null) {
            saveProperty = new UserProperty();
            saveProperty.setProviderNo(providerNo);
            saveProperty.setName(UserProperty.EFORM_FAVOURITE_GROUP);
        }

        if (group.equalsIgnoreCase("")) {
            this.userPropertyDAO.delete(saveProperty);
        } else {
            saveProperty.setValue(group);
            this.userPropertyDAO.saveProp(saveProperty);
        }

        request.setAttribute("status", "success");
        request.setAttribute("providertitle", "provider.setFavEfrmGrp.title"); //=Set Favourite Eform Group
        request.setAttribute("providermsgPrefs", "provider.setFavEfrmGrp.msgPrefs"); //=Preferences"); //
        request.setAttribute("providermsgProvider", "provider.setFavEfrmGrp.msgProvider"); //=Default Eform Group
        request.setAttribute("providermsgEdit", "provider.setFavEfrmGrp.msgEdit"); //=Select your favourite Eform Group
        request.setAttribute("providerbtnSubmit", "provider.setFavEfrmGrp.btnSubmit"); //=Save
        request.setAttribute("providermsgSuccess", "provider.setFavEfrmGrp.msgSuccess"); //=Favourite Eform Group saved
        request.setAttribute("method", "saveFavouriteEformGroup");

        return "gen";
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String viewCppSingleLine(HttpServletRequest request) {

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserProperty prop = this.userPropertyDAO.getProp(providerNo, UserProperty.CPP_SINGLE_LINE);

        String propValue = "";
        if (prop == null) {
            prop = new UserProperty();
        } else {
            propValue = prop.getValue();
        }

        boolean checked;
        if (propValue.equalsIgnoreCase("yes"))
            checked = true;
        else
            checked = false;

        prop.setChecked(checked);
        request.setAttribute("cppSingleLineProperty", prop);
        request.setAttribute("providertitle", "provider.setCppSingleLine.title");
        request.setAttribute("providermsgPrefs", "provider.setCppSingleLine.msgPrefs");
        request.setAttribute("providermsgProvider", "provider.setCppSingleLine.msgProfileView");
        request.setAttribute("providermsgEdit", "provider.setCppSingleLine.msgEdit");
        request.setAttribute("providerbtnSubmit", "provider.setCppSingleLine.btnSubmit");
        request.setAttribute("providermsgSuccess", "provider.setCppSingleLine.msgSuccess_selected");
        request.setAttribute("method", "saveUseCppSingleLine");

        this.setCppSingleLineProperty(prop);

        return "genCppSingleLine";
    }


    public String saveUseCppSingleLine(HttpServletRequest request, HttpServletResponse response) {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }
        String checkboxValue = request.getParameter("cppSingleLineProperty.checked");

        UserProperty existingProp = this.getCppSingleLineProperty();

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserProperty prop = this.userPropertyDAO.getProp(providerNo, UserProperty.CPP_SINGLE_LINE);
        if (prop == null) {
            prop = new UserProperty();
            prop.setName(UserProperty.CPP_SINGLE_LINE);
            prop.setProviderNo(providerNo);
        }
        boolean checked = checkboxValue != null;
        String value = "no";
        if (checked)
            value = "yes";

        prop.setValue(value);
        this.userPropertyDAO.saveProp(prop);

        request.setAttribute("status", "success");
        request.setAttribute("cppSingleLineProperty", prop);
        request.setAttribute("providertitle", "provider.setCppSingleLine.title");
        request.setAttribute("providermsgPrefs", "provider.setCppSingleLine.msgPrefs");
        request.setAttribute("providermsgProvider", "provider.setCppSingleLine.msgProfileView");
        request.setAttribute("providermsgEdit", "provider.setCppSingleLine.msgEdit");
        request.setAttribute("providerbtnSubmit", "provider.setCppSingleLine.btnSubmit");
        if (checked)
            request.setAttribute("providermsgSuccess", "provider.setCppSingleLine.msgSuccess_selected");
        else
            request.setAttribute("providermsgSuccess", "provider.setCppSingleLine.msgSuccess_unselected");
        request.setAttribute("method", "saveUseCppSingleLine");

        return "genCppSingleLine";
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String viewEDocBrowserInDocumentReport(HttpServletRequest request) {

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        UserProperty prop = this.userPropertyDAO.getProp(providerNo, UserProperty.EDOC_BROWSER_IN_DOCUMENT_REPORT);

        String propValue = "";
        if (prop == null) {
            prop = new UserProperty();
        } else {
            propValue = prop.getValue();
        }

        boolean checked;
        if (propValue.equalsIgnoreCase("yes"))
            checked = true;
        else
            checked = false;

        prop.setChecked(checked);
        request.setAttribute("eDocBrowserInDocumentReportProperty", prop);
        request.setAttribute("providertitle", "provider.setEDocBrowserInDocumentReport.title");
        request.setAttribute("providermsgPrefs", "provider.setEDocBrowserInDocumentReport.msgPrefs");
        request.setAttribute("providermsgProvider", "provider.setEDocBrowserInDocumentReport.msgProfileView");
        request.setAttribute("providermsgEdit", "provider.setEDocBrowserInDocumentReport.msgEdit");
        request.setAttribute("providerbtnSubmit", "provider.setEDocBrowserInDocumentReport.btnSubmit");
        request.setAttribute("providermsgSuccess", "provider.setEDocBrowserInDocumentReport.msgSuccess_selected");
        request.setAttribute("method", "saveEDocBrowserInDocumentReport");

        this.seteDocBrowserInDocumentReportProperty(prop);

        return "genEDocBrowserInDocumentReport";
    }


    public String saveEDocBrowserInDocumentReport(HttpServletRequest request, HttpServletResponse response) {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }
        String checkboxValue = request.getParameter("eDocBrowserInDocumentReportProperty.checked");

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserProperty Uprop = this.geteDocBrowserInDocumentReportProperty();
        UserProperty prop = this.userPropertyDAO.getProp(providerNo, UserProperty.EDOC_BROWSER_IN_DOCUMENT_REPORT);
        if (prop == null) {
            prop = new UserProperty();
            prop.setName(UserProperty.EDOC_BROWSER_IN_DOCUMENT_REPORT);
            prop.setProviderNo(providerNo);
        }
        boolean checked = checkboxValue != null;
        String propValue = "no";
        if (checked)
            propValue = "yes";

        prop.setValue(propValue);
        this.userPropertyDAO.saveProp(prop);

        request.setAttribute("status", "success");
        request.setAttribute("eDocBrowserInDocumentReportProperty", prop);
        request.setAttribute("providertitle", "provider.setEDocBrowserInDocumentReport.title");
        request.setAttribute("providermsgPrefs", "provider.setEDocBrowserInDocumentReport.msgPrefs");
        request.setAttribute("providermsgProvider", "provider.setEDocBrowserInDocumentReport.msgProfileView");
        request.setAttribute("providermsgEdit", "provider.setEDocBrowserInDocumentReport.msgEdit");
        request.setAttribute("providerbtnSubmit", "provider.setEDocBrowserInDocumentReport.btnSubmit");
        if (checked)
            request.setAttribute("providermsgSuccess", "provider.setEDocBrowserInDocumentReport.msgSuccess_selected");
        else
            request.setAttribute("providermsgSuccess", "provider.setEDocBrowserInDocumentReport.msgSuccess_unselected");
        request.setAttribute("method", "saveEDocBrowserInDocumentReport");

        return "genEDocBrowserInDocumentReport";
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String viewEDocBrowserInMasterFile(HttpServletRequest request) {

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserProperty prop = this.userPropertyDAO.getProp(providerNo, UserProperty.EDOC_BROWSER_IN_MASTER_FILE);

        String propValue = "";
        if (prop == null) {
            prop = new UserProperty();
        } else {
            propValue = prop.getValue();
        }

        boolean checked;
        if (propValue.equalsIgnoreCase("yes"))
            checked = true;
        else
            checked = false;

        prop.setChecked(checked);
        request.setAttribute("eDocBrowserInMasterFileProperty", prop);
        request.setAttribute("providertitle", "provider.setEDocBrowserInMasterFile.title");
        request.setAttribute("providermsgPrefs", "provider.setEDocBrowserInMasterFile.msgPrefs");
        request.setAttribute("providermsgProvider", "provider.setEDocBrowserInMasterFile.msgProfileView");
        request.setAttribute("providermsgEdit", "provider.setEDocBrowserInMasterFile.msgEdit");
        request.setAttribute("providerbtnSubmit", "provider.setEDocBrowserInMasterFile.btnSubmit");
        request.setAttribute("providermsgSuccess", "provider.setEDocBrowserInMasterFile.msgSuccess_selected");
        request.setAttribute("method", "saveEDocBrowserInMasterFile");

        this.seteDocBrowserInMasterFileProperty(prop);

        return "genEDocBrowserInMasterFile";
    }

    public String saveEDocBrowserInMasterFile(HttpServletRequest request, HttpServletResponse response) {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }
        String checkboxValue = request.getParameter("eDocBrowserInMasterFileProperty.checked");

        UserProperty Uprop = this.geteDocBrowserInMasterFileProperty();

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserProperty prop = this.userPropertyDAO.getProp(providerNo, UserProperty.EDOC_BROWSER_IN_MASTER_FILE);
        if (prop == null) {
            prop = new UserProperty();
            prop.setName(UserProperty.EDOC_BROWSER_IN_MASTER_FILE);
            prop.setProviderNo(providerNo);
        }
        boolean checked = checkboxValue != null;
        String propValue = "no";
        if (checked)
            propValue = "yes";

        prop.setValue(propValue);
        this.userPropertyDAO.saveProp(prop);

        request.setAttribute("status", "success");
        request.setAttribute("eDocBrowserInMasterFileProperty", prop);
        request.setAttribute("providertitle", "provider.setEDocBrowserInMasterFile.title");
        request.setAttribute("providermsgPrefs", "provider.setEDocBrowserInMasterFile.msgPrefs");
        request.setAttribute("providermsgProvider", "provider.setEDocBrowserInMasterFile.msgProfileView");
        request.setAttribute("providermsgEdit", "provider.setEDocBrowserInMasterFile.msgEdit");
        request.setAttribute("providerbtnSubmit", "provider.setEDocBrowserInMasterFile.btnSubmit");
        if (checked)
            request.setAttribute("providermsgSuccess", "provider.setEDocBrowserInMasterFile.msgSuccess_selected");
        else
            request.setAttribute("providermsgSuccess", "provider.setEDocBrowserInMasterFile.msgSuccess_unselected");
        request.setAttribute("method", "saveEDocBrowserInMasterFile");

        return "genEDocBrowserInMasterFile";
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String viewCommentLab(HttpServletRequest request) {

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserProperty prop = this.userPropertyDAO.getProp(providerNo, UserProperty.LAB_ACK_COMMENT);

        String propValue = "";
        if (prop == null) {
            prop = new UserProperty();
        } else {
            propValue = prop.getValue();
        }

        boolean checked;
        if (propValue.equalsIgnoreCase("yes"))
            checked = true;
        else
            checked = false;

        prop.setChecked(checked);
        request.setAttribute("labAckComment", prop);
        request.setAttribute("providertitle", "provider.setAckComment.title");
        request.setAttribute("providermsgPrefs", "provider.setAckComment.msgPrefs");
        request.setAttribute("providermsgProvider", "provider.setAckComment.msgProfileView");
        request.setAttribute("providermsgEdit", "provider.setAckComment.msgEdit");
        request.setAttribute("providerbtnSubmit", "provider.setAckComment.btnSubmit");
        request.setAttribute("providermsgSuccess", "provider.setAckComment.msgSuccess_selected");
        request.setAttribute("method", "saveCommentLab");

        this.setLabAckCommentProperty(prop);

        return "genAckCommentLab";
    }

    public String saveCommentLab(HttpServletRequest request, HttpServletResponse response) {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }
        String checkboxValue = request.getParameter("labAckCommentProperty.checked");

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserProperty Uprop = this.getLabAckCommentProperty();
        UserProperty prop = this.userPropertyDAO.getProp(providerNo, UserProperty.LAB_ACK_COMMENT);
        if (prop == null) {
            prop = new UserProperty();
            prop.setName(UserProperty.LAB_ACK_COMMENT);
            prop.setProviderNo(providerNo);
        }
        boolean checked = checkboxValue != null;
        String disableComment = "no";
        if (checked)
            disableComment = "yes";
        
        prop.setValue(disableComment);
        this.userPropertyDAO.saveProp(prop);

        request.setAttribute("status", "success");
        request.setAttribute("labAckComment", prop);
        request.setAttribute("providertitle", "provider.setAckComment.title");
        request.setAttribute("providermsgPrefs", "provider.setAckComment.msgPrefs");
        request.setAttribute("providermsgProvider", "provider.setAckComment.msgProfileView");
        request.setAttribute("providermsgEdit", "provider.setAckComment.msgEdit");
        request.setAttribute("providerbtnSubmit", "provider.setAckComment.btnSubmit");
        request.setAttribute("providermsgSuccess", "provider.setAckComment.msgSuccess_selected");
        request.setAttribute("method", "saveCommentLab");

        if (checked)
            request.setAttribute("providermsgSuccess", "provider.setAckComment.msgSuccess_selected");
        else
            request.setAttribute("providermsgSuccess", "provider.setAckComment.msgSuccess_unselected");

        return "genAckCommentLab";
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @SuppressWarnings("unchecked")
    public String viewLabRecall(HttpServletRequest request) {

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_lab", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_lab)");
        }
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserProperty delegate = this.userPropertyDAO.getProp(providerNo, UserProperty.LAB_RECALL_DELEGATE);
        UserProperty subject = this.userPropertyDAO.getProp(providerNo, UserProperty.LAB_RECALL_MSG_SUBJECT);
        if (subject == null) {
            subject = this.userPropertyDAO.getProp(providerNo, UserProperty.LAB_RECALL_MSG_SUBJECT_LEGACY);
        }
        UserProperty ticklerAssignee = this.userPropertyDAO.getProp(providerNo, UserProperty.LAB_RECALL_TICKLER_ASSIGNEE);
        UserProperty priority = this.userPropertyDAO.getProp(providerNo, UserProperty.LAB_RECALL_TICKLER_PRIORITY);

        if (delegate == null) {
            delegate = new UserProperty();
        }

        if (subject == null) {
            subject = new UserProperty();
        }

        String defaultToDelegate = "";
        if (ticklerAssignee == null) {
            ticklerAssignee = new UserProperty();
        } else {
            defaultToDelegate = ticklerAssignee.getValue();
        }

        if (priority == null) {
            priority = new UserProperty();
        }

        ticklerAssignee.setChecked("yes".equalsIgnoreCase(ticklerAssignee.getValue()));

        ArrayList<LabelValueBean> providerList = new ArrayList<LabelValueBean>();
        providerList.add(new LabelValueBean("Select", "")); //key, value

        List<Provider> ps = activeProvidersForDropdown(loggedInInfo, providerNo);
        Collections.sort(ps, Comparator.comparing(Provider::getLastName, Comparator.nullsLast(String::compareTo)));
        try {
            for (Provider p : ps) {
                if (!p.getProviderNo().equals("-1")) {
                    providerList.add(new LabelValueBean(p.getLastName() + ", " + p.getFirstName(), p.getProviderNo()));
                }
            }
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error", e);
        }
        request.setAttribute("providerSelect", providerList);

        ArrayList<LabelValueBean> priorityList = new ArrayList<LabelValueBean>();
        priorityList.add(new LabelValueBean("Select", "")); //key, value
        priorityList.add(new LabelValueBean("High", "High"));
        priorityList.add(new LabelValueBean("Normal", "Normal"));
        priorityList.add(new LabelValueBean("Low", "Low"));

        request.setAttribute("prioritySelect", priorityList);

        request.setAttribute("labRecallDelegate", delegate);
        request.setAttribute("subject", subject);
        request.setAttribute("labRecallTicklerAssignee", ticklerAssignee);
        request.setAttribute("labRecallTicklerPriority", priority);

        request.setAttribute("providertitle", "provider.setLabRecall.title");
        request.setAttribute("providermsgPrefs", "provider.setLabRecall.msgPrefs");
        request.setAttribute("providermsgProvider", "provider.setLabRecall.msgProfileView");
        request.setAttribute("providermsgEdit", "provider.setLabRecall.msgEdit");
        request.setAttribute("providerbtnSubmit", "provider.setLabRecall.btnSubmit");
        if (!"error".equals(request.getAttribute("status"))) {
            request.setAttribute("providermsgSuccess", "provider.setLabRecall.msgSuccess");
        }     
        request.setAttribute("method", "saveLabRecallPrefs");

        this.setLabRecallDelegate(delegate);
        this.setLabRecallMsgSubject(subject);
        this.setLabRecallTicklerAssignee(ticklerAssignee);
        this.setLabRecallTicklerPriority(priority);

        return "genLabRecallPrefs";
    }

    /**
     * Saves the authenticated provider's lab recall preferences on POST; the preference form is the only caller.
     *
     * @return the preference form, or no view for a rejected method
     */
    public String saveLabRecallPrefs(HttpServletRequest request, HttpServletResponse response) {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
         if (!securityInfoManager.hasPrivilege(loggedInInfo, "_lab", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_lab)");
        }
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserProperty s = this.getLabRecallMsgSubject();
        String subject = s != null ? s.getValue() : "";

        String delegate = StringUtils.trimToEmpty(request.getParameter("labRecallDelegate.value"));

        String priority = request.getParameter("labRecallTicklerPriority.value");

        boolean assignee = request.getParameter("labRecallTicklerAssignee.checked") != null;

        boolean delete = delegate.isEmpty();
        boolean invalidDelegate = false;


        // Validate delegate is an active non-system provider (and shares an active site under _site_access_privacy)
        if (!delete) {
            List<Provider> activeProviders = activeProvidersForDropdown(loggedInInfo, providerNo);
            boolean validDelegate = !delegate.startsWith("-")
                    && activeProviders.stream().anyMatch(p -> delegate.equals(p.getProviderNo()));

            if (!validDelegate) {
                MiscUtils.getLogger().warn("Invalid or inactive provider selected as lab recall delegate");
                invalidDelegate = true;
            }
        }

        if (invalidDelegate) {
            request.setAttribute("status", "error");
            request.setAttribute("providermsgSuccess", "provider.setLabRecall.msgInvalidDelegate");
            return viewLabRecall(request);
        }

        // Save delegate (dropdown)
        UserProperty dProperty = this.userPropertyDAO.getProp(providerNo, UserProperty.LAB_RECALL_DELEGATE);
        if (dProperty == null) {
            dProperty = new UserProperty();
            dProperty.setProviderNo(providerNo);
            dProperty.setName(UserProperty.LAB_RECALL_DELEGATE);
        }
        if (delete) {
            userPropertyDAO.delete(dProperty);
        } else {
            dProperty.setValue(delegate);
            userPropertyDAO.saveProp(dProperty);
        }

        // Save subject text field, under the name the messenger reads for a lab Recall message
        UserProperty sProperty = this.userPropertyDAO.getProp(providerNo, UserProperty.LAB_RECALL_MSG_SUBJECT);
        if (sProperty == null) {
            sProperty = new UserProperty();
            sProperty.setProviderNo(providerNo);
            sProperty.setName(UserProperty.LAB_RECALL_MSG_SUBJECT);
        }
        if (delete) {
            userPropertyDAO.delete(sProperty);
        } else {
            sProperty.setValue(subject);
            userPropertyDAO.saveProp(sProperty);
        }
        // A subject saved before #4720 under the old name is superseded by the row above (or deleted with it).
        userPropertyDAO.delete(this.userPropertyDAO.getProp(providerNo, UserProperty.LAB_RECALL_MSG_SUBJECT_LEGACY));

        // Save tickler assignee checkbox
        String defaultToDelegate = "no";
        UserProperty aProperty = this.userPropertyDAO.getProp(providerNo, UserProperty.LAB_RECALL_TICKLER_ASSIGNEE);
        if (aProperty == null) {
            aProperty = new UserProperty();
            aProperty.setProviderNo(providerNo);
            aProperty.setName(UserProperty.LAB_RECALL_TICKLER_ASSIGNEE);
        }
        if (delete) {
            userPropertyDAO.delete(aProperty);
        } else {
            aProperty.setValue(assignee ? "yes" : "no");
            userPropertyDAO.saveProp(aProperty);
        }

        // Save tickler priority (dropdown)
        UserProperty pProperty = this.userPropertyDAO.getProp(providerNo, UserProperty.LAB_RECALL_TICKLER_PRIORITY);
        if (pProperty == null) {
            pProperty = new UserProperty();
            pProperty.setProviderNo(providerNo);
            pProperty.setName(UserProperty.LAB_RECALL_TICKLER_PRIORITY);
        }
        if (delete) {
            userPropertyDAO.delete(pProperty);
        } else {
            pProperty.setValue(priority);
            userPropertyDAO.saveProp(pProperty);
        }
        
        aProperty.setChecked(assignee);

        request.setAttribute("status", "success");
        request.setAttribute("providertitle", "provider.setLabRecall.title");
        request.setAttribute("providermsgPrefs", "provider.setLabRecall.msgPrefs");
        request.setAttribute("providermsgProvider", "provider.setLabRecall.msgProfileView");
        request.setAttribute("providermsgEdit", "provider.setLabRecall.msgEdit");
        request.setAttribute("providerbtnSubmit", "provider.setLabRecall.btnSubmit");

        String msgSuccess = "provider.setLabRecall.msgSuccess";
        if (delete) {
            msgSuccess = "provider.setLabRecall.msgDeleted";
        }
        request.setAttribute("providermsgSuccess", msgSuccess);
        request.setAttribute("method", "saveLabRecallPrefs");

        return "genLabRecallPrefs";
    }

    /**
     * Loads the current assignee without changing the stored property object.
     *
     * @return the preference form
     */
    public String viewTicklerTaskAssignee(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserProperty ticklerTaskAssignee = userPropertyDAO.getProp(providerNo, UserProperty.TICKLER_TASK_ASSIGNEE);
        String savedValue = ticklerTaskAssignee == null ? null : ticklerTaskAssignee.getValue();
        String defaultTo = TICKLER_DEFAULT;
        if (StringUtils.isNotBlank(savedValue) && !TICKLER_DEFAULT.equals(savedValue)) {
            defaultTo = "mrp".equals(savedValue) ? "mrp" : TICKLER_PROVIDER;
            if (TICKLER_PROVIDER.equals(defaultTo)) {
                request.setAttribute("selectedProvider", savedValue);
            }
        }

        ArrayList<LabelValueBean> providerList = new ArrayList<LabelValueBean>();
        providerList.add(new LabelValueBean("Select", ""));

        List<Provider> ps = activeProvidersForDropdown(loggedInInfo, providerNo);
        Collections.sort(ps, Comparator.comparing(Provider::getLastName, Comparator.nullsLast(String::compareTo)));
        try {
            for (Provider p : ps) {
                if (!p.getProviderNo().equals("-1")) {
                    providerList.add(new LabelValueBean(p.getLastName() + ", " + p.getFirstName(), p.getProviderNo()));
                }
            }
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error", e);
        }
        request.setAttribute("providerSelect", providerList);
        request.setAttribute("providertitle", "provider.ticklerPreference.title");
        request.setAttribute("providermsgPrefs", "provider.ticklerPreference.msgPrefs"); //=Preferences
        request.setAttribute("providerbtnSubmit", "provider.ticklerPreference.btnSubmit"); //=Save
        request.setAttribute("providerbtnCancel", "provider.ticklerPreference.btnCancel"); //=Cancel
        request.setAttribute("method", "saveTicklerTaskAssignee");
        request.setAttribute("providerMsg", "");
        request.setAttribute("taskAssigneeMRPValue", defaultTo);

        return SUCCESS;
    }

    /**
     * Saves the authenticated provider's default tickler assignee on POST.
     * Default removes the preference; MRP and an active provider store their values.
     * Invalid choices leave the existing preference unchanged, and persistence
     * failures propagate instead of displaying a success confirmation.
     *
     * @return the preference form, confirmation, or no view for a rejected method
     */
    public String saveTicklerTaskAssignee(HttpServletRequest request, HttpServletResponse response) {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || loggedInInfo.getLoggedInProviderNo() == null) {
            throw new SecurityException("No valid session found");
        }
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        String choice = request.getParameter("taskAssigneeMRP.value");
        String value;
        if (TICKLER_DEFAULT.equals(choice)) {
            value = null;
        } else if ("mrp".equals(choice)) {
            value = "mrp";
        } else if (TICKLER_PROVIDER.equals(choice)) {
            value = request.getParameter("taskAssigneeSelection.value");
            if (isSiteRestricted(loggedInInfo)) {
                List<Provider> sharedProviders = activeProvidersForDropdown(loggedInInfo, providerNo);
                boolean allowedAssignee = StringUtils.isNotBlank(value) && !"-1".equals(value)
                        && sharedProviders.stream().anyMatch(p -> value.equals(p.getProviderNo()));
                if (!allowedAssignee) {
                    return invalidTicklerAssignee(request, response);
                }
            } else {
                Provider assignee = StringUtils.isBlank(value) ? null : providerDao.getProvider(value);
                if (assignee == null || !"1".equals(assignee.getStatus()) || "-1".equals(value)) {
                    return invalidTicklerAssignee(request, response);
                }
            }
        } else {
            return invalidTicklerAssignee(request, response);
        }

        userPropertyDAO.replaceTicklerTaskAssignee(providerNo, value);
        request.setAttribute("status", "success");
        return "complete";
    }

    /**
     * Reopens the current preference with a validation error, without writing it.
     *
     * @return the configured error view
     */
    private String invalidTicklerAssignee(HttpServletRequest request, HttpServletResponse response) {
        viewTicklerTaskAssignee(request);
        request.setAttribute("ticklerPreferenceError", true);
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        return ERROR;
    }

    /**
     * Whether multisite {@code _site_access_privacy} restricts the caller's provider choices.
     *
     * <p>Fails closed: {@code hasPrivilege} answers {@code false} when the policy lookup fails, which
     * here would mean "not restricted" and offer every provider, so the lookup error propagates.
     * {@link #execute} has already refused a request without a logged-in provider.</p>
     */
    private boolean isSiteRestricted(LoggedInInfo loggedInInfo) {
        return IsPropertiesOn.isMultisitesEnable()
                && securityInfoManager.hasPrivilegeOrThrow(loggedInInfo, "_site_access_privacy",
                        SecurityInfoManager.READ, null);
    }

    /**
     * Returns the active providers visible to the caller in preference dropdowns.
     * Under multisite with {@code _site_access_privacy}, restricts results to active providers
     * sharing an active site with the caller.
     */
    private List<Provider> activeProvidersForDropdown(LoggedInInfo loggedInInfo, String providerNo) {
        if (isSiteRestricted(loggedInInfo)) {
            List<Provider> shared = providerSiteDao.findActiveProvidersBySharedSites(providerNo);
            return shared == null ? new ArrayList<>() : new ArrayList<>(shared);
        }
        List<Provider> active = providerDao.getProviders(true);
        return active == null ? new ArrayList<>() : new ArrayList<>(active);
    }

    public String viewEncounterWindowSize(HttpServletRequest request) {

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserProperty width = this.userPropertyDAO.getProp(providerNo, "encounterWindowWidth");
        UserProperty height = this.userPropertyDAO.getProp(providerNo, "encounterWindowHeight");
        UserProperty maximize = this.userPropertyDAO.getProp(providerNo, "encounterWindowMaximize");

        if (width == null) {
            width = new UserProperty();
        }
        if (height == null) {
            height = new UserProperty();
        }
        if (maximize == null) {
            maximize = new UserProperty();
        }
        if (maximize.getValue() != null) {
            maximize.setChecked(maximize.getValue().equals("yes") ? true : false);
        }

        request.setAttribute("width", width);
        request.setAttribute("height", height);
        request.setAttribute("maximize", maximize);


        request.setAttribute("providertitle", "provider.encounterWindowSize.title"); //=Set Configuration
        request.setAttribute("providermsgPrefs", "provider.encounterWindowSize.msgPrefs"); //=Preferences"); //
        request.setAttribute("providermsgProvider", "provider.encounterWindowSize.msgProvider"); //=Configuration ID
        request.setAttribute("providermsgEdit", "provider.encounterWindowSize.msgEdit"); //=Enter configuration value
        request.setAttribute("providerbtnSubmit", "provider.encounterWindowSize.btnSubmit"); //=Save
        request.setAttribute("providermsgSuccess", "provider.encounterWindowSize.msgSuccess"); //=Configuration saved
        request.setAttribute("method", "saveEncounterWindowSize");

        this.setEncounterWindowWidth(width);
        this.setEncounterWindowHeight(height);
        this.setEncounterWindowMaximize(maximize);

        return "genEncounterWindowSize";
    }

    public String saveEncounterWindowSize(HttpServletRequest request, HttpServletResponse response) {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }
        String checkboxValue = request.getParameter("encounterWindowMaximize.checked");

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserProperty w = this.getEncounterWindowWidth();
        UserProperty h = this.getEncounterWindowHeight();
        UserProperty m = this.getEncounterWindowMaximize();

        String width = w != null ? w.getValue() : "";
        String height = h != null ? h.getValue() : "";

        UserProperty wProperty = this.userPropertyDAO.getProp(providerNo, "encounterWindowWidth");
        if (wProperty == null) {
            wProperty = new UserProperty();
            wProperty.setProviderNo(providerNo);
            wProperty.setName("encounterWindowWidth");
        }
        wProperty.setValue(width);
        userPropertyDAO.saveProp(wProperty);

        UserProperty hProperty = this.userPropertyDAO.getProp(providerNo, "encounterWindowHeight");
        if (hProperty == null) {
            hProperty = new UserProperty();
            hProperty.setProviderNo(providerNo);
            hProperty.setName("encounterWindowHeight");
        }
        hProperty.setValue(height);
        userPropertyDAO.saveProp(hProperty);

        UserProperty mProperty = this.userPropertyDAO.getProp(providerNo, "encounterWindowMaximize");
        if (mProperty == null) {
            mProperty = new UserProperty();
            mProperty.setProviderNo(providerNo);
            mProperty.setName("encounterWindowMaximize");
        }
        boolean checked = checkboxValue != null;
        String maximizeSetting = "no";
        if (checked)
            maximizeSetting = "yes";
        mProperty.setValue(maximizeSetting);
        userPropertyDAO.saveProp(mProperty);

        request.setAttribute("status", "success");
        request.setAttribute("providertitle", "provider.encounterWindowSize.title"); //=Set Configuration
        request.setAttribute("providermsgPrefs", "provider.encounterWindowSize.msgPrefs"); //=Preferences"); //
        request.setAttribute("providermsgProvider", "provider.encounterWindowSize.msgProvider"); //=Configuration ID
        request.setAttribute("providermsgEdit", "provider.encounterWindowSize.msgEdit"); //=Enter configuration value
        request.setAttribute("providerbtnSubmit", "provider.encounterWindowSize.btnSubmit"); //=Save
        request.setAttribute("providermsgSuccess", "provider.encounterWindowSize.msgSuccess"); //=Configuration saved
        request.setAttribute("method", "saveEncounterWindowSize");

        return "genEncounterWindowSize";
    }

    public String viewQuickChartSize(HttpServletRequest request) {

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserProperty size = this.userPropertyDAO.getProp(providerNo, "quickChartSize");

        if (size == null) {
            size = new UserProperty();
        }

        request.setAttribute("size", size);

        request.setAttribute("providertitle", "provider.quickChartSize.title"); //=Set Configuration
        request.setAttribute("providermsgPrefs", "provider.quickChartSize.msgPrefs"); //=Preferences"); //
        request.setAttribute("providermsgProvider", "provider.quickChartSize.msgProvider"); //=Configuration ID
        request.setAttribute("providermsgEdit", "provider.quickChartSize.msgEdit"); //=Enter configuration value
        request.setAttribute("providerbtnSubmit", "provider.quickChartSize.btnSubmit"); //=Save
        request.setAttribute("providermsgSuccess", "provider.quickChartSize.msgSuccess"); //=Configuration saved
        request.setAttribute("method", "saveQuickChartSize");

        this.setQuickChartSize(size);

        return "genQuickChartSize";
    }

    public String saveQuickChartSize(HttpServletRequest request, HttpServletResponse response) {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserProperty s = this.getQuickChartSize();

        String size = s != null ? s.getValue() : "";

        UserProperty wProperty = this.userPropertyDAO.getProp(providerNo, "quickChartSize");
        if (wProperty == null) {
            wProperty = new UserProperty();
            wProperty.setProviderNo(providerNo);
            wProperty.setName("quickChartSize");
        }
        wProperty.setValue(size);
        userPropertyDAO.saveProp(wProperty);

        request.setAttribute("status", "success");
        request.setAttribute("providertitle", "provider.quickChartSize.title"); //=Set Configuration
        request.setAttribute("providermsgPrefs", "provider.quickChartSize.msgPrefs"); //=Preferences"); //
        request.setAttribute("providermsgProvider", "provider.quickChartSize.msgProvider"); //=Configuration ID
        request.setAttribute("providermsgEdit", "provider.quickChartSize.msgEdit"); //=Enter configuration value
        request.setAttribute("providerbtnSubmit", "provider.quickChartSize.btnSubmit"); //=Save
        request.setAttribute("providermsgSuccess", "provider.quickChartSize.msgSuccess"); //=Configuration saved
        request.setAttribute("method", "saveQuickChartSize");

        return "genQuickChartSize";
    }

    public String viewPatientNameLength(HttpServletRequest request) {

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserProperty length = this.userPropertyDAO.getProp(providerNo, "patientNameLength");

        if (length == null) {
            length = new UserProperty();
        }


        request.setAttribute("length", length);


        request.setAttribute("providertitle", "provider.patientNameLength.title");
        request.setAttribute("providermsgPrefs", "provider.patientNameLength.msgPrefs");
        request.setAttribute("providermsgProvider", "provider.patientNameLength.msgProvider");
        request.setAttribute("providermsgEdit", "provider.patientNameLength.msgEdit");
        request.setAttribute("providerbtnSubmit", "provider.patientNameLength.btnSubmit");
        request.setAttribute("providermsgSuccess", "provider.patientNameLength.msgSuccess");
        request.setAttribute("method", "savePatientNameLength");

        this.setPatientNameLength(length);

        return "genPatientNameLength";
    }

    public String savePatientNameLength(HttpServletRequest request, HttpServletResponse response) {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        UserProperty s = this.getPatientNameLength();

        String length = s != null ? s.getValue() : "";

        UserProperty wProperty = this.userPropertyDAO.getProp(providerNo, "patientNameLength");
        if (wProperty == null) {
            wProperty = new UserProperty();
            wProperty.setProviderNo(providerNo);
            wProperty.setName("patientNameLength");
        }
        wProperty.setValue(length);
        userPropertyDAO.saveProp(wProperty);


        request.setAttribute("status", "success");
        request.setAttribute("providertitle", "provider.patientNameLength.title"); //=Set Configuration
        request.setAttribute("providermsgPrefs", "provider.patientNameLength.msgPrefs"); //=Preferences"); //
        request.setAttribute("providermsgProvider", "provider.patientNameLength.msgProvider"); //=Configuration ID
        request.setAttribute("providermsgEdit", "provider.patientNameLength.msgEdit"); //=Enter configuration value
        request.setAttribute("providerbtnSubmit", "provider.patientNameLength.btnSubmit"); //=Save
        request.setAttribute("providermsgSuccess", "provider.patientNameLength.msgSuccess"); //=Configuration saved
        request.setAttribute("method", "savePatientNameLength");

        return "genPatientNameLength";
    }

    public String viewDisplayDocumentAs(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        UserProperty fmt = this.userPropertyDAO.getProp(providerNo, UserProperty.DISPLAY_DOCUMENT_AS);

        if (fmt == null) {
            fmt = new UserProperty();
        }

        ArrayList<LabelValueBean> serviceList = new ArrayList<LabelValueBean>();
        serviceList.add(new LabelValueBean(UserProperty.PDF, UserProperty.PDF));
        serviceList.add(new LabelValueBean(UserProperty.IMAGE, UserProperty.IMAGE));

        request.setAttribute("dropOpts", serviceList);

        request.setAttribute("fmt", fmt);

        request.setAttribute("providertitle", "provider.displayDocumentAs.title");
        request.setAttribute("providermsgPrefs", "provider.displayDocumentAs.msgPrefs");
        request.setAttribute("providermsgProvider", "provider.displayDocumentAs.msgProvider");
        request.setAttribute("providermsgEdit", "provider.displayDocumentAs.msgEdit");
        request.setAttribute("providerbtnSubmit", "provider.displayDocumentAs.btnSubmit");
        request.setAttribute("providermsgSuccess", "provider.displayDocumentAs.msgSuccess");
        request.setAttribute("method", "saveDisplayDocumentAs");

        this.setDisplayDocumentAsProperty(fmt);
        return "genDisplayDocumentAs";
    }

    public String saveDisplayDocumentAs(HttpServletRequest request, HttpServletResponse response) {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }
        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserProperty prop = this.getDisplayDocumentAsProperty();
        String fmt = prop != null ? prop.getValue() : "";
        UserProperty saveProperty = this.userPropertyDAO.getProp(providerNo, UserProperty.DISPLAY_DOCUMENT_AS);

        if (saveProperty == null) {
            saveProperty = new UserProperty();
            saveProperty.setProviderNo(providerNo);
            saveProperty.setName(UserProperty.DISPLAY_DOCUMENT_AS);
        }

        saveProperty.setValue(fmt);
        this.userPropertyDAO.saveProp(saveProperty);

        request.setAttribute("status", "success");
        request.setAttribute("providertitle", "provider.displayDocumentAs.title");
        request.setAttribute("providermsgPrefs", "provider.displayDocumentAs.msgPrefs");
        request.setAttribute("providermsgProvider", "provider.displayDocumentAs.msgProvider");
        request.setAttribute("providermsgEdit", "provider.displayDocumentAs.msgEdit");
        request.setAttribute("providerbtnSubmit", "provider.displayDocumentAs.btnSubmit");
        request.setAttribute("providermsgSuccess", "provider.displayDocumentAs.msgSuccess");
        request.setAttribute("method", "saveDisplayDocumentAs");

        return "genDisplayDocumentAs";
    }



    public String viewHideOldEchartLinkInAppt(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        UserProperty prop = this.userPropertyDAO.getProp(providerNo, UserProperty.HIDE_OLD_ECHART_LINK_IN_APPT);

        String propValue = "";
        if (prop == null) {
            prop = new UserProperty();
        } else {
            propValue = prop.getValue();
        }

        boolean checked;
        if (propValue.equals("Y"))
            checked = true;
        else
            checked = false;

        prop.setChecked(checked);
        request.setAttribute("hideOldEchartLinkInApptProperty", prop);
        request.setAttribute("providertitle", "provider.hideOldEchartLinkInAppt.title"); //=Hide Old Echart Link in Appointment
        request.setAttribute("providermsgPrefs", "provider.hideOldEchartLinkInAppt.msgPrefs"); //=Preferences
        request.setAttribute("providerbtnSubmit", "provider.hideOldEchartLinkInAppt.btnSubmit"); //=Save
        request.setAttribute("providerbtnCancel", "provider.hideOldEchartLinkInAppt.btnCancel"); //=Cancel
        request.setAttribute("method", "saveHideOldEchartLinkInAppt");

        this.setHideOldEchartLinkInApptProperty(prop);

        return "genHideOldEchartLinkInAppt";
    }


    public String saveHideOldEchartLinkInAppt(HttpServletRequest request, HttpServletResponse response) {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }
        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        UserProperty Uprop = this.getHideOldEchartLinkInApptProperty();

        boolean checked = false;
        if (Uprop != null)
            checked = Uprop.isChecked();
        UserProperty prop = this.userPropertyDAO.getProp(providerNo, UserProperty.HIDE_OLD_ECHART_LINK_IN_APPT);
        if (prop == null) {
            prop = new UserProperty();
            prop.setName(UserProperty.HIDE_OLD_ECHART_LINK_IN_APPT);
            prop.setProviderNo(providerNo);
        }
        String propValue = "N";
        if (checked) propValue = "Y";

        prop.setValue(propValue);
        this.userPropertyDAO.saveProp(prop);

        request.setAttribute("status", "success");
        request.setAttribute("hideOldEchartLinkInApptProperty", prop);
        request.setAttribute("providertitle", "provider.hideOldEchartLinkInAppt.title"); //=Hide Old Echart Link in Appointment
        request.setAttribute("providermsgPrefs", "provider.hideOldEchartLinkInAppt.msgPrefs"); //=Preferences
        request.setAttribute(PROVIDER_CLOSE_LABEL, "provider.hideOldEchartLinkInAppt.btnClose"); //=Close
        if (checked)
            request.setAttribute("providermsgSuccess", "provider.hideOldEchartLinkInAppt.msgSuccess_selected"); //=Old Echart Link Hidden in Appointment
        else
            request.setAttribute("providermsgSuccess", "provider.hideOldEchartLinkInAppt.msgSuccess_unselected"); //Old Echart Link Shown in Appointment
        request.setAttribute("method", "saveHideOldEchartLinkInAppt");

        return "genHideOldEchartLinkInAppt";
    }


    public String viewDashboardPrefs(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        UserProperty prop = this.userPropertyDAO.getProp(providerNo, UserProperty.DASHBOARD_SHARE);

        String propValue = "";
        if (prop == null) {
            prop = new UserProperty();
        } else {
            propValue = prop.getValue();
        }

        boolean checked;
        if (propValue.equals("yes"))
            checked = true;
        else
            checked = false;

        prop.setChecked(checked);
        request.setAttribute("dashboardShareProperty", prop);
        request.setAttribute("providertitle", "provider.dashboardPrefs.title");
        request.setAttribute("providermsgPrefs", "provider.dashboardPrefs.msgPrefs"); //=Preferences
        request.setAttribute("providerbtnSubmit", "provider.dashboardPrefs.btnSubmit"); //=Save
        request.setAttribute("providerbtnCancel", "provider.dashboardPrefs.btnCancel"); //=Cancel
        request.setAttribute("method", "saveDashboardPrefs");

        this.setDashboardShareProperty(prop);

        return "genDashboardPrefs";
    }

    public String saveDashboardPrefs(HttpServletRequest request, HttpServletResponse response) {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }
        String checkboxValue = request.getParameter("dashboardShareProperty.checked");

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        UserProperty Uprop = this.getDashboardShareProperty();

        UserProperty prop = this.userPropertyDAO.getProp(providerNo, UserProperty.DASHBOARD_SHARE);
        if (prop == null) {
            prop = new UserProperty();
            prop.setName(UserProperty.DASHBOARD_SHARE);
            prop.setProviderNo(providerNo);
        }
        boolean checked = checkboxValue != null;
        String propValue = "no";
        if (checked) propValue = "yes";

        prop.setValue(propValue);
        this.userPropertyDAO.saveProp(prop);

        request.setAttribute("status", "success");
        request.setAttribute("dashboardShareProperty", prop);
        request.setAttribute("providertitle", "provider.dashboardPrefs.title");
        request.setAttribute("providermsgPrefs", "provider.dashboardPrefs.msgPrefs"); //=Preferences
        request.setAttribute(PROVIDER_CLOSE_LABEL, "provider.dashboardPrefs.btnClose"); //=Close
        if (checked)
            request.setAttribute("providermsgSuccess", "provider.dashboardPrefs.msgSuccess_selected");
        else
            request.setAttribute("providermsgSuccess", "provider.dashboardPrefs.msgSuccess_unselected");
        request.setAttribute("method", "saveDashboardPrefs");

        return "genDashboardPrefs";
    }

    private UserProperty shownCardValue(HttpServletRequest request,
            String provider, AppointmentCardContact.Field field) {
        UserProperty shown = new UserProperty();
        shown.setName(field.key());
        String value = AppointmentCardContact.shownValue(this.userPropertyDAO, provider, field);
        if (field == AppointmentCardContact.Field.PHONE) request.setAttribute("cardPhoneShown", value);
        if (field == AppointmentCardContact.Field.FAX) request.setAttribute("cardFaxShown", value);
        shown.setValue(value);
        return shown;
    }

    public String viewAppointmentCardPrefs(HttpServletRequest request) {
        String provider = (String) request.getSession().getAttribute("user"); // NOSONAR javabugs:S2259 - getSession() never returns null

        // The page displays the effective values. An unchanged legacy fallback stays in its original row.
        UserProperty name = shownCardValue(request, provider, AppointmentCardContact.Field.NAME);
        UserProperty phone = shownCardValue(request, provider, AppointmentCardContact.Field.PHONE);
        UserProperty fax = shownCardValue(request, provider, AppointmentCardContact.Field.FAX);

        request.setAttribute("name", name);
        request.setAttribute("phone", phone);
        request.setAttribute("fax", fax);

        request.setAttribute("providertitle", "provider.appointmentCardPrefs.title"); //=Set Configuration
        request.setAttribute("providermsgPrefs", "provider.appointmentCardPrefs.msgPrefs"); //=Preferences"); //
        request.setAttribute("providermsgProvider", "provider.appointmentCardPrefs.msgProvider"); //=Configuration ID
        request.setAttribute("providermsgEdit", "provider.appointmentCardPrefs.msgEdit"); //=Enter configuration value
        request.setAttribute("providerbtnSubmit", "provider.appointmentCardPrefs.btnSubmit"); //=Save
        request.setAttribute("providermsgSuccess", "provider.appointmentCardPrefs.msgSuccess"); //=Configuration saved
        request.setAttribute("method", "saveAppointmentCardPrefs");

        this.setAppointmentCardName(name);
        this.setAppointmentCardPhone(phone);
        this.setAppointmentCardFax(fax);

        return "genAppointmentCardPrefs";
    }

    public String saveAppointmentCardPrefs(HttpServletRequest request, HttpServletResponse response) {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }
        UserProperty n = this.getAppointmentCardName();
        String name = n != null ? n.getValue() : "";
        String provider = (String) request.getSession().getAttribute("user");
        var phones = new ProviderPhoneProperties(userPropertyDAO, provider);
        for (String key : List.of("appointmentCardPhone", "appointmentCardFax")) {
            String input = key + ".value";
            phones.add(key, input, request.getParameter(input), null);
        }
        var checked = phones.check();
        if (checked.refused()) {
            io.github.carlos_emr.carlos.phone.PhoneFormErrors.retry(request, "/setProviderStaleDate",
                    java.util.Map.of("appointmentCardPhone.value", "provider.appointmentCardPrefs.labelPhone",
                            "appointmentCardFax.value", "provider.appointmentCardPrefs.labelFax"),
                    java.util.List.of("appointmentCardName.value"),
                    java.util.Map.of("method", "saveAppointmentCardPrefs"));
            return phones.refuse(request, response, checked);
        }
        phones.save(checked);

        UserProperty wProperty = this.userPropertyDAO.getProp(provider, "appointmentCardName");
        if (wProperty == null) {
            wProperty = new UserProperty();
            wProperty.setProviderNo(provider);
            wProperty.setName("appointmentCardName");
        }
        wProperty.setValue(name);

        userPropertyDAO.saveProp(wProperty);

        request.setAttribute("status", "success");
        request.setAttribute("providertitle", "provider.appointmentCardPrefs.title"); //=Set Configuration
        request.setAttribute("providermsgPrefs", "provider.appointmentCardPrefs.msgPrefs"); //=Preferences"); //
        request.setAttribute("providermsgProvider", "provider.appointmentCardPrefs.msgProvider"); //=Configuration ID
        request.setAttribute("providermsgEdit", "provider.appointmentCardPrefs.msgEdit"); //=Enter configuration value
        request.setAttribute("providerbtnSubmit", "provider.appointmentCardPrefs.btnSubmit"); //=Save
        request.setAttribute("providermsgSuccess", "provider.appointmentCardPrefs.msgSuccess"); //=Configuration saved
        request.setAttribute("method", "saveAppointmentCardPrefs");

        return "genAppointmentCardPrefs";
    }




    public String viewPreventionPrefs(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserProperty prop = loadProperty(providerNo, UserProperty.PREVENTION_SSO_WARNING);
        UserProperty prop2 = loadProperty(providerNo, UserProperty.PREVENTION_ISPA_WARNING);
        UserProperty prop3 = loadProperty(providerNo, UserProperty.PREVENTION_NON_ISPA_WARNING);

        request.setAttribute("preventionSSOWarningProperty", prop);
        request.setAttribute("preventionISPAWarningProperty", prop2);
        request.setAttribute("preventionNonISPAWarningProperty", prop3);

        request.setAttribute("providertitle", "provider.preventionPrefs.title");
        request.setAttribute("providermsgPrefs", "provider.preventionPrefs.msgPrefs"); //=Preferences
        request.setAttribute("providerbtnSubmit", "provider.preventionPrefs.btnSubmit"); //=Save
        request.setAttribute("providerbtnCancel", "provider.preventionPrefs.btnCancel"); //=Cancel
        request.setAttribute("method", "savePreventionPrefs");

        this.setPreventionSSOWarningProperty(prop);
        this.setPreventionISPAWarningProperty(prop2);
        this.setPreventionNonISPAWarningProperty(prop3);

        return "genPreventionPrefs";
    }


    private UserProperty saveProperty(String providerNo, UserProperty Uprop, String name) {
        boolean checked = false;
        if (Uprop != null)
            checked = Uprop.isChecked();
        UserProperty prop = this.userPropertyDAO.getProp(providerNo, name);
        if (prop == null) {
            prop = new UserProperty();
            prop.setName(name);
            prop.setProviderNo(providerNo);
        }
        String propValue = "false";
        if (checked) propValue = "true";

        prop.setValue(propValue);
        this.userPropertyDAO.saveProp(prop);

        return prop;

    }

    private UserProperty loadProperty(String providerNo, String name) {
        UserProperty prop = this.userPropertyDAO.getProp(providerNo, name);
        String propValue = "";
        if (prop == null) {
            prop = new UserProperty();
        } else {
            propValue = prop.getValue();
        }

        boolean checked;
        if (propValue.equals("true"))
            checked = true;
        else
            checked = false;

        prop.setChecked(checked);

        return prop;
    }

    public String savePreventionPrefs(HttpServletRequest request, HttpServletResponse response) {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }
        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        String checkboxValue1 = request.getParameter("preventionSSOWarningProperty.checked");
        String checkboxValue2 = request.getParameter("preventionISPAWarningProperty.checked");
        String checkboxValue3 = request.getParameter("preventionNonISPAWarningProperty.checked");

        if (preventionSSOWarningProperty == null) {
            preventionSSOWarningProperty = new UserProperty();
        }
        if (preventionISPAWarningProperty == null) {
            preventionISPAWarningProperty = new UserProperty();
        }
        if (preventionNonISPAWarningProperty == null) {
            preventionNonISPAWarningProperty = new UserProperty();
        }

        preventionSSOWarningProperty.setChecked(checkboxValue1 != null);
        preventionISPAWarningProperty.setChecked(checkboxValue2 != null);
        preventionNonISPAWarningProperty.setChecked(checkboxValue3 != null);

        saveProperty(providerNo, getPreventionSSOWarningProperty(), UserProperty.PREVENTION_SSO_WARNING);
        saveProperty(providerNo, getPreventionISPAWarningProperty(), UserProperty.PREVENTION_ISPA_WARNING);
        saveProperty(providerNo, getPreventionNonISPAWarningProperty(), UserProperty.PREVENTION_NON_ISPA_WARNING);

        request.setAttribute("status", "success");

        request.setAttribute("providertitle", "provider.preventionPrefs.title");
        request.setAttribute("providermsgPrefs", "provider.preventionPrefs.msgPrefs"); //=Preferences
        request.setAttribute(PROVIDER_CLOSE_LABEL, "provider.preventionPrefs.btnClose"); //=Close

        request.setAttribute("method", "savePreventionPrefs");

        return "genPreventionPrefs";
    }

    /**
     * viewLabMacroPrefs()
     *
     * Purpose:
     *     Display the lab macro preferences form for the logged-in provider.
     *     This method loads and displays the setLabMacroPrefs.jsp page where
     *     providers can view, create, edit, or delete lab result macro templates.
     *
     * Security:
     *     - Requires authenticated provider session (injected via LoggedInInfo)
     *     - Checks _lab READ privilege via SecurityInfoManager to view macros
     *     - Throws SecurityException if privilege is missing
     *
     * Flow:
     *     1. Extract logged-in provider info from HTTP session
     *     2. Verify provider has READ access to "_lab" security object
     *     3. Forward to setLabMacroPrefs.jsp (JSP loads macro data from database)
     *
     * @return "genLabMacroPrefs" - Struts2 result name mapping to setLabMacroPrefs.jsp
     * @throws SecurityException if no valid session found or provider lacks _lab READ privilege
     * @since 2024-12-06 (Security check added 2026-02-17)
     */
    public String viewLabMacroPrefs(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            throw new SecurityException("No valid session found");
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_lab", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_lab)");
        }

        return "genLabMacroPrefs";
    }

    /**
     * saveLabMacroPrefs()
     *
     * Purpose:
     *     Persists lab macro preferences for the logged-in provider.
     *     Receives macro definitions from the form submission (either assembled
     *     from form fields or raw JSON from advanced editor), validates JSON
     *     structure, and stores in the UserProperty table.
     *
     * Security:
     *     - Requires authenticated provider session (injected via LoggedInInfo)
     *     - Checks _lab WRITE privilege via SecurityInfoManager
     *     - Throws SecurityException if privilege is missing
     *     - Server-side JSON validation prevents malformed data persistence
     *     - Audit log records save operation (without sensitive data content)
     *
     * Input Processing:
     *     - Retrieves macro JSON via Struts2 OGNL property injection (getLabMacroJSON())
     *     - Defaults to empty string if no macros provided
     *     - Allows empty string (user can delete all macros)
     *
     * Validation:
     *     - Uses Jackson ObjectMapper.readTree() to parse JSON
     *     - If non-empty JSON fails parsing, returns "error" status
     *     - If the JSON does not fit the database column, returns "tooLong" status: cut JSON is
     *       unreadable, so storing part of it would lose every macro
     *     - Empty strings bypass validation (valid state = no macros)
     *
     * Storage:
     *     - Creates or updates UserProperty record with name="labMacroJSON"
     *     - Provider number is extracted from logged-in session
     *     - UserProperty is persisted to database via userPropertyDAO
     *
     * Audit Logging:
     *     - Records action to audit log as "LabMacroPreferences"
     *     - Logs "updated" event (not full JSON content, for privacy)
     *     - Audit visible to administrators for compliance/forensics
     *
     * Flow:
     *     1. Extract logged-in provider and verify WRITE privilege
     *     2. Get macro JSON from form submission
     *     3. Validate JSON structure (if non-empty)
     *     4. On validation error: set status="error" or "tooLong", keep the submitted JSON
     *        for the page and return to form
     *     5. On success: persist to database, set status="success"
     *     6. Return to setLabMacroPrefs.jsp with status message
     *
     * @return "genLabMacroPrefs" - Struts2 result name mapping to setLabMacroPrefs.jsp
     * @throws SecurityException if no valid session found or provider lacks _lab WRITE privilege
     * @since 2024-12-06 (JSON validation added 2026-02-17)
     */
    public String saveLabMacroPrefs(HttpServletRequest request, HttpServletResponse response) {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            throw new SecurityException("No valid session found");
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_lab", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_lab)");
        }
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        // Retrieve macro JSON via Struts2 OGNL property injection.
        // The form textarea name "labMacroJSON.value" maps to setLabMacroJSON().setValue() on this action.
        UserProperty s = this.getLabMacroJSON();

        // Extract JSON string, or empty string if no macros submitted.
        String prefs = s != null ? s.getValue() : "";

        // ================================================================
        // SERVER-SIDE JSON VALIDATION
        // ================================================================
        // If user submitted non-empty JSON (from either form assembly or
        // raw editor), validate that it parses correctly as JSON. This
        // prevents corrupted data from being stored.
        // Empty string is always valid (user can delete all macros).
        if (!prefs.isEmpty()) {
            try {
                // Attempt to parse JSON. If successful, structure is valid.
                // If parsing fails, the exception is caught below.
                OBJECT_MAPPER.readTree(prefs);
            } catch (IOException e) {
                // JSON parsing failed. Log warning (admin visibility) but
                // do not persist. Show user-friendly error message on JSP.
                MiscUtils.getLogger().warn("User submitted invalid JSON for lab macros", e);
                request.setAttribute("status", "error");
                // Preserve submitted JSON so user can correct it in the raw editor
                // without losing their input on validation error.
                request.setAttribute("submittedJSON", prefs);
                return "genLabMacroPrefs";
            }
        }

        int length = prefs.codePointCount(0, prefs.length());
        if (length > PROPERTY_VALUE_LENGTH) {
            request.setAttribute("status", "tooLong");
            request.setAttribute("submittedJSON", prefs);
            request.setAttribute("labMacroLength", length);
            request.setAttribute("labMacroMaxLength", PROPERTY_VALUE_LENGTH);
            return "genLabMacroPrefs";
        }

        // ================================================================
        // DATABASE PERSISTENCE
        // ================================================================
        // Create or update UserProperty record for this provider's macros.
        // Each provider has one UserProperty record with name="labMacroJSON".
        UserProperty wProperty = this.userPropertyDAO.getProp(providerNo, "labMacroJSON");
        if (wProperty == null) {
            // First time saving macros for this provider: create new record
            wProperty = new UserProperty();
            wProperty.setProviderNo(providerNo);
            wProperty.setName("labMacroJSON");
        }
        wProperty.setValue(prefs);
        userPropertyDAO.saveProp(wProperty);

        // ================================================================
        // AUDIT LOGGING
        // ================================================================
        // Record the save action to audit log for compliance/forensics.
        // Log the action name only (not full JSON content, for privacy).
        LogAction.addLog(LoggedInInfo.getLoggedInInfoFromSession(request),
            "LabMacroPreferences", "labMacroJSON", "", null, "updated");

        request.setAttribute("status", "success");
        return "genLabMacroPrefs";
    }

    public String viewHl7LabResultPrefs(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_lab", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_lab)");
        }

        String providerNo = loggedInInfo.getLoggedInProviderNo();
        boolean offerFileForOthers = providerManager2.isHl7OfferFileForOthers(loggedInInfo, providerNo);
        boolean allowOthersFileForYou = providerManager2.isHl7AllowOthersFileForYou(loggedInInfo, providerNo);

        request.setAttribute("offerFileForOthers", offerFileForOthers);
        request.setAttribute("allowOthersFileForYou", allowOthersFileForYou);

        return "genHl7LabResultPrefs";
    }

     public String setOfferFileForOthersPref(HttpServletRequest request, HttpServletResponse response) {
        if (!validLabFilingPreferenceRequest(request, response)) return NONE;
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_lab", SecurityInfoManager.WRITE, null)) {
			throw new SecurityException("missing required sec object (_lab)");
		}
        
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        String value = request.getParameter("value");
        boolean status = providerManager2.updateHl7OfferFileForOthers(loggedInInfo, providerNo, value);

        Map<String, Object> json = new HashMap<>();
        json.put("status", status);
        writeJsonResponse(response, json);
        return NONE;
    }

    public String setAllowOthersFileForYouPref(HttpServletRequest request, HttpServletResponse response) {
        if (!validLabFilingPreferenceRequest(request, response)) return NONE;
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_lab", SecurityInfoManager.WRITE, null)) {
			throw new SecurityException("missing required sec object (_lab)");
		}

        String providerNo = loggedInInfo.getLoggedInProviderNo();
        String value = request.getParameter("value");
        boolean status = providerManager2.updateHl7AllowOthersFileForYou(loggedInInfo, providerNo, value);

        Map<String, Object> json = new HashMap<>();
        json.put("status", status);
        writeJsonResponse(response, json);
        return NONE;
    }

    private boolean validLabFilingPreferenceRequest(HttpServletRequest request, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return false;
        }
        String[] values = request.getParameterValues("value");
        if (values == null || values.length != 1 || !("true".equals(values[0]) || "false".equals(values[0]))) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return false;
        }
        return true;
    }

    /**
     * Serializes an object as JSON and writes it to the HTTP response.
     *
     * <p>On serialization failure, logs the error and sets HTTP 500 status
     * (if the response has not already been committed) so the client can
     * detect the failure rather than receiving an empty 200 response.</p>
     *
     * @param response HttpServletResponse the servlet response to write to
     * @param json Object the object to serialize as JSON
     */
    private void writeJsonResponse(HttpServletResponse response, Object json) {
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

       try {
          ObjectMapper mapper = OBJECT_MAPPER;
          mapper.writeValue(response.getWriter(), json);
        } catch (Exception e) {
            logger.error("An error occurred while writing JSON response to the output stream", e);
            if (!response.isCommitted()) {
                response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            }
        }
    }

    /** What one value of {@code method} does; answers the name of the outcome. */
    @FunctionalInterface
    interface Handler {
        String handle(HttpServletRequest request, HttpServletResponse response, PageMessages messages);
    }

    private final Map<String, Handler> methodMap = new HashMap<>();

    @PostConstruct
    public void init() {
        methodMap.put("remove", (request, response, _) -> remove(request, response));
        methodMap.put("save", (request, response, _) -> save(request, response));
        methodMap.put("viewDefaultSex", (request, _, _) -> viewDefaultSex(request));
        methodMap.put("saveDefaultSex", (request, response, _) -> saveDefaultSex(request, response));
        methodMap.put("viewHCType", (request, _, _) -> viewHCType(request));
        methodMap.put("saveHCType", (request, response, _) -> saveHCType(request, response));
        methodMap.put("viewRxPageSize", (request, _, _) -> viewRxPageSize(request));
        methodMap.put("saveRxPageSize", (request, response, _) -> saveRxPageSize(request, response));
        methodMap.put("saveDefaultDocQueue", (request, response, _) -> saveDefaultDocQueue(request, response));
        methodMap.put("viewDefaultDocQueue", (request, _, _) -> viewDefaultDocQueue(request));
        methodMap.put("viewRxProfileView", (request, _, _) -> viewRxProfileView(request));
        methodMap.put("saveRxProfileView", (request, response, _) -> saveRxProfileView(request, response));
        methodMap.put("viewShowPatientDOB", (request, _, _) -> viewShowPatientDOB(request));
        methodMap.put("saveShowPatientDOB", (request, response, _) -> saveShowPatientDOB(request, response));
        methodMap.put("viewDefaultQuantity", (request, _, _) -> viewDefaultQuantity(request));
        methodMap.put("saveDefaultQuantity", (request, response, _) -> saveDefaultQuantity(request, response));
        methodMap.put("viewOntarioMDId", (request, _, _) -> viewOntarioMDId(request));
        methodMap.put("saveOntarioMDId", (request, response, _) -> saveOntarioMDId(request, response));
        methodMap.put("viewConsultationRequestCuffOffDate", (request, _, _) -> viewConsultationRequestCuffOffDate(request));
        methodMap.put("saveConsultationRequestCuffOffDate",
                (request, response, messages) -> saveConsultationRequestCuffOffDate(request, response, messages));
        methodMap.put("viewConsultationRequestTeamWarning", (request, _, _) -> viewConsultationRequestTeamWarning(request));
        methodMap.put("saveConsultationRequestTeamWarning", (request, response, _) -> saveConsultationRequestTeamWarning(request, response));
        methodMap.put("viewWorkLoadManagement", (request, _, _) -> viewWorkLoadManagement(request));
        methodMap.put("saveWorkLoadManagement", (request, response, _) -> saveWorkLoadManagement(request, response));
        methodMap.put("viewConsultPasteFmt", (request, _, _) -> viewConsultPasteFmt(request));
        methodMap.put("saveConsultPasteFmt", (request, response, _) -> saveConsultPasteFmt(request, response));
        methodMap.put("viewFavouriteEformGroup", (request, _, _) -> viewFavouriteEformGroup(request));
        methodMap.put("saveFavouriteEformGroup", (request, response, _) -> saveFavouriteEformGroup(request, response));
        methodMap.put("viewCppSingleLine", (request, _, _) -> viewCppSingleLine(request));
        methodMap.put("saveUseCppSingleLine", (request, response, _) -> saveUseCppSingleLine(request, response));
        methodMap.put("viewEDocBrowserInDocumentReport", (request, _, _) -> viewEDocBrowserInDocumentReport(request));
        methodMap.put("saveEDocBrowserInDocumentReport", (request, response, _) -> saveEDocBrowserInDocumentReport(request, response));
        methodMap.put("viewEDocBrowserInMasterFile", (request, _, _) -> viewEDocBrowserInMasterFile(request));
        methodMap.put("saveEDocBrowserInMasterFile", (request, response, _) -> saveEDocBrowserInMasterFile(request, response));
        methodMap.put("viewCommentLab", (request, _, _) -> viewCommentLab(request));
        methodMap.put("saveCommentLab", (request, response, _) -> saveCommentLab(request, response));
        methodMap.put("viewLabRecall", (request, _, _) -> viewLabRecall(request));
        methodMap.put("saveLabRecallPrefs", (request, response, _) -> saveLabRecallPrefs(request, response));
        methodMap.put("viewTicklerTaskAssignee", (request, _, _) -> viewTicklerTaskAssignee(request));
        methodMap.put("saveTicklerTaskAssignee", (request, response, _) -> saveTicklerTaskAssignee(request, response));
        methodMap.put("viewEncounterWindowSize", (request, _, _) -> viewEncounterWindowSize(request));
        methodMap.put("saveEncounterWindowSize", (request, response, _) -> saveEncounterWindowSize(request, response));
        methodMap.put("viewQuickChartSize", (request, _, _) -> viewQuickChartSize(request));
        methodMap.put("saveQuickChartSize", (request, response, _) -> saveQuickChartSize(request, response));
        methodMap.put("viewPatientNameLength", (request, _, _) -> viewPatientNameLength(request));
        methodMap.put("savePatientNameLength", (request, response, _) -> savePatientNameLength(request, response));
        methodMap.put("viewDisplayDocumentAs", (request, _, _) -> viewDisplayDocumentAs(request));
        methodMap.put("saveDisplayDocumentAs", (request, response, _) -> saveDisplayDocumentAs(request, response));
        methodMap.put("viewHideOldEchartLinkInAppt", (request, _, _) -> viewHideOldEchartLinkInAppt(request));
        methodMap.put("saveHideOldEchartLinkInAppt", (request, response, _) -> saveHideOldEchartLinkInAppt(request, response));
        methodMap.put("viewDashboardPrefs", (request, _, _) -> viewDashboardPrefs(request));
        methodMap.put("saveDashboardPrefs", (request, response, _) -> saveDashboardPrefs(request, response));
        methodMap.put("viewAppointmentCardPrefs", (request, _, _) -> viewAppointmentCardPrefs(request));
        methodMap.put("saveAppointmentCardPrefs", (request, response, _) -> saveAppointmentCardPrefs(request, response));
        methodMap.put("viewPreventionPrefs", (request, _, _) -> viewPreventionPrefs(request));
        methodMap.put("savePreventionPrefs", (request, response, _) -> savePreventionPrefs(request, response));
        methodMap.put("viewLabMacroPrefs", (request, _, _) -> viewLabMacroPrefs(request));
        methodMap.put("saveLabMacroPrefs", (request, response, _) -> saveLabMacroPrefs(request, response));
        methodMap.put("viewHl7LabResultPrefs", (request, _, _) -> viewHl7LabResultPrefs(request));
        methodMap.put("setOfferFileForOthersPref", (request, response, _) -> setOfferFileForOthersPref(request, response));
        methodMap.put("setAllowOthersFileForYouPref", (request, response, _) -> setAllowOthersFileForYouPref(request, response));
    }

    @FormField
    private UserProperty dateProperty;
    @FormField
    private UserProperty singleViewProperty;
    @FormField
    private UserProperty rxPageSizeProperty;
    @FormField
    private UserProperty existingDefaultDocQueueProperty;
    @FormField
    private UserProperty newDefaultDocQueueProperty;
    @FormField
    private UserProperty rxProfileViewProperty;
    @FormField
    private UserProperty rxShowPatientDOBProperty;
    @FormField
    private UserProperty rxDefaultQuantityProperty;
    @FormField
    private UserProperty dateProperty2;
    @FormField
    private UserProperty cppSingleLineProperty;
    @FormField
    private UserProperty eDocBrowserInDocumentReportProperty;
    @FormField
    private UserProperty eDocBrowserInMasterFileProperty;
    @FormField
    private UserProperty labAckCommentProperty;
    @FormField
    private UserProperty labRecallDelegate;
    @FormField
    private UserProperty labRecallMsgSubject;
    @FormField
    private UserProperty labRecallTicklerAssignee;
    @FormField
    private UserProperty labRecallTicklerPriority;
    @FormField
    private UserProperty taskAssigneeSelection;
    @FormField
    private UserProperty taskAssigneeMRP;
    @FormField
    private UserProperty encounterWindowWidth;
    @FormField
    private UserProperty encounterWindowHeight;
    @FormField
    private UserProperty encounterWindowMaximize;
    @FormField
    private UserProperty quickChartSize;
    @FormField
    private UserProperty patientNameLength;
    @FormField
    private UserProperty displayDocumentAsProperty;
    @FormField
    private UserProperty hideOldEchartLinkInApptProperty;
    @FormField
    private UserProperty dashboardShareProperty;
    @FormField
    private UserProperty appointmentCardName;
    @FormField
    private UserProperty appointmentCardPhone;
    @FormField
    private UserProperty appointmentCardFax;
    @FormField
    private UserProperty preventionSSOWarningProperty;
    @FormField
    private UserProperty preventionISPAWarningProperty;
    @FormField
    private UserProperty preventionNonISPAWarningProperty;
    @FormField
    private UserProperty labMacroJSON;

    @PageAttribute
    public UserProperty getDateProperty() {
        return dateProperty;
    }

    public void setDateProperty(UserProperty dateProperty) {
        this.dateProperty = dateProperty;
    }

    @PageAttribute
    public UserProperty getSingleViewProperty() {
        return singleViewProperty;
    }

    public void setSingleViewProperty(UserProperty singleViewProperty) {
        this.singleViewProperty = singleViewProperty;
    }

    @PageAttribute
    public UserProperty getRxPageSizeProperty() {
        return rxPageSizeProperty;
    }

    public void setRxPageSizeProperty(UserProperty rxPageSizeProperty) {
        this.rxPageSizeProperty = rxPageSizeProperty;
    }

    public UserProperty getExistingDefaultDocQueueProperty() {
        return existingDefaultDocQueueProperty;
    }

    public void setExistingDefaultDocQueueProperty(UserProperty existingDefaultDocQueueProperty) {
        this.existingDefaultDocQueueProperty = existingDefaultDocQueueProperty;
    }

    public UserProperty getNewDefaultDocQueueProperty() {
        return newDefaultDocQueueProperty;
    }

    public void setNewDefaultDocQueueProperty(UserProperty newDefaultDocQueueProperty) {
        this.newDefaultDocQueueProperty = newDefaultDocQueueProperty;
    }

    @PageAttribute
    public UserProperty getRxProfileViewProperty() {
        return rxProfileViewProperty;
    }

    public void setRxProfileViewProperty(UserProperty rxProfileViewProperty) {
        this.rxProfileViewProperty = rxProfileViewProperty;
    }

    public UserProperty getRxShowPatientDOBProperty() {
        return rxShowPatientDOBProperty;
    }

    public void setRxShowPatientDOBProperty(UserProperty rxShowPatientDOBProperty) {
        this.rxShowPatientDOBProperty = rxShowPatientDOBProperty;
    }


    @PageAttribute
    public UserProperty getRxDefaultQuantityProperty() {
        return rxDefaultQuantityProperty;
    }

    public void setRxDefaultQuantityProperty(UserProperty rxDefaultQuantityProperty) {
        this.rxDefaultQuantityProperty = rxDefaultQuantityProperty;
    }

    public UserProperty getDateProperty2() {
        return dateProperty2;
    }

    public void setDateProperty2(UserProperty dateProperty2) {
        this.dateProperty2 = dateProperty2;
    }

    public UserProperty getCppSingleLineProperty() {
        return cppSingleLineProperty;
    }

    public void setCppSingleLineProperty(UserProperty cppSingleLineProperty) {
        this.cppSingleLineProperty = cppSingleLineProperty;
    }

    public UserProperty geteDocBrowserInDocumentReportProperty() {
        return eDocBrowserInDocumentReportProperty;
    }

    public void seteDocBrowserInDocumentReportProperty(UserProperty eDocBrowserInDocumentReportProperty) {
        this.eDocBrowserInDocumentReportProperty = eDocBrowserInDocumentReportProperty;
    }

    public UserProperty geteDocBrowserInMasterFileProperty() {
        return eDocBrowserInMasterFileProperty;
    }

    public void seteDocBrowserInMasterFileProperty(UserProperty eDocBrowserInMasterFileProperty) {
        this.eDocBrowserInMasterFileProperty = eDocBrowserInMasterFileProperty;
    }

    public UserProperty getLabAckCommentProperty() {
        return labAckCommentProperty;
    }

    public void setLabAckCommentProperty(UserProperty labAckCommentProperty) {
        this.labAckCommentProperty = labAckCommentProperty;
    }

    public UserProperty getLabRecallDelegate() {
        return labRecallDelegate;
    }

    public void setLabRecallDelegate(UserProperty labRecallDelegate) {
        this.labRecallDelegate = labRecallDelegate;
    }

    public UserProperty getLabRecallMsgSubject() {
        return labRecallMsgSubject;
    }

    public void setLabRecallMsgSubject(UserProperty labRecallMsgSubject) {
        this.labRecallMsgSubject = labRecallMsgSubject;
    }

    public UserProperty getLabRecallTicklerAssignee() {
        return labRecallTicklerAssignee;
    }

    public void setLabRecallTicklerAssignee(UserProperty labRecallTicklerAssignee) {
        this.labRecallTicklerAssignee = labRecallTicklerAssignee;
    }

    public UserProperty getLabRecallTicklerPriority() {
        return labRecallTicklerPriority;
    }

    public void setLabRecallTicklerPriority(UserProperty labRecallTicklerPriority) {
        this.labRecallTicklerPriority = labRecallTicklerPriority;
    }

    public UserProperty getTaskAssigneeSelection() {
        return taskAssigneeSelection;
    }

    public void setTaskAssigneeSelection(UserProperty taskAssigneeSelection) {
        this.taskAssigneeSelection = taskAssigneeSelection;
    }

    public UserProperty getTaskAssigneeMRP() {
        return taskAssigneeMRP;
    }

    public void setTaskAssigneeMRP(UserProperty taskAssigneeMRP) {
        this.taskAssigneeMRP = taskAssigneeMRP;
    }

    public UserProperty getEncounterWindowWidth() {
        return encounterWindowWidth;
    }

    public void setEncounterWindowWidth(UserProperty encounterWindowWidth) {
        this.encounterWindowWidth = encounterWindowWidth;
    }

    public UserProperty getEncounterWindowHeight() {
        return encounterWindowHeight;
    }

    public void setEncounterWindowHeight(UserProperty encounterWindowHeight) {
        this.encounterWindowHeight = encounterWindowHeight;
    }

    @PageAttribute
    public UserProperty getEncounterWindowMaximize() {
        return encounterWindowMaximize;
    }

    public void setEncounterWindowMaximize(UserProperty encounterWindowMaximize) {
        this.encounterWindowMaximize = encounterWindowMaximize;
    }

    public UserProperty getQuickChartSize() {
        return quickChartSize;
    }

    public void setQuickChartSize(UserProperty quickChartSize) {
        this.quickChartSize = quickChartSize;
    }

    public UserProperty getPatientNameLength() {
        return patientNameLength;
    }

    public void setPatientNameLength(UserProperty patientNameLength) {
        this.patientNameLength = patientNameLength;
    }

    public UserProperty getDisplayDocumentAsProperty() {
        return displayDocumentAsProperty;
    }

    public void setDisplayDocumentAsProperty(UserProperty displayDocumentAsProperty) {
        this.displayDocumentAsProperty = displayDocumentAsProperty;
    }


    public UserProperty getHideOldEchartLinkInApptProperty() {
        return hideOldEchartLinkInApptProperty;
    }

    public void setHideOldEchartLinkInApptProperty(UserProperty hideOldEchartLinkInApptProperty) {
        this.hideOldEchartLinkInApptProperty = hideOldEchartLinkInApptProperty;
    }

    public UserProperty getDashboardShareProperty() {
        return dashboardShareProperty;
    }

    public void setDashboardShareProperty(UserProperty dashboardShareProperty) {
        this.dashboardShareProperty = dashboardShareProperty;
    }

    public UserProperty getAppointmentCardName() {
        return appointmentCardName;
    }

    public void setAppointmentCardName(UserProperty appointmentCardName) {
        this.appointmentCardName = appointmentCardName;
    }

    public UserProperty getAppointmentCardPhone() {
        return appointmentCardPhone;
    }

    public void setAppointmentCardPhone(UserProperty appointmentCardPhone) {
        this.appointmentCardPhone = appointmentCardPhone;
    }

    public UserProperty getAppointmentCardFax() {
        return appointmentCardFax;
    }

    public void setAppointmentCardFax(UserProperty appointmentCardFax) {
        this.appointmentCardFax = appointmentCardFax;
    }


    public UserProperty getPreventionSSOWarningProperty() {
        return preventionSSOWarningProperty;
    }

    public void setPreventionSSOWarningProperty(UserProperty preventionSSOWarningProperty) {
        this.preventionSSOWarningProperty = preventionSSOWarningProperty;
    }

    public UserProperty getPreventionISPAWarningProperty() {
        return preventionISPAWarningProperty;
    }

    public void setPreventionISPAWarningProperty(UserProperty preventionISPAWarningProperty) {
        this.preventionISPAWarningProperty = preventionISPAWarningProperty;
    }

    public UserProperty getPreventionNonISPAWarningProperty() {
        return preventionNonISPAWarningProperty;
    }

    public void setPreventionNonISPAWarningProperty(UserProperty preventionNonISPAWarningProperty) {
        this.preventionNonISPAWarningProperty = preventionNonISPAWarningProperty;
    }

    public UserProperty getLabMacroJSON() {
        return labMacroJSON;
    }

    public void setLabMacroJSON(UserProperty labMacroJSON) {
        this.labMacroJSON = labMacroJSON;
    }
}
