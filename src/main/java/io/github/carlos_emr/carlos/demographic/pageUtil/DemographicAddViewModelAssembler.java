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
 * Derived from WEB-INF/jsp/demographic/add.jsp, add-form-personal.jsp, and add-form-clinical.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.WaitingListNameDao;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.commn.model.LookupList;
import io.github.carlos_emr.carlos.commn.model.LookupListItem;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.WaitingListName;
import io.github.carlos_emr.carlos.demographic.data.ProvinceNames;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.PhoneFieldKind;
import io.github.carlos_emr.carlos.phone.PhoneNumberParser;
import io.github.carlos_emr.carlos.phone.PhoneReadContext;
import io.github.carlos_emr.carlos.phone.PhoneReading;
import io.github.carlos_emr.carlos.phone.PhoneRoute;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.waitinglist.WaitingList;

/**
 * Assembles {@link DemographicAddViewModel} for the patient registration page and its fragments.
 *
 * @since 2027-01-01
 */
@Service
public class DemographicAddViewModelAssembler {

    private static final List<String> APPOINTMENT_FORWARD_FIELDS = List.of(
            "fromAppt", "originalPage", "bFirstDisp", "provider_no", "start_time", "end_time",
            "duration", "year", "month", "day", "appointment_date", "notes", "reason",
            "location", "resources", "type", "style", "billing", "status", "createdatetime",
            "creator", "remarks");

    private final SecurityInfoManager securityInfoManager;
    private final DemographicDao demographicDao;
    private final WaitingListNameDao waitingListNameDao;
    private final EFormDao eFormDao;
    private final ProgramManager2 programManager2;
    private final ProfessionalSpecialistDao professionalSpecialistDao;
    private final LookupListManager lookupListManager;

    /**
     * Creates an assembler for the registration form.
     *
     * @param securityInfoManager SecurityInfoManager to check {@code _search} privilege
     * @param demographicDao DemographicDao for roster and patient statuses
     * @param waitingListNameDao WaitingListNameDao for waiting list options
     * @param eFormDao EFormDao for optional registration intake eForm
     * @param programManager2 ProgramManager2 for privacy consent program checks
     * @param professionalSpecialistDao ProfessionalSpecialistDao for referral doctor options
     * @param lookupListManager LookupListManager for PHU options
     */
    public DemographicAddViewModelAssembler(
            SecurityInfoManager securityInfoManager,
            DemographicDao demographicDao,
            WaitingListNameDao waitingListNameDao,
            EFormDao eFormDao,
            ProgramManager2 programManager2,
            ProfessionalSpecialistDao professionalSpecialistDao,
            LookupListManager lookupListManager) {
        this.securityInfoManager = securityInfoManager;
        this.demographicDao = demographicDao;
        this.waitingListNameDao = waitingListNameDao;
        this.eFormDao = eFormDao;
        this.programManager2 = programManager2;
        this.professionalSpecialistDao = professionalSpecialistDao;
        this.lookupListManager = lookupListManager;
    }

