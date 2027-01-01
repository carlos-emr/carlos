/*
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.admin.web;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.SxmlMisc;
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingGroupNumber;
import io.github.carlos_emr.carlos.commn.Gender;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.BillCenterDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicNbrDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderBillCenterDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.BillCenter;
import io.github.carlos_emr.carlos.commn.model.ClinicNbr;
import io.github.carlos_emr.carlos.commn.model.LookupList;
import io.github.carlos_emr.carlos.commn.model.LookupListItem;
import io.github.carlos_emr.carlos.commn.model.ProviderBillCenter;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.commn.model.ProviderSite;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles {@link ProviderUpdateFormViewModel} for {@code admin/providerupdateprovider.jsp}.
 *
 * <p>Standalone assembler prepared so {@code ProviderRecordController#showEditForm} can populate
 * the {@code page} model attribute without JSP scriptlets or {@code SpringUtils.getBean} calls.</p>
 *
 * @since 2027-01-01
 */
@Service
public class ProviderUpdateFormViewModelAssembler {

    private static final List<String> STANDARD_PROVIDER_TYPES =
            List.of("receptionist", "doctor", "nurse", "resident", "midwife", "admin");

    private final ProviderDataDao providerDataDao;
    private final ProviderSiteDao providerSiteDao;
    private final SiteDao siteDao;
    private final LookupListManager lookupListManager;
    private final UserPropertyDAO userPropertyDao;
    private final ClinicNbrDao clinicNbrDao;
    private final BillCenterDao billCenterDao;
    private final ProviderBillCenterDao providerBillCenterDao;
    private final SecurityInfoManager securityInfoManager;

