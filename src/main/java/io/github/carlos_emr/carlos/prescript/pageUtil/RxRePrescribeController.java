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
 * Modifications made by CARLOS Contributors in 2026: preflight imported medication reconciliation.
 */

package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsMedicationCompatibilityException;
import io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter.ConflictingInstructionsException;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import java.util.concurrent.CopyOnWriteArrayList;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.PostMapping;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.data.UniqueMedicationList;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@PageController
public final class RxRePrescribeController extends PageSupport {
    private static final Logger logger = MiscUtils.getLogger();
    private final SecurityInfoManager securityInfoManager;
    private final CaseManagementManager caseManagementManager;

    public RxRePrescribeController(SecurityInfoManager securityInfoManager,
            CaseManagementManager caseManagementManager) {
        this.securityInfoManager = securityInfoManager;
        this.caseManagementManager = caseManagementManager;
    }

    @PostMapping("/carlosrx/rePrescribe2")
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
    @Outcome(name = "repcbLongTerm", view = "/WEB-INF/jsp/carlosrx/prescribe.jsp")
    @Outcome(name = "represcribe", view = "/WEB-INF/jsp/carlosrx/prescribe.jsp")
    public String rePrescribe2(HttpServletRequest request, HttpServletResponse response) throws IOException {
        return renderCards(request, response);
    }

    @PostMapping("/rx/rePrescribe2")
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
    @Outcome(name = "repcbLongTerm", view = "/WEB-INF/jsp/rx/prescribe.jsp")
    @Outcome(name = "represcribe", view = "/WEB-INF/jsp/rx/prescribe.jsp")
    public String rxRePrescribe2(HttpServletRequest request, HttpServletResponse response) throws IOException {
        return renderCards(request, response);
    }

    private String renderCards(HttpServletRequest request, HttpServletResponse response) throws IOException {
        return switch (request.getParameter("method")) {
            case "represcribe2" -> represcribe2(request, response);
            case "represcribeMultiple" -> represcribeMultiple(request, response);
            case "repcbAllLongTerm" -> repcbAllLongTerm(request, response);
            case "saveReRxDrugIdToStash" -> saveReRxDrugIdToStash(request, response);
            case null, default -> {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                yield NONE;
            }
        };
    }

    /** The ids of the patient's long-term drugs: every prescription with {@code showall}, else the current ones. */
    private static List<Integer> longTermDrugIds(CaseManagementManager caseManagementManager, LoggedInInfo loggedInInfo,
                                                 Integer demoNo, boolean showall) {
        List<Drug> prescriptDrugs = showall
                ? caseManagementManager.getPrescriptions(loggedInInfo, demoNo, true)
                : caseManagementManager.getCurrentPrescriptions(demoNo);
        List<Integer> listLongTermMed = new ArrayList<>();
        for (Drug prescriptDrug : prescriptDrugs) {
            // The display list includes linked charts. Their medications must be renewed there.
            if (demoNo.equals(prescriptDrug.getDemographicId())
                    && prescriptDrug.isLongTerm() && UniqueMedicationList.isActive(prescriptDrug)) {
                listLongTermMed.add(prescriptDrug.getId());
            }
        }
        return listLongTermMed;
    }

    @GetOrPostMapping("/carlosrx/prescribing")
    @RequiresPrivilege("_rx")
    @Outcome(view = "/WEB-INF/jsp/carlosrx/SearchDrug.jsp")
    public String prescribing(HttpServletRequest request, HttpServletResponse response) throws IOException {
        return viewPrescribing(request, response);
    }

    @GetOrPostMapping("/rx/prescribing")
    @RequiresPrivilege("_rx")
    @Outcome(view = "/WEB-INF/jsp/rx/SearchDrug3.jsp")
    public String rxPrescribing(HttpServletRequest request, HttpServletResponse response) throws IOException {
        return viewPrescribing(request, response);
    }