    /**
     * Assembles all display data for {@code add.jsp}, {@code add-form-personal.jsp}, and
     * {@code add-form-clinical.jsp}.
     *
     * @param request HttpServletRequest supplying prefill, search, and retry parameters
     * @param user LoggedInInfo for the authenticated provider
     * @param settings CarlosProperties active clinic settings
     * @param prov String uppercase billing region
     * @param defaultCity String default city
     * @param hcType String default health card type
     * @param defaultProvince String default mailing/residential province
     * @param defaultSex String default sex code
     * @param phonePrefix String clinic home phone prefix
     * @param today String ISO date string
     * @param doctors List of active doctors
     * @param nurses List of active nurses
     * @param midwives List of active midwives
     * @return DemographicAddViewModel ready for rendering
     */
    public DemographicAddViewModel assemble(
            HttpServletRequest request,
            LoggedInInfo user,
            CarlosProperties settings,
            String prov,
            String defaultCity,
            String hcType,
            String defaultProvince,
            String defaultSex,
            String phonePrefix,
            String today,
            List<Provider> doctors,
            List<Provider> nurses,
            List<Provider> midwives) {
        HttpSession session = request.getSession(false);
        Locale locale = request.getLocale();
        boolean canSearch = user != null
                && securityInfoManager.hasPrivilege(user, "_search", SecurityInfoManager.READ, null);

        String labPhone = request.getParameter("prefill_phone");
        boolean fromLab = labPhone != null && !labPhone.isEmpty();
        String shownHome = fromLab ? labPhone : StringUtils.defaultString(phonePrefix);
        if (fromLab) {
            PhoneReading reading = PhoneNumberParser.read(labPhone,
                    PhoneReadContext.of(PhoneFieldKind.PATIENT_PHONE, PhoneRoute.FORM));
            if (reading.outcome() != PhoneReading.Outcome.REFUSED && !reading.markedPreferred()) {
                shownHome = reading.number().toString();
            }
        }
        String phoneBinding = fromLab ? "lab" : "clinic:" + shownHome;
        String submissionToken = null;
        if (request.getAttribute("phoneMessagesByInput") != null) {
            submissionToken = request.getParameter(FormSubmissionGuard.PARAMETER);
            if (submissionToken != null && !submissionToken.isBlank()) {
                phoneBinding = request.getParameter("homePhoneBinding");
            }
        }
        if ((submissionToken == null || submissionToken.isBlank()) && session != null) {
            submissionToken = FormSubmissionGuard.issue(
                    session, FormSubmissionGuard.Scope.DEMOGRAPHIC_ADD, phoneBinding);
        }
        request.setAttribute("shownHomePhone", shownHome);

        String searchMode = request.getParameter("search_mode");
        String keyword = request.getParameter("keyword");
        String lastNameVal = "";
        String firstNameVal = "";
        String chartNoVal = "";
        if (searchMode != null && keyword != null) {
            if ("search_name".equals(searchMode)) {
                int commaIdx = keyword.indexOf(',');
                if (commaIdx == -1) {
                    lastNameVal = keyword.trim();
                } else if (commaIdx == keyword.length() - 1) {
                    lastNameVal = keyword.substring(0, keyword.length() - 1).trim();
                } else {
                    lastNameVal = keyword.substring(0, commaIdx).trim();
                    firstNameVal = keyword.substring(commaIdx + 1).trim();
                }
            } else if ("search_chart_no".equals(searchMode)) {
                chartNoVal = keyword;
            }
        }
        String prefillLast = StringUtils.defaultString(request.getParameter("prefill_last_name"));
        String prefillFirst = StringUtils.defaultString(request.getParameter("prefill_first_name"));
        if (!prefillLast.isEmpty()) {
            lastNameVal = prefillLast;
        }
        if (!prefillFirst.isEmpty()) {
            firstNameVal = prefillFirst;
        }

        String prefillAddress = StringUtils.defaultString(request.getParameter("prefill_address"));
        String prefillCity = StringUtils.defaultString(request.getParameter("prefill_city"));
        String prefillProvince = StringUtils.defaultString(request.getParameter("prefill_province"));
        String prefillPostal = StringUtils.defaultString(request.getParameter("prefill_postal"));
        String prefillSex = StringUtils.defaultString(request.getParameter("prefill_sex")).toUpperCase(Locale.ROOT);
        String prefillYear = StringUtils.defaultString(request.getParameter("prefill_year_of_birth"));
        String prefillMonth = StringUtils.defaultString(request.getParameter("prefill_month_of_birth"));
        String prefillDay = StringUtils.defaultString(request.getParameter("prefill_date_of_birth"));
        String prefillDob = (!prefillYear.isEmpty() && !prefillMonth.isEmpty() && !prefillDay.isEmpty())
                ? prefillYear + "-" + StringUtils.leftPad(prefillMonth, 2, '0')
                + "-" + StringUtils.leftPad(prefillDay, 2, '0')
                : "";
        String prefillHin = StringUtils.defaultString(request.getParameter("prefill_hin"));
        String prefillVer = StringUtils.defaultString(request.getParameter("prefill_ver"));
        String prefillHcType = StringUtils.defaultString(request.getParameter("prefill_hc_type"));

        String selectedProvince = prefillProvince.isEmpty() ? StringUtils.defaultString(defaultProvince) : prefillProvince;
        String safeHcType = StringUtils.defaultString(hcType);
        String selectedHcType = prefillHcType.isEmpty() ? safeHcType : prefillHcType;
        String effectiveSex = prefillSex.isEmpty() ? StringUtils.defaultString(defaultSex) : prefillSex;

        ProvinceNames pNames = ProvinceNames.getInstance();
        boolean isoEnabled = "true".equals(settings.getProperty("iso3166.2.enabled", "false"));
        boolean workflowEnhanced = "true".equals(settings.getProperty("workflow_enhance"));
        boolean skipPostal = !"false".equals(settings.getProperty("skip_postal_code_validation", "false"));
        boolean privateConsentEnabled = "true".equals(settings.getProperty("privateConsentEnabled"));
        boolean showProgramConsents = privateConsentEnabled && isProgramConsentEnabled(settings, user);
        boolean useNewConsent = privateConsentEnabled
                && settings.getBooleanProperty("USE_NEW_PATIENT_CONSENT_MODULE", "true");
        boolean firstNationsEnabled = "true".equals(settings.getProperty("FIRST_NATIONS_MODULE", "false"));
        boolean useRefDocList = "true".equals(settings.getProperty("isMRefDocSelectList", ""));

        List<DemographicFormSupport.ReferralDoctorOption> refDocOptions = useRefDocList
                ? DemographicFormSupport.referralDoctorOptions(professionalSpecialistDao.findAll(), "", true)
                : List.of();

        List<DemographicFormSupport.SelectOption> phuOptions = new ArrayList<>();
        boolean phuAvailable = false;
        String defaultPhu = settings.getProperty("default_phu");
        LookupList phuList = lookupListManager.findLookupListByName(user, "phu");
        if (phuList != null && phuList.getItems() != null) {
            phuAvailable = true;
            for (LookupListItem item : phuList.getItems()) {
                if (item.isActive()) {
                    phuOptions.add(new DemographicFormSupport.SelectOption(
                            item.getValue(), item.getLabel(), item.getValue().equals(defaultPhu)));
                }
            }
        }

        boolean waitingListAvailable = new WaitingList(waitingListNameDao).getFound();
        List<DemographicFormSupport.SelectOption> waitingLists = new ArrayList<>();
        ProviderPreference pref = session == null ? null
                : (ProviderPreference) session.getAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE);
        if (pref != null) {
            List<WaitingListName> names = waitingListNameDao.findCurrentByGroup(pref.getMyGroupNo());
            if (names != null) {
                for (WaitingListName wln : names) {
                    waitingLists.add(new DemographicFormSupport.SelectOption(
                            wln.getId().toString(), wln.getName(), false));
                }
            }
        }

