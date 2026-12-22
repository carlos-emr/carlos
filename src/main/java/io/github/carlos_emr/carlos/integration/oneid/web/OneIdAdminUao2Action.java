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

/**
 * Struts 2 action for managing local Under Authority Of (UAO) assignments
 * ({@code GET|POST /admin/oneId/uao}) gated by {@code _admin.oneid.config} ({@code r} for GET,
 * {@code w} for POST) (§6.4 / §8.1).
 *
 * <p>This page is where an administrator records which organisations a clinician may act under,
 * each with a friendly name (OntarioMD SSO03.01, SSO03.02). A clinician has at most one row for
 * an organisation: a save that names an organisation the clinician already has in ONE ID's
 * other notation is refused and names the existing entry.</p>
 *
 * @since 2026-12-05
 */
public class OneIdAdminUao2Action extends OneIdActionSupport {

    private static final long serialVersionUID = 1L;

    private final transient OneIdFeatureAvailability availability;
    private final transient SecurityInfoManager securityInfoManager;
    private final transient OneIdProfileRuntimeLoader runtimeLoader;
    private final transient OneIdUaoAuthorityDao uaoAuthorityDao;
    private final transient OneIdSecurityAuditService auditService;
    private final transient OneIdBrowserGrantDao browserGrantDao;
    private final transient OneIdTokenCleanupQueueDao cleanupQueueDao;
    private transient io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator smartGrantRevocationCollaborator;

    /** Default Struts constructor using lazy Spring bean resolution. */
    public OneIdAdminUao2Action() {
        this(new OneIdFeatureAvailability(), null, null, null, null, null, null);
    }

    /** Constructor for deterministic unit testing. */
    public OneIdAdminUao2Action(
            OneIdFeatureAvailability availability,
            SecurityInfoManager securityInfoManager,
            OneIdProfileRuntimeLoader runtimeLoader,
            OneIdUaoAuthorityDao uaoAuthorityDao,
            OneIdSecurityAuditService auditService) {
        this(availability, securityInfoManager, runtimeLoader, uaoAuthorityDao, auditService, null, null);
    }

    /** Full constructor including grant &amp; cleanup DAOs for deactivation revocation testing. */
    public OneIdAdminUao2Action(
            OneIdFeatureAvailability availability,
            SecurityInfoManager securityInfoManager,
            OneIdProfileRuntimeLoader runtimeLoader,
            OneIdUaoAuthorityDao uaoAuthorityDao,
            OneIdSecurityAuditService auditService,
            OneIdBrowserGrantDao browserGrantDao,
            OneIdTokenCleanupQueueDao cleanupQueueDao) {
        this.availability = availability != null ? availability : new OneIdFeatureAvailability();
        this.securityInfoManager = securityInfoManager;
        this.runtimeLoader = runtimeLoader;
        this.uaoAuthorityDao = uaoAuthorityDao;
        this.auditService = auditService;
        this.browserGrantDao = browserGrantDao;
        this.cleanupQueueDao = cleanupQueueDao;
    }

    /** Injects the transactional SMART/ONE ID UAO deactivation collaborator (primarily for tests). */
    public void setSmartGrantRevocationCollaborator(
            io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator collaborator) {
        this.smartGrantRevocationCollaborator = collaborator;
    }

    @Override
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
            String providerNo = trimToNull(req.getParameter("providerNo"));
            String uaoUpi = trimToNull(req.getParameter("uaoUpi"));
            String friendlyName = trimToNull(req.getParameter("friendlyName"));
            boolean defaultAuth = "true".equalsIgnoreCase(req.getParameter("defaultAuthority"));
            boolean active = !"false".equalsIgnoreCase(req.getParameter("active"));

            if (providerNo == null || uaoUpi == null || ("save".equals(op) && friendlyName == null)) {
                req.setAttribute("oneIdUaoError", "Provider number, UAO UPI, and friendly name are required.");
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
                boolean[] deactivatedBox = {false};
                Runnable persistAndRevoke = () -> {
                    if ("deactivate".equals(op) && existingOpt.isPresent()) {
                        OneIdUaoAuthority row = existingOpt.get();
                        row.setActive(false);
                        row.setUpdatedBySecurityNo(actorSecNo);
                        row.setUpdatedAt(now);
                        dao.merge(row);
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
                };
                runInTransactionIfAvailable(persistAndRevoke);
                OneIdSecurityAuditService aud = resolveBean(auditService, OneIdSecurityAuditService.class);
                String ref = aud.record(deploymentId, "ONEID_UAO_UPDATED", "SUCCESS",
                        op != null ? op : "save", actorSecNo, null, null, req.getRemoteAddr(), null,
                        "updated local UAO authority");
                req.setAttribute("oneIdUaoSuccess", Boolean.TRUE);
                req.setAttribute("oneIdSupportRef", ref);
            }
        }

        req.setAttribute("oneIdUaoList", dao.findAllOrdered());
        return SUCCESS;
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
