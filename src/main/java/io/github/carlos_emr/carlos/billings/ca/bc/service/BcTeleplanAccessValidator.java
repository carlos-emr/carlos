/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillActivity;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnProviderScope;
import io.github.carlos_emr.carlos.commn.SuperRootRole;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.AsciiStrings;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Authorization and provider/site scoping validator for BC Teleplan batch generation, listing,
 * and file downloads.
 *
 * <p>Enforces that:</p>
 * <ul>
 *   <li>Viewing or downloading BC Teleplan group batches requires {@code _admin.billing r} or
 *       {@code _billing r} (never bare {@code _report r}).</li>
 *   <li>Generating clinic-wide ({@code providers=all}) or another provider's BC Teleplan batch
 *       requires {@code _admin.billing w}; a non-admin caller holding only {@code _billing w} may
 *       generate only for their own practitioner identity.</li>
 *   <li>When a caller lacks clinic-wide {@code _admin.billing r} or is constrained by site/team
 *       access privacy ({@code _site_access_privacy}, {@code _team_access_privacy},
 *       {@code _team_billing_only}), every matching {@link BillActivity} row for a downloaded file
 *       must carry a specific practitioner number unambiguously owned within the caller's permitted
 *       providers and active sites ({@code site.status != 0}). Clinic-wide or unscoped batch rows
 *       ({@code providerOhipNo} blank or {@code "all"}) require unrestricted clinic-wide billing
 *       access.</li>
 *   <li>The installation's super-root administrator ({@link SuperRootRole}) is not held to the
 *       site restriction: the seed data grants the {@code admin} role {@code _site_access_privacy},
 *       which would otherwise leave a multisite clinic with nobody who may generate clinic-wide
 *       batches or open those made before the upgrade. Team restrictions still apply.</li>
 *   <li>When a practitioner OHIP/MSP number is shared with any provider outside the caller's
 *       permitted provider set, restricted callers are denied access to that ambiguous number on
 *       both download and generation so out-of-scope claims cannot leak.</li>
 *   <li>When a download specifies a {@link ReportType} ({@code msp} or {@code html}), the
 *       requested filename must match that column on the authorized {@link BillActivity} rows.</li>
 * </ul>
 *
 * @since 2026-12-06
 */
public final class BcTeleplanAccessValidator {

    /**
     * Placeholder practitioner number used where no real practitioner applies. A provider record
     * carrying it does not identify the caller's claims, so restricted scopes never include it
     * (matching {@link BillActivity}, which never records it as a batch practitioner).
     */
    static final String UNASSIGNED_PRACTITIONER = "00000";

    /** Teleplan artifact column binding for download requests. */
    public enum ReportType {
        ANY,
        MSP,
        HTML
    }

    /**
     * Resolved provider/site scope for a BC Teleplan caller.
     *
     * @param unrestricted boolean true when the caller holds unrestricted clinic-wide billing access
     * @param allowedProviderNos Set of permitted provider numbers when restricted (empty when unrestricted)
     * @param allowedOhipNos Set of permitted practitioner OHIP/MSP numbers when restricted (empty when unrestricted)
     */
    public record Scope(boolean unrestricted, Set<String> allowedProviderNos, Set<String> allowedOhipNos) {

        /**
         * Returns whether a single practitioner number is within this scope.
         *
         * @param ohipNo String the practitioner's OHIP/MSP number
         * @return boolean true when permitted
         */
        public boolean permitsOhipNo(String ohipNo) {
            if (unrestricted) {
                return true;
            }
            if (ohipNo == null || ohipNo.isBlank()) {
                return false;
            }
            String trimmed = ohipNo.trim();
            // The all-zero placeholder names no practitioner, so it can never be one of the caller's own.
            return !UNASSIGNED_PRACTITIONER.equals(trimmed) && allowedOhipNos.contains(trimmed);
        }

        /**
         * Returns whether a provider number is within this scope.
         *
         * @param providerNo String the provider number
         * @return boolean true when permitted
         */
        public boolean permitsProviderNo(String providerNo) {
            if (unrestricted) {
                return true;
            }
            return providerNo != null && !providerNo.isBlank() && allowedProviderNos.contains(providerNo.trim());
        }
    }

