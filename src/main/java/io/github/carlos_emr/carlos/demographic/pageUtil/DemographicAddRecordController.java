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
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.phone.PhoneFormErrors;
import io.github.carlos_emr.carlos.phone.PhoneFormResult;
import io.github.carlos_emr.carlos.phone.PhoneFormValidator;
import io.github.carlos_emr.carlos.phone.PhoneFormValidator.NewPatientHomeSource;
import io.github.carlos_emr.carlos.commn.OtherIdManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.commn.model.DemographicExtArchive;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.WaitingList;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.PatientConsentManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.waitinglist.WaitingListAvailabilityService;
import io.github.carlos_emr.carlos.waitinglist.util.WLWaitingListUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Struts2 action that processes a new patient demographic record creation.
 *
 * <p>Extracts all business logic previously embedded in
 * {@code demographicaddarecord.jsp} scriptlets. Performs security checks,
 * builds and persists the {@link Demographic} entity and related records
 * (DemographicCust, DemographicExt, archive, waiting list),
 * then sets request attributes for the view template.</p>
 *
 * <p>Only POST requests are accepted. Returns {@code "duplicate"} when a HIN
 * duplicate is detected and {@code "validationError"} for an entry that cannot be
 * stored, both shown above the form with its entries kept,
 * {@code "methodNotAllowed"} for non-POST requests, and
 * {@code "success"} on normal completion. A repeat of an already-saved form
 * ({@link FormSubmissionGuard}) returns {@code "success"} for the patient the
 * first submission registered, or {@code "submissionRefused"} (HTTP 409) when
 * that outcome is unknown.</p>
 *
 * @since 2026-04-04
 */
@PageController
public class DemographicAddRecordController extends PageSupport {

    private static final Logger logger = MiscUtils.getLogger();

    private final SecurityInfoManager securityInfoManager;
    private final DemographicDao demographicDao;
    private final DemographicCustDao demographicCustDao;
    private final DemographicExtDao demographicExtDao;
    private final DemographicArchiveDao demographicArchiveDao;
    private final DemographicExtArchiveDao demographicExtArchiveDao;

    /** Set once the patient row has committed, so a later failure can be told apart from one before it. */
    private boolean patientRegistered;
    private final WaitingListAvailabilityService waitingListAvailabilityService;
    private final PatientConsentManager patientConsentManager;
    private final PlatformTransactionManager platformTransactionManager;
    private final DemographicMergeResolver mergedCharts;

    public DemographicAddRecordController(SecurityInfoManager securityInfoManager, DemographicDao demographicDao,
            DemographicCustDao demographicCustDao, DemographicExtDao demographicExtDao,
            DemographicArchiveDao demographicArchiveDao, DemographicExtArchiveDao demographicExtArchiveDao,
            WaitingListAvailabilityService waitingListAvailabilityService, PatientConsentManager patientConsentManager,
            PlatformTransactionManager platformTransactionManager, DemographicMergeResolver mergedCharts) {
        this.securityInfoManager = securityInfoManager;
        this.demographicDao = demographicDao;
        this.demographicCustDao = demographicCustDao;
        this.demographicExtDao = demographicExtDao;
        this.demographicArchiveDao = demographicArchiveDao;
        this.demographicExtArchiveDao = demographicExtArchiveDao;
        this.waitingListAvailabilityService = waitingListAvailabilityService;
        this.patientConsentManager = patientConsentManager;
        this.platformTransactionManager = platformTransactionManager;
        this.mergedCharts = mergedCharts;
    }

