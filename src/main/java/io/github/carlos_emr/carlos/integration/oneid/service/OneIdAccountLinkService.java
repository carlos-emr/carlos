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

import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkHistoryDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdSecurityEpochDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdVerifiedTokens;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLink;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLinkHistory;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdSecurityEpoch;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.LogSafe;
import jakarta.persistence.PersistenceException;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

import java.sql.SQLIntegrityConstraintViolationException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Manages explicit 1-to-1 Ontario ONE ID account linking and unlinking with ambient SSO protection,
 * verified notification contacts, pessimistic {@code SecurityDao.findForUpdate} locking, clean
 * {@code 409 Conflict} refusal on duplicate-binding races, and single-transaction commits across
 * {@code oneid_account_link}, {@code oneid_security_epoch}, {@code oneid_account_link_history},
 * {@code oneid_security_audit}, {@link LogAction#addLogStrict}, and {@code oneid_notification_outbox}.
 *
 * <p>Never auto-matches by email, display name, or {@code provider_no}, and never auto-creates
 * local CARLOS accounts ({@code DC_GR_15} override).</p>
 *
 * @since 2026-12-05
 */
public class OneIdAccountLinkService {

    /** Maximum age of recent local credential re-authentication required before linking/self-unlinking. */
    public static final Duration MAX_LOCAL_REAUTH_AGE = Duration.ofMinutes(5);

    /** Maximum tolerable forward clock skew on local reauthentication timestamps (5 seconds). */
    public static final Duration MAX_FUTURE_REAUTH_SKEW = Duration.ofSeconds(5);

    private static final Pattern SAFE_REASON_CODE = Pattern.compile("^[A-Z0-9_.-]{1,64}$");
    private static final Pattern BASIC_EMAIL_PATTERN = Pattern.compile("^[^\\s@]{1,64}@[^\\s@]{1,190}\\.[^\\s@]{2,63}$");

    /** Width of {@code oneid_security_epoch.verified_notification_email}. */
    private static final int MAX_EMAIL_LENGTH = 255;

    public static final String VERIFICATION_FRESH_AUTH_TIME = "FRESH_AUTH_TIME";
    public static final String VERIFICATION_SUPERVISED_RECOVERY = "SUPERVISED_RECOVERY";

    /**
     * Authoritative local audit bridge defaulting to {@link LogAction#addLogStrict} and injectable
     * for unit testing without static mocking overhead.
     */
    @FunctionalInterface
    public interface StrictLogWriter {
        void writeStrict(
                String providerNo, String action, String content, String contentId, String ip, String data);
    }

    /**
     * Request encapsulating a confirmed first-time ONE ID account link operation.
     *
     * @param deploymentId                 String server-owned deployment id
     * @param targetSecurityNo             Integer CARLOS {@code security_no} being linked
     * @param actorSecurityNo              Integer authenticated actor {@code security_no} initiating the link
     * @param localReauthCompletedAt       Instant recent local re-authentication timestamp
     * @param supervisedByRecoveryOperator boolean true only when authorized by {@code _admin.oneid.recovery}
     * @param verifyingOperatorSecurityNo  Integer verifying recovery operator {@code security_no}, never
     *                                     the target's own
     * @param profile                      OneIdRegistrationProfile active registration profile
     * @param verifiedTokens               OneIdVerifiedTokens validated broker tokens
     * @param clientIp                     String client IP address
     */
    public record LinkConfirmationRequest(
            String deploymentId,
            Integer targetSecurityNo,
            Integer actorSecurityNo,
            Instant localReauthCompletedAt,
            boolean supervisedByRecoveryOperator,
            Integer verifyingOperatorSecurityNo,
            OneIdRegistrationProfile profile,
            OneIdVerifiedTokens verifiedTokens,
            String clientIp) {

        /**
         * Compatibility 8-argument constructor binding {@code actorSecurityNo} to the verifying operator
         * (for supervised enrollment) or {@code targetSecurityNo} (for self-link).
         */
        public LinkConfirmationRequest(
                String deploymentId,
                Integer targetSecurityNo,
                Instant localReauthCompletedAt,
                boolean supervisedByRecoveryOperator,
                Integer verifyingOperatorSecurityNo,
                OneIdRegistrationProfile profile,
                OneIdVerifiedTokens verifiedTokens,
                String clientIp) {
            this(deploymentId,
                    targetSecurityNo,
                    supervisedByRecoveryOperator ? verifyingOperatorSecurityNo : targetSecurityNo,
                    localReauthCompletedAt,
                    supervisedByRecoveryOperator,
                    verifyingOperatorSecurityNo,
                    profile,
                    verifiedTokens,
                    clientIp);
        }
    }

    /**
     * Request encapsulating an explicit self-unlink or {@code _admin.oneid.recovery} emergency unlink.
     */
    public record UnlinkRequest(
            String deploymentId,
            Integer targetSecurityNo,
            Integer actorSecurityNo,
            String actorProviderNo,
            boolean emergencyAdminRecovery,
            Instant localReauthCompletedAt,
            String reasonCode,
            String reasonNote,
            String clientIp) {
    }

    private final SecurityDao securityDao;
    private final OneIdSecurityEpochDao securityEpochDao;
    private final OneIdAccountLinkDao accountLinkDao;
    private final OneIdAccountLinkHistoryDao linkHistoryDao;
    private final OneIdBrowserGrantDao browserGrantDao;
    private final OneIdTokenCleanupQueueDao cleanupQueueDao;
    private final OneIdSecurityAuditService auditService;
    private final OneIdNotificationOutboxService outboxService;
    private final StrictLogWriter strictLogWriter;
    private final Clock clock;

    /**
     * Constructs the account link service using production {@link LogAction#addLogStrict}.
     */
    public OneIdAccountLinkService(
            SecurityDao securityDao,
            OneIdSecurityEpochDao securityEpochDao,
            OneIdAccountLinkDao accountLinkDao,
            OneIdAccountLinkHistoryDao linkHistoryDao,
            OneIdBrowserGrantDao browserGrantDao,
            OneIdTokenCleanupQueueDao cleanupQueueDao,
            OneIdSecurityAuditService auditService,
            OneIdNotificationOutboxService outboxService,
            Clock clock) {
        this(
                securityDao,
                securityEpochDao,
                accountLinkDao,
                linkHistoryDao,
                browserGrantDao,
                cleanupQueueDao,
                auditService,
                outboxService,
                (providerNo, action, content, contentId, ip, data) ->
                        LogAction.addLogStrict(providerNo, action, content, contentId, ip, null, data),
                clock);
    }

    /**
     * Constructs the account link service with an injectable {@link StrictLogWriter} for tests.
     */
    public OneIdAccountLinkService(
            SecurityDao securityDao,
            OneIdSecurityEpochDao securityEpochDao,
            OneIdAccountLinkDao accountLinkDao,
            OneIdAccountLinkHistoryDao linkHistoryDao,
            OneIdBrowserGrantDao browserGrantDao,
            OneIdTokenCleanupQueueDao cleanupQueueDao,
            OneIdSecurityAuditService auditService,
            OneIdNotificationOutboxService outboxService,
            StrictLogWriter strictLogWriter,
            Clock clock) {
        this.securityDao = Objects.requireNonNull(securityDao, "securityDao");
        this.securityEpochDao = Objects.requireNonNull(securityEpochDao, "securityEpochDao");
        this.accountLinkDao = Objects.requireNonNull(accountLinkDao, "accountLinkDao");
        this.linkHistoryDao = Objects.requireNonNull(linkHistoryDao, "linkHistoryDao");
        this.browserGrantDao = Objects.requireNonNull(browserGrantDao, "browserGrantDao");
        this.cleanupQueueDao = Objects.requireNonNull(cleanupQueueDao, "cleanupQueueDao");
        this.auditService = Objects.requireNonNull(auditService, "auditService");
        this.outboxService = Objects.requireNonNull(outboxService, "outboxService");
        this.strictLogWriter = Objects.requireNonNull(strictLogWriter, "strictLogWriter");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    private org.springframework.beans.factory.ObjectProvider<io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator> smartRevocationProvider;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setSmartGrantRevocation(
            org.springframework.beans.factory.ObjectProvider<io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator> provider) {
        this.smartRevocationProvider = provider;
    }

    private void revokeSmartBySecurityNo(Integer securityNo, String reason) {
        if (securityNo == null || smartRevocationProvider == null
                || !new io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability().isOntarioBillingRegion()) {
            return;
        }
        var smart = smartRevocationProvider.getIfAvailable();
        if (smart != null) {
            smart.revokeBySecurityNo(securityNo, reason);
        }
    }

    /**
     * Says what a link still needs before {@link #confirmAndCreateLink} can accept it, so that the
     * page can tell the user instead of offering a button that is refused.
     *
     * @param request LinkConfirmationRequest the request the user is about to confirm
     * @return Optional&lt;Reason&gt; {@code AMBIENT_SSO_VERIFICATION_REQUIRED} or
     *         {@code VERIFIED_CONTACT_REQUIRED}; empty when nothing is missing
     */
    @Transactional(readOnly = true)
    public Optional<OneIdAccountLinkException.Reason> findMissingVerification(LinkConfirmationRequest request) {
        if (findVerificationMode(request, clock.instant()).isEmpty()) {
            return Optional.of(OneIdAccountLinkException.Reason.AMBIENT_SSO_VERIFICATION_REQUIRED);
        }
        boolean hasContact = securityEpochDao.findBySecurityNo(request.targetSecurityNo())
                .map(OneIdAccountLinkService::resolveNotificationDestination)
                .isPresent();
        return hasContact ? Optional.empty() : Optional.of(OneIdAccountLinkException.Reason.VERIFIED_CONTACT_REQUIRED);
    }

    /**
     * Commits a verified, confirmed 1-to-1 ONE ID account link in a single atomic database transaction.
     *
     * @param request LinkConfirmationRequest validated confirmation request
     * @return OneIdAccountLink newly committed active binding
     * @throws OneIdAccountLinkException on ownership mismatch, missing local re-auth, ambient SSO
     *                                   policy refusal, missing verified contact, ineligible account,
     *                                   or 409 conflict
     */
    @Transactional
    public OneIdAccountLink confirmAndCreateLink(LinkConfirmationRequest request) {
        Objects.requireNonNull(request, "request");
        Instant now = clock.instant();

        // Enforce actor ownership on self-linking; findVerificationMode looks at who supervised a link.
        if (request.targetSecurityNo() == null || request.actorSecurityNo() == null) {
            throw new OneIdAccountLinkException(
                    OneIdAccountLinkException.Reason.SECURITY_ACCOUNT_INELIGIBLE,
                    "Linking requires both targetSecurityNo and authenticated actorSecurityNo");
        }
        if (!request.supervisedByRecoveryOperator()
                && !request.actorSecurityNo().equals(request.targetSecurityNo())) {
            throw new OneIdAccountLinkException(
                    OneIdAccountLinkException.Reason.SECURITY_ACCOUNT_INELIGIBLE,
                    "Self-linking actor must match the target CARLOS security account");
        }

        if (request.localReauthCompletedAt() == null
                || Duration.between(request.localReauthCompletedAt(), now).compareTo(MAX_LOCAL_REAUTH_AGE) > 0
                || request.localReauthCompletedAt().isAfter(now.plus(MAX_FUTURE_REAUTH_SKEW))) {
            throw new OneIdAccountLinkException(
                    OneIdAccountLinkException.Reason.RECENT_LOCAL_REAUTH_REQUIRED,
                    "Linking requires local CARLOS credential re-authentication within the last 5 minutes");
        }

        String verificationMode = findVerificationMode(request, now)
                .orElseThrow(() -> new OneIdAccountLinkException(
                        OneIdAccountLinkException.Reason.AMBIENT_SSO_VERIFICATION_REQUIRED,
                        "Account linking requires trusted fresh broker auth_time or the confirmation of another "
                                + "person with the _admin.oneid.recovery right"));

        Security security = securityDao.findForUpdate(request.targetSecurityNo());
        if (security == null || security.getProviderNo() == null || security.getProviderNo().isBlank()) {
            throw new OneIdAccountLinkException(
                    OneIdAccountLinkException.Reason.SECURITY_ACCOUNT_INELIGIBLE,
                    "Local CARLOS security account is missing or has no provider_no");
        }

        OneIdSecurityEpoch epoch = securityEpochDao.findBySecurityNoForUpdate(request.targetSecurityNo())
                .orElseThrow(() -> new OneIdAccountLinkException(
                        OneIdAccountLinkException.Reason.VERIFIED_CONTACT_REQUIRED,
                        "A verified notification email or supervised channel reference must be recorded before linking"));
        String notificationTarget = resolveNotificationDestination(epoch);
        if (notificationTarget == null) {
            throw new OneIdAccountLinkException(
                    OneIdAccountLinkException.Reason.VERIFIED_CONTACT_REQUIRED,
                    "A verified notification email or supervised channel reference is required before linking");
        }

        byte[] deploymentBytes = OneIdExactBytes.toUtf8Bytes(request.deploymentId());
        byte[] issuerBytes = request.verifiedTokens().issuerExact();
        byte[] subjectBytes = request.verifiedTokens().subjectExact();

        if (accountLinkDao.findByDeploymentAndSecurityNo(deploymentBytes, request.targetSecurityNo()).isPresent()
                || accountLinkDao.findByDeploymentAndIdentity(deploymentBytes, issuerBytes, subjectBytes).isPresent()) {
            throw new OneIdAccountLinkException(
                    OneIdAccountLinkException.Reason.LINK_CONFLICT,
                    "This CARLOS account or Ontario ONE ID identity is already linked");
        }

        long nextGeneration = epoch.getAccountGeneration() + 1L;
        epoch.setAccountGeneration(nextGeneration);
        epoch.setUpdatedAt(now);
        securityEpochDao.merge(epoch);

        OneIdAccountLink link = new OneIdAccountLink();
        link.setDeploymentId(deploymentBytes);
        link.setIssuerExact(issuerBytes);
        link.setSubjectExact(subjectBytes);
        link.setSecurityNo(request.targetSecurityNo());
        link.setExpectedProviderNo(security.getProviderNo());
        link.setLinkGeneration(nextGeneration);
        link.setSubjectFingerprint(request.verifiedTokens().subjectFingerprint());
        link.setEnrollmentVerificationMode(verificationMode);
        link.setVerifiedBySecurityNo(
                request.supervisedByRecoveryOperator() ? request.verifyingOperatorSecurityNo() : request.targetSecurityNo());
        link.setLinkedAt(now);

        try {
            accountLinkDao.persist(link);
            accountLinkDao.flush();
        } catch (DataIntegrityViolationException | PersistenceException e) {
            if (isUniqueConstraintViolation(e)) {
                throw new OneIdAccountLinkException(
                        OneIdAccountLinkException.Reason.LINK_CONFLICT,
                        "Simultaneous ONE ID account link conflict detected", e);
            }
            throw e;
        }

        String supportRef = auditService.recordInTransaction(
                request.deploymentId(),
                "ACCOUNT_LINKED",
                "SUCCESS",
                verificationMode,
                request.targetSecurityNo(),
                request.supervisedByRecoveryOperator() ? request.verifyingOperatorSecurityNo() : request.targetSecurityNo(),
                null,
                request.clientIp(),
                null,
                "Link generation=" + nextGeneration);

        OneIdAccountLinkHistory history = new OneIdAccountLinkHistory();
        history.setDeploymentId(deploymentBytes);
        history.setIssuerExact(issuerBytes);
        history.setSubjectExact(subjectBytes);
        history.setSubjectFingerprint(request.verifiedTokens().subjectFingerprint());
        history.setSecurityNo(request.targetSecurityNo());
        history.setExpectedProviderNo(security.getProviderNo());
        history.setLinkGeneration(nextGeneration);
        history.setEventType("LINKED");
        history.setActorSecurityNo(
                request.supervisedByRecoveryOperator() ? request.verifyingOperatorSecurityNo() : request.targetSecurityNo());
        history.setReasonCode(verificationMode);
        history.setSupportRef(supportRef);
        history.setEventTime(now);
        linkHistoryDao.persist(history);

        strictLogWriter.writeStrict(
                LogSafe.sanitize(security.getProviderNo()),
                "oneid.link",
                "oneid_account_link",
                LogSafe.sanitize(String.valueOf(request.targetSecurityNo())),
                LogSafe.sanitize(request.clientIp()),
                LogSafe.sanitize("linkGen=" + nextGeneration + ";mode=" + verificationMode + ";ref=" + supportRef));

        outboxService.enqueueInTransaction(
                request.deploymentId(),
                "link:" + request.deploymentId() + ":" + request.targetSecurityNo() + ":" + nextGeneration,
                request.targetSecurityNo(),
                "ACCOUNT_LINKED",
                notificationTarget,
                "Your CARLOS EMR account was linked to an Ontario ONE ID identity (ref: " + supportRef + "). "
                        + "If you did not authorize this change, contact your clinic administrator immediately.");

        return link;
    }

    /**
     * Unlinks an active ONE ID binding (clinician self-unlink with recent local re-auth OR
     * {@code _admin.oneid.recovery} emergency unlink with mandatory reason), revoking all active
     * browser grants for that deployment, transitioning quarantined access tokens to
     * {@code PENDING_REVOKE}, advancing {@code account_generation}, preserving append-only link
     * history, and committing strict audit and outbox notification in a single transaction.
     *
     * @param request UnlinkRequest unlink parameters
     * @return String support reference for the unlink audit event
     */
    @Transactional
    public String unlinkAccount(UnlinkRequest request) {
        Objects.requireNonNull(request, "request");
        Instant now = clock.instant();

        if (request.targetSecurityNo() == null || request.actorSecurityNo() == null) {
            throw new OneIdAccountLinkException(
                    OneIdAccountLinkException.Reason.SECURITY_ACCOUNT_INELIGIBLE,
                    "Unlink requires both targetSecurityNo and authenticated actorSecurityNo");
        }

        if (request.emergencyAdminRecovery()) {
            if (request.reasonCode() == null || request.reasonCode().isBlank()
                    || request.actorProviderNo() == null || request.actorProviderNo().isBlank()) {
                throw new OneIdAccountLinkException(
                        OneIdAccountLinkException.Reason.MANDATORY_REASON_REQUIRED,
                        "Emergency ONE ID recovery unlink requires an explicit reason and operator provider_no");
            }
        } else {
            if (!request.actorSecurityNo().equals(request.targetSecurityNo())) {
                throw new OneIdAccountLinkException(
                        OneIdAccountLinkException.Reason.SECURITY_ACCOUNT_INELIGIBLE,
                        "Self-unlink actor must match the target CARLOS security account");
            }
            if (request.localReauthCompletedAt() == null
                    || Duration.between(request.localReauthCompletedAt(), now).compareTo(MAX_LOCAL_REAUTH_AGE) > 0
                    || request.localReauthCompletedAt().isAfter(now.plus(MAX_FUTURE_REAUTH_SKEW))) {
                throw new OneIdAccountLinkException(
                        OneIdAccountLinkException.Reason.RECENT_LOCAL_REAUTH_REQUIRED,
                        "Self-unlink requires local CARLOS credential re-authentication within 5 minutes");
            }
        }

        String eventType = request.emergencyAdminRecovery() ? "EMERGENCY_UNLINKED" : "SELF_UNLINKED";
        String reasonCode = sanitizeReasonCode(request.reasonCode(), eventType);

        byte[] deploymentBytes = OneIdExactBytes.toUtf8Bytes(request.deploymentId());
        OneIdAccountLink existing = accountLinkDao
                .findByDeploymentAndSecurityNo(deploymentBytes, request.targetSecurityNo())
                .orElseThrow(() -> new OneIdAccountLinkException(
                        OneIdAccountLinkException.Reason.LINK_NOT_FOUND,
                        "No active Ontario ONE ID account link exists for this account"));

        OneIdSecurityEpoch epoch = securityEpochDao.findBySecurityNoForUpdate(request.targetSecurityNo())
                .orElseGet(() -> {
                    OneIdSecurityEpoch created = new OneIdSecurityEpoch();
                    created.setSecurityNo(request.targetSecurityNo());
                    created.setAccountGeneration(existing.getLinkGeneration());
                    created.setUpdatedAt(now);
                    securityEpochDao.persist(created);
                    return created;
                });
        long nextGen = Math.max(epoch.getAccountGeneration(), existing.getLinkGeneration()) + 1L;
        epoch.setAccountGeneration(nextGen);
        epoch.setUpdatedAt(now);
        securityEpochDao.merge(epoch);

        accountLinkDao.remove(existing);
        // Scope bulk revocation and token cleanup transition strictly to (deploymentId, targetSecurityNo).
        browserGrantDao.revokeByDeploymentAndSecurityNo(deploymentBytes, request.targetSecurityNo(), now);
        cleanupQueueDao.transitionHeldToPendingByDeploymentAndSecurityNo(
                deploymentBytes, request.targetSecurityNo(), now);
        revokeSmartBySecurityNo(request.targetSecurityNo(), "ONEID_ACCOUNT_UNLINKED");

        String supportRef = auditService.recordInTransaction(
                request.deploymentId(),
                eventType,
                "SUCCESS",
                reasonCode,
                request.targetSecurityNo(),
                request.actorSecurityNo(),
                null,
                request.clientIp(),
                null,
                "Revoked linkGeneration=" + existing.getLinkGeneration() + ";newAccountGen=" + nextGen);

        OneIdAccountLinkHistory history = new OneIdAccountLinkHistory();
        history.setDeploymentId(deploymentBytes);
        history.setIssuerExact(existing.getIssuerExact());
        history.setSubjectExact(existing.getSubjectExact());
        history.setSubjectFingerprint(existing.getSubjectFingerprint());
        history.setSecurityNo(request.targetSecurityNo());
        history.setExpectedProviderNo(existing.getExpectedProviderNo());
        history.setLinkGeneration(existing.getLinkGeneration());
        history.setEventType(eventType);
        history.setActorSecurityNo(request.actorSecurityNo());
        history.setReasonCode(reasonCode);
        history.setReasonNote(request.reasonNote() != null ? LogSafe.sanitize(request.reasonNote()) : null);
        history.setSupportRef(supportRef);
        history.setEventTime(now);
        linkHistoryDao.persist(history);

        String logProvider = request.actorProviderNo() != null && !request.actorProviderNo().isBlank()
                ? request.actorProviderNo() : existing.getExpectedProviderNo();
        strictLogWriter.writeStrict(
                LogSafe.sanitize(logProvider),
                "oneid.unlink",
                "oneid_account_link",
                LogSafe.sanitize(String.valueOf(request.targetSecurityNo())),
                LogSafe.sanitize(request.clientIp()),
                LogSafe.sanitize("event=" + eventType + ";reason=" + reasonCode + ";ref=" + supportRef));

        String notificationTarget = resolveNotificationDestination(epoch);
        if (notificationTarget != null) {
            outboxService.enqueueInTransaction(
                    request.deploymentId(),
                    "unlink:" + request.deploymentId() + ":" + request.targetSecurityNo() + ":" + nextGen,
                    request.targetSecurityNo(),
                    eventType,
                    notificationTarget,
                    "Your Ontario ONE ID link in CARLOS EMR was revoked (ref: " + supportRef + "). "
                            + "Local CARLOS sign-in remains unaffected.");
        }

        return supportRef;
    }

    /**
     * Records or updates the verified account-holder security notification email or supervised
     * channel reference in {@code oneid_security_epoch} after verifying structured contact
     * verification evidence from a trusted verification workflow.
     *
     * @param securityNo              Integer CARLOS {@code security_no}
     * @param verifiedEmail           String optional verified clinician notification email
     * @param supervisedChannelRef    String optional supervised channel reference
     * @param verificationEvidenceRef String mandatory verification evidence reference (e.g., OTP/operator ref)
     * @return OneIdSecurityEpoch persisted epoch record
     */
    @Transactional
    public OneIdSecurityEpoch recordVerifiedNotificationContact(
            Integer securityNo,
            String verifiedEmail,
            String supervisedChannelRef,
            String verificationEvidenceRef) {
        if (securityNo == null) {
            throw new IllegalArgumentException("securityNo must not be null");
        }
        if (verificationEvidenceRef == null || verificationEvidenceRef.isBlank()) {
            throw new OneIdAccountLinkException(
                    OneIdAccountLinkException.Reason.VERIFIED_CONTACT_REQUIRED,
                    "Recording a notification contact requires trusted verification evidence");
        }
        boolean hasEmail = verifiedEmail != null && !verifiedEmail.isBlank();
        boolean hasChannel = supervisedChannelRef != null && !supervisedChannelRef.isBlank();
        if (!hasEmail && !hasChannel) {
            throw new OneIdAccountLinkException(
                    OneIdAccountLinkException.Reason.VERIFIED_CONTACT_REQUIRED,
                    "At least one verified email or supervised channel reference is required");
        }
        if (hasEmail && (verifiedEmail.trim().length() > MAX_EMAIL_LENGTH
                || !BASIC_EMAIL_PATTERN.matcher(verifiedEmail.trim()).matches())) {
            throw new OneIdAccountLinkException(
                    OneIdAccountLinkException.Reason.VERIFIED_CONTACT_REQUIRED,
                    "Verified notification email has an invalid format");
        }

        Instant now = clock.instant();
        Optional<OneIdSecurityEpoch> existing = securityEpochDao.findBySecurityNoForUpdate(securityNo);
        OneIdSecurityEpoch epoch = existing.orElseGet(() -> {
            OneIdSecurityEpoch created = new OneIdSecurityEpoch();
            created.setSecurityNo(securityNo);
            created.setAccountGeneration(1L);
            created.setDirectModeGeneration(1L);
            created.setStepUpModeGeneration(1L);
            return created;
        });
        if (hasEmail) {
            epoch.setVerifiedNotificationEmail(verifiedEmail.trim());
        }
        if (hasChannel) {
            epoch.setSupervisedChannelRef(supervisedChannelRef.trim());
        }
        epoch.setUpdatedAt(now);
        if (existing.isPresent()) {
            securityEpochDao.merge(epoch);
        } else {
            securityEpochDao.persist(epoch);
        }
        return epoch;
    }

    private static String sanitizeReasonCode(String rawReason, String fallback) {
        if (rawReason == null || rawReason.isBlank()) {
            return fallback;
        }
        String normalized = rawReason.trim().toUpperCase(Locale.ROOT);
        if (!SAFE_REASON_CODE.matcher(normalized).matches()) {
            throw new OneIdAccountLinkException(
                    OneIdAccountLinkException.Reason.MANDATORY_REASON_REQUIRED,
                    "Unlink reasonCode must match [A-Z0-9_.-]{1,64}");
        }
        return normalized;
    }

    /**
     * Says how it was made sure that the ONE ID belongs to the account holder, and not to somebody
     * whose ONE ID session was still open on the same workstation: by another person who confirmed
     * it, or by a sign-in time the broker vouches for. Empty when neither holds.
     */
    private static Optional<String> findVerificationMode(LinkConfirmationRequest request, Instant now) {
        if (request.supervisedByRecoveryOperator()) {
            Integer operator = request.verifyingOperatorSecurityNo();
            boolean confirmedByAnother = operator != null && !operator.equals(request.targetSecurityNo());
            boolean finishedByOneOfThem = request.targetSecurityNo().equals(request.actorSecurityNo())
                    || (operator != null && operator.equals(request.actorSecurityNo()));
            return confirmedByAnother && finishedByOneOfThem
                    ? Optional.of(VERIFICATION_SUPERVISED_RECOVERY) : Optional.empty();
        }
        OneIdRegistrationProfile profile = request.profile();
        OneIdVerifiedTokens tokens = request.verifiedTokens();
        if (profile != null && profile.isAuthTimeTrusted() && tokens != null && tokens.brokerAuthTime() != null) {
            if (profile.getPermittedAcrValues().isEmpty() && profile.getPermittedAmrValues().isEmpty()) {
                return Optional.empty();
            }
            long ageSeconds = Duration.between(tokens.brokerAuthTime(), now).getSeconds();
            boolean fresh = ageSeconds >= -profile.getClockSkewSeconds()
                    && ageSeconds <= profile.getMaxFreshAuthAgeSeconds();
            boolean acrOk = profile.getPermittedAcrValues().isEmpty()
                    || (tokens.acrValue() != null && profile.getPermittedAcrValues().contains(tokens.acrValue()));
            boolean amrOk = profile.getPermittedAmrValues().isEmpty()
                    || tokens.amrValues().stream().anyMatch(profile.getPermittedAmrValues()::contains);
            if (fresh && acrOk && amrOk) {
                return Optional.of(VERIFICATION_FRESH_AUTH_TIME);
            }
        }
        return Optional.empty();
    }

    private static String resolveNotificationDestination(OneIdSecurityEpoch epoch) {
        if (epoch.getVerifiedNotificationEmail() != null && !epoch.getVerifiedNotificationEmail().isBlank()) {
            return epoch.getVerifiedNotificationEmail().trim();
        }
        if (epoch.getSupervisedChannelRef() != null && !epoch.getSupervisedChannelRef().isBlank()) {
            return epoch.getSupervisedChannelRef().trim();
        }
        return null;
    }

    private static boolean isUniqueConstraintViolation(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof ConstraintViolationException
                    || current instanceof SQLIntegrityConstraintViolationException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }
}
