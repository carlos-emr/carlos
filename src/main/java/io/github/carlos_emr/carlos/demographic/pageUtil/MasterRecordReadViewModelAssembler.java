/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 *
 * Derived from WEB-INF/jsp/demographic/edit-view.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.time.DateFormatUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.ISO36612;
import io.github.carlos_emr.carlos.commn.OtherIdManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicContactDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import io.github.carlos_emr.carlos.commn.model.Admission;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplateCode;
import io.github.carlos_emr.carlos.commn.service.ContactDirectoryService;
import io.github.carlos_emr.carlos.demographic.data.DemographicRelationship;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.QuickBookingService;
import io.github.carlos_emr.carlos.managers.ScheduleManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.programs.dto.PatientProgramSummary;
import io.github.carlos_emr.carlos.programs.service.ProgramReferralManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SafeEncode;

/**
 * Assembles {@link MasterRecordReadViewModel} for {@code WEB-INF/jsp/demographic/edit-view.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class MasterRecordReadViewModelAssembler {

    private static final String[] TWO_LETTER_DAYS = {"", "Su", "Mo", "Tu", "We", "Th", "Fr", "Sa"};
    private static final String HAS_PRIMARY_KEY = "HasPrimaryCarePhysician";
    private static final String EMP_STATUS_KEY = "EmploymentStatus";
    private static final String ACTIVE_PROVIDER_STATUS = "1";

    private final DemographicExtDao demographicExtDao;
    private final ProviderDao providerDao;
    private final ScheduleTemplateCodeDao scheduleTemplateCodeDao;
    private final ScheduleManager scheduleManager;
    private final DemographicManager demographicManager;
    private final DemographicContactDao demographicContactDao;
    private final ContactDirectoryService contactDirectoryService;
    private final SecurityInfoManager securityInfoManager;
    private final ProgramReferralManager programReferralManager;

    /**
     * Creates a stateless assembler backed by demographic, contact, scheduling, security, and program collaborators.
     *
     * @param demographicExtDao       DemographicExtDao for patient extension reads
     * @param providerDao             ProviderDao for provider name lookups
     * @param scheduleTemplateCodeDao ScheduleTemplateCodeDao for quick-booking durations
     * @param scheduleManager         ScheduleManager for quick-booking availability
     * @param demographicManager      DemographicManager for related patient work phone formatting
     * @param demographicContactDao   DemographicContactDao for linked personal/professional contacts
     * @param contactDirectoryService ContactDirectoryService for resolving contact display names
     * @param securityInfoManager     SecurityInfoManager for {@code _program} rights checks
     * @param programReferralManager  ProgramReferralManager for clinical program summaries
     */
    public MasterRecordReadViewModelAssembler(
            DemographicExtDao demographicExtDao,
            ProviderDao providerDao,
            ScheduleTemplateCodeDao scheduleTemplateCodeDao,
            ScheduleManager scheduleManager,
            DemographicManager demographicManager,
            DemographicContactDao demographicContactDao,
            ContactDirectoryService contactDirectoryService,
            SecurityInfoManager securityInfoManager,
            ProgramReferralManager programReferralManager) {
        this.demographicExtDao = demographicExtDao;
        this.providerDao = providerDao;
        this.scheduleTemplateCodeDao = scheduleTemplateCodeDao;
        this.scheduleManager = scheduleManager;
        this.demographicManager = demographicManager;
        this.demographicContactDao = demographicContactDao;
        this.contactDirectoryService = contactDirectoryService;
        this.securityInfoManager = securityInfoManager;
        this.programReferralManager = programReferralManager;
    }

    /**
     * Input snapshot collected by {@code DemographicEditController} for rendering {@code edit-view.jsp}.
     *
     * @param loggedInInfo      LoggedInInfo authenticated session identity
     * @param locale            Locale negotiated bundle locale
     * @param contextPath       String servlet context path
     * @param demographicNo     String canonical demographic identifier
     * @param demographic       Demographic patient entity
     * @param demoExt           Map of patient extension values
     * @param serviceAdmissions List of active service program admissions
     * @param selectedCountryName String resolved country name, or empty
     * @param birthYear         String normalized birth year
     * @param birthMonth        String normalized birth month
     * @param birthDate         String normalized birth day
     * @param dateString        String current ISO date string
     * @param userFirstName     String logged-in provider first name
     * @param userLastName      String logged-in provider last name
     * @param rd                String referring doctor name
     * @param rdohip            String referring doctor number
     * @param resident          String resident provider number
     * @param nurse             String nurse provider number
     * @param midwife           String midwife provider number
     * @param notes             String custom patient notes text
     * @param privacyConsent    String privacy consent value
     * @param informedConsent   String informed consent value
     * @param usSigned          String US consent signed value
     * @param privateConsentEnabled boolean whether privacy consent section is enabled
     * @param phuName           String resolved public health unit name
     * @param fnCommunity       String resolved First Nation community name
     */
    public record Context(
            LoggedInInfo loggedInInfo,
            Locale locale,
            String contextPath,
            String demographicNo,
            Demographic demographic,
            Map<String, String> demoExt,
            List<Admission> serviceAdmissions,
            String selectedCountryName,
            String birthYear,
            String birthMonth,
            String birthDate,
            String dateString,
            String userFirstName,
            String userLastName,
            String rd,
            String rdohip,
            String resident,
            String nurse,
            String midwife,
            String notes,
            String privacyConsent,
            String informedConsent,
            String usSigned,
            boolean privateConsentEnabled,
            String phuName,
            String fnCommunity) {
    }

    /**
     * Assembles the complete read-only Master Record display model.
     *
     * @param ctx Context snapshot loaded by {@code DemographicEditController}
     * @return MasterRecordReadViewModel ready for rendering
     */
    public MasterRecordReadViewModel assemble(Context ctx) {
        CarlosProperties props = CarlosProperties.getInstance();
        Demographic demographic = ctx.demographic();
        Map<String, String> demoExt = ctx.demoExt() == null ? Map.of() : ctx.demoExt();
        Locale locale = ctx.locale() == null ? Locale.ENGLISH : ctx.locale();
        String inactiveMark = " (" + LocaleUtils.getMessage(locale, "admin.provider.formStatusInactive") + ")";
        Map<String, Optional<Provider>> providerCache = new HashMap<>();

        List<MasterRecordReadViewModel.KeyValue> extensionIds = new ArrayList<>();
        for (Map.Entry<String, String> entry : demoExt.entrySet()) {
            if (entry.getKey() != null && entry.getKey().endsWith("_id")) {
                extensionIds.add(new MasterRecordReadViewModel.KeyValue(
                        entry.getKey(), StringUtils.trimToEmpty(entry.getValue())));
            }
        }

        String spokenLanguage = StringUtils.trimToEmpty(
                Util.spokenLangProperties.correctSpelling(demographic.getSpokenLanguage()));
        boolean firstNationsEnabled = "true".equals(props.getProperty("FIRST_NATIONS_MODULE", "false"));
        boolean newContactsUi = props.isPropertyActive("NEW_CONTACTS_UI");

        List<MasterRecordReadViewModel.LegacyRelationshipRow> legacyRelationships = newContactsUi
                ? List.of()
                : buildLegacyRelationships(ctx, demographic);
        List<MasterRecordReadViewModel.ContactRow> contacts = newContactsUi
                ? buildContacts(demographic)
                : List.of();

        String enrollmentHistoryUrl = LocalAddress.of("/demographic/ViewEnrollmentHistory")
                .with("demographicNo", ctx.demographicNo())
                .toString();
        String rosterStatus = demographic.getRosterStatus();
        boolean showRosterDate = "RO".equals(rosterStatus) || "TE".equals(rosterStatus);
        boolean showEnrolledTo = "RO".equals(rosterStatus);
        String enrolledToName = "";
        if (showEnrolledTo && demographic.getRosterEnrolledTo() != null) {
            Provider enrolled = lookupProvider(providerCache, demographic.getRosterEnrolledTo()).orElse(null);
            if (enrolled != null) {
                enrolledToName = StringUtils.defaultString(enrolled.getFormattedName());
            }
        }
        boolean showTerminationDate = "TE".equals(rosterStatus);
        boolean showTerminationReason = showTerminationDate && demographic.getRosterTerminationDate() != null;
        String terminationReason = showTerminationReason
                ? StringUtils.defaultString(
                        Util.rosterTermReasonProperties.getReasonByCode(demographic.getRosterTerminationReason()))
                : "";

        String patientStatus = StringUtils.defaultString(demographic.getPatientStatus());
        String patientStatusColor = "DE".equals(patientStatus) ? "#FF0000"
                : ("IN".equals(patientStatus) ? "#0000FF" : "");
        String patientStatusDate = demographic.getPatientStatusDate() == null
                ? ""
                : DateFormatUtils.ISO_DATE_FORMAT.format(demographic.getPatientStatusDate());

        boolean showMeditechId = props.isPropertyActive("meditech_id");
        String meditechId = showMeditechId
                ? StringUtils.defaultString(OtherIdManager.getDemoOtherId(ctx.demographicNo(), "meditech_id"))
                : "";

        String warningLevel = StringUtils.defaultIfEmpty(demoExt.get("rxInteractionWarningLevel"), "0");
        String warningLevelLabel = switch (warningLevel) {
            case "1" -> "Low";
            case "2" -> "Medium";
            case "3" -> "High";
            case "4" -> "None";
            default -> "Not Specified";
        };

        String archived = demoExt.get("paper_chart_archived");
        String archivedLabel = "YES".equals(archived) ? "Yes" : ("NO".equals(archived) ? "No" : "");

        String customProp = props.getProperty("demographicExt");
        boolean hasDemoExt = StringUtils.isNotBlank(customProp);
        List<MasterRecordReadViewModel.KeyValue> customFields = new ArrayList<>();
        if (hasDemoExt) {
            for (String propItem : customProp.split("\\|")) {
                customFields.add(new MasterRecordReadViewModel.KeyValue(
                        propItem,
                        StringUtils.trimToEmpty(demoExt.get(propItem.replace(' ', '_')))));
            }
        }
        boolean showHasPrimary = props.isPropertyActive("showPrimaryCarePhysicianCheck");
        boolean showEmpStatus = props.isPropertyActive("showEmploymentStatus")
                || props.isPropertyActive("showEmploymentStatusOnAddEdit");
        String hasPrimaryCarePhysician = showHasPrimary
                ? StringUtils.defaultIfBlank(demoExt.get(HAS_PRIMARY_KEY), "N/A")
                : "N/A";
        String employmentStatus = showEmpStatus
                ? StringUtils.defaultIfBlank(demoExt.get(EMP_STATUS_KEY), "N/A")
                : "N/A";

        String phonePreference = demoExt.get("phone_preference");
        ISO36612 iso = ISO36612.getInstance();

        boolean workflowEnhanceEnabled = props.isPropertyActive("workflow_enhance");
        List<MasterRecordReadViewModel.QuickBookingProvider> quickBookingProviders = workflowEnhanceEnabled
                ? buildQuickBooking(ctx, demographic, providerCache, inactiveMark)
                : List.of();

        List<String> serviceProgramNames = ctx.serviceAdmissions() == null
                ? List.of()
                : ctx.serviceAdmissions().stream()
                        .filter(adm -> adm != null)
                        .map(adm -> StringUtils.defaultString(adm.getProgramName()))
                        .toList();

        boolean canReadPrograms = securityInfoManager.hasPrivilege(
                ctx.loggedInInfo(), "_program", SecurityInfoManager.READ, ctx.demographicNo());
        boolean canWritePrograms = canReadPrograms && securityInfoManager.hasPrivilege(
                ctx.loggedInInfo(), "_program", SecurityInfoManager.WRITE, ctx.demographicNo());
        List<MasterRecordReadViewModel.ProgramSummaryRow> clinicalPrograms = canReadPrograms
                ? loadClinicalPrograms(ctx.loggedInInfo(), demographic.getDemographicNo())
                : List.of();
        String programReferralUrl = LocalAddress.of("/programs/ProgramReferral")
                .with("demographicNo", demographic.getDemographicNo())
                .toString();

        return new MasterRecordReadViewModel(
                ctx.demographicNo(),
                StringUtils.trimToEmpty(demographic.getSourceOfIncome()),
                extensionIds,
                StringUtils.trimToEmpty(demographic.getTitle()),
                StringUtils.defaultString(demographic.getLastName()),
                StringUtils.defaultString(demographic.getFirstName()),
                StringUtils.defaultString(demographic.getMiddleNames()),
                StringUtils.defaultString(demographic.getAlias()),
                StringUtils.trimToEmpty(demographic.getPronoun()),
                StringUtils.defaultString(DemographicEditHelper.getGenderDisplayText(locale, demographic.getSex())),
                StringUtils.trimToEmpty(demographic.getGender()),
                StringUtils.defaultString(demographic.getAgeAsOf(new Date(), locale)),
                StringUtils.defaultString(ctx.birthYear()),
                StringUtils.defaultString(ctx.birthMonth()),
                StringUtils.defaultString(ctx.birthDate()),
                StringUtils.trimToEmpty(demographic.getOfficialLanguage()),
                StringUtils.defaultString(ctx.selectedCountryName()),
                spokenLanguage,
                StringUtils.defaultString(demographic.getSin()),
                firstNationsEnabled,
                StringUtils.defaultString(demoExt.get("aboriginal")),
                StringUtils.defaultString(demoExt.get("statusNum")),
                StringUtils.defaultString(ctx.fnCommunity()),
                newContactsUi,
                legacyRelationships,
                contacts,
                enrollmentHistoryUrl,
                StringUtils.defaultString(demographic.getRosterStatusDisplay(locale)),
                showRosterDate,
                StringUtils.defaultString(MyDateFormat.getMyStandardDate(demographic.getRosterDate())),
                showEnrolledTo,
                enrolledToName,
                showTerminationDate,
                StringUtils.defaultString(MyDateFormat.getMyStandardDate(demographic.getRosterTerminationDate())),
                showTerminationReason,
                terminationReason,
                patientStatus,
                patientStatusColor,
                patientStatusDate,
                StringUtils.trimToEmpty(demographic.getChartNo()),
                showMeditechId,
                meditechId,
                StringUtils.trimToEmpty(demoExt.get("cytolNum")),
                StringUtils.defaultString(MyDateFormat.getMyStandardDate(demographic.getDateJoined())),
                StringUtils.defaultString(MyDateFormat.getMyStandardDate(demographic.getEndDate())),
                !"true".equals(props.getProperty("phu.hide", "false")),
                StringUtils.defaultString(ctx.phuName()),
                warningLevelLabel,
                archivedLabel,
                StringUtils.defaultString(demoExt.get("paper_chart_archived_date")),
                StringUtils.defaultString(demoExt.get("paper_chart_archived_program")),
                ctx.privateConsentEnabled(),
                StringUtils.defaultString(ctx.privacyConsent()),
                StringUtils.defaultString(ctx.informedConsent()),
                StringUtils.defaultString(ctx.usSigned()),
                "true".equals(props.getProperty("USE_NEW_PATIENT_CONSENT_MODULE")),
                hasDemoExt || showHasPrimary || showEmpStatus,
                customFields,
                showHasPrimary,
                hasPrimaryCarePhysician,
                showEmpStatus,
                employmentStatus,
                StringUtils.trimToEmpty(demographic.getPhone()),
                StringUtils.trimToEmpty(demoExt.get("hPhoneExt")),
                "home".equals(phonePreference),
                StringUtils.trimToEmpty(demographic.getPhone2()),
                StringUtils.trimToEmpty(demoExt.get("wPhoneExt")),
                "work".equals(phonePreference),
                StringUtils.trimToEmpty(demoExt.get("demo_cell")),
                "cell".equals(phonePreference),
                StringUtils.trimToEmpty(demoExt.get("phoneComment")),
                StringUtils.trimToEmpty(demographic.getAddress()),
                StringUtils.trimToEmpty(demographic.getCity()),
                StringUtils.defaultString(props.getProperty("demographicLabelProvince")),
                StringUtils.trimToEmpty(iso.translateCodeToHumanReadableString(demographic.getProvince())),
                StringUtils.defaultString(props.getProperty("demographicLabelPostal")),
                StringUtils.trimToEmpty(demographic.getPostal()),
                StringUtils.trimToEmpty(demographic.getResidentialAddress()),
                StringUtils.trimToEmpty(demographic.getResidentialCity()),
                StringUtils.trimToEmpty(iso.translateCodeToHumanReadableString(demographic.getResidentialProvince())),
                StringUtils.trimToEmpty(demographic.getResidentialPostal()),
                StringUtils.defaultString(demographic.getEmail()),
                demographic.getNewsletter() != null ? demographic.getNewsletter() : "Unknown",
                StringUtils.trimToEmpty(demographic.getHin()),
                StringUtils.trimToEmpty(demographic.getVer()),
                StringUtils.defaultString(demographic.getHcType()),
                StringUtils.defaultString(MyDateFormat.getMyStandardDate(demographic.getEffDate())),
                StringUtils.defaultString(MyDateFormat.getMyStandardDate(demographic.getHcRenewDate())),
                workflowEnhanceEnabled,
                StringUtils.defaultString(props.getProperty("demographicLabelDoctor")),
                quickBookingProviders,
                props.isPropertyActive("DEMOGRAPHIC_PATIENT_HEALTH_CARE_TEAM"),
                props.isPropertyActive("DEMOGRAPHIC_PATIENT_CLINIC_STATUS"),
                providerLabel(providerCache, inactiveMark, demographic.getProviderNo()),
                providerLabel(providerCache, inactiveMark, ctx.nurse()),
                providerLabel(providerCache, inactiveMark, ctx.midwife()),
                providerLabel(providerCache, inactiveMark, ctx.resident()),
                StringUtils.defaultString(ctx.rd()),
                StringUtils.defaultString(ctx.rdohip()),
                StringUtils.defaultString(ctx.notes()),
                props.isPropertyActive("DEMOGRAPHIC_PROGRAM_ADMISSIONS"),
                serviceProgramNames,
                canReadPrograms,
                canWritePrograms,
                programReferralUrl,
                clinicalPrograms);
    }

    private List<MasterRecordReadViewModel.LegacyRelationshipRow> buildLegacyRelationships(
            Context ctx, Demographic demographic) {
        DemographicRelationship relationHelper = new DemographicRelationship();
        List<Map<String, Object>> relList = relationHelper.getDemographicRelationshipsWithNamePhone(
                ctx.loggedInInfo(), String.valueOf(demographic.getDemographicNo()), null);
        List<MasterRecordReadViewModel.LegacyRelationshipRow> rows = new ArrayList<>();
        String userName = StringUtils.defaultString(ctx.userFirstName()) + " "
                + StringUtils.defaultString(ctx.userLastName());
        for (Map<String, Object> relHash : relList) {
            String dNo = (String) relHash.get("demographicNo");
            Integer relatedId = Integer.valueOf(dNo);
            String workPhone = demographicManager.getDemographicWorkPhoneAndExtension(ctx.loggedInInfo(), relatedId);
            String cellPhone = demographicExtDao.getValueForDemoKey(relatedId, "demo_cell");
            String formattedWorkPhone = StringUtils.isNotEmpty(workPhone) && !"null".equals(workPhone)
                    ? "  W:" + workPhone : "";
            String formattedCellPhone = StringUtils.isNotEmpty(cellPhone) && !"null".equals(cellPhone)
                    ? "  C:" + cellPhone : "";
            String encounterUrl = LocalAddress.of("/encounter/IncomingEncounter")
                    .with("demographicNo", dNo)
                    .with("providerNo", ctx.loggedInInfo().getLoggedInProviderNo())
                    .with("appointmentNo", "")
                    .with("curProviderNo", "")
                    .with("reason", "")
                    .with("appointmentDate", "")
                    .with("startTime", "")
                    .with("status", "")
                    .with("userName", userName)
                    .with("curDate", StringUtils.defaultString(ctx.dateString()))
                    .toString();
            rows.add(new MasterRecordReadViewModel.LegacyRelationshipRow(
                    StringUtils.trimToEmpty((String) relHash.get("relation")),
                    Boolean.TRUE.equals(relHash.get("subDecisionMaker")),
                    Boolean.TRUE.equals(relHash.get("emergencyContact")),
                    StringUtils.trimToEmpty((String) relHash.get("lastName")),
                    StringUtils.trimToEmpty((String) relHash.get("firstName")),
                    relHash.get("phone") == null ? "" : relHash.get("phone").toString(),
                    formattedWorkPhone,
                    formattedCellPhone,
                    dNo,
                    encounterUrl));
        }
        return rows;
    }

    private List<MasterRecordReadViewModel.ContactRow> buildContacts(Demographic demographic) {
        List<DemographicContact> dContacts = demographicContactDao.findByDemographicNo(demographic.getDemographicNo());
        dContacts = contactDirectoryService.fillContactNames(dContacts);
        List<MasterRecordReadViewModel.ContactRow> rows = new ArrayList<>();
        for (DemographicContact dContact : dContacts) {
            String linkKind = "";
            if (DemographicContact.CATEGORY_PERSONAL.equals(dContact.getCategory())
                    && DemographicContact.TYPE_DEMOGRAPHIC == dContact.getType()) {
                linkKind = "master";
            } else if (DemographicContact.CATEGORY_PERSONAL.equals(dContact.getCategory())
                    && DemographicContact.TYPE_CONTACT == dContact.getType()) {
                linkKind = "details";
            }
            rows.add(new MasterRecordReadViewModel.ContactRow(
                    StringUtils.defaultString(dContact.getRole()),
                    StringUtils.defaultString(dContact.getContactName()),
                    "true".equals(dContact.getSdm()),
                    "true".equals(dContact.getEc()),
                    linkKind,
                    StringUtils.defaultString(dContact.getContactId())));
        }
        return rows;
    }

    private List<MasterRecordReadViewModel.QuickBookingProvider> buildQuickBooking(
            Context ctx,
            Demographic demographic,
            Map<String, Optional<Provider>> providerCache,
            String inactiveMark) {
        Map<String, String> templateMap = new HashMap<>();
        for (ScheduleTemplateCode stc : scheduleTemplateCodeDao.findTemplateCodes()) {
            templateMap.put(String.valueOf(stc.getCode()), stc.getDuration());
        }
        List<MasterRecordReadViewModel.QuickBookingProvider> providers = new ArrayList<>();
        addQuickBookingProvider(providers, ctx, demographic, providerCache, inactiveMark, templateMap,
                "doctor", "", demographic.getProviderNo(), true);
        addQuickBookingProvider(providers, ctx, demographic, providerCache, inactiveMark, templateMap,
                "prov1", "Alt. Provider 1", ctx.resident(), false);
        addQuickBookingProvider(providers, ctx, demographic, providerCache, inactiveMark, templateMap,
                "prov2", "Alt. Provider 2", ctx.midwife(), false);
        addQuickBookingProvider(providers, ctx, demographic, providerCache, inactiveMark, templateMap,
                "prov3", "Alt. Provider 3", ctx.nurse(), false);
        return providers;
    }

    private void addQuickBookingProvider(
            List<MasterRecordReadViewModel.QuickBookingProvider> target,
            Context ctx,
            Demographic demographic,
            Map<String, Optional<Provider>> providerCache,
            String inactiveMark,
            Map<String, String> templateMap,
            String role,
            String altLabel,
            String providerNo,
            boolean showWhenNullIfNotNullCheck) {
        boolean present = showWhenNullIfNotNullCheck ? providerNo != null : StringUtils.isNotBlank(providerNo);
        if (!present) {
            return;
        }
        Map<String, Map<String, String>> days = new TreeMap<>();
        boolean loadSchedule = showWhenNullIfNotNullCheck
                ? StringUtils.isNotBlank(providerNo)
                : isActiveProvider(providerCache, providerNo);
        if (loadSchedule) {
            Calendar cal = new GregorianCalendar();
            cal.add(Calendar.DATE, 1);
            int numDays = 0;
            int maxLookahead = 90;
            while (numDays < 5 && maxLookahead > 0) {
                int year = cal.get(Calendar.YEAR);
                int month = cal.get(Calendar.MONTH) + 1;
                int day = cal.get(Calendar.DAY_OF_MONTH);
                String wkDay = TWO_LETTER_DAYS[cal.get(Calendar.DAY_OF_WEEK)];
                LocalDate quickDay = LocalDate.of(year, month, day);
                List<QuickBookingService.Offer> visits =
                        QuickBookingService.offers(scheduleManager, providerNo, quickDay, templateMap);
                if (!visits.isEmpty()) {
                    String label = quickDay + "," + wkDay + " " + month + "-" + day;
                    Map<String, String> times = new TreeMap<>();
                    for (QuickBookingService.Offer visit : visits) {
                        String url = ctx.contextPath()
                                + "/appointment/addappointment?demographic_no=" + demographic.getDemographicNo()
                                + "&name=" + SafeEncode.forUriComponent(
                                        demographic.getLastName() + "," + demographic.getFirstName())
                                + "&provider_no=" + SafeEncode.forUriComponent(providerNo)
                                + "&bFirstDisp=true&year=" + year + "&month=" + month + "&day=" + day
                                + "&start_time=" + visit.start() + "&end_time=" + visit.through()
                                + "&duration=" + visit.duration() + "&search=true";
                        times.put(visit.start() + "," + visit.code(), url);
                    }
                    days.put(label, times);
                    numDays++;
                }
                cal.add(Calendar.DATE, 1);
                maxLookahead--;
            }
        }
        target.add(new MasterRecordReadViewModel.QuickBookingProvider(
                role, altLabel, providerLabel(providerCache, inactiveMark, providerNo), days));
    }

    private List<MasterRecordReadViewModel.ProgramSummaryRow> loadClinicalPrograms(
            LoggedInInfo loggedInInfo, Integer demographicNo) {
        if (programReferralManager == null || demographicNo == null) {
            return List.of();
        }
        try {
            List<PatientProgramSummary> summaries =
                    programReferralManager.getPatientProgramSummaries(loggedInInfo, demographicNo);
            if (summaries == null) {
                return List.of();
            }
            return summaries.stream()
                    .filter(summary -> summary != null)
                    .map(summary -> new MasterRecordReadViewModel.ProgramSummaryRow(
                            StringUtils.defaultString(summary.getStatus()),
                            StringUtils.defaultString(summary.getDisplayName())))
                    .toList();
        } catch (SecurityException se) {
            throw se;
        } catch (RuntimeException _) {
            return List.of();
        }
    }

    private Optional<Provider> lookupProvider(Map<String, Optional<Provider>> cache, String providerNo) {
        if (StringUtils.isBlank(providerNo)) {
            return Optional.empty();
        }
        return cache.computeIfAbsent(providerNo, number -> Optional.ofNullable(providerDao.getProvider(number)));
    }

    private boolean isActiveProvider(Map<String, Optional<Provider>> cache, String providerNo) {
        return lookupProvider(cache, providerNo)
                .filter(provider -> ACTIVE_PROVIDER_STATUS.equals(provider.getStatus()))
                .isPresent();
    }

    private String providerLabel(Map<String, Optional<Provider>> cache, String inactiveMark, String providerNo) {
        if (StringUtils.isBlank(providerNo)) {
            return "";
        }
        Optional<Provider> found = lookupProvider(cache, providerNo);
        String name = found.map(Provider::getFormattedName).orElse(providerNo);
        boolean inactive = found.isPresent() && !ACTIVE_PROVIDER_STATUS.equals(found.get().getStatus());
        return inactive ? name + inactiveMark : name;
    }
}