        Integer intakeEformId = null;
        List<EForm> intakeForms = eFormDao.getEfromInGroupByGroupName("Registration Intake");
        if (intakeForms != null && intakeForms.size() == 1) {
            intakeEformId = intakeForms.get(0).getId();
        }

        List<DemographicAddViewModel.HiddenField> apptHidden = new ArrayList<>();
        for (String name : APPOINTMENT_FORWARD_FIELDS) {
            apptHidden.add(new DemographicAddViewModel.HiddenField(
                    name, StringUtils.defaultString(request.getParameter(name))));
        }

        List<DemographicFormSupport.CustomFieldRow> customFieldRows = settings.getProperty("demographicExt") != null
                ? DemographicFormSupport.customFieldRows(
                        settings.getProperty("demographicExt"),
                        settings.getProperty("demographicExtForm"),
                        null)
                : List.of();

        List<String> rosterStatuses = demographicDao.getRosterStatuses();
        List<String> patientStatuses = demographicDao.search_ptstatus();

        return new DemographicAddViewModel(
                canSearch,
                StringUtils.defaultString(phoneBinding),
                FormSubmissionGuard.PARAMETER,
                StringUtils.defaultString(submissionToken),
                StringUtils.defaultString(shownHome),
                workflowEnhanced,
                isoEnabled,
                skipPostal,
                StringUtils.defaultString(settings.getProperty("demographicLabelProvince")),
                StringUtils.defaultString(settings.getProperty("demographicLabelPostal")),
                StringUtils.defaultString(settings.getProperty("demographicLabelDoctor")),
                "ON".equals(prov),
                StringUtils.defaultString(today),
                lastNameVal,
                firstNameVal,
                chartNoVal,
                prefillAddress,
                prefillCity.isEmpty() ? StringUtils.defaultString(defaultCity) : prefillCity,
                prefillProvince,
                prefillPostal,
                prefillDob,
                prefillYear,
                prefillMonth,
                prefillDay,
                prefillHin,
                prefillVer,
                "en".equals(locale.getLanguage()),
                "fr".equals(locale.getLanguage()),
                selectedProvince.isEmpty() || "OT".equals(selectedProvince),
                StringUtils.defaultString(defaultProvince).isEmpty() || "OT".equals(defaultProvince),
                safeHcType.isEmpty() || "OT".equals(safeHcType),
                new ArrayList<>(Util.spokenLangProperties.getLangSorted()),
                DemographicFormSupport.provinceOptions(pNames, selectedProvince),
                DemographicFormSupport.provinceOptions(pNames, pNames.isDefined() ? defaultProvince : selectedProvince),
                DemographicFormSupport.provinceOptions(pNames, pNames.isDefined() ? safeHcType : selectedHcType),
                DemographicFormSupport.genderOptions(locale, effectiveSex),
                privateConsentEnabled,
                showProgramConsents,
                useNewConsent,
                firstNationsEnabled,
                toProviderOptions(doctors),
                toProviderOptions(nurses),
                toProviderOptions(midwives),
                useRefDocList,
                refDocOptions,
                rosterStatuses == null ? List.of() : rosterStatuses,
                patientStatuses == null ? List.of() : patientStatuses,
                phuOptions,
                phuAvailable,
                settings.isPropertyActive("showPrimaryCarePhysicianCheck"),
                settings.isPropertyActive("showEmploymentStatus"),
                customFieldRows,
                waitingListAvailable,
                waitingLists,
                intakeEformId,
                apptHidden);
    }

    private boolean isProgramConsentEnabled(CarlosProperties settings, LoggedInInfo user) {
        String[] programIds = settings.getProperty("privateConsentPrograms", "").split(",");
        ProgramProvider current = programManager2.getCurrentProgramInDomain(user, user.getLoggedInProviderNo());
        if (current == null || current.getProgramId() == null) {
            return false;
        }
        String currentId = current.getProgramId().toString();
        for (String programId : programIds) {
            if (programId.equals(currentId)) {
                return true;
            }
        }
        return false;
    }

    private static List<DemographicFormSupport.SelectOption> toProviderOptions(List<Provider> providers) {
        List<DemographicFormSupport.SelectOption> options = new ArrayList<>();
        if (providers != null) {
            for (Provider provider : providers) {
                options.add(new DemographicFormSupport.SelectOption(
                        provider.getProviderNo(), provider.getFormattedName(), false));
            }
        }
        return options;
    }
}
