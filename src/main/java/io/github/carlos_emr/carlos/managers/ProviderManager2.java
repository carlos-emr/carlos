/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

package io.github.carlos_emr.carlos.managers;
import io.github.carlos_emr.carlos.phone.MachinePhoneInput;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.casemgmt.model.ProviderExt;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderExtDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference.QuickLink;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.model.ProviderSettings;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.log.LogAction;

@Service
public class ProviderManager2 {
    private static Logger logger = MiscUtils.getLogger();


    @Autowired
    private ProviderDao providerDao;

    @Autowired
    private PropertyDao propertyDao;

    @Autowired
    private ProviderPreferenceDao providerPreferenceDao;

    @Autowired
    private ProviderExtDao providerExtDao;

    @Autowired
	private SecurityInfoManager securityInfoManager;

    public List<Provider> getProviders(LoggedInInfo loggedInInfo, Boolean active) {
        List<Provider> results = null;

        if (active == null) results = providerDao.getProviders();
        else results = providerDao.getProviders(active);

        return (results);
    }

    public Provider getProvider(LoggedInInfo loggedInInfo, String providerNo) {

        Provider result = providerDao.getProvider(providerNo);

        return (result);
    }

    public Provider getProviderIfActive(@SuppressWarnings("unused") LoggedInInfo loggedInInfo, String providerNo) {
        Provider activeProvider = null;
        List<Provider> activeProviderList = providerDao.getActiveProvider(providerNo);
        // This should return a single result or null. Multiple results return null because
        // duplicate providers cannot exist.
        if (activeProviderList != null && activeProviderList.size() == 1) {
            activeProvider = activeProviderList.get(0);
        }
        return activeProvider;
    }

    public List<Provider> getProvidersByIds(LoggedInInfo loggedInInfo, List<String> ids) {
        List<Provider> results = new ArrayList<Provider>();
        for (String id : ids) {
            results.add(getProvider(loggedInInfo, id));
        }
        return results;
    }

    public List<Property> getProviderProperties(LoggedInInfo loggedInInfo, String providerNo, String propertyName) {
        List<Property> results = propertyDao.findByNameAndProvider(propertyName, providerNo);

        return (results);
    }

    /*
     * Format is LastName[,FirstName]
     */
    public List<Provider> searchProviderByNames(LoggedInInfo loggedInInfo, String searchString, int startIndex, int itemsToReturn) {

        List<Provider> results = providerDao.searchProviderByNamesString(searchString, startIndex, itemsToReturn);

        if (logger.isDebugEnabled()) {
            logger.debug("searchProviderByNames, searchString=" + searchString + ", result.size=" + results.size());
        }

        return (results);
    }

    public List<Provider> search(LoggedInInfo loggedInInfo, String term, boolean active, int startIndex, int itemsToReturn) {

        List<Provider> results = providerDao.search(term, active, startIndex, itemsToReturn);

        if (logger.isDebugEnabled()) {
            logger.debug("search, active=" + active + ", term=" + term + " result.size=" + results.size());
        }

        return (results);
    }

    public List<String> getActiveTeams(LoggedInInfo loggedInInfo) {
        return providerDao.getActiveTeams();
    }

