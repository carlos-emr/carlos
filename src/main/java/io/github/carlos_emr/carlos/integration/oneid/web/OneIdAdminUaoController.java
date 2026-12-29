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
package io.github.carlos_emr.carlos.integration.oneid.web;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdUaoAuthorityDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdUaoAuthority;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdUaoIdentifier;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts 2 action for managing local Under Authority Of (UAO) assignments
 * ({@code GET|POST /admin/oneId/uao}) gated by {@code _admin.oneid.config} ({@code r} for GET,
 * {@code w} for POST) (§6.4 / §8.1).
 *
 * <p>This page is where an administrator records which organisations a clinician may act under,
 * each with a friendly name (OntarioMD SSO03.01, SSO03.02). A clinician has at most one row for
 * an organisation: a save that names an organisation the clinician already has in ONE ID's
 * other notation is refused and names the existing entry. A save must name an existing provider,
 * and values the columns would cut short are refused: a cut number can be another clinician's.</p>
 *
 * <p>Each change and its audit record are stored together. The record names the clinician, the
 * administrator, the organisation, and the assignment before and after (OntarioMD SSO06.03).</p>
 *
 * @since 2026-12-05
 */
@PageController
public class OneIdAdminUaoController extends OneIdControllerSupport {

    private static final long serialVersionUID = 1L;
    private static final String ERROR_KEY = "oneIdUaoErrorKey";
    private static final String ERROR_TEXTS = "oneid.admin.uao.error.";
    /** Length of {@code oneid_uao_authority.uao_upi_exact}, in bytes. */
    private static final int MAX_UAO_UPI_BYTES = 128;
    /** Length of {@code oneid_uao_authority.friendly_name}, in characters. */
    private static final int MAX_FRIENDLY_NAME_LENGTH = 255;
    /** Length of {@code oneid_security_audit.detail_summary}, in characters. */
    private static final int MAX_AUDIT_DETAIL_LENGTH = 512;

    private final transient OneIdFeatureAvailability availability;
    private final transient SecurityInfoManager securityInfoManager;
    private final transient OneIdProfileRuntimeLoader runtimeLoader;
    private final transient OneIdUaoAuthorityDao uaoAuthorityDao;
    private final transient OneIdSecurityAuditService auditService;
    private final transient OneIdBrowserGrantDao browserGrantDao;
    private final transient OneIdTokenCleanupQueueDao cleanupQueueDao;
    private final transient ProviderDao providerDao;
    private final transient SecurityDao securityDao;
    private transient io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator smartGrantRevocationCollaborator;

    /** Default Struts constructor using lazy Spring bean resolution. */
    public OneIdAdminUaoController() {
        this(new OneIdFeatureAvailability(), null, null, null, null, null, null, null, null);
    }

    /** Constructor for deterministic unit testing. */
    public OneIdAdminUaoController(
            OneIdFeatureAvailability availability,
            SecurityInfoManager securityInfoManager,
            OneIdProfileRuntimeLoader runtimeLoader,
            OneIdUaoAuthorityDao uaoAuthorityDao,
            OneIdSecurityAuditService auditService) {
        this(availability, securityInfoManager, runtimeLoader, uaoAuthorityDao, auditService, null, null, null, null);
    }

    /** Full constructor including the DAOs the revocation, the provider check and the audit record need. */
    public OneIdAdminUaoController(
            OneIdFeatureAvailability availability,
            SecurityInfoManager securityInfoManager,
            OneIdProfileRuntimeLoader runtimeLoader,
            OneIdUaoAuthorityDao uaoAuthorityDao,
            OneIdSecurityAuditService auditService,
            OneIdBrowserGrantDao browserGrantDao,
            OneIdTokenCleanupQueueDao cleanupQueueDao,
            ProviderDao providerDao,
            SecurityDao securityDao) {
        this.availability = availability != null ? availability : new OneIdFeatureAvailability();
        this.securityInfoManager = securityInfoManager;
        this.runtimeLoader = runtimeLoader;
        this.uaoAuthorityDao = uaoAuthorityDao;
        this.auditService = auditService;
        this.browserGrantDao = browserGrantDao;
        this.cleanupQueueDao = cleanupQueueDao;
        this.providerDao = providerDao;
        this.securityDao = securityDao;
    }

