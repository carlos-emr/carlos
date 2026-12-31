/**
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * Provider linking rules were first implemented by Deval Italiya in
 * open-osp/Open-O pull request #196 (GPL); this CARLOS implementation is
 * adapted from that work.
 */
package io.github.carlos_emr.carlos.hospitalReportManager.service;

import java.util.Date;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.Objects;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.IncomingLabRulesDao;
import io.github.carlos_emr.carlos.commn.model.IncomingLabRules;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;

/**
 * Routes an HRM report to a provider's inbox, the way a manual "assign provider" does.
 *
 * <p>One routing, three steps, always together:</p>
 * <ol>
 *   <li>add an unsigned {@code HRMDocumentToProvider} row for the provider, unless one exists;</li>
 *   <li>apply that provider's current HRM forwarding rules ({@code IncomingLabRules} whose forward
 *       types include {@code HRM}), again only for providers not already routed;</li>
 *   <li>drop the report's unclaimed ({@code -1}) rows, now that a real provider holds it. This is
 *       a bulk delete: see {@code HRMDocumentToProviderDao#deleteByHrmDocumentIdAndProviderNo}.</li>
 * </ol>
 *
 * <p>The unclaimed row stays while {@link HrmUnmatchedProviders} names a recipient that CARLOS does not know:
 * the report was sent to that person too, and the unclaimed list is where staff find out.</p>
 *
 * <p>{@code HRMDocumentToProvider} has no unique key on (report, provider), so every step checks
 * before it inserts: a duplicate row survives the first one's sign-off and keeps the report in
 * the inbox. Callers are expected to hold the report lock
 * ({@code HRMDocumentDao.findForUpdate}); the methods join the caller's transaction.</p>
 *
 * @since 2026-09-26
 */
@Service
public class HrmProviderRoutingService {

    /** Provider number HRM uses for a report no real provider has claimed. */
    public static final String UNCLAIMED_PROVIDER_NO = "-1";

    private static final String HRM_FORWARD_TYPE = "HRM";

    private final HRMDocumentToProviderDao hrmDocumentToProviderDao;
    private final IncomingLabRulesDao incomingLabRulesDao;
    private final HRMDocumentDao hrmDocumentDao;

    public HrmProviderRoutingService(HRMDocumentToProviderDao hrmDocumentToProviderDao,
                                     IncomingLabRulesDao incomingLabRulesDao,
                                     HRMDocumentDao hrmDocumentDao) {
        this.hrmDocumentToProviderDao = hrmDocumentToProviderDao;
        this.incomingLabRulesDao = incomingLabRulesDao;
        this.hrmDocumentDao = hrmDocumentDao;
    }

    /**
     * Routes the report to the provider, applies their HRM forwarding rules and removes the
     * unclaimed rows.
     *
     * <p>This also settles the report's unknown recipient, with two exceptions, in which nothing says that
     * the assignment was meant for that person: the user passes on a report from their own inbox, or
     * several recipients are unknown. Then {@link #dismissUnknownRecipients} settles them.</p>
     *
     * @param hrmDocumentId the report, which must exist
     * @param providerNo the provider to route to
     * @param assignedBy the provider number of the user who assigns, may be {@code null}
     * @return {@code true} when a routing row was created for {@code providerNo} itself;
     *         {@code false} when the provider already had one
     * @throws IllegalArgumentException when {@code providerNo} is blank, before anything is
     *         written: a row for no provider is in nobody's inbox, and adding it would still
     *         drop the unclaimed rows that keep the report visible
     */
    @Transactional
    public boolean assignProvider(int hrmDocumentId, String providerNo, String assignedBy) {
        if (StringUtils.isBlank(providerNo)) {
            throw new IllegalArgumentException("an HRM report cannot be routed to a blank provider");
        }
        boolean passesOnOwnReport = assignedBy != null && !routesOf(hrmDocumentId, assignedBy).isEmpty();
        boolean created = addRoutingIfAbsent(hrmDocumentId, providerNo, null);
        applyForwardingRules(hrmDocumentId, providerNo);
        if (!passesOnOwnReport && unknownRecipients(hrmDocumentId).size() == 1) {
            forgetUnknownRecipients(hrmDocumentId);
        }
        removeUnclaimedRouting(hrmDocumentId);
        return created;
    }

    /** The provider has opened the report: it is no longer new in their own inbox. Needs no lock on the report. */
    @Transactional
    public void markViewed(int hrmDocumentId, String providerNo) {
        if (StringUtils.isNotBlank(providerNo)) {
            hrmDocumentToProviderDao.markViewed(hrmDocumentId, providerNo);
        }
    }

