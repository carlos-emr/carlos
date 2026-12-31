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
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.commn.service.ProviderDocumentQueueService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.util.RxProfileViews;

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
 *     configuration options including lab macros and HL7 lab result
 *     delivery preferences.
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
    private final ProviderDao providerDao;
    private final ProviderSiteDao providerSiteDao;

    public ProviderPropertyController(ProviderManager2 providerManager2, SecurityInfoManager securityInfoManager,
            UserPropertyDAO userPropertyDAO, ProviderDocumentQueueService providerDocumentQueueService,
            QueueDao queueDao, ProviderDao providerDao, ProviderSiteDao providerSiteDao) {
        this.providerManager2 = providerManager2;
        this.securityInfoManager = securityInfoManager;
        this.userPropertyDAO = userPropertyDAO;
        this.providerDocumentQueueService = providerDocumentQueueService;
        this.queueDao = queueDao;
        this.providerDao = providerDao;
        this.providerSiteDao = providerSiteDao;
    }

    @GetOrPostMapping("/setProviderStaleDate")
    @Outcome(name = "gen", view = "/WEB-INF/jsp/provider/setGenProperty.jsp")
    @Outcome(name = "genHl7LabResultPrefs", view = "/WEB-INF/jsp/provider/setHl7LabResultPrefs.jsp")
    @Outcome(name = "genRxProfileView", view = "/WEB-INF/jsp/provider/setGenRxProfileViewProperty.jsp")
    @Outcome(name = "genDefaultDocQueue", view = "/WEB-INF/jsp/provider/setDocDefaultQueue.jsp")
    @Outcome(name = "genLabRecallPrefs", view = "/WEB-INF/jsp/provider/setLabRecallPrefs.jsp")
    @Outcome(name = "genLabMacroPrefs", view = "/WEB-INF/jsp/provider/setLabMacroPrefs.jsp")
    public String setProviderStaleDate(HttpServletRequest request, HttpServletResponse response, PageMessages messages) {
        String[] operations = request.getParameterValues("method");
        if (operations == null || operations.length != 1 || !methodMap.containsKey(operations[0])
                || TICKLER_OPERATIONS.contains(operations[0])) {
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
     * <p>Routes to method implementations registered in {@link #init()}. The address has refused every other
     * value of the parameter.</p>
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

        return methodMap.get(method).handle(request, response, messages);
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
        methodMap.put("saveDefaultDocQueue", (request, response, _) -> saveDefaultDocQueue(request, response));
        methodMap.put("viewDefaultDocQueue", (request, _, _) -> viewDefaultDocQueue(request));
        methodMap.put("viewRxProfileView", (request, _, _) -> viewRxProfileView(request));
        methodMap.put("saveRxProfileView", (request, response, _) -> saveRxProfileView(request, response));
        methodMap.put("viewOntarioMDId", (request, _, _) -> viewOntarioMDId(request));
        methodMap.put("saveOntarioMDId", (request, response, _) -> saveOntarioMDId(request, response));
        methodMap.put("viewLabRecall", (request, _, _) -> viewLabRecall(request));
        methodMap.put("saveLabRecallPrefs", (request, response, _) -> saveLabRecallPrefs(request, response));
        methodMap.put("viewTicklerTaskAssignee", (request, _, _) -> viewTicklerTaskAssignee(request));
        methodMap.put("saveTicklerTaskAssignee", (request, response, _) -> saveTicklerTaskAssignee(request, response));
        methodMap.put("viewLabMacroPrefs", (request, _, _) -> viewLabMacroPrefs(request));
        methodMap.put("saveLabMacroPrefs", (request, response, _) -> saveLabMacroPrefs(request, response));
        methodMap.put("viewHl7LabResultPrefs", (request, _, _) -> viewHl7LabResultPrefs(request));
        methodMap.put("setOfferFileForOthersPref", (request, response, _) -> setOfferFileForOthersPref(request, response));
        methodMap.put("setAllowOthersFileForYouPref", (request, response, _) -> setAllowOthersFileForYouPref(request, response));
    }

    @FormField
    private UserProperty dateProperty;
    @FormField
    private UserProperty existingDefaultDocQueueProperty;
    @FormField
    private UserProperty newDefaultDocQueueProperty;
    @FormField
    private UserProperty rxProfileViewProperty;
    @FormField
    private UserProperty dateProperty2;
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
    private UserProperty labMacroJSON;

    @PageAttribute
    public UserProperty getDateProperty() {
        return dateProperty;
    }

    public void setDateProperty(UserProperty dateProperty) {
        this.dateProperty = dateProperty;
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

    public UserProperty getDateProperty2() {
        return dateProperty2;
    }

    public void setDateProperty2(UserProperty dateProperty2) {
        this.dateProperty2 = dateProperty2;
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

    public UserProperty getLabMacroJSON() {
        return labMacroJSON;
    }

    public void setLabMacroJSON(UserProperty labMacroJSON) {
        this.labMacroJSON = labMacroJSON;
    }
}