    private BcTeleplanAccessValidator() {
    }

    /**
     * Parses an optional {@code type} request parameter into a {@link ReportType}.
     *
     * @param rawType String the raw query parameter ({@code null}/blank, {@code "msp"}, or {@code "html"})
     * @return Optional containing the parsed type, or empty when an unrecognized value was provided
     */
    public static Optional<ReportType> parseReportType(String rawType) {
        if (rawType == null || rawType.isBlank()) {
            return Optional.of(ReportType.ANY);
        }
        String trimmed = rawType.trim();
        if (AsciiStrings.equalsIgnoreCase("msp", trimmed)) {
            return Optional.of(ReportType.MSP);
        }
        if (AsciiStrings.equalsIgnoreCase("html", trimmed)) {
            return Optional.of(ReportType.HTML);
        }
        return Optional.empty();
    }

    /**
     * Returns whether the caller holds billing read privilege ({@code _admin.billing r} or
     * {@code _billing r}) required for BC Teleplan batch views and downloads.
     *
     * @param security SecurityInfoManager the privilege lookup service
     * @param login LoggedInInfo the authenticated user
     * @return boolean true when authorized to read BC Teleplan batches
     */
    public static boolean hasBillingReadPrivilege(SecurityInfoManager security, LoggedInInfo login) {
        if (security == null || login == null) {
            return false;
        }
        return security.hasPrivilege(login, "_admin.billing", SecurityInfoManager.READ, null)
                || security.hasPrivilege(login, "_billing", SecurityInfoManager.READ, null);
    }

    /**
     * Requires billing read privilege for BC Teleplan group reporting and downloads.
     *
     * @param security SecurityInfoManager the privilege lookup service
     * @param login LoggedInInfo the authenticated user
     * @throws SecurityException when the caller lacks both {@code _admin.billing r} and {@code _billing r}
     */
    public static void requireBillingRead(SecurityInfoManager security, LoggedInInfo login) {
        if (!hasBillingReadPrivilege(security, login)) {
            throw new SecurityException("missing required sec object (_admin.billing or _billing)");
        }
    }

    /**
     * Returns whether the caller may generate clinic-wide ({@code providers=all}) BC Teleplan
     * batches. Requires {@code _admin.billing w} with no active site or team privacy restriction.
     *
     * @param security SecurityInfoManager the privilege lookup service
     * @param login LoggedInInfo the authenticated user
     * @return boolean true when clinic-wide generation is permitted
     */
    public static boolean canGenerateAll(SecurityInfoManager security, LoggedInInfo login) {
        if (security == null || login == null) {
            return false;
        }
        return security.hasPrivilege(login, "_admin.billing", SecurityInfoManager.WRITE, null)
                && !scopeFor(security, login).restricted();
    }

    /**
     * Enforces generation privileges for {@code GenerateTeleplanFile2Action}, resolving
     * optional {@link SiteDao} and {@link ProviderDao} beans from Spring when required.
     *
     * @param security SecurityInfoManager the privilege lookup service
     * @param login LoggedInInfo the authenticated user
     * @param providersParam String the submitted {@code providers} request parameter
     * @param providerDataDao ProviderDataDao used to resolve provider/site scope
     * @throws SecurityException when privileges or provider/site scope are insufficient
     */
    public static void requireGeneratePrivilege(SecurityInfoManager security, LoggedInInfo login,
                                                String providersParam, ProviderDataDao providerDataDao) {
        requireGeneratePrivilege(security, login, providersParam, providerDataDao, null, null);
    }

