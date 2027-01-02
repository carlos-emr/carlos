/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.SiteChoice;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.ProviderSite;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;

/** Resolves the same site and team restrictions for correction display and locked writes. */
@Service
public class BillingCorrectionAccessService {
    private final SecurityInfoManager securityInfoManager;
    private final ProviderDao providerDao;
    private final ProviderSiteDao providerSiteDao;
    private final SiteDao siteDao;

    /** Uses the active memberships of the signed-in provider. */
    public BillingCorrectionAccessService(SecurityInfoManager securityInfoManager, ProviderDao providerDao,
                                   ProviderSiteDao providerSiteDao, SiteDao siteDao) {
        this.securityInfoManager = securityInfoManager;
        this.providerDao = providerDao;
        this.providerSiteDao = providerSiteDao;
        this.siteDao = siteDao;
    }

    /** Snapshot for a single display or write. */
    public record Scope(String providerNo, Provider userProvider, boolean siteAccessPrivacy,
                        boolean teamAccessPrivacy, boolean teamBillingOnly, boolean multisites,
                        Set<String> providerAccessList, List<String> mgrSites) {
        /** The site restriction applies in addition to any provider restrictions. */
        public boolean permits(String provider, String clinic) {
            return permitsProvider(provider)
                    && (!multisites || mgrSites.contains(clinic == null ? "" : clinic));
        }

        public boolean permitsProvider(String provider) {
            return providerNo != null && !providerNo.isBlank()
                    && (!(siteAccessPrivacy || teamAccessPrivacy || teamBillingOnly)
                        || (provider != null && providerAccessList.contains(provider)));
        }
    }

    /** Resolve access once per operation, including all providers sharing a site. */
    public Scope resolve(LoggedInInfo loggedInInfo) {
        String providerNo = loggedInInfo != null && loggedInInfo.getLoggedInProviderNo() != null
                ? loggedInInfo.getLoggedInProviderNo()
                : "";

        Provider userProvider = providerNo.isEmpty() ? null : providerDao.getProvider(providerNo);

        boolean siteAccessPrivacy = SiteChoice.isSiteAccessRestricted(securityInfoManager, loggedInInfo);
        boolean teamAccessPrivacy = loggedInInfo != null
                && securityInfoManager.hasPrivilege(loggedInInfo, "_team_access_privacy", "r", null);
        boolean teamBillingOnly = loggedInInfo != null
                && securityInfoManager.hasPrivilege(loggedInInfo, "_team_billing_only", "r", null);

        Set<String> providerAccessList = new HashSet<>();
        if (siteAccessPrivacy) {
            // Expand to every provider that shares a site with the logged-in
            // user: first resolve the user's site memberships, then for each
            // site pull every provider attached to it. The earlier shape only
            // looped findByProviderNo(providerNo), which re-added the user
            // themselves and silently hid bills from co-located providers.
            for (ProviderSite userSite : providerSiteDao.findByProviderNo(providerNo)) {
                int siteId = userSite.getId().getSiteId();
                for (ProviderSite siteMember : providerSiteDao.findBySiteId(siteId)) {
                    providerAccessList.add(siteMember.getId().getProviderNo());
                }
            }
        }
        if (teamAccessPrivacy || teamBillingOnly) {
            Set<String> team = new HashSet<>();
            if (teamAccessPrivacy && userProvider != null) {
                for (Provider p : providerDao.getBillableProvidersOnTeam(userProvider)) team.add(p.getProviderNo());
            } else if (!teamAccessPrivacy) {
                for (Provider p : providerDao.getCurrentTeamProviders(providerNo)) team.add(p.getProviderNo());
            }
            if (siteAccessPrivacy) providerAccessList.retainAll(team);
            else providerAccessList.addAll(team);
        }

        boolean multisites = IsPropertiesOn.isMultisitesEnable();
        List<String> mgrSites = new ArrayList<>();
        if (multisites) {
            for (Site s : siteDao.getActiveSitesByProviderNo(providerNo)) {
                mgrSites.add(s.getName());
            }
        }

        return new Scope(providerNo, userProvider, siteAccessPrivacy, teamAccessPrivacy, teamBillingOnly,
                multisites, providerAccessList, mgrSites);
    }

    /** Check a stored or pending billing row with no clinic field. */
    public void requireProviderAndPatient(LoggedInInfo actor, String providerNo, Integer patient) {
        requireProviderAndPatient(actor, resolve(actor), providerNo, patient);
    }

    /** Reuses the actor's permission snapshot when validating a batch of stored rows. */
    public void requireProviderAndPatient(LoggedInInfo actor, Scope scope, String providerNo, Integer patient) {
        if (!scope.permitsProvider(providerNo)
                || (scope.multisites() && !sharesSite(scope, providerNo)) || patient == null || patient <= 0
                || !securityInfoManager.hasPrivilege(actor, "_billing", "w", patient.toString())
                || !securityInfoManager.isAllowedAccessToPatientRecord(actor, patient)) {
            throw new SecurityException("Billing record outside permitted scope");
        }
    }

    private boolean sharesSite(Scope scope, String providerNo) {
        return providerNo != null && siteDao.getActiveSitesByProviderNo(providerNo).stream()
                .anyMatch(site -> scope.mgrSites().contains(site.getName()));
    }

    /** Checks the stored clinic, provider and chart for read-only invoice views and prints. */
    public void requireReadable(LoggedInInfo actor, BillingONCHeader1 bill) {
        if (bill == null || !securityInfoManager.hasPrivilege(actor, "_billing", "r", null)
                || !resolve(actor).permits(bill.getProviderNo(), bill.getClinic())) {
            throw new SecurityException("Invoice outside billing access");
        }
        Integer patient = bill.getDemographicNo();
        if (patient != null && patient > 0 && (!securityInfoManager.hasPrivilege(actor, "_billing", "r", patient.toString())
                || !securityInfoManager.isAllowedAccessToPatientRecord(actor, patient))) {
            throw new SecurityException("Invoice outside billing access");
        }
    }

    /** Reject an inaccessible invoice or a move outside the operator's permissions. */
    public void require(LoggedInInfo actor, BillingONCHeader1 header, String targetProvider, String targetClinic) {
        if (header.getDemographicNo() != null && header.getDemographicNo() > 0
                && (!securityInfoManager.isAllowedAccessToPatientRecord(actor, header.getDemographicNo())
                || !securityInfoManager.hasPrivilege(actor, "_billing", "w", header.getDemographicNo().toString()))) {
            throw new SecurityException("Patient record access denied");
        }
        Scope scope = resolve(actor);
        if (!scope.permits(header.getProviderNo(), header.getClinic())
                || !scope.permits(targetProvider, targetClinic)) {
            throw new SecurityException("Invoice outside billing access");
        }
    }
}