    public ProviderSettings getProviderSettings(LoggedInInfo loggedInInfo, String providerNo) {
        ProviderSettings settings = new ProviderSettings();

        ProviderPreference pp = providerPreferenceDao.find(providerNo);
        if (pp == null) {
            pp = new ProviderPreference();
        }

        ProviderExt providerExt = providerExtDao.find(providerNo);
        if (providerExt == null) {
            providerExt = new ProviderExt();
        }

        Map<String, Property> map = new HashMap<String, Property>();
        for (Property prop : propertyDao.findByProvider(providerNo)) {
            if (io.github.carlos_emr.carlos.phone.PhoneFields.isContactKey("property", prop.getName())) {
                map.merge(prop.getName(), prop, (a, b) -> a.getId() != null && b.getId() != null
                        && b.getId() < a.getId() ? b : a);
            } else map.put(prop.getName(), prop);
        }

        if (map.get("recentPatients") != null) {
            settings.setRecentPatients(map.get("recentPatients").getValue());
        }

        if (map.get("rxAddress") != null) {
            settings.setRxAddress(map.get("rxAddress").getValue());
        }
        if (map.get("rxCity") != null) {
            settings.setRxCity(map.get("rxCity").getValue());
        }
        if (map.get("rxProvince") != null) {
            settings.setRxProvince(map.get("rxProvince").getValue());
        }
        if (map.get("rxPostal") != null) {
            settings.setRxPostal(map.get("rxPostal").getValue());
        }
        if (map.get("rxPhone") != null) {
            settings.setRxPhone(map.get("rxPhone").getValue());
        }
        if (map.get("faxnumber") != null) {
            settings.setFaxNumber(map.get("faxnumber").getValue());
        }

        if (map.get("workload_management") != null) {
            settings.setWorkloadManagement(map.get("workload_management").getValue());
        }

        if (map.get("provider_for_tickler_warning") != null) {
            settings.setTicklerWarningProvider(map.get("provider_for_tickler_warning").getValue());
        }

        if (map.get("rx_show_patient_dob") != null) {
            settings.setShowPatientDob("yes".equals(map.get("rx_show_patient_dob").getValue()) ? true : false);
        }

        if (map.get("rx_default_quantity") != null) {
            settings.setRxDefaultQuantity(map.get("rx_default_quantity").getValue());
        }
        if (map.get("rx_page_size") != null) {
            settings.setRxPageSize(map.get("rx_page_size").getValue());
        }
        if (map.get("rxInteractionWarningLevel") != null) {
            settings.setRxInteractionWarningLevel(map.get("rxInteractionWarningLevel").getValue());
        }
        if (map.get("HC_Type") != null) {
            settings.setDefaultHcType(map.get("HC_Type").getValue());
        }
        if (map.get("default_sex") != null) {
            settings.setDefaultSex(map.get("default_sex").getValue());
        }

        if (map.get("consultation_time_period_warning") != null) {
            settings.setConsultationTimePeriodWarning(map.get("consultation_time_period_warning").getValue());
        }
        if (map.get("consultation_team_warning") != null) {
            settings.setConsultationTeamWarning(map.get("consultation_team_warning").getValue());
        }
        if (map.get("consultation_req_paste_fmt") != null) {
            settings.setConsultationPasteFormat(map.get("consultation_req_paste_fmt").getValue());
        }
        if (map.get("consultation_letterheadname_default") != null) {
            settings.setConsultationLetterHeadNameDefault(map.get("consultation_letterheadname_default").getValue());
        }
        if (map.get("edoc_browser_in_document_report") != null) {
            settings.setDocumentBrowserInDocumentReport("yes".equals(map.get("edoc_browser_in_document_report").getValue()) ? true : false);
        }
        if (map.get("edoc_browser_in_master_file") != null) {
            settings.setDocumentBrowserInMasterFile("yes".equals(map.get("edoc_browser_in_master_file").getValue()) ? true : false);
        }

        if (map.get("cpp_single_line") != null) {
            settings.setCppSingleLine("yes".equals(map.get("cpp_single_line").getValue()) ? true : false);
        }

        //custom summary display
        //NEW
		/*
		if(map.get("summary.item.custom.display") != null) {
			settings.setSummaryItemCustomDisplay("on".equals(map.get("summary.item.custom.display").getValue())?true:false);
		}
		*/

        //OLD
        //cpp.pref.enable - use for now so changes in the new to hide or display cpp items reflect in the encounter as well as new ui
        //if this =on then enabled other wise disabled
        if (map.get("cpp.pref.enable") != null) {
            settings.setSummaryItemCustomDisplay("on".equals(map.get("cpp.pref.enable").getValue()) ? true : false);
        }


        //.position exists -> value blank = disable  --in the old ui if cpp.pref.enabled is "on" then changing the position to "None" sets the value to "" hides the CPP item
        //.position exists -> value off = disable
        //except for cpp.pref.enable if the absence of the property in the db the UI should display "true" or "Enable" for .position.
        if (map.get(PreferenceManagerImpl.ONGOING_POS) != null) {
            settings.setCppDisplayOngoingConcerns("on".equals(map.get(PreferenceManagerImpl.ONGOING_POS).getValue()) ? true : false);
        } else if (map.get(PreferenceManagerImpl.OLD_ONGOING_CONCERNS_POS) != null) {
            settings.setCppDisplayOngoingConcerns(!"".equals(map.get(PreferenceManagerImpl.OLD_ONGOING_CONCERNS_POS).getValue()) ? true : false);
        } else {
            settings.setCppDisplayOngoingConcerns(true);
        }
        if (map.get(PreferenceManagerImpl.ONGOING_START_DATE) != null) {
            settings.setCppOngoingConcernsStartDate("on".equals(map.get(PreferenceManagerImpl.ONGOING_START_DATE).getValue()) ? true : false);
        }
        if (map.get(PreferenceManagerImpl.ONGOING_RES_DATE) != null) {
            settings.setCppOngoingConcernsResDate("on".equals(map.get(PreferenceManagerImpl.ONGOING_RES_DATE).getValue()) ? true : false);
        }
        if (map.get(PreferenceManagerImpl.ONGOING_PROBLEM_STATUS) != null) {
            settings.setCppOngoingConcernsProblemStatus("on".equals(map.get(PreferenceManagerImpl.ONGOING_PROBLEM_STATUS).getValue()) ? true : false);
        }

        /*
         *
         * if .position dosen't exist = on
         * if .position exists and not equal "" = on
         * ignore the R* position eg: R1I1 R1I2 R2I1 R2I2
         *
         * so setting position in old ui will have no effect on the new ui
         * and when setting position in new ui it will have no effect on the old ui
         *
         */
        if (map.get(PreferenceManagerImpl.MED_HX_POS) != null) {
            settings.setCppDisplayMedHx("on".equals(map.get(PreferenceManagerImpl.MED_HX_POS).getValue()) ? true : false);
        } else if (map.get(PreferenceManagerImpl.OLD_MEDICAL_HISTORY_POS) != null) {
            settings.setCppDisplayMedHx(!"".equals(map.get(PreferenceManagerImpl.OLD_MEDICAL_HISTORY_POS).getValue()) ? true : false);
        } else {
            settings.setCppDisplayMedHx(true);
        }
        if (map.get(PreferenceManagerImpl.MED_HX_START_DATE) != null) {
            settings.setCppMedHxStartDate("on".equals(map.get(PreferenceManagerImpl.MED_HX_START_DATE).getValue()) ? true : false);
        }
        if (map.get(PreferenceManagerImpl.MED_HX_RES_DATE) != null) {
            settings.setCppMedHxResDate("on".equals(map.get(PreferenceManagerImpl.MED_HX_RES_DATE).getValue()) ? true : false);
        }
        if (map.get(PreferenceManagerImpl.MED_HX_TREATMENT) != null) {
            settings.setCppMedHxTreatment("on".equals(map.get(PreferenceManagerImpl.MED_HX_TREATMENT).getValue()) ? true : false);
        }
        if (map.get(PreferenceManagerImpl.MED_HX_PROCEDURE_DATE) != null) {
            settings.setCppMedHxProcedureDate("on".equals(map.get(PreferenceManagerImpl.MED_HX_PROCEDURE_DATE).getValue()) ? true : false);
        }

        if (map.get(PreferenceManagerImpl.SOC_HX_POS) != null) {
            settings.setCppDisplaySocialHx("on".equals(map.get(PreferenceManagerImpl.SOC_HX_POS).getValue()) ? true : false);
        } else if (map.get(PreferenceManagerImpl.OLD_SOCIAL_HISTORY_POS) != null) {
            settings.setCppDisplaySocialHx(!"".equals(map.get(PreferenceManagerImpl.OLD_SOCIAL_HISTORY_POS).getValue()) ? true : false);
        } else {
            settings.setCppDisplaySocialHx(true);
        }

        if (map.get(PreferenceManagerImpl.SOC_HX_START_DATE) != null) {
            settings.setCppSocialHxStartDate("on".equals(map.get(PreferenceManagerImpl.SOC_HX_START_DATE).getValue()) ? true : false);
        }
        if (map.get(PreferenceManagerImpl.SOC_HX_RES_DATE) != null) {
            settings.setCppSocialHxResDate("on".equals(map.get(PreferenceManagerImpl.SOC_HX_RES_DATE).getValue()) ? true : false);
        }

        if (map.get(PreferenceManagerImpl.REMINDERS_POS) != null) {
            settings.setCppDisplayReminders("on".equals(map.get(PreferenceManagerImpl.REMINDERS_POS).getValue()) ? true : false);
        } else if (map.get(PreferenceManagerImpl.OLD_REMINDERS_POS) != null) {
            settings.setCppDisplayReminders(!"".equals(map.get(PreferenceManagerImpl.OLD_REMINDERS_POS).getValue()) ? true : false);
        } else {
            settings.setCppDisplayReminders(true);
        }
        if (map.get(PreferenceManagerImpl.REMINDERS_START_DATE) != null) {
            settings.setCppRemindersStartDate("on".equals(map.get(PreferenceManagerImpl.REMINDERS_START_DATE).getValue()) ? true : false);
        }
        if (map.get(PreferenceManagerImpl.REMINDERS_RES_DATE) != null) {
            settings.setCppRemindersResDate("on".equals(map.get(PreferenceManagerImpl.REMINDERS_RES_DATE).getValue()) ? true : false);
        }

        if (map.get(PreferenceManagerImpl.PREVENTION_POS) != null) {
            settings.setSummaryItemDisplayPreventions("on".equals(map.get(PreferenceManagerImpl.PREVENTION_POS).getValue()) ? true : false);
        } else {
            settings.setSummaryItemDisplayPreventions(true);
        }
        if (map.get(PreferenceManagerImpl.FAM_HX_POS) != null) {
            settings.setSummaryItemDisplayFamHx("on".equals(map.get(PreferenceManagerImpl.FAM_HX_POS).getValue()) ? true : false);
        } else {
            settings.setSummaryItemDisplayFamHx(true);
        }
        if (map.get(PreferenceManagerImpl.RISK_FACTORS_POS) != null) {
            settings.setSummaryItemDisplayRiskFactors("on".equals(map.get(PreferenceManagerImpl.RISK_FACTORS_POS).getValue()) ? true : false);
        } else {
            settings.setSummaryItemDisplayRiskFactors(true);
        }
        if (map.get(PreferenceManagerImpl.ALLERGIES_POS) != null) {
            settings.setSummaryItemDisplayAllergies("on".equals(map.get(PreferenceManagerImpl.ALLERGIES_POS).getValue()) ? true : false);
        } else {
            settings.setSummaryItemDisplayAllergies(true);
        }

        if (map.get(PreferenceManagerImpl.MEDS_POS) != null) {
            settings.setSummaryItemDisplayMeds("on".equals(map.get(PreferenceManagerImpl.MEDS_POS).getValue()) ? true : false);
        } else {
            settings.setSummaryItemDisplayMeds(true);
        }
        if (map.get(PreferenceManagerImpl.OTHER_MEDS_POS) != null) {
            settings.setSummaryItemDisplayOtherMeds("on".equals(map.get(PreferenceManagerImpl.OTHER_MEDS_POS).getValue()) ? true : false);
        } else {
            settings.setSummaryItemDisplayOtherMeds(true);
        }
        if (map.get(PreferenceManagerImpl.ASSESSMENTS_POS) != null) {
            settings.setSummaryItemDisplayAssessments("on".equals(map.get(PreferenceManagerImpl.ASSESSMENTS_POS).getValue()) ? true : false);
        } else {
            settings.setSummaryItemDisplayAssessments(true);
        }

        if (map.get(PreferenceManagerImpl.INCOMING_POS) != null) {
            settings.setSummaryItemDisplayIncoming("on".equals(map.get(PreferenceManagerImpl.INCOMING_POS).getValue()) ? true : false);
        } else {
            settings.setSummaryItemDisplayIncoming(true);
        }

        if (map.get(PreferenceManagerImpl.DS_SUPPORT_POS) != null) {
            settings.setSummaryItemDisplayDsSupport("on".equals(map.get(PreferenceManagerImpl.DS_SUPPORT_POS).getValue()) ? true : false);
        } else {
            settings.setSummaryItemDisplayDsSupport(true);
        }

        if (map.get("cme_note_date") != null) {
            settings.setCmeNoteDate(map.get("cme_note_date").getValue());
        }

        if (map.get("cme_note_format") != null) {
            settings.setCmeNoteFormat("yes".equals(map.get("cme_note_format").getValue()) ? true : false);
        }

        if (map.get("quickChartsize") != null) {
            settings.setQuickChartSize(map.get("quickChartsize").getValue());
        }

        if (map.get("encounterWindowWidth") != null) {
            settings.setEncounterWindowWidth(map.get("encounterWindowWidth").getValue());
        }
        if (map.get("encounterWindowHeight") != null) {
            settings.setEncounterWindowHeight(map.get("encounterWindowHeight").getValue());
        }
        if (map.get("encounterWindowMaximize") != null) {
            settings.setEncounterWindowMaximize("yes".equals(map.get("encounterWindowMaximize").getValue()) ? true : false);
        }
        if (map.get("favourite_eform_group") != null) {
            settings.setFavoriteFormGroup(map.get("favourite_eform_group").getValue());
        }

        if (map.get("lab_ack_comment") != null) {
            settings.setDisableCommentOnAck("yes".equals(map.get("lab_ack_comment").getValue()) ? true : false);
        }

        if (map.get("dashboard_share") != null) {
            settings.setDashboardShare("Y".equals(map.get("dashboard_share").getValue()) || "true".equals(map.get("dashboard_share").getValue()));
        }

        if (map.get("hide_old_echart_link_in_appointment") != null) {
            settings.setHideOldEchartLinkInAppointment("Y".equals(map.get("hide_old_echart_link_in_appointment").getValue()));
        }
		/*
		if(settings.getFavoriteFormGroup()==null) {
			settings.setFavoriteFormGroup("");
		}
		*/

        settings.setNewTicklerWarningWindow(pp.getNewTicklerWarningWindow());

        settings.setStartHour(pp.getStartHour());
        settings.setEndHour(pp.getEndHour());
        settings.setPeriod(pp.getEveryMin());
        settings.setGroupNo(pp.getMyGroupNo());
        settings.setAppointmentScreenLinkNameDisplayLength(pp.getAppointmentScreenLinkNameDisplayLength());

        if (pp.getAppointmentScreenForms() != null) {
            settings.setAppointmentScreenForms(pp.getAppointmentScreenForms());
        }

        if (pp.getAppointmentScreenEForms() != null) {
            Collection<ProviderPreference.EformLink> appointmentScreenEForms = pp.getAppointmentScreenEForms();
            settings.setAppointmentScreenEforms(appointmentScreenEForms);
        }

        if (pp.getAppointmentScreenQuickLinks() != null) {
            for (QuickLink ql : pp.getAppointmentScreenQuickLinks()) {
                io.github.carlos_emr.carlos.managers.model.QuickLink qt = new io.github.carlos_emr.carlos.managers.model.QuickLink();
                qt.setName(ql.getName());
                qt.setUrl(ql.getUrl());
                settings.getAppointmentScreenQuickLinks().add(qt);
            }
        }

        settings.setDefaultServiceType(pp.getDefaultServiceType());
        settings.setDefaultDxCode(pp.getDefaultDxCode());

        settings.setDefaultDoNotDeleteBilling(pp.getDefaultDoNotDeleteBilling() == 1 ? true : false);

        settings.setPrintQrCodeOnPrescription(pp.isPrintQrCodeOnPrescriptions());

        settings.setDefaultPmm("enabled".equals(pp.getDefaultCaisiPmm()));

        //from ProviderExt
        settings.setSignature(providerExt.getSignature());


        return settings;
    }