    /**
     * Enforces generation privileges for {@code GenerateTeleplanFile2Action}.
     *
     * <p>Requires {@code _admin.billing w} for {@code providers=all} or for generating another
     * provider's claims. A caller holding {@code _billing w} without {@code _admin.billing w}
     * may only generate for their own provider's practitioner number (and adding site/team
     * privacy restrictions can only narrow, never widen, that scope). Site- or team-restricted
     * callers cannot generate clinic-wide {@code all} batches, batches for inactive sites, or
     * batches for practitioner numbers shared with out-of-scope providers.</p>
     *
     * @param security SecurityInfoManager the privilege lookup service
     * @param login LoggedInInfo the authenticated user
     * @param providersParam String the submitted {@code providers} request parameter
     * @param providerDataDao ProviderDataDao used to resolve provider/site scope
     * @param siteDao SiteDao optional active-site DAO (resolved lazily from Spring when {@code null})
     * @param providerDao ProviderDao optional provider DAO for duplicate OHIP checks (resolved lazily when {@code null})
     * @throws SecurityException when privileges or provider/site scope are insufficient
     */
    public static void requireGeneratePrivilege(SecurityInfoManager security, LoggedInInfo login,
                                                String providersParam, ProviderDataDao providerDataDao,
                                                SiteDao siteDao, ProviderDao providerDao) {
        if (security == null || login == null) {
            throw new SecurityException("missing required sec object (_admin.billing)");
        }
        boolean hasAdminBillingWrite = security.hasPrivilege(login, "_admin.billing", SecurityInfoManager.WRITE, null);
        boolean hasBillingWrite = security.hasPrivilege(login, "_billing", SecurityInfoManager.WRITE, null);
        if (!hasAdminBillingWrite && !hasBillingWrite) {
            throw new SecurityException("missing required sec object (_admin.billing w or _billing w)");
        }

        String trimmedSelection = StringUtils.trimToEmpty(providersParam);
        boolean restricted = scopeFor(security, login).restricted();

        if (hasAdminBillingWrite && !restricted) {
            return;
        }

        // Clinic-wide generation ("all") requires unrestricted _admin.billing write access.
        if (AsciiStrings.equalsIgnoreCase("all", trimmedSelection) || trimmedSelection.isEmpty()) {
            throw new SecurityException("missing required sec object (_admin.billing)");
        }

        String requestedInsurance = extractInsuranceNo(trimmedSelection);
        if (requestedInsurance.isEmpty()) {
            // Let downstream input validation report a clean 400 only if the caller holds _admin.billing w.
            if (!hasAdminBillingWrite) {
                throw new SecurityException("missing required sec object (_admin.billing)");
            }
            return;
        }

        Scope scope = resolveScope(security, login, providerDataDao, siteDao, providerDao, hasAdminBillingWrite);
        if (!scope.permitsOhipNo(requestedInsurance)) {
            throw new SecurityException("missing required sec object (_admin.billing)");
        }
    }

    /**
     * Resolves the practitioner scope a caller may commit when generating a BC Teleplan batch.
     *
     * <p>{@link #requireGeneratePrivilege} authorizes the requested selection (the invoice
     * header's practitioner). A corrected invoice can still carry claim lines owned by another
     * practitioner, so the generator must check every contributing practitioner against this
     * write scope inside its transaction, before any file is published or claim marked billed.
     * Unrestricted {@code _admin.billing w} callers receive an unrestricted scope; any other
     * caller receives the same monotonic provider/site/team scope used for reads, resolved
     * against write privileges. A caller without billing write privilege receives an empty scope
     * that permits nothing.</p>
     *
     * @param security SecurityInfoManager the privilege lookup service
     * @param login LoggedInInfo the authenticated user
     * @param providerDataDao ProviderDataDao used to resolve provider/site/team records
     * @param siteDao SiteDao optional active-site DAO (resolved lazily from Spring when {@code null})
     * @param providerDao ProviderDao optional provider DAO for duplicate OHIP checks (resolved lazily when {@code null})
     * @return Scope the practitioner numbers whose claims the caller may commit
     * @since 2026-12-07
     */
    public static Scope resolveGenerateScope(SecurityInfoManager security, LoggedInInfo login,
                                             ProviderDataDao providerDataDao, SiteDao siteDao, ProviderDao providerDao) {
        if (security == null || login == null) {
            return new Scope(false, Set.of(), Set.of());
        }
        boolean hasAdminBillingWrite = security.hasPrivilege(login, "_admin.billing", SecurityInfoManager.WRITE, null);
        boolean hasBillingWrite = security.hasPrivilege(login, "_billing", SecurityInfoManager.WRITE, null);
        if (!hasAdminBillingWrite && !hasBillingWrite) {
            return new Scope(false, Set.of(), Set.of());
        }
        return resolveScope(security, login, providerDataDao, siteDao, providerDao, hasAdminBillingWrite);
    }

