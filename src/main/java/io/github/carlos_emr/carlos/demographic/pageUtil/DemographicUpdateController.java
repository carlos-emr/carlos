/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.phone.PhoneFormErrors;
import io.github.carlos_emr.carlos.phone.PhoneFormResult;
import io.github.carlos_emr.carlos.phone.PhoneFormValidator;
import io.github.carlos_emr.carlos.phone.PhoneRoute;
import io.github.carlos_emr.SxmlMisc;
import io.github.carlos_emr.carlos.commn.OtherIdManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.WaitingListDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.commn.model.DemographicExtArchive;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.WaitingList;
import io.github.carlos_emr.carlos.demographic.DemographicCustomFieldSelect;
import io.github.carlos_emr.carlos.demographic.FamilyDoctorColumn;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.demographic.data.DemographicNameAgeString;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.PatientConsentManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.provider.model.PreventionManager;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.waitinglist.WaitingListAvailabilityService;
import io.github.carlos_emr.carlos.waitinglist.util.WLWaitingListUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Logger;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Struts2 action that processes a demographic record update (save). Replaces the
 * business-logic scriptlets previously embedded in
 * {@code demographicupdatearecord.jsp}.
 *
 * <p>Only POST requests are accepted. Returns {@code "duplicate"} when a HIN
 * duplicate is detected (for a different patient), {@code "methodNotAllowed"}
 * for non-POST requests, and {@code "success"} on normal completion. On the
 * success path the action may also issue a redirect to
 * {@code DemographicEdit} when no waiting-list interaction is required.</p>
 *
 * @since 2026-04-04
 */
@PageController
public class DemographicUpdateController extends PageSupport {

    // Omitted controls belong to another clinic configuration. Only an explicit blank clears a value.
    private static final Set<String> OPTIONAL_IDENTITY_FIELDS = Set.of(
            "aboriginal", "ethnicity", "statusNum", "fNationCom", "labelfNationCom",
            "fNationFamilyNumber", "fNationFamilyPosition");

    /**
     * Selects the form shows only when a property turns them on ({@code showPrimaryCarePhysicianCheck},
     * {@code showEmploymentStatus}). A shown select always posts a choice, N/A included, so a missing
     * one means the form did not show it, and the stored answer is kept rather than cleared (#6919).
     */
    private static final Set<String> CONFIGURED_SELECT_FIELDS = Set.of("HasPrimaryCarePhysician", "EmploymentStatus");

    /**
     * Values a patient can have without a control on the form: the public health unit when
     * {@code phu.hide} is on, and three that only an import or older data fills. A missing one is
     * kept as stored. A shown unit list always posts a choice, the blank one included.
     */
    private static final Set<String> UNSHOWN_FIELDS = Set.of("PHU", "area", "given_consent", "primaryEMR");

    /**
     * Controls of the two form sections a clinic can switch off: clinic status
     * ({@code DEMOGRAPHIC_PATIENT_CLINIC_STATUS}) and rostering ({@code DEMOGRAPHIC_PATIENT_ROSTERING}).
     * A shown section posts all of them, blank ones too, so a missing one was not there to be edited.
     */
    private static final Set<String> SWITCHABLE_SECTION_FIELDS = Set.of(
            "provider_no", "nurse", "midwife", "resident", "r_doctor", "r_doctor_ohip",
            "roster_status", "roster_enrolled_to", "roster_date_year", "roster_date_month", "roster_date_day",
            "roster_termination_date_year", "roster_termination_date_month", "roster_termination_date_day",
            "roster_termination_reason");

    private static final Logger logger = MiscUtils.getLogger();
    /** The form's waiting-list note field. */
    private static final String DEMO_NUMBER_ATTRIBUTE = "demographicNo";
    private static final String WAITING_LIST_NOTE = "waiting_list_note";

    /** The form's date of request for the waiting list. */
    private static final String WAITING_LIST_DATE = "waiting_list_referral_date";

    private static final DateTimeFormatter STRICT_THREE_BOX_DATE =
            DateTimeFormatter.ofPattern("uuuu-M-d", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);

    private final SecurityInfoManager securityInfoManager;
    private final WaitingListAvailabilityService waitingListAvailabilityService;
    private final DemographicDao demographicDao;
    private final DemographicArchiveDao demographicArchiveDao;
    private final DemographicCustDao demographicCustDao;
    private final DemographicExtDao demographicExtDao;
    private final DemographicExtArchiveDao demographicExtArchiveDao;
    private final WaitingListDao waitingListDao;
    private final OscarAppointmentDao appointmentDao;
    private final DemographicMergeResolver demographicMergeResolver;
    private final PlatformTransactionManager platformTransactionManager;
    private final PreventionManager preventionManager;
    private final PatientConsentManager patientConsentManager;