    /** Change the lowest-id row and its exact number duplicates, preserving conflicting rows. */
    private void saveContactSetting(Map<String, Property> map, List<Property> properties,
                                    String key, String providerNo, String sent) {
        var first = getMappedOrNewProperty(map, key, providerNo);
        map.remove(key); // the non-contact merge loop must not insert it again
        String previous = first.valueAsNumber().stored();
        var input = MachinePhoneInput.read("property", key, previous, sent);
        if (!input.changed()) return;
        var rows = new java.util.ArrayList<Property>();
        rows.add(first);
        for (var candidate : properties) {
            if (candidate != first && key.equals(candidate.getName())
                    && io.github.carlos_emr.carlos.phone.PhoneColumn.unchanged(previous,
                    candidate.valueAsNumber().stored(), input.field().kind())) rows.add(candidate);
        }
        var originals = new java.util.ArrayList<PhoneOriginalRow>();
        for (var row : rows) {
            row.setValue(input.normalized());
            if (row.getId() == null) propertyDao.persist(row);
            else propertyDao.merge(row);
            input.archive(originals, row.getId(), row.getValue() == null ? null : row.valueAsNumber().stored(), false);
        }
        if (!originals.isEmpty()) io.github.carlos_emr.carlos.utility.SpringUtils.getBean(PhoneOriginalDao.class)
                .save(originals, first.getId().toString());
    }

