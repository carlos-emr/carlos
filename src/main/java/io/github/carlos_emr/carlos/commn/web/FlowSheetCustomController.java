/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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


package io.github.carlos_emr.carlos.commn.web;

import org.apache.logging.log4j.Logger;
import org.apache.commons.lang3.StringUtils;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlFormat;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetCustomizationDao;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetUserCreatedDao;
import io.github.carlos_emr.carlos.commn.model.FlowSheetCustomization;
import io.github.carlos_emr.carlos.commn.model.FlowSheetUserCreated;
import io.github.carlos_emr.carlos.commn.service.FlowSheetCustomizationService;
import io.github.carlos_emr.carlos.commn.service.FlowSheetCustomizationService.CascadeCheckResult;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.FlowSheetItem;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypeBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.FlowsheetRuleValidator;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.InvalidRuleDefinitionException;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.Recommendation;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.RecommendationCondition;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.TargetColour;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.TargetCondition;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import java.util.*;
import java.util.Optional;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import io.github.carlos_emr.carlos.utility.LogSafe;
import org.owasp.encoder.Encode;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;


@PageController
public class FlowSheetCustomController extends PageSupport {
    private static final Logger logger = MiscUtils.getLogger();

    /** Database identity of the flowsheet committed by this action instance. */
    private Integer createdFlowSheetId;

    private final FlowSheetCustomizationDao flowSheetCustomizationDao;
    private final FlowSheetUserCreatedDao flowSheetUserCreatedDao;
    private final SecurityInfoManager securityInfoManager;
    private final FlowSheetCustomizationService flowSheetCustomizationService;
    private final PlatformTransactionManager platformTransactionManager;

    public FlowSheetCustomController(FlowSheetCustomizationDao flowSheetCustomizationDao,
            FlowSheetUserCreatedDao flowSheetUserCreatedDao, SecurityInfoManager securityInfoManager,
            FlowSheetCustomizationService flowSheetCustomizationService,
            PlatformTransactionManager platformTransactionManager) {
        this.flowSheetCustomizationDao = flowSheetCustomizationDao;
        this.flowSheetUserCreatedDao = flowSheetUserCreatedDao;
        this.securityInfoManager = securityInfoManager;
        this.flowSheetCustomizationService = flowSheetCustomizationService;
        this.platformTransactionManager = platformTransactionManager;
    }

    /**
     * Helper class to hold scope context for flowsheet operations.
     */
    private static class ScopeContext {
        final String flowsheet;
        final String measurement;
        final String demographicNo;
        final String scope;
        final String providerNo;
        final boolean isClinicScope;
        final boolean isPatientScope;

        ScopeContext(String flowsheet, String measurement, String demographicNo, String scope, String providerNo) {
            this.flowsheet = flowsheet;
            this.measurement = measurement;
            this.demographicNo = demographicNo;
            this.scope = scope;
            this.providerNo = providerNo;
            this.isClinicScope = "clinic".equals(scope);
            this.isPatientScope = demographicNo != null && !demographicNo.isBlank() && !"0".equals(demographicNo);
        }

        /**
         * Returns the provider number to use for cascade checks.
         * Always uses the logged-in provider to check for provider-level blocking.
         */
        String cascadeCheckProviderNo(LoggedInInfo loggedInInfo) {
            return loggedInInfo.getLoggedInProviderNo();
        }
    }

    /**
     * Create a ScopeContext object from request parameters.
     *
     * @return ScopeContext with resolved values
     */
    private ScopeContext parseScopeContext(HttpServletRequest request) {
        String flowsheet = request.getParameter("flowsheet");
        String measurement = request.getParameter("measurement");
        String demographicNoParam = request.getParameter("demographic");
        String scope = request.getParameter("scope");
        String demographicNo;
        String providerNo;
        boolean isClinicScope = "clinic".equals(scope);
        boolean isPatientScope = !isClinicScope && demographicNoParam != null
                && !demographicNoParam.isBlank() && !"0".equals(demographicNoParam);

        if (isClinicScope) {
            demographicNo = "0";
            providerNo = "";
        } else if (isPatientScope) {
            demographicNo = demographicNoParam;
            providerNo = LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo();
        } else {
            demographicNo = "0";
            providerNo = LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo();
        }

        return new ScopeContext(flowsheet, measurement, demographicNo, scope, providerNo);
    }

    private String invalidRule(HttpServletRequest request,
            String flowsheet, String demographicNo, InvalidRuleDefinitionException failure) {
        logger.warn("Rejected flowsheet customization rule for {}: {}", LogSafe.sanitize(flowsheet),
                LogSafe.sanitize(failure.getMessage()));
        request.setAttribute("errorMessage", "Invalid rule definition.");
        setResponseAttributes(request, flowsheet, demographicNo);
        return ERROR;
    }