    /**
     * Creates the assembler with injected dependencies.
     *
     * @param providerDataDao       ProviderDataDao provider record lookup
     * @param providerSiteDao       ProviderSiteDao administrator site scope lookup
     * @param siteDao               SiteDao site list lookup
     * @param lookupListManager     LookupListManager practitioner number type lookup
     * @param userPropertyDao       UserPropertyDAO official name properties lookup
     * @param clinicNbrDao          ClinicNbrDao clinic NBR options lookup
     * @param billCenterDao         BillCenterDao billing centre options lookup
     * @param providerBillCenterDao ProviderBillCenterDao provider billing centre lookup
     * @param securityInfoManager   SecurityInfoManager site access privacy check
     */
    public ProviderUpdateFormViewModelAssembler(ProviderDataDao providerDataDao,
                                                ProviderSiteDao providerSiteDao,
                                                SiteDao siteDao,
                                                LookupListManager lookupListManager,
                                                UserPropertyDAO userPropertyDao,
                                                ClinicNbrDao clinicNbrDao,
                                                BillCenterDao billCenterDao,
                                                ProviderBillCenterDao providerBillCenterDao,
                                                SecurityInfoManager securityInfoManager) {
        this.providerDataDao = providerDataDao;
        this.providerSiteDao = providerSiteDao;
        this.siteDao = siteDao;
        this.lookupListManager = lookupListManager;
        this.userPropertyDao = userPropertyDao;
        this.clinicNbrDao = clinicNbrDao;
        this.billCenterDao = billCenterDao;
        this.providerBillCenterDao = providerBillCenterDao;
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Builds the edit form view model for {@code keyword} and records the read audit entry when found.
     *
     * @param keyword String provider number requested
     * @param user    LoggedInInfo acting administrator
     * @param request HttpServletRequest current request for locale and remote address
     * @return ProviderUpdateFormViewModel populated page model
     */
    public ProviderUpdateFormViewModel assemble(String keyword, LoggedInInfo user, HttpServletRequest request) {
        Locale locale = LocaleUtils.resolveBundleLocale(request);
        ResourceBundle bundle = ResourceBundle.getBundle("oscarResources", locale);
        ProviderUpdateFormViewModel.Settings settings = new ProviderUpdateFormViewModel.Settings(
                bundle.getString("global.msgInputKeyword"),
                bundle.getString("admin.providerupdateprovider.msgChooseCollegeType"));

        ProviderData provider = providerDataDao.findByProviderNo(keyword);
        if (provider == null) {
            return notFound(settings);
        }

        String providerNo = StringUtils.defaultString(provider.getId());
        LogAction.addLog(user.getLoggedInProviderNo(), LogConst.READ, "adminUpdateUser",
                keyword, request.getRemoteAddr());

        boolean multisitesEnabled = IsPropertiesOn.isMultisitesEnable();
        List<ProviderUpdateFormViewModel.SiteOption> siteOptions =
                multisitesEnabled ? buildSiteOptions(user, providerNo) : List.of();

        String storedType = StringUtils.defaultString(provider.getProviderType());
        List<ProviderUpdateFormViewModel.SelectOption> providerTypeOptions = buildProviderTypeOptions(storedType, bundle);
        List<ProviderUpdateFormViewModel.SelectOption> supervisors = buildSupervisors(provider.getSupervisor());
        List<ProviderUpdateFormViewModel.SelectOption> sexOptions = buildSexOptions(provider.getSex());

        String comments = provider.getComments();
        String rawBillingGroup = SxmlMisc.getXmlContent(comments, "xml_p_billinggroup_no");
        String billingGroupNo = rawBillingGroup == null || rawBillingGroup.isBlank()
                ? "" : BillingGroupNumber.normalize(rawBillingGroup);

        LookupList lookupList = lookupListManager.findLookupListByName(user, "practitionerNoType");
        List<ProviderUpdateFormViewModel.PractitionerTypeOption> practitionerTypes =
                buildPractitionerTypes(lookupList, provider.getPractitionerNoType());

        boolean rmaEnabled = CarlosProperties.getInstance().getBooleanProperty("rma_enabled", "true");
        List<ProviderUpdateFormViewModel.SelectOption> clinicNbrs =
                rmaEnabled ? buildClinicNbrs(comments) : List.of();

        List<ProviderUpdateFormViewModel.SelectOption> billCenters = buildBillCenters(providerNo);

        return new ProviderUpdateFormViewModel(
                true,
                providerNo,
                StringUtils.defaultString(provider.getLastName()),
                StringUtils.defaultString(provider.getFirstName()),
                multisitesEnabled,
                siteOptions,
                storedType,
                providerTypeOptions,
                "resident".equals(provider.getProviderType()),
                supervisors,
                StringUtils.defaultString(provider.getSpecialty()),
                StringUtils.defaultString(provider.getTeam()),
                sexOptions,
                provider.getDob() == null ? "" : StringUtils.defaultString(MyDateFormat.getMyStandardDate(provider.getDob())),
                StringUtils.defaultString(provider.getAddress()),
                StringUtils.defaultString(provider.getPhone()),
                StringUtils.defaultString(provider.getWorkPhone()),
                StringUtils.defaultString(provider.getEmail()),
                xmlValue(comments, "xml_p_pager"),
                xmlValue(comments, "xml_p_cell"),
                xmlValue(comments, "xml_p_phone2"),
                xmlValue(comments, "xml_p_fax"),
                StringUtils.defaultString(provider.getOhipNo()),
                StringUtils.defaultString(provider.getRmaNo()),
                StringUtils.defaultString(provider.getBillingNo()),
                StringUtils.defaultString(provider.getHsoNo()),
                "1".equals(provider.getStatus()),
                xmlValue(comments, "xml_p_specialty_code"),
                billingGroupNo,
                lookupList != null,
                practitionerTypes,
                StringUtils.defaultString(provider.getPractitionerNo()),
                StringUtils.trimToEmpty(userPropertyDao.getStringValue(providerNo, UserProperty.OFFICIAL_FIRST_NAME)),
                StringUtils.trimToEmpty(userPropertyDao.getStringValue(providerNo, UserProperty.OFFICIAL_SECOND_NAME)),
                StringUtils.trimToEmpty(userPropertyDao.getStringValue(providerNo, UserProperty.OFFICIAL_LAST_NAME)),
                rmaEnabled,
                clinicNbrs,
                billCenters,
                xmlValue(comments, "xml_p_slpusername"),
                xmlValue(comments, "xml_p_slppassword"),
                provider.getSignedConfidentiality() == null ? "" : String.valueOf(provider.getSignedConfidentiality()),
                settings);
    }

    private List<ProviderUpdateFormViewModel.SiteOption> buildSiteOptions(LoggedInInfo user, String providerNo) {
        boolean siteAccessPrivacy = securityInfoManager.hasPrivilege(
                user, "_site_access_privacy", SecurityInfoManager.READ, null);
        Set<Integer> allowedSiteIds = new HashSet<>();
        if (siteAccessPrivacy) {
            List<ProviderSite> psList = providerSiteDao.findByProviderNo(user.getLoggedInProviderNo());
            if (psList != null) {
                for (ProviderSite ps : psList) {
                    if (ps.getId() != null) {
                        allowedSiteIds.add(ps.getId().getSiteId());
                    }
                }
            }
        }
        Set<Integer> assignedSiteIds = new HashSet<>();
        List<Site> activeProviderSites = siteDao.getActiveSitesByProviderNo(providerNo);
        if (activeProviderSites != null) {
            for (Site site : activeProviderSites) {
                if (site.getSiteId() != null) {
                    assignedSiteIds.add(site.getSiteId());
                }
            }
        }
        List<Site> allSites = siteDao.getAllActiveSites();
        List<ProviderUpdateFormViewModel.SiteOption> options = new ArrayList<>();
        if (allSites != null) {
            for (Site site : allSites) {
                Integer siteId = site.getSiteId();
                boolean checked = siteId != null && assignedSiteIds.contains(siteId);
                boolean disabled = siteAccessPrivacy && (siteId == null || !allowedSiteIds.contains(siteId));
                options.add(new ProviderUpdateFormViewModel.SiteOption(
                        siteId == null ? "" : String.valueOf(siteId),
                        StringUtils.defaultString(site.getName()),
                        checked,
                        disabled));
            }
        }
        return options;
    }

    private static List<ProviderUpdateFormViewModel.SelectOption> buildProviderTypeOptions(
            String storedType, ResourceBundle bundle) {
        List<ProviderUpdateFormViewModel.SelectOption> options = new ArrayList<>();
        for (String type : STANDARD_PROVIDER_TYPES) {
            String key = "admin.provider.formType.option" + Character.toUpperCase(type.charAt(0)) + type.substring(1);
            options.add(new ProviderUpdateFormViewModel.SelectOption(
                    type, bundle.getString(key), type.equals(storedType)));
        }
        // Keep an unlisted or empty stored type so unrelated edits do not silently switch it to receptionist.
        if (!STANDARD_PROVIDER_TYPES.contains(storedType)) {
            options.add(new ProviderUpdateFormViewModel.SelectOption(storedType, storedType, true));
        }
        return options;
    }

    private List<ProviderUpdateFormViewModel.SelectOption> buildSupervisors(String currentSupervisor) {
        List<ProviderData> billingProviders = providerDataDao.findAllBilling("1");
        List<ProviderUpdateFormViewModel.SelectOption> options = new ArrayList<>();
        if (billingProviders != null) {
            for (ProviderData candidate : billingProviders) {
                String id = StringUtils.defaultString(candidate.getId());
                String label = StringUtils.defaultString(candidate.getLastName()) + ", "
                        + StringUtils.defaultString(candidate.getFirstName());
                boolean selected = currentSupervisor != null && currentSupervisor.equals(candidate.getId());
                options.add(new ProviderUpdateFormViewModel.SelectOption(id, label, selected));
            }
        }
        return options;
    }

    private static List<ProviderUpdateFormViewModel.SelectOption> buildSexOptions(String sex) {
        String normalized = sex == null ? null : sex.toUpperCase(Locale.ROOT);
        List<ProviderUpdateFormViewModel.SelectOption> options = new ArrayList<>();
        for (Gender gender : Gender.values()) {
            options.add(new ProviderUpdateFormViewModel.SelectOption(
                    gender.name(), gender.getText(), gender.name().equals(normalized)));
        }
        return options;
    }

    private static List<ProviderUpdateFormViewModel.PractitionerTypeOption> buildPractitionerTypes(
            LookupList lookupList, String storedType) {
        List<ProviderUpdateFormViewModel.PractitionerTypeOption> options = new ArrayList<>();
        if (lookupList == null || lookupList.getItems() == null) {
            return options;
        }
        for (LookupListItem item : lookupList.getItems()) {
            boolean currentType = item.getValue() != null && item.getValue().equals(storedType);
            boolean activeType = Boolean.TRUE.equals(item.isActive());
            // Preserve this provider's stored retired identity without offering other retired items.
            if (!activeType && !currentType) {
                continue;
            }
            options.add(new ProviderUpdateFormViewModel.PractitionerTypeOption(
                    StringUtils.defaultString(item.getValue()),
                    StringUtils.defaultString(item.getLabel()),
                    currentType,
                    !activeType));
        }
        return options;
    }

    private List<ProviderUpdateFormViewModel.SelectOption> buildClinicNbrs(String comments) {
        String storedClinicNbr = xmlValue(comments, "xml_p_nbr");
        List<ClinicNbr> nbrs = clinicNbrDao.findAll();
        List<ProviderUpdateFormViewModel.SelectOption> options = new ArrayList<>();
        if (nbrs != null) {
            for (ClinicNbr nbr : nbrs) {
                String value = StringUtils.defaultString(nbr.getNbrValue());
                String label = value + " | " + StringUtils.defaultString(nbr.getNbrString());
                boolean selected = !value.isEmpty() && storedClinicNbr.startsWith(value);
                options.add(new ProviderUpdateFormViewModel.SelectOption(value, label, selected));
            }
        }
        return options;
    }

    private List<ProviderUpdateFormViewModel.SelectOption> buildBillCenters(String providerNo) {
        ProviderBillCenter current = providerBillCenterDao.find(providerNo);
        String currentCode = current == null ? "" : StringUtils.defaultString(current.getBillCenterCode());
        List<BillCenter> all = billCenterDao.findAll();
        List<ProviderUpdateFormViewModel.SelectOption> options = new ArrayList<>();
        if (all != null) {
            for (BillCenter billCenter : all) {
                String code = StringUtils.defaultString(billCenter.getBillCenterCode());
                String desc = StringUtils.defaultString(billCenter.getBillCenterDesc());
                options.add(new ProviderUpdateFormViewModel.SelectOption(
                        code, desc, currentCode.equals(code)));
            }
        }
        return options;
    }

    private static String xmlValue(String xml, String tag) {
        return StringUtils.defaultString(SxmlMisc.getXmlContent(xml, tag));
    }

    private static ProviderUpdateFormViewModel notFound(ProviderUpdateFormViewModel.Settings settings) {
        return new ProviderUpdateFormViewModel(
                false, "", "", "", false, List.of(), "", List.of(), false, List.of(), "", "", List.of(), "",
                "", "", "", "", "", "", "", "", "", "", "", "", false, "", "", false, List.of(), "",
                "", "", "", false, List.of(), List.of(), "", "", "", settings);
    }
}