    private Property getMappedOrNewProperty(Map<String, Property> map, String key, String providerNo) {
        if (map.get(key) != null) {
            return map.get(key);
        } else {
            Property p = new Property();
            p.setProviderNo(providerNo);
            p.setName(key);
            map.put(p.getName(), p);

            return p;
        }
    }

    /**
     * Updates settings for the authenticated provider and records a sanitized audit entry.
     *
     * <p>The target must match the provider identity from {@code loggedInInfo}. This
     * manager-level check mirrors the REST endpoint as defense in depth; cross-provider
     * administration requires a separate explicit endpoint.</p>
     *
     * @param loggedInInfo authenticated caller identity
     * @param providerNo provider whose settings are being updated
     * @param settings new provider settings
     * @throws SecurityException when the caller is missing or targets another provider
     * @since 2026-07-21
     */
    public void updateProviderSettings(LoggedInInfo loggedInInfo, String providerNo, ProviderSettings settings) {
        if (settings == null || !io.github.carlos_emr.carlos.utility.AppointmentQuickLinks.valid(
                settings.getAppointmentScreenQuickLinks())) {
            throw new IllegalArgumentException("Invalid appointment quick link");
        }
        String warningPeriod = io.github.carlos_emr.carlos.utility.ConsultationWarningPeriod
                .normalized(settings.getConsultationTimePeriodWarning());

        // Defense in depth: keep the self-only authorization rule with the operation so
        // a future non-REST caller cannot bypass the ProviderService endpoint guard.
        // Cross-provider editing belongs behind a separate explicit admin endpoint.
        String currentProviderNo = loggedInInfo != null ? loggedInInfo.getLoggedInProviderNo() : null;
        if (providerNo == null || !providerNo.equals(currentProviderNo)) {
            throw new SecurityException("provider settings may only be saved for the authenticated provider");
        }

        ProviderPreference pp = providerPreferenceDao.find(providerNo);
        if (pp == null) {
            pp = new ProviderPreference();
        }

        ProviderExt providerExt = providerExtDao.find(providerNo);
        if (providerExt == null) {
            providerExt = new ProviderExt();
        }

        List<Property> props = propertyDao.findByProvider(providerNo);

        pp.setNewTicklerWarningWindow(settings.getNewTicklerWarningWindow());
        pp.setStartHour(settings.getStartHour());
        pp.setEndHour(settings.getEndHour());
        pp.setEveryMin(settings.getPeriod());
        pp.setMyGroupNo(settings.getGroupNo());
        pp.setAppointmentScreenLinkNameDisplayLength(settings.getAppointmentScreenLinkNameDisplayLength());

        pp.getAppointmentScreenForms().clear();
        for (String formName : settings.getAppointmentScreenForms()) {
            pp.getAppointmentScreenForms().add(formName);
        }

        pp.getAppointmentScreenEForms().clear();
        for (ProviderPreference.EformLink eformId : settings.getAppointmentScreenEforms()) {
            pp.getAppointmentScreenEForms().add(eformId);
        }

        pp.getAppointmentScreenQuickLinks().clear();
        for (io.github.carlos_emr.carlos.managers.model.QuickLink ql : settings.getAppointmentScreenQuickLinks()) {
            pp.getAppointmentScreenQuickLinks().add(new QuickLink(ql.getName(), ql.getUrl()));
        }

        pp.setDefaultDxCode(settings.getDefaultDxCode());
        pp.setDefaultServiceType(settings.getDefaultServiceType() == null || settings.getDefaultServiceType().isEmpty() ? null : settings.getDefaultServiceType());

        pp.setDefaultDoNotDeleteBilling(settings.isDefaultDoNotDeleteBilling() ? 1 : 0);

        pp.setPrintQrCodeOnPrescriptions(settings.isPrintQrCodeOnPrescription());

        pp.setDefaultCaisiPmm(settings.isDefaultPmm() ? "enabled" : "disabled");
        pp.setProviderNo(providerNo);


        providerPreferenceDao.merge(pp);

        Map<String, Property> map = new HashMap<String, Property>();
        for (Property prop : props) {
            if (io.github.carlos_emr.carlos.phone.PhoneFields.isContactKey("property", prop.getName())) {
                map.merge(prop.getName(), prop, (a, b) -> a.getId() != null && b.getId() != null
                        && b.getId() < a.getId() ? b : a);
            } else map.put(prop.getName(), prop);
        }

        Property p = null;

        p = getMappedOrNewProperty(map, "recentPatients", providerNo);
        p.setValue(settings.getRecentPatients());
        p = getMappedOrNewProperty(map, "rxAddress", providerNo);
        p.setValue(settings.getRxAddress());
        p = getMappedOrNewProperty(map, "rxCity", providerNo);
        p.setValue(settings.getRxCity());
        p = getMappedOrNewProperty(map, "rxProvince", providerNo);
        p.setValue(settings.getRxProvince());
        p = getMappedOrNewProperty(map, "rxPostal", providerNo);
        p.setValue(settings.getRxPostal());
        saveContactSetting(map, props, "rxPhone", providerNo, settings.getRxPhone());
        saveContactSetting(map, props, "faxnumber", providerNo, settings.getFaxNumber());
        p = getMappedOrNewProperty(map, "workload_management", providerNo);
        p.setValue(settings.getWorkloadManagement());
        p = getMappedOrNewProperty(map, "provider_for_tickler_warning", providerNo);
        p.setValue(settings.getTicklerWarningProvider());
        p = getMappedOrNewProperty(map, "rx_show_patient_dob", providerNo);
        p.setValue(settings.isShowPatientDob() ? "yes" : "no");
        p = getMappedOrNewProperty(map, "rx_default_quantity", providerNo);
        p.setValue(settings.getRxDefaultQuantity());
        p = getMappedOrNewProperty(map, "rx_page_size", providerNo);
        p.setValue(settings.getRxPageSize());
        p = getMappedOrNewProperty(map, "rxInteractionWarningLevel", providerNo);
        p.setValue(settings.getRxInteractionWarningLevel());
        p = getMappedOrNewProperty(map, "HC_Type", providerNo);
        p.setValue(settings.getDefaultHcType());
        p = getMappedOrNewProperty(map, "default_sex", providerNo);
        p.setValue(settings.getDefaultSex());
        p = getMappedOrNewProperty(map, UserProperty.CONSULTATION_TIME_PERIOD_WARNING, providerNo);
        p.setValue(warningPeriod);
        p = getMappedOrNewProperty(map, "consultation_team_warning", providerNo);
        p.setValue(settings.getConsultationTeamWarning());
        p = getMappedOrNewProperty(map, "consultation_req_paste_fmt", providerNo);
        p.setValue(settings.getConsultationPasteFormat());

        p = getMappedOrNewProperty(map, "consultation_letterheadname_default", providerNo);
        p.setValue(settings.getConsultationLetterHeadNameDefault());

        p = getMappedOrNewProperty(map, "edoc_browser_in_document_report", providerNo);
        p.setValue(settings.isDocumentBrowserInDocumentReport() ? "yes" : "no");
        p = getMappedOrNewProperty(map, "edoc_browser_in_master_file", providerNo);
        p.setValue(settings.isDocumentBrowserInMasterFile() ? "yes" : "no");

        p = getMappedOrNewProperty(map, "cpp_single_line", providerNo);
        p.setValue(settings.isCppSingleLine() ? "yes" : "no");

        p = getMappedOrNewProperty(map, PreferenceManagerImpl.CUSTOM_SUMMARY_ENABLE, providerNo);
        p.setValue(settings.isSummaryItemCustomDisplay() ? "on" : "off");

        p = getMappedOrNewProperty(map, PreferenceManagerImpl.ONGOING_POS, providerNo);
        p.setValue(settings.isCppDisplayOngoingConcerns() ? "on" : "off");
        p = getMappedOrNewProperty(map, PreferenceManagerImpl.ONGOING_START_DATE, providerNo);
        p.setValue(settings.isCppOngoingConcernsStartDate() ? "on" : "off");
        p = getMappedOrNewProperty(map, PreferenceManagerImpl.ONGOING_RES_DATE, providerNo);
        p.setValue(settings.isCppOngoingConcernsResDate() ? "on" : "off");
        p = getMappedOrNewProperty(map, PreferenceManagerImpl.ONGOING_PROBLEM_STATUS, providerNo);
        p.setValue(settings.isCppOngoingConcernsProblemStatus() ? "on" : "off");

        p = getMappedOrNewProperty(map, PreferenceManagerImpl.MED_HX_POS, providerNo);
        p.setValue(settings.isCppDisplayMedHx() ? "on" : "off");
        p = getMappedOrNewProperty(map, PreferenceManagerImpl.MED_HX_START_DATE, providerNo);
        p.setValue(settings.isCppMedHxStartDate() ? "on" : "off");
        p = getMappedOrNewProperty(map, PreferenceManagerImpl.MED_HX_RES_DATE, providerNo);
        p.setValue(settings.isCppMedHxResDate() ? "on" : "off");
        p = getMappedOrNewProperty(map, PreferenceManagerImpl.MED_HX_TREATMENT, providerNo);
        p.setValue(settings.isCppMedHxTreatment() ? "on" : "off");
        p = getMappedOrNewProperty(map, PreferenceManagerImpl.MED_HX_PROCEDURE_DATE, providerNo);
        p.setValue(settings.isCppMedHxProcedureDate() ? "on" : "off");

        p = getMappedOrNewProperty(map, PreferenceManagerImpl.SOC_HX_POS, providerNo);
        p.setValue(settings.isCppDisplaySocialHx() ? "on" : "off");
        p = getMappedOrNewProperty(map, PreferenceManagerImpl.SOC_HX_START_DATE, providerNo);
        p.setValue(settings.isCppSocialHxStartDate() ? "on" : "off");
        p = getMappedOrNewProperty(map, PreferenceManagerImpl.SOC_HX_RES_DATE, providerNo);
        p.setValue(settings.isCppSocialHxResDate() ? "on" : "off");

        p = getMappedOrNewProperty(map, PreferenceManagerImpl.REMINDERS_POS, providerNo);
        p.setValue(settings.isCppDisplayReminders() ? "on" : "off");
        p = getMappedOrNewProperty(map, PreferenceManagerImpl.REMINDERS_START_DATE, providerNo);
        p.setValue(settings.isCppRemindersStartDate() ? "on" : "off");
        p = getMappedOrNewProperty(map, PreferenceManagerImpl.REMINDERS_RES_DATE, providerNo);
        p.setValue(settings.isCppRemindersResDate() ? "on" : "off");

        p = getMappedOrNewProperty(map, PreferenceManagerImpl.PREVENTION_POS, providerNo);
        p.setValue(settings.isSummaryItemDisplayPreventions() ? "on" : "off");
        p = getMappedOrNewProperty(map, PreferenceManagerImpl.FAM_HX_POS, providerNo);
        p.setValue(settings.isSummaryItemDisplayFamHx() ? "on" : "off");
        p = getMappedOrNewProperty(map, PreferenceManagerImpl.RISK_FACTORS_POS, providerNo);
        p.setValue(settings.isSummaryItemDisplayRiskFactors() ? "on" : "off");
        p = getMappedOrNewProperty(map, PreferenceManagerImpl.ALLERGIES_POS, providerNo);
        p.setValue(settings.isSummaryItemDisplayAllergies() ? "on" : "off");
        p = getMappedOrNewProperty(map, PreferenceManagerImpl.MEDS_POS, providerNo);
        p.setValue(settings.isSummaryItemDisplayMeds() ? "on" : "off");
        p = getMappedOrNewProperty(map, PreferenceManagerImpl.OTHER_MEDS_POS, providerNo);
        p.setValue(settings.isSummaryItemDisplayOtherMeds() ? "on" : "off");
        p = getMappedOrNewProperty(map, PreferenceManagerImpl.ASSESSMENTS_POS, providerNo);
        p.setValue(settings.isSummaryItemDisplayAssessments() ? "on" : "off");

        p = getMappedOrNewProperty(map, PreferenceManagerImpl.INCOMING_POS, providerNo);
        p.setValue(settings.isSummaryItemDisplayIncoming() ? "on" : "off");

        p = getMappedOrNewProperty(map, PreferenceManagerImpl.DS_SUPPORT_POS, providerNo);
        p.setValue(settings.isSummaryItemDisplayDsSupport() ? "on" : "off");

        p = getMappedOrNewProperty(map, "cme_note_date", providerNo);
        p.setValue(settings.getCmeNoteDate());
        p = getMappedOrNewProperty(map, "cme_note_format", providerNo);
        p.setValue(settings.isCmeNoteFormat() ? "yes" : "no");
        p = getMappedOrNewProperty(map, "quickChartsize", providerNo);
        p.setValue(settings.getQuickChartSize());
        p = getMappedOrNewProperty(map, "encounterWindowWidth", providerNo);
        p.setValue(settings.getEncounterWindowWidth());
        p = getMappedOrNewProperty(map, "encounterWindowHeight", providerNo);
        p.setValue(settings.getEncounterWindowHeight());
        p = getMappedOrNewProperty(map, "encounterWindowMaximize", providerNo);
        p.setValue(settings.isEncounterWindowMaximize() ? "yes" : "no");
        p = getMappedOrNewProperty(map, "favourite_eform_group", providerNo);
        p.setValue(settings.getFavoriteFormGroup());
        p = getMappedOrNewProperty(map, "lab_ack_comment", providerNo);
        p.setValue(settings.isDisableCommentOnAck() ? "yes" : "no");


        p = getMappedOrNewProperty(map, "dashboard_share", providerNo);
        p.setValue(String.valueOf(settings.isDashboardShare()));

        p = getMappedOrNewProperty(map, "hide_old_echart_link_in_appointment", providerNo);
        p.setValue(settings.isHideOldEchartLinkInAppointment() ? "Y" : "N");


        if (map.get("rx_show_patient_dob") != null) {
            settings.setShowPatientDob("yes".equals(map.get("rx_show_patient_dob").getValue()) ? true : false);
        }

        if (map.get("rx_default_quantity") != null) {
            settings.setRxDefaultQuantity(map.get("rx_default_quantity").getValue());
        }
        if (map.get("rx_page_size") != null) {
            settings.setRxPageSize(map.get("rx_page_size").getValue());
        }
        if (map.get("rxInteractionWarningLevel") != null) {
            settings.setRxInteractionWarningLevel(map.get("rxInteractionWarningLevel").getValue());
        }

        for (String key : map.keySet()) {
            Property prop = map.get(key);
            // Property normalizes blank to null. Persist that explicit reset for
            // consultation periods so readers return to their default month.
            if (prop.getValue() != null || UserProperty.CONSULTATION_TIME_PERIOD_WARNING.equals(key)) {
                propertyDao.merge(prop);
            }
        }

        providerExt.setProviderNo(providerNo);
        providerExt.setSignature(settings.getSignature());

        providerExtDao.merge(providerExt);

        // Audit trail: record who changed which provider's settings, placed after the DAO
        // writes above. If any merge throws, the exception propagates and this line is never
        // reached, so no audit entry is recorded for an update that did not complete. The
        // target provider identifier is passed as the structured data field (no settings
        // values) to avoid logging PHI-adjacent content.
        LogAction.addLogSynchronous(loggedInInfo, "ProviderManager.updateProviderSettings", providerNo);

    }