    /**
     * Resolves the caller's read scope for listing and downloading BC Teleplan batches, resolving
     * optional {@link SiteDao} and {@link ProviderDao} beans from Spring when required.
     *
     * @param security SecurityInfoManager the privilege lookup service
     * @param login LoggedInInfo the authenticated user
     * @param providerDataDao ProviderDataDao used to resolve provider/site/team records
     * @return Scope the resolved provider and practitioner-number scope
     */
    public static Scope resolveReadScope(SecurityInfoManager security, LoggedInInfo login,
                                         ProviderDataDao providerDataDao) {
        return resolveReadScope(security, login, providerDataDao, null, null);
    }

    /**
     * Resolves the caller's read scope for listing and downloading BC Teleplan batches with
     * explicit active-site and duplicate-OHIP collaborators.
     *
     * @param security SecurityInfoManager the privilege lookup service
     * @param login LoggedInInfo the authenticated user
     * @param providerDataDao ProviderDataDao used to resolve provider/site/team records
     * @param siteDao SiteDao optional active-site DAO (resolved lazily from Spring when {@code null})
     * @param providerDao ProviderDao optional provider DAO for duplicate OHIP checks (resolved lazily when {@code null})
     * @return Scope the resolved provider and practitioner-number scope
     */
    public static Scope resolveReadScope(SecurityInfoManager security, LoggedInInfo login,
                                         ProviderDataDao providerDataDao, SiteDao siteDao, ProviderDao providerDao) {
        if (security == null || login == null) {
            return new Scope(false, Set.of(), Set.of());
        }
        boolean hasAdminBillingRead = security.hasPrivilege(login, "_admin.billing", SecurityInfoManager.READ, null);
        return resolveScope(security, login, providerDataDao, siteDao, providerDao, hasAdminBillingRead);
    }

    /**
     * The caller's billing provider scope, without the site restriction for the installation's
     * super-root administrator ({@link SuperRootRole}), whom the release's administrative
     * boundaries also leave unrestricted. Team restrictions are kept.
     */
    private static BillingOnProviderScope scopeFor(SecurityInfoManager security, LoggedInInfo login) {
        BillingOnProviderScope scope = BillingOnProviderScope.forLogin(security, login);
        if (scope.siteAccessPrivacy() && SuperRootRole.isHeldByFullAdministrator(security, login)) {
            return new BillingOnProviderScope(scope.teamBillingOnly(), false, scope.teamAccessPrivacy());
        }
        return scope;
    }

    private static Scope resolveScope(SecurityInfoManager security, LoggedInInfo login,
                                      ProviderDataDao providerDataDao, SiteDao siteDao,
                                      ProviderDao providerDao, boolean hasAdminBilling) {
        String callerProviderNo = login.getLoggedInProviderNo();
        BillingOnProviderScope restriction = scopeFor(security, login);
        if (hasAdminBilling && !restriction.restricted()) {
            return new Scope(true, Set.of(), Set.of());
        }

        Set<String> allowedProviders = new HashSet<>();
        Set<String> resolvedProviders = allowedProviders;
        if (callerProviderNo != null && !callerProviderNo.isBlank()) {
            String self = callerProviderNo.trim();
            if (hasAdminBilling) {
                // Site- or team-restricted billing admins see only providers within their restricted scope.
                if (providerDataDao != null) {
                    restriction.historyProviderNumbers(providerDataDao, self)
                            .ifPresent(allowedProviders::addAll);
                }
            } else {
                // Non-admin _billing holders are always scoped to their own provider identity;
                // adding site/team privacy restrictions must never widen access to other providers.
                if (restriction.restricted() && providerDataDao != null) {
                    restriction.historyProviderNumbers(providerDataDao, self)
                            .filter(permitted -> permitted.contains(self))
                            .ifPresent(ignored -> allowedProviders.add(self));
                } else {
                    allowedProviders.add(self);
                }
            }

            if (restriction.siteAccessPrivacy() && !allowedProviders.isEmpty()) {
                SiteDao resolvedSiteDao = siteDao != null ? siteDao : SpringUtils.getBean(SiteDao.class);
                resolvedProviders = filterByActiveSites(resolvedSiteDao, self, allowedProviders);
            }
        }

        Set<String> allowedOhipNos = resolveOhipNumbers(providerDataDao, providerDao, resolvedProviders);
        return new Scope(false, Set.copyOf(resolvedProviders), Set.copyOf(allowedOhipNos));
    }