    /** Injects the transactional SMART/ONE ID UAO deactivation collaborator (primarily for tests). */
    public void setSmartGrantRevocationCollaborator(
            io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator collaborator) {
        this.smartGrantRevocationCollaborator = collaborator;
    }

    @RequestMapping(path = "/admin/oneId/uao", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/admin/oneid/uao.jsp")
    public String execute() throws Exception {
        HttpServletRequest req = request();
        HttpServletResponse resp = response();
        String method = req.getMethod();
        boolean isGet = "GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method);
        boolean isPost = "POST".equalsIgnoreCase(method);

        SecurityInfoManager sim = resolveBean(securityInfoManager, SecurityInfoManager.class);
        LoggedInInfo info = requirePrivilege(sim, req, OneIdPrivileges.ADMIN_CONFIG, isPost ? "w" : "r");

        applySensitiveHeaders(resp);

        if (!isGet && !isPost) {
            resp.setHeader("Allow", "GET, HEAD, POST");
            resp.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (isGet && (req.getParameter("operation") != null || req.getParameter("uaoUpi") != null)) {
            resp.setHeader("Allow", "POST");
            resp.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (!availability.isOntarioBillingRegion()) {
            return sendUnavailable(resp, availability);
        }

        OneIdUaoAuthorityDao dao = resolveBean(uaoAuthorityDao, OneIdUaoAuthorityDao.class);
        OneIdProfileRuntimeLoader loader = resolveBean(runtimeLoader, OneIdProfileRuntimeLoader.class);
        String deploymentId = loader.getTrustRoots().getDeploymentId();
        byte[] deployBytes = OneIdExactBytes.toUtf8Bytes(deploymentId);
        Integer actorSecNo = info.getLoggedInSecurity() != null ? info.getLoggedInSecurity().getSecurityNo() : null;

        if (isPost) {
            String op = req.getParameter("operation");
            boolean deactivate = "deactivate".equals(op);
            String providerNo = trimToNull(req.getParameter("providerNo"));
            String uaoUpi = trimToNull(req.getParameter("uaoUpi"));
            String friendlyName = trimToNull(req.getParameter("friendlyName"));
            boolean defaultAuth = "true".equalsIgnoreCase(req.getParameter("defaultAuthority"));
            boolean active = !"false".equalsIgnoreCase(req.getParameter("active"));

            if (providerNo == null || uaoUpi == null || (!deactivate && friendlyName == null)) {
                req.setAttribute("oneIdUaoError", "Provider number, UAO UPI, and friendly name are required.");
            } else if (!deactivate && isRefused(req, providerNo, uaoUpi, friendlyName)) {
                req.setAttribute("oneIdUaoList", dao.findAllOrdered());
                return SUCCESS;
            } else {
                byte[] upiBytes = OneIdExactBytes.toUtf8Bytes(uaoUpi);
                Optional<OneIdUaoAuthority> existingOpt = dao.findByProviderNoAndUaoUpi(providerNo, upiBytes);
                Instant now = Instant.now();
                // One organisation, one row for a clinician. ONE ID writes an organisation's
                // identifier with and without its namespace, and CARLOS treats the two as the
                // same organisation. A second row in the other notation would list it twice at
                // the picker, and deactivating one row would leave the other in force.
                Optional<OneIdUaoAuthority> otherNotation = existingOpt.isPresent()
                        ? Optional.empty()
                        : findInOtherNotation(dao, providerNo, uaoUpi);
                if (otherNotation.isPresent()) {
                    req.setAttribute("oneIdUaoError",
                            "This provider already has this organization, entered as "
                                    + otherNotation.get().getUaoUpiAsString()
                                    + ". Update or deactivate that entry instead.");
                    req.setAttribute("oneIdUaoList", dao.findAllOrdered());
                    return SUCCESS;
                }
                if (deactivate && existingOpt.isEmpty()) {
                    req.setAttribute(ERROR_KEY, ERROR_TEXTS + "assignmentNotFound");
                    req.setAttribute("oneIdUaoList", dao.findAllOrdered());
                    return SUCCESS;
                }
                AssignmentState before = existingOpt.map(AssignmentState::of).orElse(null);
                Integer subjectSecNo = onlyLoginOf(providerNo);
                OneIdSecurityAuditService aud = resolveBean(auditService, OneIdSecurityAuditService.class);
                String[] refBox = new String[1];
                boolean[] deactivatedBox = {false};
                Runnable persistAndRevoke = () -> {
                    AssignmentState after;
                    if (deactivate) {
                        OneIdUaoAuthority row = existingOpt.get();
                        row.setActive(false);
                        row.setUpdatedBySecurityNo(actorSecNo);
                        row.setUpdatedAt(now);
                        dao.merge(row);
                        after = AssignmentState.of(row);
                        deactivatedBox[0] = true;
                    } else if (existingOpt.isPresent()) {
                        OneIdUaoAuthority row = existingOpt.get();
                        boolean wasActive = row.isActive();
                        row.setFriendlyName(friendlyName);
                        row.setDefaultAuthority(defaultAuth);
                        row.setActive(active);
                        row.setUpdatedBySecurityNo(actorSecNo);
                        row.setUpdatedAt(now);
                        dao.merge(row);
                        after = AssignmentState.of(row);
                        deactivatedBox[0] = wasActive && !active;
                    } else {
                        OneIdUaoAuthority row = new OneIdUaoAuthority();
                        row.setProviderNo(providerNo);
                        row.setUaoUpiExact(upiBytes);
                        row.setFriendlyName(friendlyName);
                        row.setDefaultAuthority(defaultAuth);
                        row.setActive(active);
                        row.setUpdatedBySecurityNo(actorSecNo);
                        row.setUpdatedAt(now);
                        dao.persist(row);
                        after = AssignmentState.of(row);
                    }
                    if (deactivatedBox[0]) {
                        OneIdBrowserGrantDao gDao = resolveOptionalBean(browserGrantDao, OneIdBrowserGrantDao.class);
                        OneIdTokenCleanupQueueDao qDao =
                                resolveOptionalBean(cleanupQueueDao, OneIdTokenCleanupQueueDao.class);
                        io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator smartRevoke =
                                resolveRequiredSmartCollaboratorIfAvailable(smartGrantRevocationCollaborator);
                        if (smartRevoke != null) {
                            smartRevoke.revokeOnUaoDeactivation(gDao, qDao, deployBytes, providerNo, uaoUpi);
                        } else {
                            if (gDao != null) {
                                // The assignment is this provider's alone: other providers who still
                                // hold the organisation keep their sessions.
                                gDao.revokeByDeploymentProviderAndUao(deployBytes, providerNo, uaoUpi, now);
                            }
                            if (qDao != null) {
                                // Only the tokens of the grants just revoked are sent for revocation at
                                // ONE ID. Queueing the deployment's would end every other user's
                                // connection at their next gateway call.
                                qDao.transitionHeldToPendingByRevokedProviderAndUao(deployBytes, providerNo, uaoUpi, now);
                            }
                        }
                    }
                    refBox[0] = aud.recordInTransaction(deploymentId, "ONEID_UAO_UPDATED", "SUCCESS",
                            deactivate ? "deactivate" : "save", subjectSecNo, actorSecNo, null,
                            req.getRemoteAddr(), null, describeChange(providerNo, uaoUpi, before, after));
                };
                runInTransactionIfAvailable(persistAndRevoke);
                req.setAttribute("oneIdUaoSuccess", Boolean.TRUE);
                req.setAttribute("oneIdSupportRef", refBox[0]);
            }
        }

        req.setAttribute("oneIdUaoList", dao.findAllOrdered());
        return SUCCESS;
    }

    /** Checks what an administrator typed for a save; the page names the first value it cannot store. */
    private boolean isRefused(HttpServletRequest req, String providerNo, String uaoUpi, String friendlyName) {
        String error;
        if (resolveBean(providerDao, ProviderDao.class).getProvider(providerNo) == null) {
            error = "providerUnknown";
        } else if (OneIdExactBytes.toUtf8Bytes(uaoUpi).length > MAX_UAO_UPI_BYTES) { // NOSONAR javabugs:S2259 - execute refuses a missing identifier before this
            error = "uaoUpiTooLong";
        } else if (friendlyName.length() > MAX_FRIENDLY_NAME_LENGTH) {
            error = "friendlyNameTooLong";
        } else {
            return false;
        }
        req.setAttribute(ERROR_KEY, ERROR_TEXTS + error);
        return true;
    }

    /**
     * The account the audit files the change under. An assignment belongs to a provider, who may
     * have several logins or none: the record then names the provider only.
     */
    private Integer onlyLoginOf(String providerNo) {
        List<Security> logins = resolveBean(securityDao, SecurityDao.class).findByProviderNo(providerNo);
        return logins != null && logins.size() == 1 ? logins.get(0).getSecurityNo() : null;
    }

    /** What the audit says of a change; long names are shortened so that both states stay readable. */
    private static String describeChange(
            String providerNo, String uaoUpi, AssignmentState before, AssignmentState after) {
        String start = "provider=" + providerNo + ";org=" + uaoUpi + ";before=";
        int names = MAX_AUDIT_DETAIL_LENGTH
                - (start + describe(before, 0) + ";after=" + describe(after, 0)).length();
        int nameLength = before == null ? names : names / 2;
        return start + describe(before, nameLength) + ";after=" + describe(after, nameLength);
    }

    private static String describe(AssignmentState state, int nameLength) {
        return state == null ? "(none)" : "(active=" + state.active() + ",default=" + state.defaultAuthority()
                + ",name=\"" + shorten(state.friendlyName(), nameLength) + "\")";
    }

    private static String shorten(String name, int maxLength) {
        // A quotation mark in the name must not look like the end of it.
        String text = name == null ? "" : name.replace('"', '\'');
        if (text.length() <= maxLength) {
            return text;
        }
        int end = Math.max(0, maxLength - 3);
        if (end > 0 && Character.isHighSurrogate(text.charAt(end - 1))) {
            end--;
        }
        return end == 0 ? "" : text.substring(0, end) + "...";
    }

    /** An assignment at one moment; taken before the row is changed. */
    private record AssignmentState(boolean active, boolean defaultAuthority, String friendlyName) {

        private static AssignmentState of(OneIdUaoAuthority row) {
            return new AssignmentState(row.isActive(), row.isDefaultAuthority(), row.getFriendlyName());
        }
    }

    /**
     * Finds a row of the same clinician that names the same organisation in the other of ONE
     * ID's two notations. Called only when no row holds the identifier exactly as submitted.
     */
    private static Optional<OneIdUaoAuthority> findInOtherNotation(
            OneIdUaoAuthorityDao dao, String providerNo, String uaoUpi) {
        List<OneIdUaoAuthority> rows = dao.findAllOrdered();
        if (rows == null) {
            return Optional.empty();
        }
        return rows.stream()
                .filter(row -> providerNo.equals(row.getProviderNo()))
                .filter(row -> OneIdUaoIdentifier.same(row.getUaoUpiAsString(), uaoUpi))
                .findFirst();
    }

    private static void runInTransactionIfAvailable(Runnable work) {
        org.springframework.transaction.PlatformTransactionManager txManager =
                resolveOptionalBean(null, org.springframework.transaction.PlatformTransactionManager.class);
        if (txManager == null) {
            work.run();
            return;
        }
        new org.springframework.transaction.support.TransactionTemplate(txManager)
                .executeWithoutResult(status -> work.run());
    }

    private static io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator
            resolveRequiredSmartCollaboratorIfAvailable(
                    io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator explicit) {
        if (explicit != null) {
            return explicit;
        }
        if (SpringUtils.getBeanFactory() == null) {
            return null;
        }
        try {
            return SpringUtils.getBean(
                    io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator.class);
        } catch (org.springframework.beans.factory.NoSuchBeanDefinitionException notRegistered) {
            return null;
        }
    }

    private static <T> T resolveOptionalBean(T explicit, Class<T> type) {
        if (explicit != null) {
            return explicit;
        }
        if (SpringUtils.getBeanFactory() == null) {
            return null;
        }
        try {
            return SpringUtils.getBean(type);
        } catch (org.springframework.beans.factory.NoSuchBeanDefinitionException ignored) {
            return null;
        }
    }

    private static String trimToNull(String raw) {
        return (raw == null || raw.isBlank()) ? null : raw.trim();
    }
}