    /**
     * Takes a report off the unclaimed list although CARLOS does not know one of its recipients.
     *
     * @param hrmDocumentId the report, locked by the caller
     * @return {@code false}, and nothing changes, when no provider holds the report: it would be in no inbox
     */
    @Transactional
    public boolean dismissUnknownRecipients(int hrmDocumentId) {
        if (!isHeldByAProvider(hrmDocumentId)) {
            return false;
        }
        forgetUnknownRecipients(hrmDocumentId);
        removeUnclaimedRouting(hrmDocumentId);
        return true;
    }

    /**
     * Records a provider's sign-off of a report, or withdraws it.
     *
     * <p>The HRM viewer's "Sign-Off" and the Inbox's bulk "File" both end here (issue #6990), so a
     * report signed off from either place leaves the provider's inbox the same way.</p>
     *
     * <p>EVERY routing row the provider holds for the report is updated, not the last one.
     * {@code HRMDocumentToProvider} has no unique key on (report, provider), and signing off one
     * row left any other unsigned row for the same pair behind, so the report stayed listed. A
     * provider with no row of their own claims the report's unclaimed ({@code -1}) rows, unless
     * another provider holds the report: those rows then wait for a recipient CARLOS does not know.
     * With no row at all, one is created for the provider: a report opened through another
     * provider's inbox, or one that was never routed.</p>
     *
     * <p>The caller holds the report lock ({@code HRMDocumentDao.findForUpdate}) and has checked
     * that the report exists: a routing row that points at no report breaks every later inbox
     * load for its provider.</p>
     *
     * @param hrmDocumentId the report, which must exist
     * @param providerNo the provider signing off
     * @param signedOff 1 to sign off, 0 to withdraw the sign-off. Nothing else is accepted: the
     *        inbox queries match only 0 and 1, so any other value hides the report from every view
     * @param signedOffAt the time to record on the rows
     * @return how many rows this call moved from unsigned to signed off, which is how many left an
     *         inbox. A created row never sat in an inbox and is not counted, and neither is a row
     *         whose state was {@code NULL}: the inbox counts rows whose state is exactly 0
     * @throws IllegalArgumentException when {@code signedOff} is neither 0 nor 1
     */
    @Transactional
    public int setSignedOff(int hrmDocumentId, String providerNo, int signedOff, Date signedOffAt) {
        if (signedOff != 0 && signedOff != 1) {
            throw new IllegalArgumentException("signedOff must be 0 or 1");
        }
        List<HRMDocumentToProvider> rows = routesOf(hrmDocumentId, providerNo);
        if (rows.isEmpty() && (unknownRecipients(hrmDocumentId).isEmpty() || !isHeldByAProvider(hrmDocumentId))) {
            // No row of their own: claim the unclaimed ones instead of adding a second row.
            rows = routesOf(hrmDocumentId, UNCLAIMED_PROVIDER_NO);
            forgetUnknownRecipients(hrmDocumentId);
        }
        if (rows.isEmpty()) {
            HRMDocumentToProvider created = new HRMDocumentToProvider();
            created.setHrmDocumentId(hrmDocumentId);
            created.setProviderNo(providerNo);
            created.setSignedOff(signedOff);
            created.setSignedOffTimestamp(signedOffAt);
            hrmDocumentToProviderDao.persist(created);
            return 0;
        }
        int leftInbox = 0;
        for (HRMDocumentToProvider row : rows) {
            // Read the stored state before writing: only a row whose state is exactly 0 is in an
            // inbox (CategoryData: "hp.signedOff=0"), so only such a row can leave it. The column
            // is nullable and "signedOff = 0" does not match NULL, so a legacy NULL row was never
            // counted and must not be counted as cleared.
            hrmDocumentToProviderDao.refresh(row);
            boolean wasUnsigned = Integer.valueOf(0).equals(row.getSignedOff());
            row.setProviderNo(providerNo);
            row.setSignedOff(signedOff);
            row.setSignedOffTimestamp(signedOffAt);
            hrmDocumentToProviderDao.merge(row);
            if (signedOff == 1 && wasUnsigned) {
                leftInbox++;
            }
        }
        return leftInbox;
    }

