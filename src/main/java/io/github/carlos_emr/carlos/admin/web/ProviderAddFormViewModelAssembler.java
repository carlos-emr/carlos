/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import jakarta.servlet.http.HttpSession;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.admin.web.ProviderAddFormViewModel.BillCenterOption;
import io.github.carlos_emr.carlos.admin.web.ProviderAddFormViewModel.SelectOption;
import io.github.carlos_emr.carlos.admin.web.ProviderAddFormViewModel.SiteOption;
import io.github.carlos_emr.carlos.admin.web.ProviderAddFormViewModel.SupervisorOption;
import io.github.carlos_emr.carlos.commn.Gender;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.BillCenterDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicNbrDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.BillCenter;
import io.github.carlos_emr.carlos.commn.model.ClinicNbr;
import io.github.carlos_emr.carlos.commn.model.LookupList;
import io.github.carlos_emr.carlos.commn.model.LookupListItem;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles dropdowns, suggested provider number, site scope, and submission token for
 * {@code WEB-INF/jsp/admin/provideraddarecordhtm.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class ProviderAddFormViewModelAssembler {

    private static final int MAX_SUGGESTED_PROVIDER_NO = 1_000_000;

    private final ProviderDataDao providerDataDao;
    private final SiteDao siteDao;
    private final LookupListManager lookupListManager;
    private final ClinicNbrDao clinicNbrDao;
    private final BillCenterDao billCenterDao;
    private final SecurityInfoManager securityInfoManager;

    /**
     * Creates a new assembler.
     *
     * @param providerDataDao     ProviderDataDao provider directory DAO
     * @param siteDao             SiteDao multisite DAO
     * @param lookupListManager   LookupListManager lookup list manager
     * @param clinicNbrDao        ClinicNbrDao clinic NBR DAO
     * @param billCenterDao       BillCenterDao billing center DAO
     * @param securityInfoManager SecurityInfoManager privilege manager
     */
    public ProviderAddFormViewModelAssembler(
            ProviderDataDao providerDataDao,
            SiteDao siteDao,
            LookupListManager lookupListManager,
            ClinicNbrDao clinicNbrDao,
            BillCenterDao billCenterDao,
            SecurityInfoManager securityInfoManager) {
        this.providerDataDao = providerDataDao;
        this.siteDao = siteDao;
        this.lookupListManager = lookupListManager;
        this.clinicNbrDao = clinicNbrDao;
        this.billCenterDao = billCenterDao;
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Builds the immutable page model for the Add a Provider Record form.
     *
     * @param user    LoggedInInfo authenticated administrator
     * @param session HttpSession current session (may be {@code null})
     * @return ProviderAddFormViewModel assembled page model
     */
    @Transactional(readOnly = true)
    public ProviderAddFormViewModel assemble(LoggedInInfo user, HttpSession session) {
        CarlosProperties properties = CarlosProperties.getInstance();
        String submissionToken = session == null
                ? ""
                : FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.PROVIDER_ADD, null);
        boolean autoProviderNo = properties.isProviderNoAuto();
        String suggestedProviderNo = findSuggestedProviderNo();
        boolean multisitesEnabled = IsPropertiesOn.isMultisitesEnable();
        List<SiteOption> sites = multisitesEnabled ? loadSites(user) : List.of();
        List<SupervisorOption> supervisors = loadSupervisors();
        List<SelectOption> genders = loadGenders();
        List<SelectOption> practitionerNoTypes = loadPractitionerNoTypes(user);
        boolean rmaEnabled = properties.getBooleanProperty("rma_enabled", "true");
        List<SelectOption> clinicNbrs = rmaEnabled ? loadClinicNbrs() : List.of();
        String defaultBillCenter = properties.getProperty("default_bill_center", "");
        List<BillCenterOption> billCenters = loadBillCenters(defaultBillCenter);

        return new ProviderAddFormViewModel(
                FormSubmissionGuard.PARAMETER,
                submissionToken,
                autoProviderNo,
                suggestedProviderNo,
                multisitesEnabled,
                sites,
                supervisors,
                genders,
                practitionerNoTypes,
                rmaEnabled,
                clinicNbrs,
                billCenters);
    }

    private String findSuggestedProviderNo() {
        Set<Integer> usedNumbers = new HashSet<>();
        for (ProviderData provider : nonNull(providerDataDao.findAll())) {
            try {
                usedNumbers.add(Integer.valueOf(provider.getId()));
            } catch (NumberFormatException _) {
                // Skip alphanumeric provider numbers when computing the next numeric suggestion.
            }
        }
        for (int candidate = 1; candidate < MAX_SUGGESTED_PROVIDER_NO; candidate++) {
            if (!usedNumbers.contains(candidate)) {
                return Integer.toString(candidate);
            }
        }
        return "";
    }

    private List<SiteOption> loadSites(LoggedInInfo user) {
        boolean siteAccessPrivacy = securityInfoManager.hasPrivilege(
                user, "_site_access_privacy", SecurityInfoManager.READ, null);
        List<Site> siteEntities = siteAccessPrivacy
                ? nonNull(siteDao.getActiveSitesByProviderNo(user.getLoggedInProviderNo()))
                : nonNull(siteDao.getAllActiveSites());
        List<SiteOption> sites = new ArrayList<>(siteEntities.size());
        for (Site site : siteEntities) {
            sites.add(new SiteOption(site.getSiteId(), site.getName() == null ? "" : site.getName()));
        }
        return sites;
    }

    private List<SupervisorOption> loadSupervisors() {
        List<SupervisorOption> supervisors = new ArrayList<>();
        for (ProviderData provider : nonNull(providerDataDao.findAllBilling("1"))) {
            supervisors.add(new SupervisorOption(
                    provider.getId(),
                    provider.getLastName() + ", " + provider.getFirstName()));
        }
        return supervisors;
    }

    private static List<SelectOption> loadGenders() {
        Gender[] values = Gender.values();
        List<SelectOption> genders = new ArrayList<>(values.length);
        for (Gender gender : values) {
            genders.add(new SelectOption(gender.name(), gender.getText()));
        }
        return genders;
    }

    private List<SelectOption> loadPractitionerNoTypes(LoggedInInfo user) {
        LookupList lookupList = lookupListManager.findLookupListByName(user, "practitionerNoType");
        if (lookupList == null || lookupList.getItems() == null) {
            return List.of();
        }
        List<SelectOption> types = new ArrayList<>();
        for (LookupListItem item : lookupList.getItems()) {
            if (!Boolean.TRUE.equals(item.isActive())) {
                continue;
            }
            types.add(new SelectOption(
                    item.getValue() == null ? "" : item.getValue(),
                    item.getLabel() == null ? "" : item.getLabel()));
        }
        return types;
    }

    private List<SelectOption> loadClinicNbrs() {
        List<SelectOption> options = new ArrayList<>();
        for (ClinicNbr nbr : nonNull(clinicNbrDao.findAll())) {
            String value = nbr.getNbrValue() == null ? "" : nbr.getNbrValue();
            String label = value + " | " + (nbr.getNbrString() == null ? "" : nbr.getNbrString());
            options.add(new SelectOption(value, label));
        }
        return options;
    }

    private List<BillCenterOption> loadBillCenters(String defaultBillCenter) {
        List<BillCenterOption> options = new ArrayList<>();
        for (BillCenter billCenter : nonNull(billCenterDao.findAll())) {
            String code = billCenter.getBillCenterCode() == null ? "" : billCenter.getBillCenterCode();
            String desc = billCenter.getBillCenterDesc() == null ? "" : billCenter.getBillCenterDesc();
            boolean preselected = !code.isEmpty() && code.equalsIgnoreCase(defaultBillCenter);
            options.add(new BillCenterOption(code, desc, preselected));
        }
        return options;
    }

    private static <T> List<T> nonNull(List<T> list) {
        return list == null ? List.of() : list;
    }
}
