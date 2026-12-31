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


package io.github.carlos_emr.carlos.prevention.pageUtil;

import io.github.carlos_emr.carlos.form.LegacyFormRefusal;
import java.util.ArrayList;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.hl7.fhir.dstu3.model.Bundle;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.CVCImmunizationDao;
import io.github.carlos_emr.carlos.commn.dao.ConsentDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.LookupListDao;
import io.github.carlos_emr.carlos.commn.dao.LookupListItemDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.CVCImmunization;
import io.github.carlos_emr.carlos.commn.model.CVCMedication;
import io.github.carlos_emr.carlos.commn.model.CVCMedicationLotNumber;
import io.github.carlos_emr.carlos.commn.model.Consent;
import io.github.carlos_emr.carlos.integration.fhir.api.DHIR;
import io.github.carlos_emr.carlos.integration.fhir.builder.FhirBundleBuilder;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.CanadianVaccineCatalogueManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.provider.model.PreventionManager;
import io.github.carlos_emr.carlos.commn.dao.WorkFlowDao;
import io.github.carlos_emr.carlos.commn.model.WorkFlow;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.workflow.WorkFlowState;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.prevention.PreventionDisplayConfig;
import io.github.carlos_emr.carlos.prevention.PreventionSubmissionGuard;
import io.github.carlos_emr.carlos.prevention.PreventionTypeAliases;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * @author Jay Gallagher
 */
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class AddPrevention2Action extends ActionSupport {
    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();



    private final transient SecurityInfoManager securityInfoManager;
    final transient CVCImmunizationDao cvcImmunizationDao;
    final transient ConsentDao consentDao;
    final transient DemographicDao demographicDao;
    final transient DemographicExtDao demographicExtDao;
    final transient LookupListDao lookupListDao;
    final transient LookupListItemDao lookupListItemDao;
    final transient ProviderDao providerDao;
    final transient PartialDateDao partialDateDao;
    private final transient CanadianVaccineCatalogueManager catalogue;

    /** How long a repeated submission waits for the first one's save to finish. */
    static final long REPEAT_WAIT_MILLIS = 20_000;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public AddPrevention2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(CVCImmunizationDao.class),
                SpringUtils.getBean(ConsentDao.class),
                SpringUtils.getBean(DemographicDao.class),
                SpringUtils.getBean(DemographicExtDao.class),
                SpringUtils.getBean(LookupListDao.class),
                SpringUtils.getBean(LookupListItemDao.class),
                SpringUtils.getBean(ProviderDao.class),
                SpringUtils.getBean(PartialDateDao.class),
                SpringUtils.getBean(CanadianVaccineCatalogueManager.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager authorization manager
     * @param cvcImmunizationDao CVCImmunizationDao CVC immunization DAO
     * @param consentDao ConsentDao consent DAO
     * @param demographicDao DemographicDao demographic DAO
     * @param demographicExtDao DemographicExtDao demographic extension DAO
     * @param lookupListDao LookupListDao lookup list DAO
     * @param lookupListItemDao LookupListItemDao lookup list item DAO
     * @param providerDao ProviderDao provider DAO
     * @param partialDateDao PartialDateDao partial date DAO
     * @param catalogue CanadianVaccineCatalogueManager local vaccine catalogue
     */
    // Constructor injection of action collaborators (#3043)
    @SuppressWarnings("java:S107")
    public AddPrevention2Action(SecurityInfoManager securityInfoManager,
            CVCImmunizationDao cvcImmunizationDao,
            ConsentDao consentDao,
            DemographicDao demographicDao,
            DemographicExtDao demographicExtDao,
            LookupListDao lookupListDao,
            LookupListItemDao lookupListItemDao,
            ProviderDao providerDao,
            PartialDateDao partialDateDao,
            CanadianVaccineCatalogueManager catalogue) {
        this.securityInfoManager = securityInfoManager;
        this.cvcImmunizationDao = cvcImmunizationDao;
        this.consentDao = consentDao;
        this.demographicDao = demographicDao;
        this.demographicExtDao = demographicExtDao;
        this.lookupListDao = lookupListDao;
        this.lookupListItemDao = lookupListItemDao;
        this.providerDao = providerDao;
        this.partialDateDao = partialDateDao;
        this.catalogue = catalogue;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String execute() {

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_prevention", "w", null)) {
            throw new SecurityException("missing required sec object (_prevention)");
        }

        String sessionUser = (String) request.getSession().getAttribute("user");
        if (sessionUser == null) {
            return "Logout";
        }

        // This mutating endpoint is POST-only. GET/HEAD form loads must target the
        // dedicated view gate /prevention/ViewAddPreventionData, which preserves
        // the historical _prevention w privilege but keeps the actual mutation path
        // behind POST + CSRFGuard only.
        String httpMethod = request.getMethod();
        if (!"POST".equalsIgnoreCase(httpMethod)) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        String preventionType = request.getParameter("prevention");
        String demographicNo = PatientRecordAccess.canonicalizePositiveDemographicNo(request.getParameter("demographic_no"));
        if (demographicNo == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        PatientRecordAccess.require(securityInfoManager, loggedInInfo,
                demographicNo, "_prevention", "w");
        String id = request.getParameter("id");
        if ("null".equals(id) || "".equals(id)) id = null;
        String delete = request.getParameter("delete");
        boolean deleting = delete != null;
        boolean requestedInjection = RH_INJECTION_TYPE.equals(preventionType);
        if (requestedInjection) {
            // An injection is part of the RH form of a pregnancy, whichever page writes it.
            PatientRecordAccess.require(securityInfoManager, loggedInInfo,
                    demographicNo, "_form", "w");
        }

        String action = request.getParameter("action");

        boolean submitToDhir = false;
        if (action != null && "Save & Submit".equals(action)) {
            submitToDhir = true;
        }
        String given = request.getParameter("given");
        String prevDate = request.getParameter("prevDate");
        String providerName = request.getParameter("providerName");
        String providerNo = request.getParameter("provider");

        String nextDate = request.getParameter("nextDate");
        String neverWarn = request.getParameter("neverWarn");

        //generic
        String snomedId = request.getParameter("snomedId");

        // RH's Delete Injection form posts only the record and patient ids. Date/type are
        // creation and edit fields; deletion still validates the existing record's chart below.
        if (!deleting && (prevDate == null || prevDate.isBlank())) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        String refused = switch (given) {
            case "given", "yes" -> "0";
            case "refused", "never" -> "1";
            case "ineligible", "previous" -> "2";
            case "given_ext" -> "3";
            case null, default -> null;
        };

        if (neverWarn != null && neverWarn.equals("neverRemind")) {
            neverWarn = "1";
        } else {
            neverWarn = "0";
        }

        ArrayList<Map<String, String>> extraData = new ArrayList<Map<String, String>>();

        addHashtoArray(extraData, request.getParameter("location"), "location");
        addHashtoArray(extraData, request.getParameter("location2"), "location2");

        addHashtoArray(extraData, request.getParameter("din"), "din");

        String lotItem = request.getParameter("lotItem");
        String lot = lotItem != null && !lotItem.equals("-1") && !lotItem.equals("0")
                ? lotItem : request.getParameter("lot");
        addHashtoArray(extraData, lot, "lot");

        addHashtoArray(extraData, request.getParameter("route"), "route");

        String dose = request.getParameter("dose");
        String doseUnit = request.getParameter("doseUnit");
        if (doseUnit != null && doseUnit.length() > 0) {
            dose = (dose + " " + doseUnit).trim();
        }
        addHashtoArray(extraData, dose, "dose");
        addHashtoArray(extraData, request.getParameter("comments"), "comments");
        addHashtoArray(extraData, request.getParameter("result"), "result");
        addHashtoArray(extraData, request.getParameter("reason"), "reason");
        addHashtoArray(extraData, request.getParameter("neverReason"), "neverReason");
        addHashtoArray(extraData, request.getParameter("manufacture"), "manufacture");
        addHashtoArray(extraData, request.getParameter("dosage"), "dosage");
        addHashtoArray(extraData, request.getParameter("product"), "product");
        addHashtoArray(extraData, request.getParameter("workflowId"), "workflowId");
        addHashtoArray(extraData, request.getParameter("formId"), "formId");
        addHashtoArray(extraData, request.getParameter("dose1"), "dose1");
        addHashtoArray(extraData, request.getParameter("dose2"), "dose2");
        addHashtoArray(extraData, request.getParameter("chronic"), "chronic");
        addHashtoArray(extraData, request.getParameter("pregnant"), "pregnant");
        addHashtoArray(extraData, request.getParameter("remote"), "remote");
        addHashtoArray(extraData, request.getParameter("healthcareworker"), "healthcareworker");
        addHashtoArray(extraData, request.getParameter("householdcontact"), "householdcontact");
        addHashtoArray(extraData, request.getParameter("firstresponderpolice"), "firstresponderpolice");
        addHashtoArray(extraData, request.getParameter("firstresponderfire"), "firstresponderfire");
        addHashtoArray(extraData, request.getParameter("swineworker"), "swineworker");
        addHashtoArray(extraData, request.getParameter("poultryworker"), "poultryworker");
        addHashtoArray(extraData, request.getParameter("firstnations"), "firstnations");
        addHashtoArray(extraData, request.getParameter("name"), "name");
        addHashtoArray(extraData, request.getParameter("expiryDate"), "expiryDate");
        addHashtoArray(extraData, request.getParameter("providerName"), "providerName");

        String brand = request.getParameter("cvcName");
        if ("-1".equals(brand)) brand = null;
        if (brand != null) {
            addHashtoArray(extraData, brand, "brandSnomedId");
        }


        // One rendered form saves once (issue #4410): a double click, double Enter or slow-response
        // re-click repeats the same token, and the repeat is answered from the first save's outcome.
        // Posts without a token (the Rh-injection forms) are handled as before. Claimed before the
        // record is validated: once an edit or delete has saved, its original record is gone and a
        // repeat must still read as the saved no-op it is, not as a request for a missing record.
        PreventionSubmissionGuard.Claim claim = null;
        boolean staleSubmission = false;
        String submissionToken = request.getParameter(PreventionSubmissionGuard.PARAMETER);
        if (submissionToken != null) {
            PreventionSubmissionGuard.Attempt attempt = PreventionSubmissionGuard.attempt(request.getSession(),
                    submissionToken, demographicNo, id, REPEAT_WAIT_MILLIS);
            switch (attempt.verdict()) {
                case PROCEED -> claim = attempt.claim();
                // The first submission of this form saved: end as that save would have, the DHIR
                // review of a repeated "Save & Submit" included, without writing again.
                case ALREADY_SAVED -> {
                    return attempt.savedId() == null ? SUCCESS
                            : dhirResult(submitToDhir, snomedId, demographicNo, given, attempt.savedId());
                }
                case IN_PROGRESS -> {
                    return refuseSubmission("oscarprevention.addpreventiondata.submitInProgress");
                }
                // Not this form's token. Malformed or foreign input still gets its 400 from
                // validation below; a request that is otherwise valid is refused as stale.
                default -> staleSubmission = true;
            }
        }

        //let's do some validation
        List<String> valid = validate(preventionType, demographicNo, id, deleting);
        if (valid != null && valid.size() > 0) {
            closeClaim(claim);
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        // Only inspect the stored row after validate() proves chart ownership, preventing cross-chart type oracles.
        boolean storedInjection = false;
        if (id != null) {
            storedInjection = isStoredInjection(id);
            Integer ownerDemographicId = storedPreventionDemographicId(id);
            if (ownerDemographicId != null && !String.valueOf(ownerDemographicId).equals(demographicNo)) {
                String ownerDemographicNo = PatientRecordAccess.canonicalizePositiveDemographicNo(String.valueOf(ownerDemographicId));
                if (ownerDemographicNo == null) {
                    closeClaim(claim);
                    response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                    return NONE;
                }
                try {
                    PatientRecordAccess.require(securityInfoManager, loggedInInfo, ownerDemographicNo, "_prevention", "w");
                    if (requestedInjection || storedInjection) {
                        PatientRecordAccess.require(securityInfoManager, loggedInInfo, ownerDemographicNo, "_form", "w");
                    }
                } catch (SecurityException denied) {
                    closeClaim(claim);
                    throw denied;
                }
            }
            if (storedInjection && !requestedInjection) {
                try {
                    PatientRecordAccess.require(securityInfoManager, loggedInInfo, demographicNo, "_form", "w");
                } catch (SecurityException denied) {
                    closeClaim(claim);
                    throw denied;
                }
                closeClaim(claim);
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
        }
        if (!deleting && id != null && refused == null && PreventionData.hasUnknownStatus(Integer.parseInt(id))) {
            closeClaim(claim);
            return refuseSubmission("form.engine.operation.preventionStatus");
        }
        boolean injection = requestedInjection || storedInjection;
        if (staleSubmission) {
            return refuseSubmission("oscarprevention.addpreventiondata.submitStale");
        }

        Integer preventionId;
        try {
            // Recheck the actual lot being persisted, including prefilled lots and catalogue
            // changes since the form opened. Never rely on the editable expiry field.
            if (!deleting && expiredCvcLot(brand, snomedId, lot, prevDate, id)) {
                closeClaim(claim);
                return refuseSubmission("prevention.cvc.lotExpired");
            }
            final String recordId = id;
            // Legacy forms without a status control default to given for new entries.
            final String refusedFlag = refused == null ? "0" : refused;
            final String neverWarnFlag = neverWarn;
            final PreventionSubmissionGuard.Claim reservation = claim;
            java.util.function.Supplier<Integer> save = () -> {
                if (recordId == null) {
                    return PreventionData.insertPreventionData(sessionUser, demographicNo, prevDate,
                            providerNo, providerName, preventionType, refusedFlag, nextDate, neverWarnFlag, extraData, snomedId, null);
                } else if (deleting) {
                    PreventionData.deletePreventionData(recordId, demographicNo);
                    return Integer.valueOf(recordId);
                }
                String storedDose = PreventionData.getPreventionKeyValues(recordId).get("dose");
                for (Map<String, String> extension : extraData) {
                    if (extension.containsKey("dose")) {
                        extension.put("dose", io.github.carlos_emr.carlos.prevention.PreventionDoseText
                                .preserveLineEndings(extension.get("dose"), storedDose));
                    }
                }
                addHashtoArray(extraData, recordId, "previousId");
                return PreventionData.updatetPreventionData(recordId, sessionUser, demographicNo, prevDate,
                        providerNo, providerName, preventionType, refusedFlag, nextDate, neverWarnFlag, extraData, snomedId);
            };
            if (reservation == null && !injection) {
                preventionId = save.get();
            } else {
                // One outer transaction (PreventionData's own templates join it), so the claim
                // learns whether the write committed or rolled back.
                preventionId = new TransactionTemplate(SpringUtils.getBean(PlatformTransactionManager.class))
                        .execute(status -> {
                            if (injection) lockPregnancy(loggedInInfo, demographicNo, recordId, deleting);
                            if (reservation != null) reservation.storageStarted();
                            return save.get();
                        });
            }
            if (preventionId == null || preventionId <= 0) {
                throw new IllegalStateException("Prevention was not persisted");
            }
        } catch (ConcurrentModificationException stale) {
            closeClaim(claim);
            LegacyFormRefusal.reject(request, response, stale);
            return NONE;
        } catch (SecurityException denied) {
            closeClaim(claim);
            throw denied;
        } catch (IllegalArgumentException invalidInput) {
            closeClaim(claim);
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            request.setAttribute("errors", List.of("Check the prevention date, next date, and patient record before saving."));
            return "form";
        } catch (RuntimeException saveFailure) {
            closeClaim(claim);
            MiscUtils.getLogger().error("Unable to save prevention", saveFailure);
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            request.setAttribute("errors", List.of("Unable to save the prevention. No changes were saved. Please try again."));
            return "form";
        }

        if (claim != null) {
            claim.saved(preventionId);
        }
        PreventionManager prvMgr = SpringUtils.getBean(PreventionManager.class);
        try {
            prvMgr.removePrevention(demographicNo);
        } finally {
            // Released only after the cached chart summary is cleared, so a waiting repeat that
            // closes the popup refreshes the opener with the new record in it.
            closeClaim(claim);
        }

        // One audit row per stored write, filed under the patient: which record was added, replaced
        // or deleted and by whom. Never the type, comment, lot or result (clinical content). A repeat
        // of a saved form returns above without writing, so it is not audited a second time.
        String auditAction = id == null ? LogConst.ADD : (deleting ? LogConst.DELETE : LogConst.UPDATE);
        // An edit stores a new row and retires the edited one: name the row it replaces.
        String auditData = id != null && !deleting ? "previousId=" + id : null;
        LogAction.addLog(LoggedInInfo.getLoggedInInfoFromSession(request), auditAction, LogConst.CON_PREVENTION,
                String.valueOf(preventionId), demographicNo, auditData);

        // Only a newly recorded completion can add a line to the originating flowsheet's
        // encounter. Validation failures, edits, deletions and already-saved repeats exit
        // without this receipt. Do not infer completion from a missing status.
        if (id == null && !injection && "given".equals(given)) {
            request.setAttribute("completedPrevention", Map.of(
                    "patient", demographicNo, "provider", sessionUser,
                    "type", PreventionTypeAliases.current(preventionType), "date", prevDate));
        }
        return dhirResult(submitToDhir, snomedId, demographicNo, given, preventionId);
    }


    /**
     * The result after prevention {@code preventionId} was saved: the DHIR review page for a
     * "Save &amp; Submit" of a given immunization the patient consented to share, else the page
     * that closes the popup.
     */
    private String dhirResult(boolean submitToDhir, String snomedId, String demographic_no, String given, Integer preventionId) {
        if (submitToDhir) {
            CVCImmunization imm = cvcImmunizationDao.findBySnomedConceptId(snomedId);
            Consent ispaConsent = consentDao.findByDemographicAndConsentType(Integer.parseInt(demographic_no), "dhir_ispa_consent");
            Consent nonIspaConsent = consentDao.findByDemographicAndConsentType(Integer.parseInt(demographic_no), "dhir_non_ispa_consent");
            boolean hasIspaConsent = ispaConsent != null && !ispaConsent.isOptout();
            boolean hasNonIspaConsent = nonIspaConsent != null && !nonIspaConsent.isOptout();

            boolean ispa = Boolean.valueOf(imm != null && imm.isIspa());

            if ((ispa && hasIspaConsent) || (!ispa && hasNonIspaConsent)) {

                if ("given".equals(given) || "given_ext".equals(given)) {

                    FhirBundleBuilder fbb = DHIR.getFhirBundleBuilder(LoggedInInfo.getLoggedInInfoFromSession(request), Integer.parseInt(demographic_no), preventionId);

                    Bundle bundle = fbb.getBundle();
                    request.setAttribute("bundle", bundle);

                    synchronized (request.getSession()) {
                        Map<String, Bundle> bundles = (Map<String, Bundle>) request.getSession().getAttribute("bundles");
                        if (bundles == null) {
                            bundles = new HashMap<String, Bundle>();
                        }
                        bundles.put(bundle.getId(), bundle);
                        // nosemgrep: tainted-session-from-http-request -- bundles map contains DAO-sourced FHIR Bundle objects, not raw user input
                        request.getSession().setAttribute("bundles", bundles);
                    }

                    request.setAttribute("preventionId", preventionId);
                    request.setAttribute("demographicNo", demographic_no);
                    return "review";
                }
            }
        }
        return SUCCESS;
    }

    /** Releases or settles a submission claim; a no-op for a post that carried no token. */
    private static void closeClaim(PreventionSubmissionGuard.Claim claim) {
        if (claim != null) {
            claim.close();
        }
    }

    private boolean expiredCvcLot(String brand, String generic, String lot, String date, String id) {
        String product = brand == null ? generic : brand;
        if (product == null || product.isBlank() || lot == null || lot.isBlank()) return false;
        CVCMedication medication = catalogue.getMedicationBySnomedConceptId(product);
        if (medication == null || medication.getLotNumberList() == null) return false;

        // Ignore time of day. A partial ISO date establishes expiry only if the entire
        // month/year falls after the expiry day.
        String day = date.substring(0, Math.min(10, date.length()));
        for (CVCMedicationLotNumber candidate : medication.getLotNumberList()) {
            if (!lot.strip().equals(candidate.getLotNumber()) || candidate.getExpiryDate() == null
                    || day.compareTo(candidate.expiryDay().toString()) <= 0) continue;
            if (id == null) return true;

            // A catalogue correction must not prevent amending an unrelated field.
            return !PreventionData.matchesRecordedLot(id, generic, brand, lot, day);
        }
        return false;
    }

    /**
     * Answers a repeated, stale or expired-lot submission with 409 and a fixed, localized plain-text message.
     * Nothing was written by this request.
     */
    // FindSecBugs XSS_SERVLET: only fixed resource-bundle messages, served as non-sniffable plain text.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "Only constant-key localized messages; UTF-8 text/plain and nosniff; no request values are written")
    private String refuseSubmission(String messageKey) {
        response.setStatus(HttpServletResponse.SC_CONFLICT);
        response.setContentType("text/plain;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        try {
            response.getWriter().print(java.util.ResourceBundle.getBundle("oscarResources", request.getLocale()).getString(messageKey));
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        return NONE;
    }

    /**
     * The type the RH form's injection editor ({@code form/addRhInjection}) and its panel's Delete
     * post (issue #4992). RH injections are recorded as preventions but are not a Preventions-page
     * item, so {@code PreventionItems.xml} does not list the type and the configured-type check
     * alone refused every RH injection save and delete.
     */
    static final String RH_INJECTION_TYPE = "RH";
    /** State of a workflow that has ended. */
    private static final String CLOSED = "C";

    private static boolean isStoredInjection(String id) {
        if (id == null) return false;
        try {
            return RH_INJECTION_TYPE.equals(PreventionData.storedPreventionType(Integer.parseInt(id)));
        } catch (NumberFormatException notARecord) {
            // Answered by validate(), like every other record that does not exist.
            return false;
        }
    }

    private static Integer storedPreventionDemographicId(String id) {
        if (id == null) return null;
        try {
            return PreventionData.storedPreventionDemographicId(Integer.parseInt(id));
        } catch (NumberFormatException notARecord) {
            return null;
        }
    }

    /**
     * An RH injection is added or changed only while the pregnancy that it belongs to is open. This holds with and without
     * an installed RH package, and the pregnancy stays locked until the injection is stored, so it cannot be closed meanwhile.
     * An injection that was recorded by mistake can be deleted at any time: a closed pregnancy cannot be opened again, and
     * no other page lists this type.
     *
     * @throws ConcurrentModificationException when the pregnancy is closed, unknown, of another chart, or not the
     *         one the stored injection belongs to
     */
    private void lockPregnancy(LoggedInInfo loggedInInfo, String demographicNo, String recordId, boolean deleting) {
        String posted = request.getParameter("workflowId");
        String workflowId = recordId == null ? posted : PreventionData.getPreventionKeyValues(recordId).get("workflowId");
        boolean moved = recordId != null && !deleting && !Objects.equals(posted, workflowId);
        WorkFlow pregnancy = moved || workflowId == null || !workflowId.matches("[1-9]\\d{0,8}") ? null
                : SpringUtils.getBean(WorkFlowDao.class).findForUpdate(Integer.parseInt(workflowId));
        if (deleting) return;
        if (pregnancy == null || !WorkFlowState.RHWORKFLOW.equals(pregnancy.getWorkflowType())
                || pregnancy.getCurrentState() == null || CLOSED.equals(pregnancy.getCurrentState())
                || !isInChart(loggedInInfo, pregnancy.getDemographicNo(), demographicNo)) {
            throw new ConcurrentModificationException();
        }
    }

    /** The patient of this chart, or one whose chart was merged into it. */
    private boolean isInChart(LoggedInInfo loggedInInfo, String patient, String demographicNo) {
        if (demographicNo.equals(patient)) {
            return true;
        }
        String canonicalPatient = PatientRecordAccess.canonicalizePositiveDemographicNo(patient);
        if (canonicalPatient == null) {
            return false;
        }
        boolean merged = demographicDao.getMergedDemographics(Integer.parseInt(demographicNo)).stream()
                .anyMatch(id -> String.valueOf(id).equals(canonicalPatient));
        if (!merged) {
            return false;
        }
        PatientRecordAccess.require(securityInfoManager, loggedInInfo, canonicalPatient, "_prevention", "w");
        PatientRecordAccess.require(securityInfoManager, loggedInInfo, canonicalPatient, "_form", "w");
        return true;
    }

    private List<String> validate(String preventionType, String demographicNo, String id, boolean deleting) {
        List<String> result = new ArrayList<String>();

        if (deleting) {
            if (id == null) result.add("Missing prevention record");
        } else {
            PreventionDisplayConfig pdc = PreventionDisplayConfig.getInstance();
            HashMap<String, String> prevention = pdc.getPrevention(preventionType);
            if (prevention == null && !RH_INJECTION_TYPE.equals(preventionType)) {
                result.add("Invalid Prevention Type");
            }
        }

        try {
            int demographicId = Integer.parseInt(demographicNo);
            if (demographicId <= 0 || !demographicDao.clientExists(demographicId)) {
                result.add("Patient not found");
            } else if (id != null) {
                PreventionData.requirePreventionInChart(Integer.parseInt(id), demographicId);
                if (RH_INJECTION_TYPE.equals(preventionType)) {
                    // The RH type is accepted without a Preventions-page item, so an RH edit or delete
                    // must name an RH record: it may not reach another type's record in the chart.
                    PreventionData.requirePreventionType(Integer.parseInt(id), RH_INJECTION_TYPE);
                }
            }
        } catch (IllegalArgumentException invalidRecord) {
            result.add("Invalid patient or prevention record");
        }

        return result;
    }

    private void addHashtoArray(ArrayList<Map<String, String>> list, String s, String key) {
        if (s != null && key != null) {
            Map<String, String> h = new HashMap<String, String>();
            h.put(key, s);
            list.add(h);
        }
    }
}