    /**
     * Evaluates whether a caller may access a single {@link BillActivity} row.
     *
     * <p>Only clinic-wide callers may access a file with no verified practitioner scope.
     * An invoice header and the creator can both differ from the practitioners in a file.</p>
     *
     * @param batch BillActivity the batch record
     * @param scope Scope the caller's resolved scope
     * @return boolean true when the batch belongs to a permitted provider/site
     */
    public static boolean permitsBatch(BillActivity batch, Scope scope) {
        if (batch == null || scope == null) {
            return false;
        }
        return permitsPractitioners(batch.getTeleplanMspPractitioners(), scope)
                && permitsPractitioners(batch.getTeleplanHtmlPractitioners(), scope);
    }

    public static boolean permitsFileInBatch(String filename, BillActivity batch, Scope scope) {
        return batch != null && scope != null
                && (!filename.equals(batch.getOhipFilename()) || permitsPractitioners(batch.getTeleplanMspPractitioners(), scope))
                && (!filename.equals(batch.getHtmlFilename()) || permitsPractitioners(batch.getTeleplanHtmlPractitioners(), scope));
    }

    private static boolean permitsPractitioners(List<String> practitioners, Scope scope) {
        return scope.unrestricted() || (!practitioners.isEmpty() && practitioners.stream().allMatch(scope::permitsOhipNo));
    }

    /**
     * Evaluates whether a caller may download a file matching the given {@link BillActivity} rows
     * and requested {@link ReportType}.
     *
     * <p>Every non-deleted batch referencing the file must be permitted by the caller's scope so
     * a shared multi-provider Teleplan claim file cannot leak another provider's or site's claims.
     * When {@code reportType} is {@link ReportType#MSP} or {@link ReportType#HTML}, at least one
     * matching batch must bind the filename to that column.</p>
     *
     * @param filename String the exact validated basename requested
     * @param batches List of current {@link BillActivity} rows referencing {@code filename}
     * @param reportType ReportType the required artifact column binding
     * @param scope Scope the caller's resolved scope
     * @return boolean true when download is authorized
     */
    public static boolean permitsDownload(String filename, List<BillActivity> batches,
                                          ReportType reportType, Scope scope) {
        if (filename == null || filename.isBlank() || batches == null || batches.isEmpty()
                || reportType == null || scope == null) {
            return false;
        }
        boolean typeMatched = false;
        for (BillActivity batch : batches) {
            if (!permitsFileInBatch(filename, batch, scope)) {
                return false;
            }
            boolean matchesMsp = filename.equals(batch.getOhipFilename());
            boolean matchesHtml = filename.equals(batch.getHtmlFilename());
            if (reportType == ReportType.MSP && matchesMsp) {
                typeMatched = true;
            } else if (reportType == ReportType.HTML && matchesHtml) {
                typeMatched = true;
            } else if (reportType == ReportType.ANY && (matchesMsp || matchesHtml)) {
                typeMatched = true;
            }
        }
        return typeMatched;
    }

    /**
     * Returns whether the batch list should offer a download link for one file, using the same
     * decision {@code DownloadBilling2Action} makes when the link is followed.
     *
     * <p>Each file of a row is decided on its own. In a multi-provider batch the shared MSP claim
     * file can be out of scope while a provider's own HTML report is not, so the page must show
     * the row whenever at least one of its links passes this check.</p>
     *
     * @param filename String the MSP or HTML filename recorded on the listed row
     * @param reportType ReportType the link's {@code type} parameter
     * @param currentByFilename Function returning the current {@link BillActivity} rows that reference a filename
     * @param scope Scope the caller's resolved read scope
     * @return boolean true when following the link would serve the file
     * @since 2026-12-07
     */
    public static boolean permitsListedDownload(String filename, ReportType reportType,
                                                java.util.function.Function<String, List<BillActivity>> currentByFilename,
                                                Scope scope) {
        if (filename == null || filename.isBlank() || currentByFilename == null) {
            return false;
        }
        return permitsDownload(filename, currentByFilename.apply(filename), reportType, scope);
    }