    /**
     * Processes a demographic add form POST, persisting all related records and
     * setting response attributes for the view template.
     *
     * @return {@code "success"}, {@code "duplicate"}, {@code "validationError"}, {@code "methodNotAllowed"}, or {@code NONE}
     * @throws IOException       if sending an error response fails
     * @throws SecurityException if the session is missing or the provider lacks
     *                           {@code _demographic} write privilege
     */
    @RequestMapping(path = "/demographic/DemographicAddRecord", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "phoneError", forward = "/demographic/DemographicAdd")
    @Outcome(view = "/WEB-INF/jsp/demographic/demographicaddarecord.jsp")
    @Outcome(name = "duplicate", forward = "/demographic/DemographicAdd")
    @Outcome(name = "validationError", forward = "/demographic/DemographicAdd")
    @Outcome(name = "submissionRefused", view = "/WEB-INF/jsp/common/formSubmissionRefused.jsp")
    @Outcome(name = "methodNotAllowed", status = 405)
    public String execute(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!"POST".equals(request.getMethod())) {
            return "methodNotAllowed";
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            logger.warn("DemographicAddRecordController: missing session");
            throw new SecurityException("missing required session");
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "w", null)) {
            logger.warn("DemographicAddRecordController: provider {} lacks _demographic write privilege",
                    loggedInInfo.getLoggedInProviderNo());
            throw new SecurityException("missing required sec object (_demographic)");
        }

        // One rendered Add Demographic form registers one patient (issue #4225). The result page is
        // rendered straight from this POST, so reloading it, like a double click or a re-click while
        // a slow save is out, sends the same form again; a patient with no HIN has no other
        // duplicate protection. The repeat is answered with the first registration's own result
        // page. Claimed before validation: once the first save has stored the patient, the HIN
        // check would otherwise refuse the repeat as a duplicate of the patient it just created.
        // A post without a token keeps the previous behaviour.
        FormSubmissionGuard.Attempt attempt = FormSubmissionGuard.attempt(request.getSession(),
                request.getParameter(FormSubmissionGuard.PARAMETER), FormSubmissionGuard.Scope.DEMOGRAPHIC_ADD,
                request.getParameter("homePhoneBinding"), FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        switch (attempt.verdict()) {
            case PROCEED, ABSENT -> { }
            case ALREADY_SAVED -> {
                return showAdded(request, attempt.result(), demographicDao.getDemographic(attempt.result()));
            }
            default -> {
                return FormSubmissionGuard.refuse(request, response, attempt.verdict());
            }
        }
        try (FormSubmissionGuard.Claim claim = attempt.claim()) {
            return addRecord(request, response, loggedInInfo, claim);
        } catch (DemographicConsentInput.InvalidChoiceException _) {
            request.setAttribute("invalidConsent", Boolean.TRUE);
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return refuse(request, "validationError");
        } catch (RuntimeException e) {
            // The patient row is already committed and the form is spent, so a reload shows the
            // registered patient rather than adding another; record that the rest may be missing.
            // The exception itself is logged with its incident id by the exception interceptor.
            if (patientRegistered) {
                logger.error("DemographicAddRecordController: patient was registered, but a later registration step failed;"
                        + " its custom, consent, extension, archive or admission rows may be incomplete");
            }
            throw e;
        }
    }

    /**
     * Answers a refusal with the form and everything the user entered, as a refused phone number is
     * answered. The form is {@code autocomplete="off"}, so the browser's Back would bring it back empty.
     */
    private String refuse(HttpServletRequest request, String result) {
        request.setAttribute("phoneMessagesByInput", Map.of());
        return result;
    }

    /**
     * Builds, validates and stores the new patient and its related rows. The patient, consent,
     * contact fields and original phone values commit together. The claim is told the
     * patient was saved as soon as that row exists: a later failure must not let a repeat of the
     * form register the patient a second time.
     */
    private String addRecord(HttpServletRequest request, HttpServletResponse response,
            LoggedInInfo loggedInInfo, FormSubmissionGuard.Claim claim) throws IOException {
        String curUser_no = (String) request.getSession().getAttribute("user"); // NOSONAR javabugs:S2259 - getSession() never returns null
        String proNo = curUser_no;

        // A chosen waiting list must still be offered to this provider now, before any write.
        String submittedListId = StringUtils.trimToNull(request.getParameter("list_id"));
        boolean waitingListChosen = submittedListId != null && !"0".equals(submittedListId);
        int waitingListId = 0;
        if (waitingListChosen) {
            waitingListId = DemographicUpdateController.parseListId(submittedListId);
            ProviderPreference providerPreference = (ProviderPreference) request.getSession() // NOSONAR javabugs:S2259 - getSession() never returns null
                    .getAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE); // NOSONAR javabugs:S2259 - getSession() never returns null
            if (!waitingListAvailabilityService
                    .isSelectable(providerPreference, waitingListId)) {
                logger.warn("DemographicAddRecordController: refused a waiting list that is not currently selectable");
                response.sendError(HttpServletResponse.SC_CONFLICT,
                        "The selected waiting list is no longer available. Reload the registration form and choose a current list.");
                return NONE;
            }
        }

        // --- Build Demographic entity ---
        Demographic demographic = new Demographic();
        demographic.setLastName(StringUtils.trimToEmpty(request.getParameter("last_name")));
        demographic.setFirstName(StringUtils.trimToEmpty(request.getParameter("first_name")));
        demographic.setMiddleNames(normalizeOptionalMiddleNames(request.getParameter("middleNames")));
        demographic.setAlias(request.getParameter("nameUsed"));
        // Name Used is kept whole in the alias; pref_name holds only what fits its column (#5128).
        demographic.setPrefName(Demographic.prefNameForNameUsed(request.getParameter("nameUsed")));
        demographic.setAddress(request.getParameter("address"));
        demographic.setCity(request.getParameter("city"));
        if (request.getParameter("province") != null) {
            demographic.setProvince(request.getParameter("province"));
        } else {
            demographic.setProvince("");
        }
        demographic.setPostal(request.getParameter("postal"));
        demographic.setResidentialAddress(request.getParameter("residentialAddress"));
        demographic.setResidentialCity(request.getParameter("residentialCity"));
        if (request.getParameter("residentialProvince") != null) {
            demographic.setResidentialProvince(request.getParameter("residentialProvince"));
        } else {
            demographic.setResidentialProvince("");
        }
        demographic.setResidentialPostal(request.getParameter("residentialPostal"));
        // A new rendering binds either its actual clinic default or the lab source to the claim.
        // Older and tokenless submissions can only exempt the configured clinic prefix.
        String binding = request.getParameter("homePhoneBinding");
        boolean lab = "lab".equals(binding);
        String clinicDefault = claim != null && binding != null && binding.startsWith("clinic:")
                ? binding.substring("clinic:".length()) : DemographicPhoneForm.clinicPrefix(CarlosProperties.getInstance());
        PhoneFormResult phones = PhoneFormValidator.checkNewPatient(
                DemographicPhoneForm.values(request, clinicDefault, null, Map.of()), DemographicPhoneForm.notesLabel(request),
                lab ? NewPatientHomeSource.LAB_SUPPLIED : NewPatientHomeSource.CLINIC_DEFAULT);
        if (phones.refused()) {
            return PhoneFormErrors.refuse(request, response, phones, DemographicPhoneForm.LABELS);
        }
        DemographicPhoneForm.applyNumbers(demographic, phones.toStore());
        demographic.setEmail(request.getParameter("email"));
        demographic.setYearOfBirth(request.getParameter("year_of_birth"));
        String monthOfBirth = request.getParameter("month_of_birth");
        demographic.setMonthOfBirth(monthOfBirth != null && monthOfBirth.length() == 1 ? "0" + monthOfBirth : monthOfBirth);
        String dateOfBirth = request.getParameter("date_of_birth");
        demographic.setDateOfBirth(dateOfBirth != null && dateOfBirth.length() == 1 ? "0" + dateOfBirth : dateOfBirth);
        demographic.setHin(request.getParameter("hin"));
        demographic.setVer(request.getParameter("ver"));
        demographic.setRosterStatus(request.getParameter("roster_status"));
        demographic.setRosterEnrolledTo(request.getParameter("roster_enrolled_to"));
        demographic.setPatientStatus(request.getParameter("patient_status"));
        List<String> dateValidationErrors = new ArrayList<>();
        demographic.setDateJoined(DemographicUpdateController.parseStrictThreeBoxDate(
                request.getParameter("date_joined_year"),
                request.getParameter("date_joined_month"),
                request.getParameter("date_joined_date"),
                "Date Joined", dateValidationErrors));
        demographic.setChartNo(request.getParameter("chart_no"));
        demographic.setProviderNo(request.getParameter("staff"));
        demographic.setSex(request.getParameter("sex"));
        demographic.setPronoun(request.getParameter("pronouns"));
        demographic.setGender(request.getParameter("gender"));

        demographic.setEndDate(DemographicUpdateController.parseStrictThreeBoxDate(
                request.getParameter("end_date_year"),
                request.getParameter("end_date_month"),
                request.getParameter("end_date_date"),
                "End Date", dateValidationErrors));

        demographic.setEffDate(DemographicUpdateController.parseStrictThreeBoxDate(
                request.getParameter("eff_date_year"),
                request.getParameter("eff_date_month"),
                request.getParameter("eff_date_date"),
                "Effective Date", dateValidationErrors));

        demographic.setPcnIndicator(request.getParameter("pcn_indicator"));
        demographic.setHcType(request.getParameter("hc_type"));

        demographic.setRosterDate(DemographicUpdateController.parseStrictThreeBoxDate(
                request.getParameter("roster_date_year"),
                request.getParameter("roster_date_month"),
                request.getParameter("roster_date_date"),
                "Roster Date", dateValidationErrors));

        demographic.setHcRenewDate(DemographicUpdateController.parseStrictThreeBoxDate(
                request.getParameter("hc_renew_date_year"),
                request.getParameter("hc_renew_date_month"),
                request.getParameter("hc_renew_date_date"),
                "HC Renew Date", dateValidationErrors));

        demographic.setFamilyDoctor(
                "<rdohip>" + request.getParameter("r_doctor_ohip") + "</rdohip>" +
                "<rd>" + request.getParameter("r_doctor") + "</rd>" +
                (request.getParameter("family_doc") != null
                        ? "<family_doc>" + request.getParameter("family_doc") + "</family_doc>"
                        : ""));
        demographic.setCountryOfOrigin(request.getParameter("countryOfOrigin"));
        demographic.setNewsletter(request.getParameter("newsletter"));
        demographic.setSin(request.getParameter("sin"));
        demographic.setTitle(request.getParameter("title"));
        demographic.setOfficialLanguage(request.getParameter("official_lang"));
        demographic.setSpokenLanguage(request.getParameter("spoken_lang"));
        demographic.setLastUpdateUser(curUser_no);
        demographic.setLastUpdateDate(new Date());

        if (request.getParameter("patient_status_date") != null) {
            SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd");
            try {
                demographic.setPatientStatusDate(fmt.parse(request.getParameter("patient_status_date")));
            } catch (Exception e) {
                demographic.setPatientStatusDate(new Date());
            }
        } else {
            demographic.setPatientStatusDate(new Date());
        }

        // The custom row is built here so its fields are checked with the patient row's, before
        // anything is saved; it is written after the patient row has its number (#5869).
        DemographicCust demographicCust = new DemographicCust();
        demographicCust.setResident(request.getParameter("cust2"));
        demographicCust.setNurse(request.getParameter("cust1"));
        demographicCust.setAlert(request.getParameter("cust3"));
        demographicCust.setMidwife(request.getParameter("cust4"));
        demographicCust.setNotes("<unotes>" + request.getParameter("content") + "</unotes>");

        List<String> fieldLengthValidationErrors = new ArrayList<>(demographic.validateFieldLengths());
        fieldLengthValidationErrors.addAll(dateValidationErrors);
        fieldLengthValidationErrors.addAll(demographicCust.validateFieldLengths());
        if (waitingListChosen) {
            fieldLengthValidationErrors.addAll(WaitingList.validateNoteLength(request.getParameter("waiting_list_note")));
        }
        if (!fieldLengthValidationErrors.isEmpty()) {
            logger.warn("DemographicAddRecordController: rejected demographic input due to field length limits: {}",
                    LogSafe.sanitize(String.join("; ", fieldLengthValidationErrors)));
            request.setAttribute("fieldLengthValidationErrors", fieldLengthValidationErrors);
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return refuse(request, "validationError");
        }
        if (waitingListChosen && WLWaitingListUtil.isInvalidOnListSince(request.getParameter("waiting_list_referral_date"))) {
            logger.warn("DemographicAddRecordController: refused an unreadable waiting-list date");
            request.setAttribute("invalidWaitingListDate", Boolean.TRUE);
            request.setAttribute("fieldLengthValidationErrors",
                    List.of("Waiting list referral date is not a valid calendar date (yyyy-mm-dd)."));
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return refuse(request, "validationError");
        }

        // --- HIN duplicate check ---
        boolean hinDupCheckException = false;
        String hcType = request.getParameter("hc_type");
        String ver = request.getParameter("ver");
        if (hcType != null && ver != null && hcType.equals("BC") && ver.equals("66")) {
            hinDupCheckException = true;
        }

        String paramNameHin = StringUtils.trimToNull(request.getParameter("hin"));
        if (paramNameHin != null && paramNameHin.length() > 5 && !hinDupCheckException) {
            // A holder without a version code counts like any other: some cards have none.
            // Only BC version 66 marks a number that a newborn shares, and merged-away charts do not conflict.
            for (Demographic hinDemo : demographicDao.searchByHealthCard(paramNameHin)) {
                if (!"66".equals(hinDemo.getVer()) && !mergedCharts.isMergedAway(hinDemo)) {
                    request.setAttribute("hinDuplicateDemo", hinDemo);
                    return refuse(request, "duplicate");
                }
            }
        }

        // Check the entire submission before registration commits and spends the form token.
        boolean useConsent = CarlosProperties.getInstance().getBooleanProperty("USE_NEW_PATIENT_CONSENT_MODULE", "true");
        PatientConsentManager patientConsents = useConsent ? patientConsentManager : null;
        List<DemographicConsentInput> consentChoices = useConsent
                ? DemographicConsentInput.parse(patientConsents.getActiveConsentTypes(), request::getParameterValues, false)
                : List.of();

        // The patient row commits in a transaction the claim observes: a save that rolled back
        // leaves the form submittable, and one whose commit could not be confirmed never does.
        new TransactionTemplate(platformTransactionManager).executeWithoutResult(status -> {
            if (claim != null) {
                claim.storageStarted();
            }
            demographicDao.save(demographic);
            for (DemographicConsentInput input : consentChoices) {
                if (!patientConsents.addEditConsentRecord(loggedInInfo, demographic.getDemographicNo(),
                        input.typeId(), true, input.choice() == DemographicConsentInput.Choice.OPT_OUT)) {
                    throw new IllegalStateException("Consent was not recorded during patient registration");
                }
            }
            DemographicPhoneForm.saveExtrasAndOriginals(request, demographic, proNo, new LinkedHashMap<>(),
                    phones, demographicExtDao);
        });

        String dem = demographic.getDemographicNo().toString();
        patientRegistered = true;
        if (claim != null) {
            claim.saved(dem);
        }

        // --- DemographicCust (built and checked before the save above) ---
        demographicCust.setId(demographic.getDemographicNo());
        demographicCustDao.persist(demographicCust);

        // --- DemographicExt keys ---
        demographicExtDao.addKey(proNo, demographic.getDemographicNo(), "aboriginal", request.getParameter("aboriginal"), "");
        demographicExtDao.addKey(proNo, demographic.getDemographicNo(), "cytolNum", request.getParameter("cytolNum"), "");
        demographicExtDao.addKey(proNo, demographic.getDemographicNo(), "ethnicity", request.getParameter("ethnicity"), "");
        demographicExtDao.addKey(proNo, demographic.getDemographicNo(), "area", request.getParameter("area"), "");
        demographicExtDao.addKey(proNo, demographic.getDemographicNo(), "statusNum", request.getParameter("statusNum"), "");
        demographicExtDao.addKey(proNo, demographic.getDemographicNo(), "fNationCom", request.getParameter("fNationCom"), "");
        demographicExtDao.addKey(proNo, demographic.getDemographicNo(), "given_consent", request.getParameter("given_consent"), "");
        demographicExtDao.addKey(proNo, demographic.getDemographicNo(), "rxInteractionWarningLevel", request.getParameter("rxInteractionWarningLevel"), "");
        demographicExtDao.addKey(proNo, demographic.getDemographicNo(), "primaryEMR", request.getParameter("primaryEMR"), "");
        demographicExtDao.addKey(proNo, demographic.getDemographicNo(), "phoneComment", request.getParameter("phoneComment"), "");
        demographicExtDao.addKey(proNo, demographic.getDemographicNo(), "usSigned", request.getParameter("usSigned"), "");
        demographicExtDao.addKey(proNo, demographic.getDemographicNo(), "privacyConsent", request.getParameter("privacyConsent"), "");
        demographicExtDao.addKey(proNo, demographic.getDemographicNo(), "informedConsent", request.getParameter("informedConsent"), "");
        demographicExtDao.addKey(proNo, demographic.getDemographicNo(), "HasPrimaryCarePhysician", request.getParameter("HasPrimaryCarePhysician"), "");
        demographicExtDao.addKey(proNo, demographic.getDemographicNo(), "EmploymentStatus", request.getParameter("EmploymentStatus"), "");
        demographicExtDao.addKey(proNo, demographic.getDemographicNo(), "PHU", request.getParameter("PHU"), "");
        demographicExtDao.addKey(proNo, demographic.getDemographicNo(), "fNationFamilyNumber", request.getParameter("fNationFamilyNumber"), "");
        demographicExtDao.addKey(proNo, demographic.getDemographicNo(), "fNationFamilyPosition", request.getParameter("fNationFamilyPosition"), "");
        demographicExtDao.addKey(proNo, demographic.getDemographicNo(), "labelfNationCom", request.getParameter("labelfNationCom"), "");

        OtherIdManager.saveIdDemographic(dem, "meditech_id", request.getParameter("meditech_id"));

        // --- Customized extension keys from properties ---
        java.util.Properties oscarVariables = CarlosProperties.getInstance();
        if (oscarVariables.getProperty("demographicExt") != null) {
            String[] propDemoExt = oscarVariables.getProperty("demographicExt", "").split("\\|");
            for (String propKey : propDemoExt) {
                String key = propKey.replace(' ', '_');
                if (!DemographicPhoneForm.EXTRA_KEYS.contains(key)) {
                    demographicExtDao.addKey(proNo, demographic.getDemographicNo(), key, request.getParameter(key), "");
                }
            }
        }

        // --- Audit log ---
        String ip = request.getRemoteAddr();
        LogAction.addLog(curUser_no, "add", "demographic", dem, ip, dem);

        // --- Archive the initial record ---
        Long archiveId = demographicArchiveDao.archiveRecord(demographicDao.getDemographic(dem));
        List<DemographicExt> extensions = demographicExtDao.getDemographicExtByDemographicNo(demographic.getDemographicNo());
        for (DemographicExt extension : extensions) {
            DemographicExtArchive archive = new DemographicExtArchive(extension);
            archive.setArchiveId(archiveId);
            demographicExtArchiveDao.saveEntity(archive);
        }

        // --- Waiting list ---
        if (waitingListChosen) {
            WLWaitingListUtil.add2WaitingList(
                    String.valueOf(waitingListId),
                    request.getParameter("waiting_list_note"),
                    dem,
                    request.getParameter("waiting_list_referral_date"));
        }

        return showAdded(request, dem, demographic);
    }

    /**
     * The result page for the registered patient {@code dem}, with the appointment-return
     * parameters the form carried. A repeated submission of an already-saved form ends here too,
     * so the user sees the same page whichever of the two responses the browser kept; its name,
     * chart number and doctor are read from the saved patient, never from the repeat, whose
     * entries were not saved.
     *
     * @param saved the registered patient, or null when it can no longer be read
     */
    private String showAdded(HttpServletRequest request, String dem, Demographic saved) {
        request.setAttribute("demographicNo", dem);
        request.setAttribute("fromAppt", request.getParameter("fromAppt"));
        request.setAttribute("startTime", request.getParameter("start_time"));
        request.setAttribute("providerNo", request.getParameter("provider_no"));
        request.setAttribute("bFirstDisp", request.getParameter("bFirstDisp"));
        request.setAttribute("year2", request.getParameter("year"));
        request.setAttribute("month2", request.getParameter("month"));
        request.setAttribute("day2", request.getParameter("day"));
        request.setAttribute("endTime", request.getParameter("end_time"));
        request.setAttribute("duration", request.getParameter("duration"));
        if (saved != null) {
            request.setAttribute("bufName", saved.getLastName() + "," + saved.getFirstName());
            request.setAttribute("bufChart", StringUtils.trimToEmpty(saved.getChartNo()));
            request.setAttribute("bufDoctorNo", StringUtils.trimToEmpty(saved.getProviderNo()));
        } else {
            request.setAttribute("bufName", request.getParameter("last_name") + "," + request.getParameter("first_name"));
            request.setAttribute("bufChart", StringUtils.trimToEmpty(request.getParameter("chart_no")));
            request.setAttribute("bufDoctorNo", StringUtils.trimToEmpty(request.getParameter("staff")));
        }
        // Pass through remaining appointment params for URL construction in view
        request.setAttribute("creator", request.getParameter("creator"));
        request.setAttribute("appointmentDate", request.getParameter("appointment_date"));
        request.setAttribute("messageId", request.getParameter("messageId"));
        request.setAttribute("notes", request.getParameter("notes"));
        request.setAttribute("reason", request.getParameter("reason"));
        request.setAttribute("location", request.getParameter("location"));
        request.setAttribute("resources", request.getParameter("resources"));
        request.setAttribute("type", request.getParameter("type"));
        request.setAttribute("style", request.getParameter("style"));
        request.setAttribute("billing", request.getParameter("billing"));
        request.setAttribute("status", request.getParameter("status"));
        request.setAttribute("createdatetime", request.getParameter("createdatetime"));
        request.setAttribute("remarks", request.getParameter("remarks"));

        return SUCCESS;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    static String normalizeOptionalMiddleNames(String rawMiddleNames) {
        String middleNames = StringUtils.trimToEmpty(rawMiddleNames);
        return "null".equalsIgnoreCase(middleNames) ? "" : middleNames;
    }
}