    /**
     * Reconciles rule-owned access with the current patient and MRP under the caller's report lock.
     * Independent assignments are never deleted. Repeating an unchanged match preserves sign-off.
     * A null provider revokes obsolete automatic access even after the clinic disables the rule.
     * @return whether the direct MRP row was newly created (for accurate auditing)
     */
    @Transactional
    public boolean reconcileMrpRouting(int hrmDocumentId, Integer demographicNo, String providerNo) {
        Set<String> desired = new LinkedHashSet<>();
        if (providerNo != null && demographicNo != null) {
            desired.add(providerNo);
            desired.addAll(forwardedProviders(providerNo));
        }
        for (HRMDocumentToProvider existing : hrmDocumentToProviderDao.findByHrmDocumentId(hrmDocumentId)) {
            if (existing.getMrpDemographicNo() != null
                    && (!Objects.equals(demographicNo, existing.getMrpDemographicNo())
                        || !desired.contains(existing.getProviderNo()))) {
                hrmDocumentToProviderDao.deleteAutomaticRouting(existing.getId());
            }
        }
        boolean created = false;
        for (String recipient : desired) {
            boolean added = addRoutingIfAbsent(hrmDocumentId, recipient, demographicNo);
            if (recipient.equals(providerNo)) created = added;
        }
        if (!desired.isEmpty()) {
            removeUnclaimedRouting(hrmDocumentId);
        } else if (hrmDocumentToProviderDao.findByHrmDocumentId(hrmDocumentId).isEmpty()) {
            // Unlinking must not leave a result with no inbox at all.
            addRoutingIfAbsent(hrmDocumentId, UNCLAIMED_PROVIDER_NO, null);
        }
        return created;
    }

    private List<HRMDocumentToProvider> routesOf(int hrmDocumentId, String providerNo) {
        List<HRMDocumentToProvider> rows =
                hrmDocumentToProviderDao.findByHrmDocumentIdAndProviderNoList(hrmDocumentId, providerNo);
        return rows == null ? List.of() : rows;
    }

    private boolean isHeldByAProvider(int hrmDocumentId) {
        return hrmDocumentToProviderDao.findByHrmDocumentId(hrmDocumentId).stream()
                .anyMatch(row -> !UNCLAIMED_PROVIDER_NO.equals(row.getProviderNo()));
    }

    private List<String> unknownRecipients(int hrmDocumentId) {
        return HrmUnmatchedProviders.names(hrmDocumentDao.find(hrmDocumentId));
    }

    private void forgetUnknownRecipients(int hrmDocumentId) {
        HRMDocument report = hrmDocumentDao.find(hrmDocumentId);
        if (report != null && !HrmUnmatchedProviders.names(report).isEmpty()) {
            report.setUnmatchedProviders(null);
            hrmDocumentDao.merge(report);
        }
    }

    private boolean addRoutingIfAbsent(int hrmDocumentId, String providerNo, Integer demographicNo) {
        List<HRMDocumentToProvider> existing = routesOf(hrmDocumentId, providerNo);
        if (!existing.isEmpty()) {
            if (demographicNo == null) {
                // A later manual assignment is an independent reason to retain access.
                for (HRMDocumentToProvider row : existing) {
                    if (row.getMrpDemographicNo() != null) {
                        row.setMrpDemographicNo(null);
                        hrmDocumentToProviderDao.merge(row);
                    }
                }
            }
            return false;
        }
        HRMDocumentToProvider routing = new HRMDocumentToProvider();
        routing.setHrmDocumentId(hrmDocumentId);
        routing.setProviderNo(providerNo);
        routing.setSignedOff(0);
        routing.setMrpDemographicNo(demographicNo);
        hrmDocumentToProviderDao.persist(routing);
        return true;
    }

    private Set<String> forwardedProviders(String providerNo) {
        Set<String> recipients = new LinkedHashSet<>();
        List<IncomingLabRules> rules = incomingLabRulesDao.findCurrentByProviderNo(providerNo);
        if (rules != null) {
            for (IncomingLabRules rule : rules) {
                String forwardTo = StringUtils.trimToNull(rule.getFrwdProviderNo());
                // HRM forwarding remains one hop, including when the recipient forwards back.
                if (forwardTo != null && rule.getForwardTypeStrings().contains(HRM_FORWARD_TYPE)) {
                    recipients.add(forwardTo);
                }
            }
        }
        return recipients;
    }

    private void applyForwardingRules(int hrmDocumentId, String providerNo) {
        for (String recipient : forwardedProviders(providerNo)) {
            addRoutingIfAbsent(hrmDocumentId, recipient, null);
        }
    }

    private void removeUnclaimedRouting(int hrmDocumentId) {
        if (!unknownRecipients(hrmDocumentId).isEmpty()) {
            return;
        }
        // Every unclaimed row, not the last one only: a survivor keeps the report on the "all"
        // view. A bulk delete, because the caller may already have loaded these rows into
        // HRMDocument.matchedProviders; EntityManager.remove() on one of them made the next flush
        // throw TransientPropertyValueException and roll the whole assignment back.
        hrmDocumentToProviderDao.deleteByHrmDocumentIdAndProviderNo(hrmDocumentId, UNCLAIMED_PROVIDER_NO);
    }
}