    private static Set<String> filterByActiveSites(SiteDao siteDao, String callerProviderNo,
                                                   Set<String> candidates) {
        if (siteDao == null) {
            return Set.of();
        }
        List<Site> callerSites = activeSites(siteDao.getActiveSitesByProviderNo(callerProviderNo));
        if (callerSites.isEmpty()) {
            return Set.of();
        }
        Set<String> filtered = new HashSet<>();
        for (String candidate : candidates) {
            if (candidate == null || candidate.isBlank()) {
                continue;
            }
            String trimmed = candidate.trim();
            if (trimmed.equals(callerProviderNo)) {
                filtered.add(trimmed);
                continue;
            }
            List<Site> candidateSites = activeSites(siteDao.getActiveSitesByProviderNo(trimmed));
            if (sharesActiveSite(callerSites, candidateSites)) {
                filtered.add(trimmed);
            }
        }
        return filtered;
    }

    private static List<Site> activeSites(List<Site> sites) {
        if (sites == null || sites.isEmpty()) {
            return List.of();
        }
        return sites.stream()
                .filter(site -> site != null && site.getStatus() != 0)
                .toList();
    }

    private static boolean sharesActiveSite(List<Site> callerSites, List<Site> candidateSites) {
        if (callerSites.isEmpty() || candidateSites.isEmpty()) {
            return false;
        }
        for (Site candidateSite : candidateSites) {
            for (Site callerSite : callerSites) {
                if (sameSite(callerSite, candidateSite)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean sameSite(Site left, Site right) {
        if (left.getSiteId() != null && right.getSiteId() != null) {
            return left.getSiteId().equals(right.getSiteId());
        }
        return left.getName() != null && left.getName().equals(right.getName());
    }

    private static Set<String> resolveOhipNumbers(ProviderDataDao providerDataDao, ProviderDao providerDao,
                                                  Set<String> allowedProviders) {
        Set<String> candidateOhipNos = new HashSet<>();
        if (providerDataDao == null || allowedProviders == null || allowedProviders.isEmpty()) {
            return candidateOhipNos;
        }
        for (String providerNo : allowedProviders) {
            if (providerNo == null || providerNo.isBlank()) {
                continue;
            }
            ProviderData pd = providerDataDao.findByProviderNo(providerNo);
            if (pd != null && pd.getOhipNo() != null && !pd.getOhipNo().isBlank()
                    && !UNASSIGNED_PRACTITIONER.equals(pd.getOhipNo().trim())) {
                candidateOhipNos.add(pd.getOhipNo().trim());
            }
        }
        if (candidateOhipNos.isEmpty()) {
            return candidateOhipNos;
        }
        ProviderDao resolvedProviderDao = providerDao != null ? providerDao : SpringUtils.getBean(ProviderDao.class);
        if (resolvedProviderDao == null) {
            return Set.of();
        }
        Set<String> unambiguous = new HashSet<>();
        for (String ohipNo : candidateOhipNos) {
            List<Provider> holders = resolvedProviderDao.getBillableProvidersByOHIPNo(ohipNo);
            if (holders == null) {
                continue;
            }
            boolean sharedOutsideScope = false;
            for (Provider holder : holders) {
                String holderNo = holder == null ? null : holder.getProviderNo();
                if (holderNo == null || !allowedProviders.contains(holderNo.trim())) {
                    sharedOutsideScope = true;
                    break;
                }
            }
            if (!sharedOutsideScope) {
                unambiguous.add(ohipNo);
            }
        }
        return unambiguous;
    }

    private static String extractInsuranceNo(String providersParam) {
        String first = providersParam.split(",", 2)[0].trim();
        return first.matches("[0-9]{5}") ? first : "";
    }

    /** Corrected invoices can contain practitioners outside the invoice header's scope. */
    public static void requireContributors(Scope writeScope, java.util.Set<String> practitioners) {
        if (writeScope == null || !practitioners.stream().allMatch(writeScope::permitsOhipNo)) {
            throw new SecurityException("missing required sec object (_admin.billing)");
        }
    }
}