    public DemographicUpdateController(SecurityInfoManager securityInfoManager,
            WaitingListAvailabilityService waitingListAvailabilityService, DemographicDao demographicDao,
            DemographicArchiveDao demographicArchiveDao, DemographicCustDao demographicCustDao,
            DemographicExtDao demographicExtDao, DemographicExtArchiveDao demographicExtArchiveDao,
            WaitingListDao waitingListDao, OscarAppointmentDao appointmentDao,
            DemographicMergeResolver demographicMergeResolver, PlatformTransactionManager platformTransactionManager,
            PreventionManager preventionManager, PatientConsentManager patientConsentManager) {
        this.securityInfoManager = securityInfoManager;
        this.waitingListAvailabilityService = waitingListAvailabilityService;
        this.demographicDao = demographicDao;
        this.demographicArchiveDao = demographicArchiveDao;
        this.demographicCustDao = demographicCustDao;
        this.demographicExtDao = demographicExtDao;
        this.demographicExtArchiveDao = demographicExtArchiveDao;
        this.waitingListDao = waitingListDao;
        this.appointmentDao = appointmentDao;
        this.demographicMergeResolver = demographicMergeResolver;
        this.platformTransactionManager = platformTransactionManager;
        this.preventionManager = preventionManager;
        this.patientConsentManager = patientConsentManager;
    }

