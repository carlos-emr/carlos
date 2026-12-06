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

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.billing.CA.model.BillActivity;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnProviderScope;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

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
 *       must belong to the caller's permitted providers/sites.</li>
 *   <li>When a download specifies a {@link ReportType} ({@code msp} or {@code html}), the
 *       requested filename must match that column on the authorized {@link BillActivity} rows.</li>
 * </ul>
 *
 * @since 2026-12-06
 */
public final class BcTeleplanAccessValidator {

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
            return ohipNo != null && !ohipNo.isBlank() && allowedOhipNos.contains(ohipNo.trim());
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
        String normalized = rawType.trim().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "msp" -> Optional.of(ReportType.MSP);
            case "html" -> Optional.of(ReportType.HTML);
            default -> Optional.empty();
        };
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
                && !BillingOnProviderScope.forLogin(security, login).restricted();
    }

    /**
     * Enforces generation privileges for {@code ViewGenTeleplanGroupReport2Action}.
     *
     * <p>Requires {@code _admin.billing w} for {@code providers=all} or for generating another
     * provider's claims. A caller holding {@code _billing w} without {@code _admin.billing w}
     * may only generate for their own provider's practitioner number (and adding site/team
     * privacy restrictions can only narrow, never widen, that scope). Site- or team-restricted
     * callers cannot generate clinic-wide {@code all} batches or batches for providers outside
     * their restricted scope.</p>
     *
     * @param security SecurityInfoManager the privilege lookup service
     * @param login LoggedInInfo the authenticated user
     * @param providersParam String the submitted {@code providers} request parameter
     * @param providerDataDao ProviderDataDao used to resolve provider/site scope
     * @throws SecurityException when privileges or provider/site scope are insufficient
     */
    public static void requireGeneratePrivilege(SecurityInfoManager security, LoggedInInfo login,
                                                String providersParam, ProviderDataDao providerDataDao) {
        if (security == null || login == null) {
            throw new SecurityException("missing required sec object (_admin.billing)");
        }
        boolean hasAdminBillingWrite = security.hasPrivilege(login, "_admin.billing", SecurityInfoManager.WRITE, null);
        boolean hasBillingWrite = security.hasPrivilege(login, "_billing", SecurityInfoManager.WRITE, null);
        if (!hasAdminBillingWrite && !hasBillingWrite) {
            throw new SecurityException("missing required sec object (_admin.billing w or _billing w)");
        }

        String trimmedSelection = StringUtils.trimToEmpty(providersParam);
        boolean restricted = BillingOnProviderScope.forLogin(security, login).restricted();

        if (hasAdminBillingWrite && !restricted) {
            return;
        }

        // Clinic-wide generation ("all") requires unrestricted _admin.billing write access.
        if ("all".equalsIgnoreCase(trimmedSelection) || trimmedSelection.isEmpty()) {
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

        Scope scope = resolveScope(security, login, providerDataDao, hasAdminBillingWrite);
        if (!scope.permitsOhipNo(requestedInsurance)) {
            throw new SecurityException("missing required sec object (_admin.billing)");
        }
    }

    /**
     * Resolves the caller's read scope for listing and downloading BC Teleplan batches.
     *
     * @param security SecurityInfoManager the privilege lookup service
     * @param login LoggedInInfo the authenticated user
     * @param providerDataDao ProviderDataDao used to resolve provider/site/team records
     * @return Scope the resolved provider and practitioner-number scope
     */
    public static Scope resolveReadScope(SecurityInfoManager security, LoggedInInfo login,
                                         ProviderDataDao providerDataDao) {
        if (security == null || login == null) {
            return new Scope(false, Set.of(), Set.of());
        }
        boolean hasAdminBillingRead = security.hasPrivilege(login, "_admin.billing", SecurityInfoManager.READ, null);
        return resolveScope(security, login, providerDataDao, hasAdminBillingRead);
    }

    private static Scope resolveScope(SecurityInfoManager security, LoggedInInfo login,
                                      ProviderDataDao providerDataDao, boolean hasAdminBilling) {
        String callerProviderNo = login.getLoggedInProviderNo();
        BillingOnProviderScope restriction = BillingOnProviderScope.forLogin(security, login);
        if (hasAdminBilling && !restriction.restricted()) {
            return new Scope(true, Set.of(), Set.of());
        }

        Set<String> allowedProviders = new HashSet<>();
        if (hasAdminBilling) {
            // Site- or team-restricted billing admins see only providers within their restricted scope.
            if (providerDataDao != null && callerProviderNo != null && !callerProviderNo.isBlank()) {
                restriction.historyProviderNumbers(providerDataDao, callerProviderNo.trim())
                        .ifPresent(allowedProviders::addAll);
            }
        } else if (callerProviderNo != null && !callerProviderNo.isBlank()) {
            // Non-admin _billing holders are always scoped to their own provider identity;
            // adding site/team privacy restrictions must never widen access to other providers.
            String self = callerProviderNo.trim();
            if (restriction.restricted() && providerDataDao != null) {
                restriction.historyProviderNumbers(providerDataDao, self)
                        .filter(permitted -> permitted.contains(self))
                        .ifPresent(ignored -> allowedProviders.add(self));
            } else {
                allowedProviders.add(self);
            }
        }

        Set<String> allowedOhipNos = resolveOhipNumbers(providerDataDao, allowedProviders);
        return new Scope(false, Set.copyOf(allowedProviders), Set.copyOf(allowedOhipNos));
    }

    /**
     * Evaluates whether a caller may access a single {@link BillActivity} row.
     *
     * @param batch BillActivity the batch record
     * @param scope Scope the caller's resolved scope
     * @return boolean true when the batch belongs to a permitted provider/site
     */
    public static boolean permitsBatch(BillActivity batch, Scope scope) {
        if (batch == null || scope == null) {
            return false;
        }
        if (scope.unrestricted()) {
            return true;
        }
        String batchOhip = batch.getProviderOhipNo();
        if (batchOhip != null && !batchOhip.isBlank() && !"all".equalsIgnoreCase(batchOhip.trim())) {
            return scope.permitsOhipNo(batchOhip);
        }
        // Fallback only when a batch record carries no specific practitioner number: require creator in scope.
        return scope.permitsProviderNo(batch.getCreator());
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
            if (!permitsBatch(batch, scope)) {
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

    private static Set<String> resolveOhipNumbers(ProviderDataDao providerDataDao, Collection<String> providerNos) {
        Set<String> ohipNos = new HashSet<>();
        if (providerDataDao == null || providerNos == null) {
            return ohipNos;
        }
        for (String providerNo : providerNos) {
            if (providerNo == null || providerNo.isBlank()) {
                continue;
            }
            ProviderData pd = providerDataDao.findByProviderNo(providerNo);
            if (pd != null && pd.getOhipNo() != null && !pd.getOhipNo().isBlank()) {
                ohipNos.add(pd.getOhipNo().trim());
            }
        }
        return ohipNos;
    }

    private static String extractInsuranceNo(String providersParam) {
        String first = providersParam.split(",", 2)[0].trim();
        return first.matches("[0-9]{5}") ? first : "";
    }
}