    /** Render the authorised patient's prescribing workspace without replacing its draft. */
    public String viewPrescribing(HttpServletRequest request, HttpServletResponse response) throws IOException {
        RxSessionBean bean = RxRequestedPatientAccess.resolveForRead(securityInfoManager, request, "_rx", "r");
        if (bean == null) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }
        return SUCCESS;
    }

    /** Validate the source before loading any saved drug or changing the patient's draft. */
    private Integer requestedDrugId(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String value = request.getParameter("drugId");
        if (value != null && value.matches("[0-9]{1,10}")) {
            try {
                int id = Integer.parseInt(value);
                if (id > 0) {
                    return id;
                }
            } catch (NumberFormatException e) {
                // Ten digits can still exceed the database's integer identifier range.
            }
        }
        response.sendError(HttpServletResponse.SC_BAD_REQUEST);
        return null;
    }

    /**
     * Changes the staged Rx state of the patient the request names ({@code demographicNo}); never the
     * most recently opened patient. Needs {@code _rx} write, and the same privilege for that patient plus record access
     * ({@link io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess#resolveForWrite}).
     *
     * Stages a copy of one saved drug ({@code drugId}) in the same request that records it for ReRx
     * archival.
     *
     * Each source drug must belong to the patient (a drug of another patient is skipped or refused), and each
     * staged source id is recorded once on the ReRx list so the save archives it when its
     * replacement is saved.
     *
     * @return {@code null} (AJAX) or after a redirect
     */
    public String saveReRxDrugIdToStash(HttpServletRequest request, HttpServletResponse response) throws IOException {
        MiscUtils.getLogger().debug("================in saveReRxDrugIdToStash  of RxRePrescribeController.java=================");
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        // Staging must name its window's patient; never stage on the no-patient fallback (#3875).
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (bean == null) {
            // An AJAX caller follows a redirect to a 200 error page and would treat it as staged:
            // answer 409 instead (#3908).
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }

        Integer drugId = requestedDrugId(request, response);
        if (drugId == null) {
            return NONE;
        }
        try {
            RxPrescriptionData rxData = new RxPrescriptionData();
            // get original drug
            RxPrescriptionData.Prescription oldRx = rxData.getPrescriptionIfPresent(drugId);
            if (oldRx == null) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
                return NONE;
            }
            if (!isOwnedByBeanPatient(oldRx, bean)) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                return NONE;
            }
            if (oldRx.isVoidedOrSuperseded()) return refuseVoidedOrder(response);
            // create copy of Prescription
            RxPrescriptionData.Prescription rx = rxData.newPrescription(bean.getProviderNo(), bean.getDemographicNo(), oldRx); // set writtendate, rxdate,enddate=null.
            Long rand = RxStashIds.nextUnique(bean, RxStashIds.DEFAULT_BOUND);
            rx.setRandomId(rand);

            request.setAttribute("BoxNoFillFirstLoad", "true");
            RxUtil.normalizeCarriedQuantity(rx, rx.getQuantity(), rx.getUnitName());
            // trim Special
            String spec = RxUtil.trimSpecial(rx);
            rx.setSpecial(spec);

            rx.setDiscontinuedLatest(RxUtil.checkDiscontinuedBefore(rx));
            stageReRxCopy(loggedInInfo, bean, rx, drugId, new ArrayList<>());

        } catch (CdsMedicationCompatibilityException | ConflictingInstructionsException | Drug.InvalidDoseRangeException review) {
            return refuseRenewalForReview(response, review);
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error staging prescription ({})", e.getClass().getSimpleName());
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return NONE;
        }
        MiscUtils.getLogger().debug("================end saveReRxDrugIdToStash of RxRePrescribeController.java=================");
        return null;
    }

    /**
     * Changes the staged Rx state of the patient the request names ({@code demographicNo}); never the
     * most recently opened patient. Needs {@code _rx} write, and the same privilege for that patient plus record access
     * ({@link io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess#resolveForWrite}).
     *
     * Stages a copy of one saved drug ({@code drugId}).
     *
     * Each source drug must belong to the patient (a drug of another patient is skipped or refused), and each
     * staged source id is recorded once on the ReRx list so the save archives it when its
     * replacement is saved.
     *
     * @return the staged-card result, or {@code null} after a redirect
     */
    public String represcribe2(HttpServletRequest request, HttpServletResponse response) throws IOException {
        MiscUtils.getLogger().debug("================in represcribe2 of RxRePrescribeController.java=================");
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        // Staging must name its window's patient; never stage on the no-patient fallback (#3875).
        RxSessionBean beanRX = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (beanRX == null) {
            // An AJAX caller follows a redirect to a 200 error page and would treat it as staged:
            // answer 409 instead (#3908).
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }

        StringBuilder auditStr = new StringBuilder();
        Integer drugId = requestedDrugId(request, response);
        if (drugId == null) {
            return NONE;
        }
        try {
            RxPrescriptionData rxData = new RxPrescriptionData();
            // get original drug
            RxPrescriptionData.Prescription oldRx = rxData.getPrescription(drugId);
            if (!isOwnedByBeanPatient(oldRx, beanRX)) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                return NONE;
            }
            if (oldRx.isVoidedOrSuperseded()) return refuseVoidedOrder(response);
            // create copy of Prescription
            RxPrescriptionData.Prescription rx = rxData.newPrescription(beanRX.getProviderNo(), beanRX.getDemographicNo(), oldRx); // set writtendate, rxdate,enddate=null.

            // The page names this card's key (rand = its UI ref id) before the reply renders it; keep
            // it only when it is well formed and unused in this stash, else draw a unique one (#3908).
            long rand = RxStashIds.acceptOrNext(beanRX, request.getParameter("rand"), 10_001);
            rx.setRandomId(rand);

            request.setAttribute("BoxNoFillFirstLoad", "true");
            RxUtil.normalizeCarriedQuantity(rx, rx.getQuantity(), rx.getUnitName());
            // trim Special
            String spec = RxUtil.trimSpecial(rx);
            rx.setSpecial(spec);

            List<RxPrescriptionData.Prescription> listReRx = new ArrayList<Prescription>();
            rx.setDiscontinuedLatest(RxUtil.checkDiscontinuedBefore(rx));
            stageReRxCopy(loggedInInfo, beanRX, rx, drugId, listReRx);

            auditStr.append(rx.getAuditString() + "\n");

            // RxUtil.printStashContent(beanRX);
            RxStagedCards.setRenderedCards(request, beanRX, listReRx);
        } catch (CdsMedicationCompatibilityException | ConflictingInstructionsException | Drug.InvalidDoseRangeException review) {
            return refuseRenewalForReview(response, review);
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error staging prescription ({})", e.getClass().getSimpleName());
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return NONE;
        }

        return "represcribe";
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    /**
     * Changes the staged Rx state of the patient the request names ({@code demographicNo}); never the
     * most recently opened patient. Needs {@code _rx} write, and the same privilege for that patient plus record access
     * ({@link io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess#resolveForWrite}).
     *
     * Stages copies of all of the patient's long-term medications.
     *
     * Each source drug must belong to the patient (a drug of another patient is skipped or refused), and each
     * staged source id is recorded once on the ReRx list so the save archives it when its
     * replacement is saved.
     *
     * @return the staged-card result, or {@code null} after a redirect
     */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String repcbAllLongTerm(HttpServletRequest request, HttpServletResponse response) throws IOException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        // Staging must name its window's patient; never stage on the no-patient fallback (#3875).
        RxSessionBean beanRX = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (beanRX == null) {
            // An AJAX caller follows a redirect to a 200 error page and would treat it as staged:
            // answer 409 instead (#3908).
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }
        StringBuilder auditStr = new StringBuilder();
        // String idList = request.getParameter("drugIdList");

        Integer demoNo = Integer.parseInt(request.getParameter("demoNo"));
        // Only stage the long-term drugs of the patient this Rx window belongs to (#3875; also the
        // follow-up noted on PR #3369): demoNo is request input.
        if (demoNo.intValue() != beanRX.getDemographicNo()) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return NONE;
        }
        // showall is a flag value, not a security decision (IMPROPER_UNICODE is suppressed above).
        boolean showall = "true".equalsIgnoreCase(request.getParameter("showall"));
        List<Integer> listLongTermMed = longTermDrugIds(caseManagementManager, loggedInInfo, demoNo, showall);


        RxPrescriptionData rxData = new RxPrescriptionData();
        List<Prescription> reviewedLongTermSources = new ArrayList<>();
        try {
            var selection = rxData.getRenewalSelection(beanRX.getDemographicNo(), listLongTermMed);
            for (Integer sourceId : listLongTermMed) {
                Prescription source = selection.get(sourceId);
                if (!isOwnedByBeanPatient(source, beanRX)) {
                    response.sendError(HttpServletResponse.SC_FORBIDDEN);
                    return NONE;
                }
                if (source.isVoidedOrSuperseded()) return refuseVoidedOrder(response);
                source.requireSafeImportedRenewal();
                // Recheck the loaded source in case its status changed after the initial listing.
                if (source.isLongTerm() && source.isCurrent()) reviewedLongTermSources.add(source);
            }
        } catch (CdsMedicationCompatibilityException | ConflictingInstructionsException | Drug.InvalidDoseRangeException review) {
            return refuseRenewalForReview(response, review);
        }
        List<RxPrescriptionData.Prescription> listLongTerm = new ArrayList<Prescription>();
        for (Prescription oldRx : reviewedLongTermSources) {
            Long rand = RxStashIds.nextUnique(beanRX, RxStashIds.DEFAULT_BOUND);
            int drugId = oldRx.getDrugId();

            // create copy of Prescription
            RxPrescriptionData.Prescription rx = rxData.newPrescription(beanRX.getProviderNo(), beanRX.getDemographicNo(), oldRx);

            request.setAttribute("BoxNoFillFirstLoad", "true");

            // give prescript a random id.
            rx.setRandomId(rand);
            RxUtil.normalizeCarriedQuantity(rx, rx.getQuantity(), rx.getUnitName());
            String spec = RxUtil.trimSpecial(rx);
            rx.setSpecial(spec);

            stageReRxCopy(loggedInInfo, beanRX, rx, drugId, listLongTerm);
            auditStr.append(rx.getAuditString() + "\n");

        }
        // RxUtil.printStashContent(beanRX);
        RxStagedCards.setRenderedCards(request, beanRX, listLongTerm);

        return "repcbLongTerm";
    }

    /**
     * Changes the staged Rx state of the patient the request names ({@code demographicNo}); never the
     * most recently opened patient. Needs {@code _rx} write, and the same privilege for that patient plus record access
     * ({@link io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess#resolveForWrite}).
     *
     * Stages copies of the drugs in {@code drugIds} (or, without it, of the ReRx list). Staged sources are
     * added to the ReRx list, never replacing it, so a source staged by an earlier batch is still archived.
     *
     * Each source drug must belong to the patient (a drug of another patient is skipped or refused), and each
     * staged source id is recorded once on the ReRx list so the save archives it when its
     * replacement is saved.
     *
     * @return {@code represcribe}, or {@code null} after a redirect
     */
    public String represcribeMultiple(HttpServletRequest request, HttpServletResponse response) throws IOException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        // Staging must name its window's patient; never stage on the no-patient fallback (#3875).
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (bean == null) {
            // An AJAX caller follows a redirect to a 200 error page and would treat it as staged:
            // answer 409 instead (#3908).
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }
        // Accept drug IDs passed directly in request to avoid race condition with
        // the async session-update call from the checkbox handler.
        // When present, treat them as the source of truth for this request rather
        // than merging into the session-backed list (which a late async call could repopulate).
        String drugIdsParam = request.getParameter("drugIds");
        List<String> reRxDrugList;
        if (drugIdsParam != null && !drugIdsParam.isBlank()) {
            reRxDrugList = new ArrayList<>();
            int malformedIds = 0;
            for (String id : drugIdsParam.split(",")) {
                String trimmed = id.trim();
                if (trimmed.isEmpty()) {
                    continue;
                }
                try {
                    int parsedId = Integer.parseInt(trimmed);
                    if (parsedId > 0) {
                        String normalizedId = Integer.toString(parsedId);
                        if (!reRxDrugList.contains(normalizedId)) {
                            reRxDrugList.add(normalizedId);
                        }
                    }
                } catch (NumberFormatException _) {
                    malformedIds++;
                }
            }
            if (malformedIds > 0) {
                logger.warn("represcribeMultiple: skipped {} malformed drug id(s)", malformedIds);
            }
        } else {
            reRxDrugList = new ArrayList<>(bean.getReRxDrugIdList());
        }
        // Resolve the complete batch before changing the stash. Missing rows may be skipped,
        // but a failed lookup must not silently produce a successful, incomplete prescription.
        RxPrescriptionData rxData = new RxPrescriptionData();
        List<Prescription> sources = new ArrayList<>();
        try {
            var requestedIds = reRxDrugList.stream().map(Integer::valueOf).toList();
            var selection = rxData.getRenewalSelection(bean.getDemographicNo(), requestedIds);
            for (int drugId : requestedIds) {
                Prescription source = selection.get(drugId);
                if (isOwnedByBeanPatient(source, bean)) {
                    if (source.isVoidedOrSuperseded()) return refuseVoidedOrder(response);
                    source.requireSafeImportedRenewal();
                    sources.add(source);
                } else {
                    logger.warn("Skipped re-prescribe of a missing drug or one not owned by the Rx window's patient");
                }
            }
        } catch (CdsMedicationCompatibilityException | ConflictingInstructionsException | Drug.InvalidDoseRangeException review) {
            return refuseRenewalForReview(response, review);
        } catch (RuntimeException e) {
            logger.error("Unable to load the re-prescribe selection ({})", e.getClass().getSimpleName());
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return NONE;
        }
        CopyOnWriteArrayList<RxPrescriptionData.Prescription> listReRxDrug = new CopyOnWriteArrayList<Prescription>();
        // Source ids staged below. Each must be on the bean's ReRx list until the save, which
        // archives a re-prescribed source only when its id is in that list (archiveReRxDrugs).
        int staged = 0;
        for (Prescription oldRx : sources) {
            Long rand = RxStashIds.nextUnique(bean, RxStashIds.DEFAULT_BOUND);
            RxPrescriptionData.Prescription rx = rxData.newPrescription(bean.getProviderNo(), bean.getDemographicNo(), oldRx);
            rx.setRandomId(rand);
            RxUtil.normalizeCarriedQuantity(rx, rx.getQuantity(), rx.getUnitName());
            String spec = RxUtil.trimSpecial(rx);
            rx.setSpecial(spec);
            stageReRxCopy(loggedInInfo, bean, rx, oldRx.getDrugId(), listReRxDrug);
            staged++;
        }
        // Counts only: drug ids and prescriptions correlate to the patient's chart.
        logger.debug("represcribeMultiple: {} requested, {} staged", reRxDrugList.size(), staged);
        RxStagedCards.setRenderedCards(request, bean, listReRxDrug);
        return "represcribe";
    }

    public void p(String s) {
        MiscUtils.getLogger().debug(s);
    }

    public void p(String s, String s1) {
        MiscUtils.getLogger().debug(s + "=" + s1);
    }


    /** Publishes the completed replacement and its archival source together to concurrent saves. */
    // This is the same application-owned monitor as the bean's synchronized stash accessors.
    @SuppressWarnings("java:S2445")
    static void stageReRxCopy(LoggedInInfo loggedInInfo, RxSessionBean bean,
                             RxPrescriptionData.Prescription rx, int sourceDrugId,
                             List<RxPrescriptionData.Prescription> renderedCards) {
        synchronized (bean) {
            // addStashItem preloads interactions after inserting. Keep the source recorded even
            // if that preload fails; archival still requires a successfully saved replacement.
            recordReRxSource(bean, sourceDrugId);
            int stagedBefore = bean.getStashSize();
            bean.setStashIndex(bean.addStashItem(loggedInInfo, rx));
            // A card is drawn exactly when the stash gained this copy. addStashItem decides what
            // counts as the same card (two saved drugs of one brand are two cards); asking a second,
            // different rule drew no card for the second drug while its copy was still staged, and
            // Save then refused the window's cards as stale (#6915).
            if (renderedCards != null && bean.getStashSize() > stagedBefore) {
                renderedCards.add(rx);
            }
        }
    }

    /**
     * Records an ownership-checked source drug on the bean's ReRx list, once. The save
     * archives a re-prescribed source only when its id is listed and its replacement was saved, so
     * every staging path records its source here; a repeated id is not added twice, and ids staged
     * by earlier requests are kept (#3908).
     *
     * @param bean         the Rx window's bean, whose patient owns the source drug
     * @param sourceDrugId the saved drug being re-prescribed
     */
    static void recordReRxSource(RxSessionBean bean, int sourceDrugId) {
        String id = String.valueOf(sourceDrugId);
        if (!bean.getReRxDrugIdList().contains(id)) {
            bean.addReRxDrugIdList(id);
        }
    }

    /** Keep corrected orders in the history, without copying them into a new prescription. */
    private String refuseVoidedOrder(HttpServletResponse response) throws IOException {
        response.setHeader("X-Carlos-Rx-Review", "voided-order");
        response.sendError(HttpServletResponse.SC_CONFLICT, "A voided or superseded order cannot be renewed.");
        return NONE;
    }

    /**
     * Preserves the reason a renewal needs clinical review for the prescribing page.
     *
     * @param review the source validation failure
     * @return the action result after sending the refusal
     * @throws IOException when the response cannot be sent
     */
    private String refuseRenewalForReview(HttpServletResponse response, RuntimeException review) throws IOException {
        if (review instanceof ConflictingInstructionsException) {
            response.setHeader("X-Carlos-Rx-Review", "dispensing");
        } else if (review instanceof Drug.InvalidDoseRangeException) {
            response.setHeader("X-Carlos-Rx-Review", "dose-range");
        }
        if (review instanceof CdsMedicationCompatibilityException) {
            response.setHeader("X-Carlos-Rx-Review", "cds-reconciliation");
        }
        response.sendError(HttpServletResponse.SC_CONFLICT, review.getMessage());
        return NONE;
    }

    /**
     * Whether a saved drug belongs to the Rx window's patient. The drug ids the staging calls take
     * are request input: without this a drug id from another chart was copied, with its dosing and
     * instructions, into this patient's stash and could be saved for them (#3875).
     *
     * @param source the saved drug being copied, or {@code null} when it was not found
     * @param bean   the Rx window's bean
     * @return {@code true} only when both are present and belong to the same patient
     */
    static boolean isOwnedByBeanPatient(RxPrescriptionData.Prescription source, RxSessionBean bean) {
        return source != null && bean != null && bean.getDemographicNo() > 0
                && source.getDemographicNo() == bean.getDemographicNo();
    }
}