    /**
     * Validates session and privileges, then applies all update logic extracted
     * from the former {@code demographicupdatearecord.jsp} scriptlets.
     *
     * @return {@code "success"}, {@code "duplicate"}, {@code "validationError"}, or {@code "methodNotAllowed"},
     *         {@code NONE} after an HTTP 409 for a waiting list that is no longer
     *         selectable, or {@code null} when a redirect has been issued
     * @throws SecurityException if the session is missing or the provider lacks
     *         {@code _demographic} write privilege
     */
    @RequestMapping(path = "/demographic/DemographicUpdate", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "phoneError", forward = "/demographic/DemographicEdit")
    @Outcome(view = "/WEB-INF/jsp/demographic/demographicupdatearecord.jsp")
    @Outcome(name = "duplicate", view = "/WEB-INF/jsp/demographic/demographicupdatearecord.jsp")
    @Outcome(name = "validationError", view = "/WEB-INF/jsp/demographic/demographicupdatearecord.jsp")
    @Outcome(name = "conflict", view = "/WEB-INF/jsp/demographic/demographicUpdateConflict.jsp")
    @Outcome(name = "methodNotAllowed", status = 405)
    @Outcome(name = "error", view = "/WEB-INF/jsp/error/errorpage.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response, PageMessages messages) throws IOException {
        try {
            return updateRecord(request, response, messages);
        } catch (DemographicConsentInput.InvalidChoiceException _) {
            request.setAttribute("invalidConsent", Boolean.TRUE);
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return "validationError";
        }
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @SuppressFBWarnings(value = {"IMPROPER_UNICODE", "UNVALIDATED_REDIRECT"}, justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    private String updateRecord(HttpServletRequest request, HttpServletResponse response, PageMessages messages) throws IOException {
        if (!"POST".equals(request.getMethod())) {
            return "methodNotAllowed";
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            logger.warn("DemographicUpdateController: missing session");
            throw new SecurityException("missing required session");
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "w", null)) {
            logger.warn("DemographicUpdateController: provider {} lacks _demographic write privilege",
                    loggedInInfo.getLoggedInProviderNo());
            throw new SecurityException("missing required sec object (_demographic)");
        }

        // A list choice must still be one the Master Record would offer now: the list may
        // have been archived or moved, or the provider's group changed, since the form was
        // drawn. Refuse before ANY write, so a combined save never half-applies (the note
        // and date are edited together with the list, so dropping just the waiting-list
        // part would report edits as saved that were not). "0" is the form's "no list".
        String submittedListId = org.apache.commons.lang3.StringUtils.trimToNull(request.getParameter("list_id"));
        boolean waitingListChosen = submittedListId != null && !"0".equals(submittedListId);
        int waitingListId = 0;
        if (waitingListChosen) {
            waitingListId = parseListId(submittedListId);
            ProviderPreference providerPreference = (ProviderPreference) request.getSession()
                    .getAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE);
            if (!waitingListAvailabilityService
                    .isSelectable(providerPreference, waitingListId)) {
                logger.warn("DemographicUpdateController: refused a waiting list that is not currently selectable");
                response.sendError(HttpServletResponse.SC_CONFLICT,
                        "The selected waiting list is no longer available. Reload the patient record and choose a current list.");
                return NONE;
            }
        }


        String proNo = (String) request.getSession().getAttribute("user");
        String demoNo = request.getParameter("demographic_no");
        if (demoNo == null || demoNo.trim().isEmpty()) {
            messages.addErrorText("Missing patient record identifier");
            return ERROR;
        }
        int demographicNo;
        try {
            demographicNo = Integer.parseInt(demoNo);
        } catch (NumberFormatException e) {
            logger.warn("DemographicUpdateController: invalid patient record identifier");
            messages.addErrorText("Invalid patient record identifier");
            return ERROR;
        }

        // The record-level check the Master Record itself enforces (DemographicEditController): a user
        // kept from this patient may neither change the record nor read it back from the conflict page.
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "w", String.valueOf(demographicNo))
                || !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNo)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }

        Demographic demographic = demographicDao.getDemographic(demoNo);
        if (demographic == null) {
            logger.warn("DemographicUpdateController: patient record not found");
            messages.addErrorText("Patient record not found");
            return ERROR;
        }

        List<String> dateValidationErrors = new ArrayList<>();
        applyForm(request, demographic, proNo, dateValidationErrors);

        List<String> fieldLengthValidationErrors = new ArrayList<>(demographic.validateFieldLengths());
        fieldLengthValidationErrors.addAll(dateValidationErrors);
        // The custom fields (alert, nurse, resident, midwife) and the waiting-list note are written
        // after the patient row, so they are checked here too, before anything is saved (#5869).
        fieldLengthValidationErrors.addAll(postedCust(request, demographicNo, null).validateFieldLengths());
        if (waitingListChosen) {
            fieldLengthValidationErrors.addAll(
                    WaitingList.validateNoteLength(request.getParameter(WAITING_LIST_NOTE)));
        }
        if (!fieldLengthValidationErrors.isEmpty()) {
            return refuseTooLong(request, response, fieldLengthValidationErrors);
        }
        // The list entry is written after the patient row; its date is checked before either.
        if (waitingListChosen && WLWaitingListUtil.isInvalidOnListSince(request.getParameter(WAITING_LIST_DATE))) {
            logger.warn("DemographicUpdateController: refused an unreadable waiting-list date");
            request.setAttribute("invalidWaitingListDate", Boolean.TRUE);
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return "validationError";
        }

        // The extension rows this form writes. Their ids are resolved from the patient's existing
        // rows when they are saved, not taken from the form (see the write phase below).
        CarlosProperties properties = CarlosProperties.getInstance();
        Set<String> configuredSelects = DemographicCustomFieldSelect.configuredKeys(
                properties.getProperty("demographicExt"), properties.getProperty("demographicExtForm"));
        List<DemographicExt> extensions = new ArrayList<>();
        // Keys left as stored because their control was not on the form; their stored rows are
        // archived with this save, as the other kept selects' are, so the history shows them unchanged.
        Set<String> keptExtensionKeys = new HashSet<>();
        for (String key : DemographicEditVersion.editedExtensionKeys()) {
            if (DemographicPhoneForm.EXTRA_KEYS.contains(key)) {
                continue;
            }
            String value = request.getParameter(key);
            if (value == null && OPTIONAL_IDENTITY_FIELDS.contains(key)) {
                continue;
            }
            if (value == null && (CONFIGURED_SELECT_FIELDS.contains(key) || UNSHOWN_FIELDS.contains(key)
                    || isLocked(key))) {
                keptExtensionKeys.add(key);
                continue;
            }
            // Browsers omit a select whose current choice is disabled. An empty submitted value
            // still means the clinician deliberately cleared the field.
            if (value == null && Set.of("usSigned", "privacyConsent", "informedConsent").contains(key)
                    && request.getParameter("usSignedOrig") == null) {
                continue; // This form did not display the consent section.
            }
            if (value != null || !configuredSelects.contains(key)) {
                extensions.add(new DemographicExt(proNo, demographicNo, key, value));
            }
        }

        // --- HIN duplicate check must run before any persistence to prevent partial updates ---
        boolean hinDupCheckException = false;
        String hcType = request.getParameter("hc_type");
        String ver = request.getParameter("ver");
        if (hcType != null && ver != null && hcType.equals("BC") && ver.equals("66")) {
            hinDupCheckException = true;
        }

        String paramNameHin = org.apache.commons.lang3.StringUtils.trimToNull(request.getParameter("hin"));
        if (paramNameHin != null && paramNameHin.length() > 5 && !hinDupCheckException) {
            // The whole number is compared, as registration does. A holder without a version code counts
            // like any other: some cards have none. Only BC version 66 marks a number that a newborn shares.
            for (Demographic hinDemo : demographicDao.searchByHealthCard(paramNameHin)) {
                if (!hinDemo.getDemographicNo().equals(demographicNo) && !"66".equals(hinDemo.getVer())
                        && !demographicMergeResolver.isMergedAway(hinDemo)) {
                    request.setAttribute("hinDuplicateDemo", hinDemo);
                    return "duplicate";
                }
            }
        }

        // --- Write under a row lock (issue #4225) ---
        // The patient row is locked before anything is written and every write below commits
        // together, so two saves of one patient cannot interleave. A form that carries the
        // version it was rendered from is refused when that is no longer the record's version:
        // writing it would put back every field another user changed since it was opened (a
        // cleared phone number), so the newer record is kept and the user's entries are shown on
        // the conflict page instead.
        final int patientNo = demographicNo;
        final String postedVersion = request.getParameter(DemographicEditVersion.PARAMETER);
        UpdateOutcome outcome = new TransactionTemplate(platformTransactionManager)
                .execute(status -> {
                    Demographic current = demographicDao.findForUpdate(patientNo);
                    if (current == null) {
                        status.setRollbackOnly();
                        return UpdateOutcome.whenMissing();
                    }
                    List<DemographicExt> storedRows = demographicExtDao.getDemographicExtByDemographicNo(patientNo);
                    Map<String, DemographicExt> contactRows = new LinkedHashMap<>();
                    for (DemographicExt row : storedRows) {
                        if (DemographicPhoneForm.EXTRA_KEYS.contains(row.getKey())) {
                            // The page's getAllValuesForDemo chooses the last row in creation order.
                            contactRows.put(row.getKey(), row);
                        }
                    }
                    PhoneFormResult phones = PhoneFormValidator.check(DemographicPhoneForm.values(request,
                            current.phoneAsNumber().stored(), current.phone2AsNumber().stored(), contactRows), PhoneRoute.FORM,
                            DemographicPhoneForm.notesLabel(request));
                    if (DemographicEditVersion.isPresent(postedVersion)) {
                        Map<String, String> currentExtensions = demographicExtDao.getAllValuesForDemo(patientNo);
                        DemographicCust currentCust = demographicCustDao.find(patientNo);
                        String currentVersion = DemographicEditVersion.of(current, currentExtensions, currentCust);
                        if (!currentVersion.equals(postedVersion)) {
                            status.setRollbackOnly();
                            // The conflict page shows the submitted draft. Never bind these values onto the locked row.
                            if (request.getParameter("phone") != null) {
                                demographic.setPhone(request.getParameter("phone"));
                            }
                            if (request.getParameter("phone2") != null) {
                                demographic.setPhone2(request.getParameter("phone2"));
                            }
                            Map<String, String> posted = postedExtensionValues(extensions);
                            for (String key : DemographicPhoneForm.EXTRA_KEYS) {
                                if (!DemographicPhoneForm.PREFERENCE.equals(key) && request.getParameter(key) != null) {
                                    posted.put(key, request.getParameter(key));
                                }
                            }
                            String preferred = DemographicPhoneForm.submittedPreference(request, phones,
                                    currentExtensions.get(DemographicPhoneForm.PREFERENCE));
                            if (preferred != null) posted.put(DemographicPhoneForm.PREFERENCE, preferred);
                            return UpdateOutcome.whenStale(currentVersion, DemographicEditVersion.differences(
                                    demographic, posted, postedCust(request, patientNo, currentCust),
                                    current, currentExtensions, currentCust));
                        }
                    }

                    // The form is applied to the locked row, not to the copy read before the lock, so a
                    // column the form does not write keeps the value the row holds now.
                    phones = DemographicPhoneForm.checkExtensionKeys(patientNo, contactRows, phones, demographicExtDao);
                    if (phones.refused()) {
                        status.setRollbackOnly();
                        return UpdateOutcome.whenRefused(phones);
                    }
                    applyForm(request, current, proNo);
                    DemographicPhoneForm.applyNumbers(current, phones.toStore());
                    // The length check above ran on the copy read before the lock. A part the form
                    // keeps from the locked row (a referral doctor control it left out) can have changed
                    // since when the form carries no version, and the column it is composed into
                    // can then overflow, so the row is checked again as it will be written, before
                    // anything is written.
                    List<String> lockedRowLengthErrors = current.validateFieldLengths();
                    if (!lockedRowLengthErrors.isEmpty()) {
                        status.setRollbackOnly();
                        return UpdateOutcome.whenTooLong(lockedRowLengthErrors);
                    }
                    writeConsents(request, loggedInInfo, current);
                    DemographicPhoneForm.saveExtrasAndOriginals(request, current, proNo, contactRows, phones, demographicExtDao);

                    // Each extension row is matched to the patient's existing row by key, never by an
                    // id the form posted: a form rendered before the rows existed posts no ids and
                    // used to insert them a second time (uk_demo_ext), and a posted id could name
                    // another patient's row.
                    Map<String, Integer> rowIds = new HashMap<>();
                    List<DemographicExt> archivedExtensions = new ArrayList<>(extensions);
                    archivedExtensions.addAll(contactRows.values());
                    for (DemographicExt row : storedRows) {
                        if (DemographicPhoneForm.EXTRA_KEYS.contains(row.getKey())) {
                            continue;
                        }
                        rowIds.putIfAbsent(row.getKey(), row.getId());
                        if ((configuredSelects.contains(row.getKey()) && request.getParameter(row.getKey()) == null)
                                || keptExtensionKeys.contains(row.getKey())) {
                            archivedExtensions.add(row);
                        }
                    }
                    for (DemographicExt extension : extensions) {
                        extension.setId(rowIds.get(extension.getKey()));
                        demographicExtDao.saveEntity(extension);
                        rowIds.putIfAbsent(extension.getKey(), extension.getId());
                    }

                    OtherIdManager.saveIdDemographic(patientNo, "meditech_id", request.getParameter("meditech_id"));

                    Long archiveId = demographicArchiveDao.archiveRecord(current);
                    for (DemographicExt extension : archivedExtensions) {
                        DemographicExtArchive archive = new DemographicExtArchive(extension);
                        archive.setArchiveId(archiveId);
                        demographicExtArchiveDao.saveEntity(archive);
                    }

                    demographicDao.save(current);

                    DemographicCust demographicCust = demographicCustDao.find(patientNo);
                    if (demographicCust != null) {
                        applyPostedCust(request, demographicCust);
                        demographicCustDao.merge(demographicCust);
                    } else {
                        demographicCustDao.persist(postedCust(request, patientNo, null));
                    }
                    return UpdateOutcome.whenSaved();
                });

        if (outcome == null || outcome.missing()) {
            logger.warn("DemographicUpdateController: the patient record was removed before the update could be saved");
            messages.addErrorText("Patient record not found");
            return ERROR;
        }
        if (outcome.phones() != null) {
            return PhoneFormErrors.refuse(request, response, outcome.phones(), DemographicPhoneForm.LABELS);
        }
        if (!outcome.fieldLengthErrors().isEmpty()) {
            return refuseTooLong(request, response, outcome.fieldLengthErrors());
        }
        if (!outcome.saved()) {
            return refuseStaleForm(request, response, demoNo, outcome);
        }

        try {
            DemographicNameAgeString.resetDemographic(demoNo);
        } catch (Exception nameAgeEx) {
            logger.error("ERROR RESETTING NAME AGE", nameAgeEx);
        }

        preventionManager.removePrevention(demoNo);

        LogAction.addLog(proNo, LogConst.UPDATE, LogConst.CON_DEMOGRAPHIC,
                demoNo, request.getRemoteAddr(), demoNo);

        if (waitingListChosen) {
            String listId = String.valueOf(waitingListId);
            // Records a new note/date row when the patient is already on the list; a
            // no-op otherwise, in which case the result page confirms and posts the add.
            WLWaitingListUtil.updateWaitingListRecord(listId, request.getParameter(WAITING_LIST_NOTE),
                    demoNo, request.getParameter(WAITING_LIST_DATE));

            List<WaitingList> waitingListList = waitingListDao.findByWaitingListIdAndDemographicId(
                    waitingListId, demographicNo);
            if (waitingListList.isEmpty()) {
                List<Appointment> apptList = appointmentDao.findNonCancelledFutureAppointments(demographicNo);
                request.setAttribute(DEMO_NUMBER_ATTRIBUTE, demoNo);
                request.setAttribute("wlDemoNo", demoNo);
                request.setAttribute("wlListId", listId);
                request.setAttribute("wlNote", StringUtils.noNull(request.getParameter(WAITING_LIST_NOTE)));
                request.setAttribute("wlReferralDate", StringUtils.noNull(request.getParameter(WAITING_LIST_DATE)));
                request.setAttribute("addToWl", Boolean.TRUE);
                request.setAttribute("needsWlConfirm", Boolean.valueOf(!apptList.isEmpty()));
                return SUCCESS;
            }
        }
        // The transaction has committed. A known chart conflict must not send the user
        // straight to a 409 with no indication of whether the update was saved.
        if (!canReopenAfterSave(demographicNo)) {
            request.setAttribute(DEMO_NUMBER_ATTRIBUTE, demoNo);
            return SUCCESS;
        }
        response.sendRedirect(request.getContextPath() + "/demographic/DemographicEdit?demographic_no=" + demographicNo);
        return null;
    }

    private boolean canReopenAfterSave(int demographicNo) {
        try {
            return demographicMergeResolver.findHead(demographicNo) != null;
        } catch (RuntimeException failure) {
            logger.warn("Chart resolution unavailable after demographic save ({})", failure.getClass().getSimpleName());
            return false;
        }
    }

    /**
     * Copies the posted Master Record form onto {@code demographic}: every field the edit form
     * writes, plus the audit columns. Applied first to a copy for validation and the duplicate-HIN
     * check, then to the row locked for the write, so a column the form does not write keeps
     * whatever the locked row holds.
     */
    private void applyForm(HttpServletRequest request, Demographic demographic, String proNo) {
        applyForm(request, demographic, proNo, null);
    }

    private void applyForm(HttpServletRequest request, Demographic demographic, String proNo, List<String> dateErrors) {
        applyControl(request,
                "last_name", value -> demographic.setLastName(org.apache.commons.lang3.StringUtils.trimToEmpty(value)));
        applyControl(request,
                "first_name", value -> demographic.setFirstName(org.apache.commons.lang3.StringUtils.trimToEmpty(value)));
        applyControl(request, "middleNames", value -> demographic.setMiddleNames(normalizeOptionalMiddleNames(value)));
        applyControl(request, "nameUsed", value -> {
            demographic.setAlias(value);
            // Name Used is kept whole in the alias; pref_name holds only what fits its column (#5128).
            demographic.setPrefName(Demographic.prefNameForNameUsed(value));
        });
        applyControl(request, "address", demographic::setAddress);
        applyControl(request, "city", demographic::setCity);
        applyControl(request, "province", demographic::setProvince);
        applyControl(request, "postal", demographic::setPostal);
        applyControl(request, "residentialAddress", demographic::setResidentialAddress);
        applyControl(request, "residentialCity", demographic::setResidentialCity);
        applyControl(request, "residentialProvince", demographic::setResidentialProvince);
        applyControl(request, "residentialPostal", demographic::setResidentialPostal);
        applyControl(request, "email", demographic::setEmail);

        if ("yes".equals(request.getParameter("consentToUseEmailForCare"))) {
            demographic.setConsentToUseEmailForCare(Boolean.TRUE);
        } else if ("no".equals(request.getParameter("consentToUseEmailForCare"))) {
            demographic.setConsentToUseEmailForCare(Boolean.FALSE);
        } else if ("unset".equals(request.getParameter("consentToUseEmailForCare"))) {
            demographic.setConsentToUseEmailForCare(null);
        }

        demographic.setYearOfBirth(request.getParameter("year_of_birth"));
        String monthOfBirth = request.getParameter("month_of_birth");
        demographic.setMonthOfBirth(monthOfBirth != null && monthOfBirth.length() == 1 ? "0" + monthOfBirth : monthOfBirth);
        String dateOfBirth = request.getParameter("date_of_birth");
        demographic.setDateOfBirth(dateOfBirth != null && dateOfBirth.length() == 1 ? "0" + dateOfBirth : dateOfBirth);
        applyControl(request, "hin", demographic::setHin);
        applyControl(request, "ver", demographic::setVer);
        applyControl(request, "roster_status", demographic::setRosterStatus);
        applyControl(request, "roster_enrolled_to", demographic::setRosterEnrolledTo);
        applyControl(request, "patient_status", demographic::setPatientStatus);
        applyControl(request, "chart_no", demographic::setChartNo);
        applyControl(request, "provider_no", demographic::setProviderNo);
        demographic.setSex(request.getParameter("sex"));
        // The form has no control for the PCN indicator: a save that does not post one keeps what is stored.
        if (request.getParameter("pcn_indicator") != null) {
            demographic.setPcnIndicator(request.getParameter("pcn_indicator"));
        }
        applyControl(request,
                "hc_type", value -> demographic.setHcType(postedOrNeverRecorded(demographic.getHcType(), value)));
        applyReferralDoctor(request, demographic);
        applyControl(request, "countryOfOrigin", demographic::setCountryOfOrigin);
        applyControl(request, "newsletter", demographic::setNewsletter);
        applyControl(request, "sin", demographic::setSin);
        applyControl(request, "title", demographic::setTitle);
        applyControl(request, "official_lang", value -> demographic.setOfficialLanguage(
                postedOrNeverRecorded(demographic.getOfficialLanguage(), value)));
        applyControl(request, "spoken_lang", demographic::setSpokenLanguage);
        applyControl(request, "roster_termination_reason", demographic::setRosterTerminationReason);
        demographic.setLastUpdateUser(proNo);
        demographic.setLastUpdateDate(new Date());
        demographic.setGender(request.getParameter("gender"));
        demographic.setPronoun(request.getParameter("pronouns"));

        demographic.setDateJoined(parseStrictThreeBoxDate(
                request.getParameter("date_joined_year"),
                request.getParameter("date_joined_month"),
                request.getParameter("date_joined_date"),
                "Date Joined", dateErrors));

        demographic.setEndDate(parseStrictThreeBoxDate(
                request.getParameter("end_date_year"),
                request.getParameter("end_date_month"),
                request.getParameter("end_date_date"),
                "End Date", dateErrors));

        // Each part of these two dates can be locked on its own; a date with a locked part is kept whole.
        if (!isLeftOutOfForm(request, "eff_date_year") && !isLeftOutOfForm(request, "eff_date_month")
                && !isLeftOutOfForm(request, "eff_date_date")) {
            demographic.setEffDate(parseStrictThreeBoxDate(
                    request.getParameter("eff_date_year"),
                    request.getParameter("eff_date_month"),
                    request.getParameter("eff_date_date"),
                    "Effective Date", dateErrors));
        }

        if (!isLeftOutOfForm(request, "hc_renew_date_year") && !isLeftOutOfForm(request, "hc_renew_date_month")
                && !isLeftOutOfForm(request, "hc_renew_date_date")) {
            demographic.setHcRenewDate(parseStrictThreeBoxDate(
                    request.getParameter("hc_renew_date_year"),
                    request.getParameter("hc_renew_date_month"),
                    request.getParameter("hc_renew_date_date"),
                    "HC Renew Date", dateErrors));
        }

        if (!isLeftOutOfForm(request, "roster_date_year") && !isLeftOutOfForm(request, "roster_date_month")
                && !isLeftOutOfForm(request, "roster_date_day")) {
            demographic.setRosterDate(parseStrictThreeBoxDate(
                    request.getParameter("roster_date_year"),
                    request.getParameter("roster_date_month"),
                    request.getParameter("roster_date_day"),
                    "Roster Date", dateErrors));
        }

        if (!isLeftOutOfForm(request,
                "roster_termination_date_year") && !isLeftOutOfForm(request,
                "roster_termination_date_month")
                && !isLeftOutOfForm(request, "roster_termination_date_day")) {
            demographic.setRosterTerminationDate(parseStrictThreeBoxDate(
                    request.getParameter("roster_termination_date_year"),
                    request.getParameter("roster_termination_date_month"),
                    request.getParameter("roster_termination_date_day"),
                    "Roster Termination Date", dateErrors));
        }

        demographic.setPatientStatusDate(parseStrictThreeBoxDate(
                request.getParameter("patientstatus_date_year"),
                request.getParameter("patientstatus_date_month"),
                request.getParameter("patientstatus_date_day"),
                "Patient Status Date", dateErrors));
    }

    /**
     * Parses a three-box demographic calendar date strictly so impossible dates such as 2026-02-31
     * are refused instead of rolling forward. Returns {@code null} without error when any box is blank.
     */
    static Date parseStrictThreeBoxDate(String year, String month, String day,
                                        String fieldLabel, List<String> dateErrors) {
        String yearTmp = org.apache.commons.lang3.StringUtils.trimToNull(year);
        String monthTmp = org.apache.commons.lang3.StringUtils.trimToNull(month);
        String dayTmp = org.apache.commons.lang3.StringUtils.trimToNull(day);
        if (yearTmp == null || monthTmp == null || dayTmp == null) {
            return null;
        }
        if (!isAsciiDigits(yearTmp, 4, 4) || !isAsciiDigits(monthTmp, 1, 2) || !isAsciiDigits(dayTmp, 1, 2)) {
            if (dateErrors != null) {
                dateErrors.add(fieldLabel + " is not a valid calendar date.");
            }
            return null;
        }
        try {
            LocalDate parsed = LocalDate.parse(yearTmp + '-' + monthTmp + '-' + dayTmp, STRICT_THREE_BOX_DATE);
            if (parsed.getYear() <= 0) {
                if (dateErrors != null) {
                    dateErrors.add(fieldLabel + " is not a valid calendar date.");
                }
                return null;
            }
            return new Date(java.sql.Date.valueOf(parsed).getTime());
        } catch (DateTimeParseException _) {
            if (dateErrors != null) {
                dateErrors.add(fieldLabel + " is not a valid calendar date.");
            }
            return null;
        }
    }

    private static boolean isAsciiDigits(String value, int minLength, int maxLength) {
        int len = value.length();
        if (len < minLength || len > maxLength) {
            return false;
        }
        for (int i = 0; i < len; i++) {
            char c = value.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    /**
     * Whether the clinic locked control {@code name} on the Master Record with
     * {@code demographic.edit.<name>=disabled} ({@link DemographicEditHelper#getDisabled}).
     */
    private static boolean isLocked(String name) {
        return !DemographicEditHelper.getDisabled(name).isEmpty();
    }

    /**
     * Whether control {@code name} was left out of the form the user filled in: it is locked (a
     * browser never submits a disabled control), or the clinic switched off the section it is in
     * ({@link #SWITCHABLE_SECTION_FIELDS}). Its field then keeps the stored value. Reading the
     * missing value as a cleared one blanked every locked field on each save, and OSCAR 19 did the
     * same (a locked name failed the save outright) (#6919). A value that is posted is applied as
     * before, so a control that is shown and emptied still clears its field.
     */
    private boolean isLeftOutOfForm(HttpServletRequest request, String name) {
        return request.getParameter(name) == null && (SWITCHABLE_SECTION_FIELDS.contains(name) || isLocked(name));
    }

    /** Hands control {@code name}'s posted value to {@code field}, unless the form left the control out. */
    private void applyControl(HttpServletRequest request, String name, Consumer<String> field) {
        if (!isLeftOutOfForm(request, name)) {
            field.accept(request.getParameter(name));
        }
    }

    /**
     * The value to store for a list whose empty entry says that nothing is recorded. The form posts that
     * entry back for a patient who never had a value, so a column that was never filled stays as it is.
     */
    private static String postedOrNeverRecorded(String stored, String posted) {
        return stored == null && "".equals(posted) ? null : posted;
    }

    /**
     * Writes the referral doctor, which the family doctor column holds as {@code <rdohip>} (number)
     * and {@code <rd>} (name). A part whose control the form left out keeps its stored text; with
     * both parts kept and no family doctor posted, the column is left as it is. The column's
     * {@code <family_doc>} element is kept unless the request posts a new one (see
     * {@link #familyDoctorElement}), which is written whether or not the referral doctor's controls
     * are on the form.
     */
    private void applyReferralDoctor(HttpServletRequest request, Demographic demographic) {
        boolean keepNumber = isLeftOutOfForm(request, "r_doctor_ohip");
        boolean keepName = isLeftOutOfForm(request, "r_doctor");
        if (keepNumber && keepName && request.getParameter("family_doc") == null) {
            return;
        }
        String stored = demographic.getFamilyDoctor();
        String number = keepNumber
                ? org.apache.commons.lang3.StringUtils.defaultString(SxmlMisc.getXmlContent(stored, "rdohip"))
                : request.getParameter("r_doctor_ohip");
        String name = keepName
                ? org.apache.commons.lang3.StringUtils.defaultString(SxmlMisc.getXmlContent(stored, "rd"))
                : request.getParameter("r_doctor");
        String referralDoctor = "<rdohip>" + number + "</rdohip>" + "<rd>" + name + "</rd>";
        demographic.setFamilyDoctor(referralDoctor + familyDoctorElement(request, stored, referralDoctor));
    }

    /**
     * The {@code <family_doc>} element to write back: the posted one, or else the stored one. No
     * Master Record form has a control for it (nor had OSCAR 19's), so building the column from the
     * post alone dropped a family doctor that the REST API, a CDS import or the old data had
     * recorded on the next save of the patient, and the chart and the labels then showed none.
     *
     * <p>A stored element that no longer fits beside the referral doctor being saved is left out
     * ({@link FamilyDoctorColumn#storedFamilyDoctorElement}). A posted element is written as
     * posted, and the length check refuses a column it overfills.
     *
     * @param stored the column as stored, or {@code null}
     * @param referralDoctor the {@code <rdohip>} and {@code <rd>} elements being written
     * @return the element, or {@code ""} when neither the request nor the column has one, or the
     *         stored one does not fit
     */
    private String familyDoctorElement(HttpServletRequest request, String stored, String referralDoctor) {
        String posted = request.getParameter("family_doc");
        if (posted != null) {
            return "<family_doc>" + posted + "</family_doc>";
        }
        return FamilyDoctorColumn.storedFamilyDoctorElement(stored, referralDoctor);
    }

    /** Records the consent choices the form posted (the new patient consent module). */
    private void writeConsents(HttpServletRequest request, LoggedInInfo loggedInInfo, Demographic demographic) {
        if (!CarlosProperties.getInstance().getBooleanProperty("USE_NEW_PATIENT_CONSENT_MODULE", "true")) {
            return;
        }
        var choices = DemographicConsentInput.parse(patientConsentManager.getActiveConsentTypes(),
                request::getParameterValues, true);
        for (DemographicConsentInput input : choices) {
            if (input.choice() == DemographicConsentInput.Choice.CLEAR) {
                patientConsentManager.deleteConsent(loggedInInfo, demographic.getDemographicNo(), input.typeId());
            } else if (!patientConsentManager.addEditConsentRecord(loggedInInfo, demographic.getDemographicNo(),
                    input.typeId(), true, input.choice() == DemographicConsentInput.Choice.OPT_OUT)) {
                throw new IllegalStateException("Consent was not recorded during patient update");
            }
        }
    }

    /**
     * The custom-row values the form posted, applied to {@code cust}. A care-team select (resident,
     * nurse, midwife) the form left out leaves its value as it is (#6919).
     */
    private void applyPostedCust(HttpServletRequest request, DemographicCust cust) {
        applyControl(request, "resident", cust::setResident);
        applyControl(request, "nurse", cust::setNurse);
        cust.setAlert(request.getParameter("alert"));
        applyControl(request, "midwife", cust::setMidwife);
        cust.setNotes("<unotes>" + request.getParameter("notes") + "</unotes>");
    }

    /**
     * A new custom row for patient {@code patientNo} holding the values the form posted.
     *
     * @param stored the patient's stored custom row, whose care-team values a left-out control keeps,
     *        or {@code null} for a row that holds only what was posted
     */
    private DemographicCust postedCust(HttpServletRequest request, int patientNo, DemographicCust stored) {
        DemographicCust cust = new DemographicCust();
        if (stored != null) {
            cust.setResident(stored.getResident());
            cust.setNurse(stored.getNurse());
            cust.setMidwife(stored.getMidwife());
        }
        applyPostedCust(request, cust);
        cust.setId(patientNo);
        return cust;
    }

    private static Map<String, String> postedExtensionValues(List<DemographicExt> extensions) {
        Map<String, String> values = new LinkedHashMap<>();
        for (DemographicExt extension : extensions) {
            values.putIfAbsent(extension.getKey(), extension.getValue());
        }
        return values;
    }

    /**
     * Answers a form rendered from an older version of the record: HTTP 409, never cached, and a
     * page that shows the user's entries beside the current values, links to the current record
     * and offers to save the same entries again deliberately, as a new form bound to the current
     * version. Nothing was written.
     */
    private String refuseStaleForm(HttpServletRequest request, HttpServletResponse response,
            String demoNo, UpdateOutcome outcome) {
        logger.info("DemographicUpdateController: refused a Master Record form rendered from an older version of the record");
        response.setStatus(HttpServletResponse.SC_CONFLICT);
        response.setHeader("Cache-Control", "no-store");
        List<String[]> draft = new ArrayList<>();
        for (Map.Entry<String, String[]> parameter : request.getParameterMap().entrySet()) {
            String name = parameter.getKey();
            // The page renders the current version, and CSRFGuard injects a fresh token.
            if (DemographicEditVersion.PARAMETER.equals(name) || "CSRF-TOKEN".equals(name)) {
                continue;
            }
            for (String value : parameter.getValue()) {
                draft.add(new String[]{name, value});
            }
        }
        request.setAttribute(DEMO_NUMBER_ATTRIBUTE, demoNo);
        request.setAttribute("conflictDifferences", outcome.differences());
        request.setAttribute("conflictVersion", outcome.currentVersion());
        request.setAttribute("conflictDraft", draft);
        return "conflict";
    }

    /**
     * Answers a save whose values do not fit their columns: HTTP 400 and the edit page's field
     * length messages, which name each field and its limit, never the value. Nothing was written.
     *
     * @param errors one message for each field that does not fit
     * @return {@code "validationError"}
     */
    private String refuseTooLong(HttpServletRequest request, HttpServletResponse response, List<String> errors) {
        logger.warn("DemographicUpdateController: rejected demographic input due to field length limits: {}",
                LogSafe.sanitize(String.join("; ", errors)));
        request.setAttribute("fieldLengthValidationErrors", errors);
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        return "validationError";
    }

    /**
     * What the locked write phase did: saved, refused as stale (with the record's current version
     * and the fields the refused form differs in), refused for its phone numbers, refused because
     * the locked row as the form would leave it does not fit its columns, or found no patient row.
     */
    private record UpdateOutcome(boolean saved, boolean missing, String currentVersion,
                                 List<DemographicEditVersion.Difference> differences, PhoneFormResult phones,
                                 List<String> fieldLengthErrors) {
        static UpdateOutcome whenRefused(PhoneFormResult phones) {
            return new UpdateOutcome(false, false, null, List.of(), phones, List.of());
        }

        static UpdateOutcome whenSaved() {
            return new UpdateOutcome(true, false, null, List.of(), null, List.of());
        }

        static UpdateOutcome whenMissing() {
            return new UpdateOutcome(false, true, null, List.of(), null, List.of());
        }

        static UpdateOutcome whenStale(String currentVersion, List<DemographicEditVersion.Difference> differences) {
            return new UpdateOutcome(false, false, currentVersion, differences, null, List.of());
        }

        static UpdateOutcome whenTooLong(List<String> fieldLengthErrors) {
            return new UpdateOutcome(false, false, null, List.of(), null, List.copyOf(fieldLengthErrors));
        }
    }

    /**
     * Parses a submitted {@code list_id}; anything that is not a positive integer
     * becomes {@code -1}, which no list matches, so it is refused with the stale ones.
     */
    static int parseListId(String submittedListId) {
        try {
            int parsed = Integer.parseInt(submittedListId);
            return parsed > 0 ? parsed : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    static String normalizeOptionalMiddleNames(String rawMiddleNames) {
        String middleNames = org.apache.commons.lang3.StringUtils.trimToEmpty(rawMiddleNames);
        return "null".equalsIgnoreCase(middleNames) ? "" : middleNames;
    }
}
