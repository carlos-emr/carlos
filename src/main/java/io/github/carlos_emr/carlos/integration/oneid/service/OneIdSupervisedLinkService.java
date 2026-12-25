/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdSecurityEpochDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdSecurityEpoch;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAuthorizationFlowService.StagedLinkIdentity;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.LogSafe;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * The confirmation of a first ONE ID link by a second person, who holds
 * {@code _admin.oneid.recovery}.
 *
 * <p>ONE ID can answer from a session that somebody else left open on the workstation, and CARLOS
 * cannot see when the user last signed in there. Until the broker's {@code auth_time} may be
 * trusted, another person therefore makes sure that the ONE ID is the clinician's own. That person
 * also records the e-mail address for security notices, which a link needs. The clinician then
 * finishes the link on their own page; confirming alone links nothing.</p>
 *
 * <p>The caller checks the privilege.</p>
 *
 * @since 2026-12-24
 */
public class OneIdSupervisedLinkService {

    /** What came of a confirmation. Everything but {@link #CONFIRMED} left the request as it was. */
    public enum Outcome {
        CONFIRMED,
        /** The request was finished or cancelled, or its time is over. */
        REQUEST_ENDED,
        /** The confirming person is the one who asked for the link. */
        OWN_REQUEST,
        /** The code is not the one on the screen of the person who asked. */
        WRONG_CHECK_CODE
    }

    /**
     * One request on the recovery page. It leaves out the check code: the person who confirms has
     * to get that from the person who asked.
     *
     * @param endsAt            Date when the other person can no longer finish the link
     * @param notificationEmail String the recorded address for security notices, or {@code null}
     * @param confirmed         boolean whether somebody has confirmed it already
     */
    public record WaitingLink(
            Long attemptId,
            String userName,
            String providerName,
            String upstreamIdp,
            Date endsAt,
            String notificationEmail,
            boolean confirmed) {
    }

    /**
     * What the confirming person sent.
     *
     * @param checkCode         String the code the other person read out, in any case, with or without separators
     * @param notificationEmail String address for security notices; blank keeps the recorded one
     */
    public record ConfirmationRequest(
            Long attemptId,
            String checkCode,
            String notificationEmail,
            Integer operatorSecurityNo,
            String operatorProviderNo,
            String clientIp) {
    }

    /** The outcome, with the reference of the audit record when the link was confirmed. */
    public record ConfirmationResult(Outcome outcome, String supportRef) {
    }

    private final OneIdAuthorizationFlowService flowService;
    private final OneIdAccountLinkService accountLinkService;
    private final OneIdSecurityEpochDao securityEpochDao;
    private final SecurityDao securityDao;
    private final ProviderDao providerDao;
    private final OneIdSecurityAuditService auditService;
    private final OneIdAccountLinkService.StrictLogWriter strictLogWriter;

    /** Constructs the service with the production log writer, {@link LogAction#addLogStrict}. */
    public OneIdSupervisedLinkService(
            OneIdAuthorizationFlowService flowService,
            OneIdAccountLinkService accountLinkService,
            OneIdSecurityEpochDao securityEpochDao,
            SecurityDao securityDao,
            ProviderDao providerDao,
            OneIdSecurityAuditService auditService) {
        this(flowService, accountLinkService, securityEpochDao, securityDao, providerDao, auditService,
                (providerNo, action, content, contentId, ip, data) ->
                        LogAction.addLogStrict(providerNo, action, content, contentId, ip, null, data));
    }

    /** Constructs the service with an injectable log writer for tests. */
    public OneIdSupervisedLinkService(
            OneIdAuthorizationFlowService flowService,
            OneIdAccountLinkService accountLinkService,
            OneIdSecurityEpochDao securityEpochDao,
            SecurityDao securityDao,
            ProviderDao providerDao,
            OneIdSecurityAuditService auditService,
            OneIdAccountLinkService.StrictLogWriter strictLogWriter) {
        this.flowService = Objects.requireNonNull(flowService, "flowService");
        this.accountLinkService = Objects.requireNonNull(accountLinkService, "accountLinkService");
        this.securityEpochDao = Objects.requireNonNull(securityEpochDao, "securityEpochDao");
        this.securityDao = Objects.requireNonNull(securityDao, "securityDao");
        this.providerDao = Objects.requireNonNull(providerDao, "providerDao");
        this.auditService = Objects.requireNonNull(auditService, "auditService");
        this.strictLogWriter = Objects.requireNonNull(strictLogWriter, "strictLogWriter");
    }