    public void updateProvider(LoggedInInfo loggedInInfo, Provider provider) {
        providerDao.updateProvider(provider);

        //--- log action ---
        LogAction.addLogSynchronous(loggedInInfo, "ProviderManager.updateProvider, providerNo=" + provider.getProviderNo(), null);

    }

    /** @deprecated Legacy property API; the clinic-wide switch is managed by ProviderLinkingRulesService. */
    @Deprecated
    public boolean updateAutoLinkToMrpProperty(LoggedInInfo loggedInInfo, String value) {
		if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin.lab", SecurityInfoManager.WRITE, null) &&
            !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.hrm", SecurityInfoManager.WRITE, null)) {
			throw new RuntimeException("missing required security object (_admin.hrm or _admin.lab)");
		}

		List<Property> properties = propertyDao.findGlobalByName(Property.PROPERTY_KEY.auto_link_to_mrp);
		if (properties.size() > 0) {
			for (Property property: properties) {
				property.setValue(value);
				propertyDao.merge(property);
			}
		}

		return propertyDao.isActiveBooleanProperty(Property.PROPERTY_KEY.auto_link_to_mrp);
	}

    /** @deprecated Legacy property API, retained for callers of the previous release. */
    @Deprecated
	public boolean viewAutoLinkToMrpPropertyStatus(LoggedInInfo loggedInInfo) {
		if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin.lab", SecurityInfoManager.READ, null) &&
            !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.hrm", SecurityInfoManager.READ, null)) {
			throw new RuntimeException("missing required security object (_admin.hrm or _admin.lab)");
		}

		return propertyDao.isActiveBooleanProperty(Property.PROPERTY_KEY.auto_link_to_mrp);
	}

	// Filing for others is offered only after an explicit opt-in.
	public boolean isHl7OfferFileForOthers(LoggedInInfo loggedInInfo, String providerNo) {
		if (!securityInfoManager.hasPrivilege(loggedInInfo, "_lab", SecurityInfoManager.READ, null)) {
			throw new RuntimeException("missing required security object _lab");
		}

		return propertyDao.findByNameAndProvider(Property.PROPERTY_KEY.hl7_offer_file_for_others, providerNo)
				.stream()
				.findFirst()
				.map(p -> "true".equals(p.getValue()))
				.orElse(false); // default off
	}

	public boolean isHl7AllowOthersFileForYou(LoggedInInfo loggedInInfo, String providerNo) {
		if (!securityInfoManager.hasPrivilege(loggedInInfo, "_lab", SecurityInfoManager.READ, null)) {
			throw new RuntimeException("missing required security object _lab");
		}

		return propertyDao.isActiveBooleanProperty(Property.PROPERTY_KEY.hl7_allow_others_file_for_you, providerNo);
	}

	public boolean updateHl7OfferFileForOthers(LoggedInInfo loggedInInfo, String providerNo, String value) {
		if (!securityInfoManager.hasPrivilege(loggedInInfo, "_lab", SecurityInfoManager.WRITE, null)) {
			throw new RuntimeException("missing required security object _lab");
		}

		List<Property> properties = propertyDao.findByNameAndProvider(Property.PROPERTY_KEY.hl7_offer_file_for_others, providerNo);
		if (properties.size() > 0) {
			for (Property property: properties) {
				property.setValue(value);
				propertyDao.merge(property);
			}
		} else {
			Property property = new Property();
			property.setValue(value);
			property.setProviderNo(providerNo);
			property.setName(Property.PROPERTY_KEY.hl7_offer_file_for_others.name());
			propertyDao.persist(property);
		}

		return propertyDao.isActiveBooleanProperty(Property.PROPERTY_KEY.hl7_offer_file_for_others, providerNo);
	}

	public boolean updateHl7AllowOthersFileForYou(LoggedInInfo loggedInInfo, String providerNo, String value) {
		if (!securityInfoManager.hasPrivilege(loggedInInfo, "_lab", SecurityInfoManager.WRITE, null)) {
			throw new RuntimeException("missing required security object _lab");
		}

		List<Property> properties = propertyDao.findByNameAndProvider(Property.PROPERTY_KEY.hl7_allow_others_file_for_you, providerNo);
		if (properties.size() > 0) {
			for (Property property: properties) {
				property.setValue(value);
				propertyDao.merge(property);
			}
		} else {
			Property property = new Property();
			property.setValue(value);
			property.setProviderNo(providerNo);
			property.setName(Property.PROPERTY_KEY.hl7_allow_others_file_for_you.name());
			propertyDao.persist(property);
		}

		return propertyDao.isActiveBooleanProperty(Property.PROPERTY_KEY.hl7_allow_others_file_for_you, providerNo);
	}
}
