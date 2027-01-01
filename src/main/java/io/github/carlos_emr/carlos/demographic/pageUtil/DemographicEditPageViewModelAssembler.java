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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026.
 * Derived from WEB-INF/jsp/demographic/edit.jsp, edit-form-personal.jsp, and edit-form-clinical.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.carlosrx.RxPageResolver;
import io.github.carlos_emr.carlos.commn.OtherIdManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.WaitingListDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.LookupList;
import io.github.carlos_emr.carlos.commn.model.LookupListItem;
import io.github.carlos_emr.carlos.commn.model.WaitingList;
import io.github.carlos_emr.carlos.commn.model.WaitingListName;
import io.github.carlos_emr.carlos.demographic.data.ProvinceNames;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles {@link DemographicEditPageViewModel} for {@code edit.jsp},
 * {@code edit-form-personal.jsp}, and {@code edit-form-clinical.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class DemographicEditPageViewModelAssembler {

    private static final String HAS_PRIMARY_KEY = "HasPrimaryCarePhysician";
    private static final String EMP_STATUS_KEY = "EmploymentStatus";

    private final SecurityInfoManager securityInfoManager;
    private final DemographicDao demographicDao;
    private final ProfessionalSpecialistDao professionalSpecialistDao;
    private final WaitingListDao waitingListDao;

    /**
     * Creates an assembler for the Master Record edit page.
     *
     * @param securityInfoManager SecurityInfoManager for section and toolbar privileges
     * @param demographicDao DemographicDao for custom roster and patient statuses
     * @param professionalSpecialistDao ProfessionalSpecialistDao for referral doctor options
     * @param waitingListDao WaitingListDao for current waiting list membership
     */
    public DemographicEditPageViewModelAssembler(
            SecurityInfoManager securityInfoManager,
            DemographicDao demographicDao,
            ProfessionalSpecialistDao professionalSpecialistDao,
            WaitingListDao waitingListDao) {
        this.securityInfoManager = securityInfoManager;
        this.demographicDao = demographicDao;
        this.professionalSpecialistDao = professionalSpecialistDao;
        this.waitingListDao = waitingListDao;
    }

    /**
     * Projects the authorized patient record, settings, and extension maps into an immutable view model.
     *
     * @param contextPath String servlet context path
     * @param locale Locale for localized gender labels
     * @param user LoggedInInfo authenticated provider
     * @param settings CarlosProperties clinic settings
     * @param demographic Demographic authorized patient entity
     * @param demoExt Map of demographic extension values
     * @param birthYear String normalized birth year
     * @param birthMonth String normalized birth month
     * @param birthDate String normalized birth day
     * @param rd String referral doctor name
     * @param rdohip String referral doctor billing number
     * @param alert String patient alert text
     * @param notes String patient notes text
     * @param usSigned String U.S. resident consent value
     * @param privacyConsent String verbal privacy consent value
     * @param informedConsent String verbal informed consent value
     * @param phuLookupList LookupList for PHU options (nullable)
     * @param selectableWaitingLists List of waiting lists offered to this provider
     * @param prov String uppercase billing region
     * @param curProviderNo String logged-in provider number
     * @param userFirstName Object logged-in user first name from session
     * @param userLastName Object logged-in user last name from session
     * @param apptProvider String optional appointment provider parameter
     * @param appointment String validated appointment ID or empty
     * @param dateString String ISO current date
     * @param noteReason String default telephone progress note reason
     * @param mobileOptimized boolean whether mobile styling applies
     * @return DemographicEditPageViewModel ready for rendering
     */
    public DemographicEditPageViewModel assemble(
            String contextPath,
            Locale locale,
            LoggedInInfo user,
            CarlosProperties settings,
            Demographic demographic,
            Map<String, String> demoExt,
            String birthYear,
            String birthMonth,
            String birthDate,
            String rd,
            String rdohip,
            String alert,
            String notes,
            String usSigned,
            String privacyConsent,
            String informedConsent,
            LookupList phuLookupList,
            List<WaitingListName> selectableWaitingLists,
            String prov,
            String curProviderNo,
            Object userFirstName,
            Object userLastName,
            String apptProvider,
            String appointment,
            String dateString,
            String noteReason,
            boolean mobileOptimized) {
        Map<String, String> ext = demoExt == null ? Map.of() : demoExt;
        String demoNo = String.valueOf(demographic.getDemographicNo());
        int demoId = demographic.getDemographicNo();
        String demoPath = contextPath + "/demographic/";

        boolean newLabelPrint = "true".equals(settings.getProperty("new_label_print"));
        String printEnvelope = newLabelPrint
                ? demoPath + "ViewPrintEnvelope?demos="
                : contextPath + "/report/GenerateEnvelopes?demos=";
        String printLbl = newLabelPrint
                ? demoPath + "ViewPrintDemoLabel?demographic_no="
                : demoPath + "printDemoLabelAction?demographic_no=";
        String printAddressLbl = newLabelPrint
                ? demoPath + "ViewPrintAddressLabel?demographic_no="
                : demoPath + "printDemoAddressLabelAction?demographic_no=";
        String printChartLbl = newLabelPrint
                ? demoPath + "ViewPrintDemoChartLabel?demographic_no="
                : demoPath + "printDemoChartLabelAction?demographic_no=";
        String printSexHealthLbl = newLabelPrint
                ? demoPath + "ViewPrintDemoChartLabel?labelName=SexualHealthClinicLabel&demographic_no="
                : demoPath + "printDemoChartLabelAction?labelName=SexualHealthClinicLabel&demographic_no=";
        String printHtmlLbl = demoPath + "ViewDemographicLabelPrintSetting?demographic_no=";
        String printLabLbl = newLabelPrint
                ? demoPath + "ViewPrintClientLabLabel?demographic_no="
                : demoPath + "printClientLabLabelAction?demographic_no=";

        String billingHistoryUrl = contextPath + "/billing/CA/ON/ViewBillingONHistory?demographic_no=" + demoNo;
        String invoiceListUrl = contextPath + "/billing/CA/BC/reprocessBill?filterPatient=true&demographicNo=" + demoNo;

        boolean hasDob = birthYear != null && !"0000".equals(birthYear)
                && birthMonth != null && !"00".equals(birthMonth)
                && birthDate != null && !"00".equals(birthDate);
        String dobDisplay = hasDob ? (birthYear + "-" + birthMonth + "-" + birthDate) : "";

        String title = StringUtils.defaultString(demographic.getTitle());
        String officialLang = StringUtils.defaultString(demographic.getOfficialLanguage());
        List<String> spokenLanguages = new ArrayList<>(Util.spokenLangProperties.getLangSorted());
        String spokenLang = Util.spokenLangProperties.correctSpelling(demographic.getSpokenLanguage());
        String province = demographic.getProvince();
        String resProvince = demographic.getResidentialProvince();
        String newsletter = StringUtils.defaultString(demographic.getNewsletter()).trim();
        if (newsletter.isEmpty()) {
            newsletter = "Unknown";
        }
        String hcType = StringUtils.defaultString(demographic.getHcType());
        ProvinceNames pNames = ProvinceNames.getInstance();
        String sin = demographic.getSin() == null || "null".equals(demographic.getSin()) ? "" : demographic.getSin();

        boolean useRefDocList = "true".equals(settings.getProperty("isMRefDocSelectList", ""));
        List<DemographicFormSupport.ReferralDoctorOption> refDocOptions = useRefDocList
                ? DemographicFormSupport.referralDoctorOptions(
                        professionalSpecialistDao.findAll(), StringUtils.defaultString(rdohip), false)
                : List.of();

        String rosterStatus = StringUtils.defaultString(demographic.getRosterStatus());
        String rosterTerminationReason = demographic.getRosterTerminationReason();
        List<DemographicFormSupport.SelectOption> terminationOptions = new ArrayList<>();
        List<String> termCodes = new ArrayList<>(Util.rosterTermReasonProperties.getTermReasonCodes());
        for (String code : termCodes) {
            terminationOptions.add(new DemographicFormSupport.SelectOption(
                    code,
                    Util.rosterTermReasonProperties.getReasonByCode(code),
                    code.equals(rosterTerminationReason)));
        }

        String healthUnit = StringUtils.trimToEmpty(ext.get("PHU"));
        String inactiveHealthUnitName = null;
        List<String> offeredHealthUnits = new ArrayList<>();
        List<DemographicFormSupport.SelectOption> phuOptions = new ArrayList<>();
        if (phuLookupList != null && phuLookupList.getItems() != null) {
            for (LookupListItem item : phuLookupList.getItems()) {
                if (item.isActive()) {
                    offeredHealthUnits.add(item.getValue());
                    phuOptions.add(new DemographicFormSupport.SelectOption(
                            item.getValue(), item.getLabel(), item.getValue().equals(healthUnit)));
                } else if (healthUnit.equals(item.getValue())) {
                    inactiveHealthUnitName = item.getLabel();
                }
            }
        }

        boolean hasHasPrimary = settings.isPropertyActive("showPrimaryCarePhysicianCheck");
        boolean hasEmpStatus = settings.isPropertyActive("showEmploymentStatus")
                || settings.isPropertyActive("showEmploymentStatusOnAddEdit");
        String hasPrimaryCarePhysician = hasHasPrimary && StringUtils.isNotBlank(ext.get(HAS_PRIMARY_KEY))
                ? ext.get(HAS_PRIMARY_KEY) : "N/A";
        String employmentStatus = hasEmpStatus && StringUtils.isNotBlank(ext.get(EMP_STATUS_KEY))
                ? ext.get(EMP_STATUS_KEY) : "N/A";

        String extNames = settings.getProperty("demographicExt");
        List<DemographicFormSupport.CustomFieldRow> customFieldRows = StringUtils.isNotBlank(extNames)
                ? DemographicFormSupport.customFieldRows(extNames, settings.getProperty("demographicExtForm"), ext)
                : List.of();

        boolean waitingListEnabled = "true".equals(settings.getProperty("DEMOGRAPHIC_WAITING_LIST"));
        String wlId = "";
        String listId = "";
        String wlNote = "";
        String wlReferralDate = "";
        if (waitingListEnabled) {
            List<WaitingList> entries = waitingListDao.search_wlstatus(demoId);
            if (entries != null && !entries.isEmpty()) {
                WaitingList entry = entries.get(0);
                wlId = entry.getId() == null ? "" : entry.getId().toString();
                listId = String.valueOf(entry.getListId());
                wlNote = StringUtils.defaultString(entry.getNote());
                wlReferralDate = ConversionUtils.toDateString(entry.getOnListSince());
                if (wlReferralDate != null && wlReferralDate.length() > 10) {
                    wlReferralDate = wlReferralDate.substring(0, 11);
                } else {
                    wlReferralDate = StringUtils.defaultString(wlReferralDate);
                }
            }
        }

        boolean meditechEnabled = settings.isPropertyActive("meditech_id");
        String meditechId = meditechEnabled
                ? StringUtils.defaultString(OtherIdManager.getDemoOtherId(demoNo, "meditech_id"))
                : "";

        String warningLevel = ext.get("rxInteractionWarningLevel");
        if (warningLevel == null) {
            warningLevel = "0";
        }
        String phonePref = ext.get("phone_preference");
        List<String> rosterStatuses = demographicDao.getRosterStatuses();
        List<String> patientStatuses = demographicDao.search_ptstatus();
        String userFullName = (userFirstName == null ? "" : userFirstName.toString())
                + " " + (userLastName == null ? "" : userLastName.toString());

        boolean inboxManagerEnabled = isPluginOn("inboxmnger", settings);
        String defaultView = settings.getProperty("default_view");
        String hospitalView = settings.getProperty("hospital_view", defaultView);

        return new DemographicEditPageViewModel(
                contextPath + "/",
                demoNo,
                StringUtils.defaultString(demographic.getProviderNo()),
                StringUtils.defaultString(curProviderNo),
                userFullName,
                StringUtils.defaultString(noteReason),
                StringUtils.defaultString(dateString),
                StringUtils.defaultString(appointment),
                StringUtils.defaultString(apptProvider),
                StringUtils.defaultString(defaultView),
                StringUtils.defaultString(hospitalView),
                RxPageResolver.prescribe(user),
                StringUtils.defaultString(prov),
                "ON".equals(prov),
                mobileOptimized,
                "true".equals(settings.getProperty("workflow_enhance")),
                settings.getProperty("clinic_no", "").startsWith("1022"),
                "true".equals(settings.getProperty("DEMOGRAPHIC_PATIENT_HEALTH_CARE_TEAM")),
                "true".equals(settings.getProperty("DEMOGRAPHIC_PATIENT_CLINIC_STATUS")),
                "true".equals(settings.getProperty("DEMOGRAPHIC_PATIENT_ROSTERING")),
                "true".equals(settings.getProperty("privateConsentEnabled")),
                settings.getBooleanProperty("USE_NEW_PATIENT_CONSENT_MODULE", "true"),
                "true".equals(settings.getProperty("FIRST_NATIONS_MODULE", "false")),
                waitingListEnabled,
                "true".equals(settings.getProperty("showSexualHealthLabel", "false")),
                inboxManagerEnabled,
                "online".equals(settings.getProperty("hcv.type", "simple")),
                "true".equals(settings.getProperty("iso3166.2.enabled", "false")),
                "true".equals(settings.getProperty("phu.hide", "false")),
                meditechEnabled,
                useRefDocList,
                hasHasPrimary,
                hasEmpStatus,
                securityInfoManager.hasPrivilege(user, "_billing", SecurityInfoManager.READ, null),
                securityInfoManager.hasPrivilege(user, "_eChart", SecurityInfoManager.READ, null),
                securityInfoManager.hasPrivilege(user, "_search", SecurityInfoManager.READ, null),
                securityInfoManager.hasPrivilege(user, "_demographic", SecurityInfoManager.WRITE, null),
                securityInfoManager.hasPrivilege(user, "_report", SecurityInfoManager.READ, null),
                securityInfoManager.hasPrivilege(user, "_admin.demographic", SecurityInfoManager.READ, null),
                StringUtils.defaultString(settings.getProperty("demographicLabelProvince")),
                StringUtils.defaultString(settings.getProperty("demographicLabelPostal")),
                StringUtils.defaultString(settings.getProperty("demographicLabelDoctor")),
                printEnvelope,
                printLbl,
                printAddressLbl,
                printChartLbl,
                printSexHealthLbl,
                printHtmlLbl,
                printLabLbl,
                billingHistoryUrl,
                invoiceListUrl,
                Demographic.ALIAS_MAX_LENGTH,
                dobDisplay,
                StringUtils.defaultString(demographic.getAgeAsOf(new Date())),
                StringUtils.defaultString(birthYear),
                StringUtils.defaultString(birthMonth),
                StringUtils.defaultString(birthDate),
                StringUtils.defaultString(demographic.getLastName()),
                StringUtils.defaultString(demographic.getFirstName()),
                StringUtils.defaultString(demographic.getMiddleNames()),
                StringUtils.defaultString(demographic.getAlias()),
                StringUtils.trimToEmpty(demographic.getPronoun()),
                title,
                StringUtils.defaultString(DemographicEditHelper.unlistedTitle(title)),
                officialLang,
                StringUtils.defaultString(DemographicEditHelper.unlistedValue(officialLang, List.of("English", "French", "Other"))),
                spokenLang,
                StringUtils.defaultString(DemographicEditHelper.unlistedValue(spokenLang, spokenLanguages)),
                spokenLanguages,
                StringUtils.trimToEmpty(demographic.getAddress()),
                StringUtils.trimToEmpty(demographic.getCity()),
                StringUtils.trimToEmpty(province),
                province == null || "OT".equals(province) || province.isEmpty() || province.length() > 2,
                DemographicFormSupport.provinceOptions(pNames, province),
                StringUtils.trimToEmpty(demographic.getPostal()),
                StringUtils.trimToEmpty(demographic.getResidentialAddress()),
                StringUtils.trimToEmpty(demographic.getResidentialCity()),
                StringUtils.trimToEmpty(resProvince),
                resProvince == null || "OT".equals(resProvince) || resProvince.isEmpty() || resProvince.length() > 2,
                DemographicFormSupport.provinceOptions(pNames, resProvince),
                StringUtils.trimToEmpty(demographic.getResidentialPostal()),
                StringUtils.trimToEmpty(demographic.getPhone()),
                StringUtils.trimToEmpty(ext.get("hPhoneExt")),
                "home".equals(phonePref),
                StringUtils.trimToEmpty(demographic.getPhone2()),
                StringUtils.trimToEmpty(ext.get("wPhoneExt")),
                "work".equals(phonePref),
                StringUtils.trimToEmpty(ext.get("demo_cell")),
                "cell".equals(phonePref),
                StringUtils.trimToEmpty(ext.get("phoneComment")),
                newsletter,
                StringUtils.defaultString(DemographicEditHelper.unlistedValue(newsletter,
                        List.of("Unknown", "No", "Paper", "Electronic"))),
                StringUtils.defaultString(ext.get("aboriginal")),
                StringUtils.defaultString(demographic.getEmail()),
                StringUtils.trimToEmpty(demographic.getGender()),
                DemographicFormSupport.genderOptions(locale, demographic.getSex()),
                StringUtils.trimToEmpty(demographic.getHin()),
                StringUtils.trimToEmpty(demographic.getVer()),
                DemographicFormSupport.dateParts(demographic.getEffDate()),
                hcType,
                StringUtils.defaultString(DemographicEditHelper.unlistedValue(hcType,
                        DemographicEditHelper.healthCardTypes(pNames))),
                DemographicFormSupport.provinceOptions(pNames, hcType),
                DemographicFormSupport.dateParts(demographic.getHcRenewDate()),
                StringUtils.defaultString(demographic.getCountryOfOrigin()),
                sin,
                StringUtils.trimToEmpty(ext.get("cytolNum")),
                StringUtils.defaultString(rd),
                StringUtils.defaultString(rdohip),
                refDocOptions,
                rosterStatus,
                rosterStatuses == null ? List.of() : rosterStatuses,
                DemographicFormSupport.dateParts(demographic.getRosterDate()),
                DemographicFormSupport.dateParts(demographic.getRosterTerminationDate()),
                StringUtils.defaultString(rosterTerminationReason),
                StringUtils.defaultString(DemographicEditHelper.unlistedValue(rosterTerminationReason, termCodes)),
                terminationOptions,
                StringUtils.defaultString(demographic.getPatientStatus()),
                patientStatuses == null ? List.of() : patientStatuses,
                DemographicFormSupport.dateParts(demographic.getPatientStatusDate()),
                healthUnit,
                StringUtils.defaultString(DemographicEditHelper.unlistedValue(healthUnit, offeredHealthUnits)),
                StringUtils.defaultString(inactiveHealthUnitName),
                phuOptions,
                StringUtils.trimToEmpty(demographic.getChartNo()),
                StringUtils.trimToEmpty(ext.get("paper_chart_archived")),
                StringUtils.trimToEmpty(ext.get("paper_chart_archived_date")),
                StringUtils.trimToEmpty(ext.get("paper_chart_archived_program")),
                DemographicFormSupport.dateParts(demographic.getDateJoined()),
                DemographicFormSupport.dateParts(demographic.getEndDate()),
                hasPrimaryCarePhysician,
                employmentStatus,
                customFieldRows,
                StringUtils.defaultString(usSigned),
                StringUtils.defaultString(ext.get("usSigned")),
                StringUtils.defaultString(privacyConsent),
                StringUtils.defaultString(informedConsent),
                meditechId,
                wlId,
                listId,
                wlNote,
                wlReferralDate,
                selectableWaitingLists != null && !selectableWaitingLists.isEmpty(),
                warningLevel,
                StringUtils.trimToEmpty(ext.get("rxInteractionWarningLevel")),
                StringUtils.defaultString(alert),
                StringUtils.defaultString(notes),
                isDisabled("last_name"),
                isDisabled("first_name"),
                isDisabled("middleNames"),
                isDisabled("title"),
                isDisabled("nameUsed"),
                isDisabled("official_lang"),
                isDisabled("spoken_lang"),
                isDisabled("address"),
                isDisabled("city"),
                isDisabled("province"),
                isDisabled("postal"),
                isDisabled("residentialAddress"),
                isDisabled("residentialCity"),
                isDisabled("residentialProvince"),
                isDisabled("residentialPostal"),
                isDisabled("phone"),
                isDisabled("hPhoneExt"),
                isDisabled("phone2"),
                isDisabled("wPhoneExt"),
                isDisabled("demo_cell"),
                isDisabled("newsletter"),
                isDisabled("aboriginal"),
                isDisabled("email"),
                isDisabled("year_of_birth"),
                isDisabled("hin"),
                isDisabled("ver"),
                isDisabled("eff_date_year"),
                isDisabled("eff_date_month"),
                isDisabled("eff_date_date"),
                isDisabled("hc_type"),
                isDisabled("hc_renew_date_year"),
                isDisabled("hc_renew_date_month"),
                isDisabled("hc_renew_date_date"),
                isDisabled("countryOfOrigin"),
                isDisabled("sin"),
                isDisabled("cytolNum"),
                isDisabled("provider_no"),
                isDisabled("nurse"),
                isDisabled("midwife"),
                isDisabled("resident"),
                isDisabled("r_doctor"),
                isDisabled("r_doctor_ohip"),
                isDisabled("roster_status"),
                isDisabled("roster_enrolled_to"),
                isDisabled("patient_status"),
                isDisabled("chart_no"),
                isDisabled("paper_chart_archived"));
    }

    private static boolean isDisabled(String fieldName) {
        return !DemographicEditHelper.getDisabled(fieldName).isEmpty();
    }

    private static boolean isPluginOn(String moduleName, CarlosProperties properties) {
        String value = properties.getProperty(moduleName, "");
        return "yes".equalsIgnoreCase(value) || "true".equalsIgnoreCase(value) || "on".equalsIgnoreCase(value);
    }
}