    /**
     * Lists the link requests that wait, without the asking person's own: nobody confirms themselves.
     *
     * @param config             OneIdProfileConfig active config
     * @param operatorSecurityNo Integer {@code security_no} of the person who looks at the list
     * @return List&lt;WaitingLink&gt; waiting requests, oldest first
     */
    @Transactional(readOnly = true)
    public List<WaitingLink> findWaitingLinks(OneIdProfileConfig config, Integer operatorSecurityNo) {
        return flowService.findStagedLinkIdentities(config).stream()
                .filter(staged -> !staged.intendedSecurityNo().equals(operatorSecurityNo))
                .map(this::describe)
                .toList();
    }

    private WaitingLink describe(StagedLinkIdentity staged) {
        Security security = securityDao.find(staged.intendedSecurityNo());
        Provider provider = providerDao.getProvider(staged.intendedProviderNo());
        return new WaitingLink(
                staged.attemptId(),
                security != null ? security.getUserName() : null,
                provider != null ? provider.getFormattedName() : staged.intendedProviderNo(),
                staged.upstreamIdp(),
                Date.from(staged.expiresAt()),
                recordedEmail(staged.intendedSecurityNo()),
                staged.verifiedByOperatorSecurityNo() != null);
    }

    /**
     * Confirms one waiting link request and records the address for security notices, in one
     * transaction. The link itself is made when the other person finishes it.
     *
     * @param config  OneIdProfileConfig active config
     * @param request ConfirmationRequest what the confirming person sent
     * @return ConfirmationResult the outcome
     * @throws OneIdAccountLinkException {@code VERIFIED_CONTACT_REQUIRED} when the account has no
     *                                   recorded address and the request brings no valid one
     */
    @Transactional
    public ConfirmationResult confirm(OneIdProfileConfig config, ConfirmationRequest request) {
        Objects.requireNonNull(request.operatorSecurityNo(), "operatorSecurityNo");
        Optional<StagedLinkIdentity> waiting = flowService.lockStagedLinkIdentity(request.attemptId(), config);
        if (waiting.isEmpty()) {
            return new ConfirmationResult(Outcome.REQUEST_ENDED, null);
        }
        StagedLinkIdentity staged = waiting.get();
        Integer targetSecurityNo = staged.intendedSecurityNo();
        if (request.operatorSecurityNo().equals(targetSecurityNo)) {
            return new ConfirmationResult(Outcome.OWN_REQUEST, null);
        }
        if (!canonicalCode(staged.checkCode()).equals(canonicalCode(request.checkCode()))) {
            return new ConfirmationResult(Outcome.WRONG_CHECK_CODE, null);
        }

        String supportRef = OneIdSecurityAuditService.newSupportRef();
        boolean brought = request.notificationEmail() != null && !request.notificationEmail().isBlank();
        boolean keepsAddress = !brought && recordedEmail(targetSecurityNo) != null;
        if (!keepsAddress) {
            accountLinkService.recordVerifiedNotificationContact(
                    targetSecurityNo, request.notificationEmail(), null, supportRef);
        }
        flowService.recordOperatorVerification(staged, request.operatorSecurityNo(), config);

        auditService.recordInTransaction(
                config.getDeploymentIdAsString(),
                "ACCOUNT_LINK_CONFIRMED_BY_OPERATOR",
                "SUCCESS",
                OneIdAccountLinkService.VERIFICATION_SUPERVISED_RECOVERY,
                targetSecurityNo,
                request.operatorSecurityNo(),
                null,
                request.clientIp(),
                supportRef,
                keepsAddress ? "Notification address kept" : "Notification address recorded");
        strictLogWriter.writeStrict(
                LogSafe.sanitize(request.operatorProviderNo()),
                "oneid.link.confirm",
                "oneid_auth_attempt",
                LogSafe.sanitize(String.valueOf(targetSecurityNo)),
                LogSafe.sanitize(request.clientIp()),
                LogSafe.sanitize("ref=" + supportRef));
        return new ConfirmationResult(Outcome.CONFIRMED, supportRef);
    }

    private String recordedEmail(Integer securityNo) {
        return securityEpochDao.findBySecurityNo(securityNo)
                .map(OneIdSecurityEpoch::getVerifiedNotificationEmail)
                .filter(email -> !email.isBlank())
                .orElse(null);
    }

    private static String canonicalCode(String code) {
        return code == null ? "" : code.replaceAll("[^0-9A-Za-z]", "").toUpperCase(Locale.ROOT);
    }
}