    /**
     * Sets standard response attributes after a flowsheet operation.
     *
     * @param ctx the scope context containing flowsheet and demographic info
     */
    private void setResponseAttributes(HttpServletRequest request, ScopeContext ctx) {
        setResponseAttributes(request, ctx.flowsheet, ctx.demographicNo);
    }

    /**
     * Sets response attributes without turning the provider/clinic sentinel
     * demographic number into a patient-scoped editor request.
     *
     * @param flowsheet flowsheet identifier to render
     * @param demographicNo patient demographic number, or {@code 0}/{@code null}
     *     for provider and clinic scopes
     */
    private void setResponseAttributes(HttpServletRequest request, String flowsheet, String demographicNo) {
        if (demographicNo != null && !"0".equals(demographicNo)) {
            request.setAttribute("demographic", demographicNo);
        }
        request.setAttribute("flowsheet", flowsheet);
    }

    /**
     * Validates all customization permissions for the given scope and demographic.
     * Checks: demographic access and scope permission (admin for clinic).
     *
     * @param scope the scope ("clinic", or null for provider/patient)
     * @param demographicNo the demographic number ("0" for clinic/provider, patient ID otherwise)
     * @return LoggedInInfo for the current user
     * @throws SecurityException if any permission check fails
     */
    private LoggedInInfo validateCustomizationPermissions(HttpServletRequest request,
            String scope, String demographicNo) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        // Clinic and provider scope carry the placeholder "0" (or nothing), which is not a patient:
        // the unified evaluator refuses a non-canonical patient id, so those scopes ask the general
        // _demographic write question. A real patient id keeps the patient-specific check.
        String patient = patientDemographicNoOrNull(demographicNo);
        if (patient != null) {
            io.github.carlos_emr.carlos.utility.PatientRecordAccess.require(
                    securityInfoManager, loggedInInfo, patient, "_demographic", "w");
        } else if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "w", (String) null)) {
            throw new SecurityException("missing required sec object (_demographic w)");
        }
        flowSheetCustomizationService.validateScopePermission(loggedInInfo, scope);

        return loggedInInfo;
    }

    /**
     * Maps the clinic/provider placeholder demographic ({@code null}, blank or exactly {@code "0"}) to
     * {@code null} so the privilege check is not scoped to a non-existent patient. Any other value
     * is passed through unchanged, so a malformed id is still refused by the evaluator.
     *
     * @param demographicNo the request's demographic value
     * @return the patient id to scope the check to, or {@code null} for a non-patient scope
     */
    static String patientDemographicNoOrNull(String demographicNo) {
        // Exactly "0", not a trimmed or padded form: parseScopeContext treats any other non-blank value
        // as a patient scope, so a padded " 0 " must still reach the evaluator (and be refused).
        if (demographicNo == null || demographicNo.isBlank() || "0".equals(demographicNo)) {
            return null;
        }
        return demographicNo;
    }

    /**
     * Handles cascade blocking results by setting error attributes and logging.
     *
     * @param result the cascade check result
     * @param action description of the blocked action (e.g., "hide", "add", "restore")
     * @param measurement the measurement name for logging
     * @param ctx the scope context for setting response attributes
     * @return true if blocked (caller should return ERROR), false if allowed
     */
    private boolean handleCascadeBlocked(HttpServletRequest request,
            CascadeCheckResult result, String action, String measurement, ScopeContext ctx) {
        if (!result.isBlocked()) {
            return false;
        }
        logger.warn("Cannot {} measurement {} - blocked at {} level", LogSafe.sanitize(action), LogSafe.sanitize(measurement), LogSafe.sanitize(result.getBlockingLevel())); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
        request.setAttribute("errorMessage",
            "Cannot " + Encode.forHtml(action) + " measurement: blocked at " + Encode.forHtml(result.getBlockingLevel()) + " level");
        setResponseAttributes(request, ctx);
        return true;
    }

    /**
     * Checks every row an undo would change before changing any. Reporting a refusal, rather
     * than skipping the row and answering success, keeps the page from claiming a hide or an
     * override was undone while it still applies.
     */
    private boolean refuseAnyNotArchivable(HttpServletRequest request,
            List<FlowSheetCustomization> targets, String action, ScopeContext ctx) {
        for (FlowSheetCustomization cust : targets) {
            CascadeCheckResult result = flowSheetCustomizationService.checkCanArchive(
                    cust, ctx.scope, ctx.providerNo, ctx.demographicNo);
            if (handleCascadeBlocked(request, result, action, ctx.measurement, ctx)) {
                return true;
            }
        }
        return false;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @RequestMapping(path = "/encounter/oscarMeasurements/adminFlowsheet/FlowSheetCustomAction",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/EditFlowsheet.jsp")
    @Outcome(name = "error",
            view = "/WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/EditFlowsheet.jsp", onFailure = true)
    @Outcome(name = "newflowsheet", view = "/WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/NewFlowsheet.jsp")
    @Outcome(name = "submissionRefused", view = "/WEB-INF/jsp/common/formSubmissionRefused.jsp")
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            logger.warn("Rejected flowsheet customization request with method {} from {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    LogSafe.sanitize(String.valueOf(request.getMethod())),
                    LogSafe.sanitize(String.valueOf(request.getRemoteAddr())));
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String method = request.getParameter("method");
        if ("createNewFlowSheet".equals(method)) {
            if (!hasCreateFlowSheetPrivilege(loggedInInfo)) {
                logger.warn("Denied flowsheet creation request with method {} from {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                        LogSafe.sanitize(String.valueOf(request.getMethod())),
                        LogSafe.sanitize(String.valueOf(request.getRemoteAddr())));
                throw new SecurityException("missing required sec object (_admin.flowsheet)");
            }
            return createNewFlowSheet(request, response);
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_flowsheet", "w", null)) {
            logger.warn("Denied flowsheet customization request with method {} from {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    LogSafe.sanitize(String.valueOf(request.getMethod())),
                    LogSafe.sanitize(String.valueOf(request.getRemoteAddr())));
            throw new SecurityException("missing required sec object (_flowsheet)");
        }

        if ("save".equals(method)) {
            return save(request, response);
        } else if ("update".equals(method)) {
            return update(request, response);
        } else if ("hide".equals(method)) {
            return hide(request, response);
        } else if ("restore".equals(method)) {
            return restore(request);
        } else if ("archiveMod".equals(method)) {
            return archiveMod(request);
        } else if ("revertUpdate".equals(method)) {
            return revertUpdate(request);
        }
        logger.warn("Unknown flowsheet customization method {} from {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                LogSafe.sanitize(String.valueOf(method)),
                LogSafe.sanitize(String.valueOf(request.getRemoteAddr())));
        request.setAttribute("errorMessage", "Unknown flowsheet customization method.");
        setResponseAttributes(request, request.getParameter("flowsheet"), request.getParameter("demographic"));
        return ERROR;
    }

    public String save(HttpServletRequest request, HttpServletResponse response) throws Exception {
        String flowsheet = request.getParameter("flowsheet");
        String demographicNo = Optional.ofNullable(request.getParameter("demographic")).orElse("0");
        String scope = request.getParameter("scope");
        String measurement = request.getParameter("measurement");

        LoggedInInfo loggedInInfo = validateCustomizationPermissions(request, scope, demographicNo);

        if (measurement == null || measurement.trim().isEmpty()) {
            logger.warn("Rejected flowsheet save without measurement for flowsheet {} from {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    LogSafe.sanitize(String.valueOf(flowsheet)),
                    LogSafe.sanitize(String.valueOf(request.getRemoteAddr())));
            request.setAttribute("errorMessage", "Measurement is required to save a flowsheet customization.");
            setResponseAttributes(request, flowsheet, demographicNo);
            return ERROR;
        }
        // An item whose type the clinic does not have can be neither shown nor entered.
        if (new EctMeasurementTypeBeanHandler().getMeasurementType(measurement) == null) {
            logger.warn("Rejected flowsheet save with an unknown measurement type for flowsheet {} from {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    LogSafe.sanitize(String.valueOf(flowsheet)),
                    LogSafe.sanitize(String.valueOf(request.getRemoteAddr())));
            request.setAttribute("errorMessage", ResourceBundle.getBundle("oscarResources", request.getLocale())
                    .getString("flowsheet.chooseMeasurement"));
            setResponseAttributes(request, flowsheet, demographicNo);
            return ERROR;
        }

        MeasurementTemplateFlowSheetConfig templateConfig = MeasurementTemplateFlowSheetConfig.getInstance();
        MeasurementFlowSheet mFlowsheet = resolveFlowsheet(flowsheet, demographicNo, loggedInInfo);
        if (mFlowsheet == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND, "Flowsheet template not found.");
            return NONE;
        }

        if (request.getParameter("measurement") != null) {

            Hashtable<String, String> h = new Hashtable<String, String>();

            h.put("measurement_type", request.getParameter("measurement"));
            h.put("display_name", request.getParameter("display_name"));
            h.put("guideline", request.getParameter("guideline"));
            h.put("graphable", request.getParameter("graphable"));
            h.put("value_name", request.getParameter("value_name"));
            String prevItem = null;
            if (request.getParameter("count") != null) {
                int cou = Integer.parseInt(request.getParameter("count"));
                if (cou != 0) {
                    prevItem = mFlowsheet.getMeasurementList().get(cou);
                }
            }

            @SuppressWarnings("unchecked")
            Enumeration<String> en = request.getParameterNames();

            List<Recommendation> ds = new ArrayList<Recommendation>();
            while (en.hasMoreElements()) {
                String s = en.nextElement();
                if (s.startsWith("monthrange")) {
                    String extrachar = s.replaceAll("monthrange", "").trim();
                    logger.debug("EXTRA CAH {}", LogSafe.sanitize(extrachar)); // NOSONAR javasecurity:S5145 - sanitized with LogSafe

                    if (request.getParameter("monthrange" + extrachar) != null) {
                        String mRange = request.getParameter("monthrange" + extrachar);
                        String strn = request.getParameter("strength" + extrachar);
                        String dsText = request.getParameter("text" + extrachar);

                        if (!mRange.trim().equals("")) {
                            ds.add(new Recommendation("" + h.get("measurement_type"), mRange, strn, dsText));
                        }
                    }
                }
            }

            if (h.get("measurement_type") != null) {
                String measurementType = h.get("measurement_type");
                try {
                    for (Recommendation recommendation : ds) {
                        FlowsheetRuleValidator.validate(recommendation, measurementType);
                    }
                } catch (InvalidRuleDefinitionException e) {
                    return invalidRule(request, flowsheet, demographicNo, e);
                }
                String providerNo = "clinic".equals(scope) ? "" : loggedInInfo.getLoggedInProviderNo();

                // Check for blocking customization from higher level
                CascadeCheckResult cascadeResult = flowSheetCustomizationService.checkCascadingBlocked(
                    flowsheet, measurementType, FlowSheetCustomization.ADD,
                    loggedInInfo.getLoggedInProviderNo(), demographicNo);

                if (cascadeResult.isBlocked()) {
                    logger.warn("Cannot add measurement {} - blocked at {} level", // NOSONAR javasecurity:S5145 — sanitized with LogSafe
                        LogSafe.sanitize(measurementType), LogSafe.sanitize(cascadeResult.getBlockingLevel()));
                    request.setAttribute("errorMessage",
                        "Cannot add measurement: blocked at " + Encode.forHtml(cascadeResult.getBlockingLevel()) + " level");
                    setResponseAttributes(request, flowsheet, demographicNo);
                    return ERROR;
                }

                FlowSheetItem item = new FlowSheetItem(h);
                item.setRecommendations(ds);
                XmlElement va = templateConfig.getItemFromObject(item);


                FlowSheetCustomization cust = new FlowSheetCustomization();
                cust.setAction(FlowSheetCustomization.ADD);
                cust.setPayload(va.toXml(XmlFormat.pretty()));
                cust.setFlowsheet(flowsheet);
                cust.setMeasurement(prevItem); //THIS THE MEASUREMENT TO SET THIS AFTER!
                cust.setProviderNo(providerNo);
                cust.setDemographicNo(demographicNo);
                cust.setCreateDate(new Date());

                logger.debug("SAVE {}", LogSafe.sanitizeObject(cust)); // NOSONAR javasecurity:S5145 - sanitized with LogSafe

                flowSheetCustomizationDao.persist(cust);

            }
        }
        setResponseAttributes(request, flowsheet, demographicNo);
        return SUCCESS;
    }

    /**
     * Finds the flowsheet the editor page showed: one made for a single patient or provider is known
     * only through that patient or provider.
     *
     * @return the flowsheet, or {@code null} when there is none of that name for them
     */
    private static MeasurementFlowSheet resolveFlowsheet(String flowsheet, String demographicNo, LoggedInInfo loggedInInfo) {
        if (flowsheet == null) {
            return null;
        }
        String patient = patientDemographicNoOrNull(demographicNo);
        return MeasurementTemplateFlowSheetConfig.getInstance().getFlowSheet(flowsheet,
                loggedInInfo.getLoggedInProviderNo(), patient == null ? null : Integer.valueOf(patient));
    }

    public String update(HttpServletRequest request, HttpServletResponse response) {
        MeasurementTemplateFlowSheetConfig templateConfig = MeasurementTemplateFlowSheetConfig.getInstance();

        String flowsheet = request.getParameter("flowsheet");
        String demographicNo = Optional.ofNullable(request.getParameter("demographic")).orElse("0");
        String scope = request.getParameter("scope");

        LoggedInInfo loggedInInfo = validateCustomizationPermissions(request, scope, demographicNo);

        if (resolveFlowsheet(flowsheet, demographicNo, loggedInInfo) == null) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        logger.debug("Updating flowsheet customization for demographic-scoped request");

        if (request.getParameter("updater") != null) {
            Hashtable<String, String> h = new Hashtable<String, String>();
            h.put("measurement_type", request.getParameter("measurement_type"));
            h.put("display_name", request.getParameter("display_name"));
            h.put("guideline", request.getParameter("guideline"));
            h.put("graphable", request.getParameter("graphable"));
            h.put("value_name", request.getParameter("value_name"));

            String providerNo = "clinic".equals(scope) ? "" : loggedInInfo.getLoggedInProviderNo();

            // UPDATE customizations are allowed at any level - no cascade blocking
            // Users can revert to higher-scope settings using the Revert button

            FlowSheetItem item = new FlowSheetItem(h);


            @SuppressWarnings("unchecked")
            Enumeration<String> en = request.getParameterNames();

            List<TargetColour> targets = new ArrayList<TargetColour>();
            List<Recommendation> recommendations = new ArrayList<Recommendation>();
            while (en.hasMoreElements()) {
                String s = en.nextElement();
                if (s.startsWith("strength")) {
                    String extrachar = s.replaceAll("strength", "").trim();
                    logger.debug("EXTRA CAH {}", LogSafe.sanitize(extrachar)); // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    boolean go = true;
                    Recommendation rec = new Recommendation();
                    rec.setStrength(request.getParameter(s));
                    int targetCount = 1;
                    rec.setText(request.getParameter("text" + extrachar));
                    List<RecommendationCondition> conds = new ArrayList<RecommendationCondition>();
                    while (go) {
                        String type = request.getParameter("type" + extrachar + "c" + targetCount);
                        if (type != null) {
                            if (!type.equals("-1")) {
                                String param = request.getParameter("param" + extrachar + "c" + targetCount);
                                String value = request.getParameter("value" + extrachar + "c" + targetCount);
                                RecommendationCondition cond = new RecommendationCondition();
                                cond.setType(type);
                                cond.setParam(param);
                                cond.setValue(value);
                                boolean emptyEditorRow = StringUtils.isBlank(value) && StringUtils.isBlank(param)
                                        && ("monthrange".equals(type) || "lastValueAsInt".equals(type));
                                if (!emptyEditorRow) {
                                    conds.add(cond);
                                }
                            }
                        } else {
                            go = false;
                        }
                        targetCount++;
                    }
                    if (conds.size() > 0) {
                        rec.setRecommendationCondition(conds);
                        recommendations.add(rec);
                    }
                } else if (s.startsWith("col")) {
                    String extrachar = s.replaceAll("col", "").trim();
                    logger.debug("EXTRA CHA {}", LogSafe.sanitize(extrachar)); // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    boolean go = true;
                    int targetCount = 1;
                    TargetColour tcolour = new TargetColour();
                    tcolour.setIndicationColor(request.getParameter(s));
                    List<TargetCondition> conds = new ArrayList<TargetCondition>();
                    while (go) {
                        String type = request.getParameter("targettype" + extrachar + "c" + targetCount);
                        if (type != null) {
                            if (!type.equals("-1")) {
                                String param = request.getParameter("targetparam" + extrachar + "c" + targetCount);
                                String value = request.getParameter("targetvalue" + extrachar + "c" + targetCount);
                                TargetCondition cond = new TargetCondition();
                                cond.setType(type);
                                cond.setParam(param);
                                cond.setValue(value);
                                if ((value == null || value.isBlank()) && ("isMale".equals(type) || "isFemale".equals(type))) {
                                    cond.setValue(null);
                                }
                                conds.add(cond);
                            }
                        } else {
                            go = false;
                        }
                        targetCount++;
                    }
                    if (conds.size() > 0) {
                        tcolour.setTargetConditions(conds);
                        targets.add(tcolour);
                    }
                }
            }
            try {
                for (TargetColour target : targets) {
                    FlowsheetRuleValidator.validate(target);
                }
                for (Recommendation recommendation : recommendations) {
                    FlowsheetRuleValidator.validate(recommendation, item.getItemName());
                }
            } catch (InvalidRuleDefinitionException e) {
                return invalidRule(request, flowsheet, demographicNo, e);
            }
            item.setTargetColour(targets);
            item.setRecommendations(recommendations);

            XmlElement va = templateConfig.getItemFromObject(item);


            FlowSheetCustomization cust = new FlowSheetCustomization();
            cust.setAction(FlowSheetCustomization.UPDATE);
            cust.setPayload(va.toXml(XmlFormat.pretty()));
            cust.setFlowsheet(flowsheet);
            if (demographicNo != null) {
                cust.setDemographicNo(demographicNo);
            }
            cust.setMeasurement(item.getItemName()); //THIS THE MEASUREMENT TO SET THIS AFTER!
            cust.setProviderNo(providerNo);

            logger.debug("UPDATE {}", LogSafe.sanitizeObject(cust)); // NOSONAR javasecurity:S5145 - sanitized with LogSafe

            flowSheetCustomizationDao.persist(cust);

        }
        setResponseAttributes(request, flowsheet, demographicNo);
        return SUCCESS;
    }

    public String hide(HttpServletRequest request, HttpServletResponse response) {
        logger.debug("IN HIDE");
        ScopeContext ctx = parseScopeContext(request);
        LoggedInInfo loggedInInfo = validateCustomizationPermissions(request, ctx.scope, ctx.demographicNo);

        if (resolveFlowsheet(ctx.flowsheet, ctx.demographicNo, loggedInInfo) == null) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        // Check for blocking customization from higher level
        CascadeCheckResult cascadeResult = flowSheetCustomizationService.checkCascadingBlocked(
            ctx.flowsheet, ctx.measurement, FlowSheetCustomization.DELETE,
            ctx.cascadeCheckProviderNo(loggedInInfo), ctx.demographicNo);

        if (handleCascadeBlocked(request, cascadeResult, "hide", ctx.measurement, ctx)) {
            return ERROR;
        }

        FlowSheetCustomization cust = new FlowSheetCustomization();
        cust.setAction(FlowSheetCustomization.DELETE);
        cust.setFlowsheet(ctx.flowsheet);
        cust.setMeasurement(ctx.measurement);
        cust.setProviderNo(ctx.providerNo);
        cust.setDemographicNo(ctx.demographicNo);

        flowSheetCustomizationDao.persist(cust);
        logger.debug("HIDE {}", LogSafe.sanitizeObject(cust)); // NOSONAR javasecurity:S5145 - sanitized with LogSafe

        setResponseAttributes(request, ctx);
        return SUCCESS;
    }

    public String restore(HttpServletRequest request) {
        logger.debug("IN RESTORE");
        ScopeContext ctx = parseScopeContext(request);
        LoggedInInfo loggedInInfo = validateCustomizationPermissions(request, ctx.scope, ctx.demographicNo);

        // Check for blocking hide from higher level - cannot restore if hidden at higher level
        CascadeCheckResult cascadeResult = flowSheetCustomizationService.checkCascadingBlocked(
            ctx.flowsheet, ctx.measurement, FlowSheetCustomization.DELETE,
            ctx.cascadeCheckProviderNo(loggedInInfo), ctx.demographicNo);

        if (handleCascadeBlocked(request, cascadeResult, "restore", ctx.measurement, ctx)) {
            return ERROR;
        }

        List<FlowSheetCustomization> customizations;
        if (ctx.isClinicScope) {
            // Clinic level
            customizations = flowSheetCustomizationDao.getClinicLevelCustomizations(ctx.flowsheet);
        } else if (ctx.isPatientScope) {
            // Patient level
            customizations = flowSheetCustomizationDao.getPatientLevelCustomizations(ctx.flowsheet, ctx.demographicNo);
        } else {
            // Provider level
            customizations = flowSheetCustomizationDao.getProviderLevelCustomizations(ctx.flowsheet, ctx.providerNo);
        }

        List<FlowSheetCustomization> hidden = customizations.stream()
                .filter(cust -> FlowSheetCustomization.DELETE.equals(cust.getAction())
                        && ctx.measurement.equals(cust.getMeasurement()))
                .toList();
        if (refuseAnyNotArchivable(request, hidden, "restore", ctx)) {
            return ERROR;
        }
        for (FlowSheetCustomization cust : hidden) {
            flowSheetCustomizationDao.remove(cust.getId());
        }

        setResponseAttributes(request, ctx);
        return SUCCESS;
    }

    /**
     * Reverts an UPDATE customization at the current scope level.
     * After reversion, the measurement settings fall back to the next highest
     * scope's customization (or base flowsheet settings if none).
     *
     * @return SUCCESS after archiving the customization
     */
    public String revertUpdate(HttpServletRequest request) {
        logger.debug("IN REVERT_UPDATE");
        ScopeContext ctx = parseScopeContext(request);
        validateCustomizationPermissions(request, ctx.scope, ctx.demographicNo);

        // Get customizations at CURRENT scope level only
        List<FlowSheetCustomization> customizations;
        if (ctx.isClinicScope) {
            customizations = flowSheetCustomizationDao.getClinicLevelCustomizations(ctx.flowsheet);
        } else if (ctx.isPatientScope) {
            customizations = flowSheetCustomizationDao.getPatientLevelCustomizations(
                ctx.flowsheet, ctx.demographicNo);
        } else {
            customizations = flowSheetCustomizationDao.getProviderLevelCustomizations(
                ctx.flowsheet, ctx.providerNo);
        }

        // Archive UPDATE customization for this measurement
        List<FlowSheetCustomization> updates = customizations.stream()
                .filter(cust -> FlowSheetCustomization.UPDATE.equals(cust.getAction())
                        && ctx.measurement.equals(cust.getMeasurement()))
                .toList();
        if (refuseAnyNotArchivable(request, updates, "revert", ctx)) {
            return ERROR;
        }
        for (FlowSheetCustomization cust : updates) {
            cust.setArchived(true);
            cust.setArchivedDate(new Date());
            flowSheetCustomizationDao.merge(cust);
            logger.info("Reverted UPDATE customization {} for measurement {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                cust.getId(), LogSafe.sanitize(ctx.measurement));
        }

        setResponseAttributes(request, ctx);
        return SUCCESS;
    }

    public String archiveMod(HttpServletRequest request) {
        logger.debug("IN MOD");
        String id = request.getParameter("id");
        String flowsheet = request.getParameter("flowsheet");
        String demographicNo = request.getParameter("demographic");
        String scope = request.getParameter("scope");

        LoggedInInfo loggedInInfo = validateCustomizationPermissions(request, scope, demographicNo);

        FlowSheetCustomization cust = flowSheetCustomizationDao.getFlowSheetCustomization(Integer.parseInt(id));
        if (cust != null) {
            String currentProviderNo = "clinic".equals(scope) ? "" : loggedInInfo.getLoggedInProviderNo();

            if (flowsheet == null || !flowsheet.equals(cust.getFlowsheet())) {
                throw new SecurityException("Customization does not belong to this flowsheet");
            }
            // Scope and ownership are determined by the stored customization.
            CascadeCheckResult canArchive = flowSheetCustomizationService.checkCanArchive(
                cust, scope, currentProviderNo, demographicNo);

            if (canArchive.isBlocked()) {
                logger.warn("Cannot archive customization {} - created at {} level", // NOSONAR javasecurity:S5145 — sanitized with LogSafe
                    LogSafe.sanitize(id), LogSafe.sanitize(canArchive.getBlockingLevel()));
                request.setAttribute("errorMessage",
                    "Cannot remove customization: created at " + Encode.forHtml(canArchive.getBlockingLevel()) + " level");
                setResponseAttributes(request, flowsheet, demographicNo);
                return ERROR;
            }

            String storedScope = flowSheetCustomizationService.getScopeLevelName(cust);
            flowSheetCustomizationService.validateScopePermission(loggedInInfo, storedScope);
            if ("patient".equals(storedScope)) {
                io.github.carlos_emr.carlos.utility.PatientRecordAccess.require(
                        securityInfoManager, loggedInInfo, cust.getDemographicNo(), "_demographic", "w");
            }
            cust.setArchived(true);
            cust.setArchivedDate(new Date());
            flowSheetCustomizationDao.merge(cust);
        }
        logger.debug("archiveMod {}", LogSafe.sanitizeObject(cust)); // NOSONAR javasecurity:S5145 - sanitized with LogSafe

        setResponseAttributes(request, flowsheet, demographicNo);
        return SUCCESS;
    }

    private static final Object CREATE_FLOWSHEET_LOCK = new Object();

    private boolean hasCreateFlowSheetPrivilege(LoggedInInfo loggedInInfo) {
        return loggedInInfo != null
                && (securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)
                        || securityInfoManager.hasPrivilege(loggedInInfo, "_admin.flowsheet", "w", null));
    }

    /* Persist the new flowsheet to the database before registering it in the runtime template config. */
    public String createNewFlowSheet(HttpServletRequest request, HttpServletResponse response) {
        logger.debug("IN create new flowsheet");
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!hasCreateFlowSheetPrivilege(loggedInInfo)) {
            throw new SecurityException("missing required sec object (_admin.flowsheet)");
        }
        // One flowsheet per rendering of the form (issue #4225): a double click or a reload of the
        // result page must not create a second flowsheet. Claimed before validation; a post without
        // a token keeps the previous behaviour.
        FormSubmissionGuard.Attempt attempt = FormSubmissionGuard.attempt(request.getSession(),
                request.getParameter(FormSubmissionGuard.PARAMETER), FormSubmissionGuard.Scope.FLOWSHEET_CREATE,
                null, FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        switch (attempt.verdict()) {
            case PROCEED, ABSENT -> { }
            case ALREADY_SAVED -> {
                // Answer with what the first submission created, never with this repeat's own fields.
                String savedName = attempt.result();
                String savedDisplayName = MeasurementTemplateFlowSheetConfig.getInstance()
                        .getFlowsheetDisplayNames().get(savedName);
                if (savedDisplayName == null) {
                    return FormSubmissionGuard.refuse(request, response, FormSubmissionGuard.Verdict.UNCONFIRMED);
                }
                return createdFlowSheetResult(request, loggedInInfo, savedName, savedDisplayName);
            }
            default -> {
                return FormSubmissionGuard.refuse(request, response, attempt.verdict());
            }
        }
        try (FormSubmissionGuard.Claim claim = attempt.claim()) {
            return createNewFlowSheet(request, response, loggedInInfo, claim);
        }
    }

    private String createNewFlowSheet(HttpServletRequest request, HttpServletResponse response,
            LoggedInInfo loggedInInfo, FormSubmissionGuard.Claim claim) {
        String dxcodeTriggers = request.getParameter("dxcodeTriggers");
        if (StringUtils.isBlank(dxcodeTriggers)) {
            logger.warn("Rejected createNewFlowSheet without dxcodeTriggers from {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    LogSafe.sanitize(String.valueOf(request.getRemoteAddr())));
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            request.setAttribute("errorMessage", "Diagnosis code triggers are required to create a flowsheet.");
            return "newflowsheet";
        }
        dxcodeTriggers = dxcodeTriggers.trim();
        String displayName = StringUtils.trimToNull(request.getParameter("displayName"));
        if (displayName == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            request.setAttribute("errorMessage", "A display name is required to create a flowsheet.");
            return "newflowsheet";
        }
        String warningColour = request.getParameter("warningColour");
        String recommendationColour = request.getParameter("recommendationColour");

        FlowSheetUserCreated fsuc = new FlowSheetUserCreated();
        synchronized (CREATE_FLOWSHEET_LOCK) {
            String name = allocateNewFlowSheetName();
            fsuc.setName(name);
            fsuc.setDisplayName(displayName);
            fsuc.setDxcodeTriggers(dxcodeTriggers);
            fsuc.setWarningColour(warningColour);
            fsuc.setRecommendationColour(recommendationColour);
            fsuc.setArchived(false);
            fsuc.setCreatedDate(new Date());
            // The insert commits in a transaction the claim observes: a rolled-back create leaves
            // the form submittable, and one whose commit could not be confirmed never does.
            new TransactionTemplate(platformTransactionManager).executeWithoutResult(status -> {
                if (claim != null) {
                    claim.storageStarted();
                }
                flowSheetUserCreatedDao.persist(fsuc);
            });

            createdFlowSheetId = fsuc.getId();
            registerFlowSheetInTemplateConfig(
                name, dxcodeTriggers, displayName, warningColour, recommendationColour);
            if (claim != null) {
                claim.saved(name);
            }
        }

        return createdFlowSheetResult(request, loggedInInfo, fsuc.getName(), fsuc.getDisplayName());
    }

    /** The page a created flowsheet ends on: its editor, or a confirmation for a creator who cannot edit. */
    private String createdFlowSheetResult(HttpServletRequest request,
            LoggedInInfo loggedInInfo, String name, String displayName) {
        request.setAttribute("flowsheet", name);
        request.setAttribute("displayName", displayName);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_flowsheet", "w", null)) {
            request.setAttribute("createdFlowsheetName", displayName);
            return "newflowsheet";
        }
        return SUCCESS;
    }

    protected String allocateNewFlowSheetName() {
        MeasurementTemplateFlowSheetConfig templateConfig = MeasurementTemplateFlowSheetConfig.getInstance();
        Map<String, String> existingNames = templateConfig.getFlowsheetDisplayNames();
        int nextIndex = existingNames.size() + 1;
        String candidate = "U" + nextIndex;
        while (existingNames.containsKey(candidate)) {
            nextIndex++;
            candidate = "U" + nextIndex;
        }
        return candidate;
    }

    protected void registerFlowSheetInTemplateConfig(
            String name,
            String dxcodeTriggers,
            String displayName,
            String warningColour,
            String recommendationColour) {
        MeasurementFlowSheet m = new MeasurementFlowSheet();
        m.setName(name);
        m.parseDxTriggers(dxcodeTriggers);
        m.setDisplayName(displayName);
        m.setWarningColour(warningColour);
        m.setRecommendationColour(recommendationColour);

        MeasurementTemplateFlowSheetConfig templateConfig = MeasurementTemplateFlowSheetConfig.getInstance();
        templateConfig.addIndicatorsInCustomFlowsheet(m);
        m.loadRuleBase();
        templateConfig.addFlowsheet(m, createdFlowSheetId);
    }
}
