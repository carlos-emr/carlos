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
package io.github.carlos_emr.carlos.admin.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.security.AccountAccessRevocationService;
import io.github.carlos_emr.carlos.security.AccountLivenessResolver;
import io.github.carlos_emr.carlos.security.CarlosMethodSecurity;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.apache.commons.lang3.math.NumberUtils;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.springframework.beans.factory.annotation.Autowired;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.MfaManager;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.www.admin.SecurityUpdatePasswordValidator;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Date;
import java.util.Objects;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Applies security-record edits only against the original state, under a refreshed row lock.
 *
 * <p>Requires either {@code _admin} or {@code _admin.userAdmin} write privilege.
 * POST method is enforced; non-POST requests receive HTTP 405.
 * A confirmed transaction commit precedes success; refusals retain the submitted draft.</p>
 *
 * <p>A {@code security_no} that is not a positive integer is refused with HTTP 400 before any
 * lookup. The accepted edit is saved through {@link SecurityManager#updateSecurityRecord}, so the
 * previous state is written to the security archive and an MFA switch is audited, inside the same
 * transaction that holds the row lock.</p>
 *
 * <p>Target scope is enforced through {@link UserAdminTargetValidator}: the signed-in
 * administrator must be allowed to administer the login and the submitted provider before anything
 * is read, and again for the stored owner under the staff-administration lock, where only an
 * unrestricted super-administrator may re-point a login to another provider. An edit that changes
 * what the login may do revokes its persisted grants in the same transaction through
 * {@link AccountAccessRevocationService#revokeAfterAdminEdit}; its sessions end after commit.</p>
 *
 * @since 2026-04-05
 */
public class SecurityUpdate2Action extends ActionSupport {

    private final transient CarlosMethodSecurity methodSecurity;
    private final transient UserAdminTargetValidator targetValidator;
    private final transient AccountAccessRevocationService accountAccessRevocationService;

    /** Struts creates this action through its no-argument constructor when Spring does not. */
    public SecurityUpdate2Action() {
        this(SpringUtils.getBean(CarlosMethodSecurity.class),
                SpringUtils.getBean(UserAdminTargetValidator.class),
                SpringUtils.getBean(AccountAccessRevocationService.class));
    }

    /**
     * Creates the action with explicit collaborators for Spring injection and testing.
     *
     * @param methodSecurity                 CarlosMethodSecurity the shared admin write policy
     * @param targetValidator                UserAdminTargetValidator target login/provider scope validator
     * @param accountAccessRevocationService AccountAccessRevocationService revokes the edited login's
     *                                       access when the edit changes what it may do
     */
    @Autowired
    public SecurityUpdate2Action(CarlosMethodSecurity methodSecurity,
                                 UserAdminTargetValidator targetValidator,
                                 AccountAccessRevocationService accountAccessRevocationService) {
        this.methodSecurity = methodSecurity;
        this.targetValidator = targetValidator;
        this.accountAccessRevocationService = accountAccessRevocationService;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();

        if (!methodSecurity.hasAdminWrite()) {
            throw new SecurityException("missing required sec object (_admin or _admin.userAdmin)");
        }

        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
            return NONE;
        }
        response.setHeader("Cache-Control", "no-store");

        // Admin write alone is not enough: the target is checked against this signed-in actor.
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        }

        // -1 sentinel covers missing, blank, non-numeric and out-of-range input alike.
        int id = NumberUtils.toInt(request.getParameter("security_no"), -1);
        if (id <= 0) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST,
                    "security_no is required and must be a positive integer");
            return NONE;
        }
        String submittedProviderNo = request.getParameter("provider_no");
        if (!targetValidator.mayAdministerLogin(loggedInInfo, id)
                || submittedProviderNo == null || submittedProviderNo.isBlank()
                || !targetValidator.mayAdministerProvider(loggedInInfo, submittedProviderNo)) {
            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        }
        int[] completion = {TransactionSynchronization.STATUS_UNKNOWN};
        try {
            TransactionTemplate transaction = new TransactionTemplate(SpringUtils.getBean(PlatformTransactionManager.class));
            transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            String result = transaction.execute(status -> {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override public void afterCompletion(int value) { completion[0] = value; }
                });
                String outcome = update(request, response, loggedInInfo, id);
                if (!SUCCESS.equals(outcome)) status.setRollbackOnly();
                return outcome;
            });
            if (SUCCESS.equals(result)) {
                if (completion[0] != TransactionSynchronization.STATUS_COMMITTED) {
                    throw new IllegalStateException("Security edit did not confirm a commit");
                }
                request.setAttribute("securityUpdateCommitted", true);
            }
            return result;
        } catch (SecurityException outOfScope) {
            // The scope re-check under the administration lock refuses; it is not a failed save.
            throw outOfScope;
        } catch (RuntimeException e) {
            // Exception messages can contain submitted credentials or database values.
            MiscUtils.getLogger().error("Failed to confirm security edit: {}", e.getClass().getSimpleName());
            return refuse(request, response, id, 500, "admin.securityupdate.msgUnconfirmed");
        }
    }

    private String update(HttpServletRequest request, HttpServletResponse response, LoggedInInfo loggedInInfo, int id) {
        // Taken before the row lock, as every staff-administration write does, and re-reads the
        // actor's own authority inside this transaction.
        targetValidator.lockForStaffAdministration(loggedInInfo);
        String postedPin = request.getParameter("pin");
        if (postedPin != null && !postedPin.isEmpty() && !"****".equals(postedPin)
                && !io.github.carlos_emr.carlos.security.PinCredentials.validForLogin(postedPin)) {
            return refuse(request, response, id, 400, "admin.securityrecord.msgPinInvalid");
        }
        SecurityDao dao = SpringUtils.getBean(SecurityDao.class);
        Security row = dao.findForUpdate(id);
        if (row == null) return refuse(request, response, id, 404, "admin.securityupdate.msgMissing");
        // The pre-check above read the owner without a lock; it is re-checked on the locked row.
        if (!targetValidator.mayAdministerProvider(loggedInInfo, row.getProviderNo())) {
            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        }
        if (!SecurityEditVersion.of(row).equals(request.getParameter(SecurityEditVersion.PARAMETER))) {
            return refuse(request, response, id, 409, "admin.securityupdate.msgStale");
        }
        String userName = request.getParameter("user_name");
        if (userName == null || !userName.trim().matches("[a-zA-Z0-9]{1,30}")) {
            return refuse(request, response, id, 400, "admin.securityupdate.msgUserNameInvalid");
        }
        CarlosProperties properties = CarlosProperties.getInstance();
        String password = request.getParameter("password");
        String error = SecurityUpdatePasswordValidator.validate(password, request.getParameter("conPassword"), properties);
        if (error != null) return refuse(request, response, id, 400, error);
        // SecurityManager refuses a record without a password; a login with no stored hash must
        // be given a new password in the same edit rather than fail inside the save.
        if (SecurityUpdatePasswordValidator.isUnchanged(password)
                && (row.getPassword() == null || row.getPassword().isEmpty())) {
            return refuse(request, response, id, 400, "admin.securityupdate.msgUpdateFailure");
        }
        String provider = request.getParameter("provider_no");
        if (provider == null || provider.isBlank()) {
            return refuse(request, response, id, 400, "admin.securityupdate.msgUpdateFailure");
        }
        String pin = request.getParameter("pin");
        if (pin != null && !pin.equals(request.getParameter("conPin"))) {
            return refuse(request, response, id, 400, "admin.securityrecord.msgPinNotConfirmed");
        }
        Date expiry;
        try {
            String raw = request.getParameter("date_ExpireDate");
            expiry = raw == null || raw.isBlank() ? null : java.sql.Date.valueOf(LocalDate.parse(raw));
            if (checked(request, "b_ExpireSet") && expiry == null) throw new IllegalArgumentException();
        } catch (IllegalArgumentException | DateTimeParseException e) {
            return refuse(request, response, id, 400, "admin.securityupdate.msgUpdateFailure");
        }
        String previousProviderNo = row.getProviderNo();
        // Security.providerNo is immutable for everyone but an unrestricted super-administrator.
        if (!Objects.equals(previousProviderNo, provider) && !targetValidator.isSuperAdmin(loggedInInfo)) {
            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        }
        String previousUserName = row.getUserName();
        boolean previousUsingMfa = row.isUsingMfa();
        boolean previousForceReset = Boolean.TRUE.equals(row.isForcePasswordReset());
        boolean previouslyExpired = !AccountLivenessResolver.isSecurityUnexpired(row);
        boolean pinRotated = false;
        // The row lock belongs to this transaction, not to the entity, so it holds after detaching.
        // Detaching keeps the edits below off the managed copy, which SecurityManager must read in
        // its original state to archive it.
        dao.detach(row);
        SecurityManager securityManager = SpringUtils.getBean(SecurityManager.class);
        row.setUserName(userName.trim());
        row.setProviderNo(provider);
        row.setBExpireset(checked(request, "b_ExpireSet") ? 1 : 0);
        row.setDateExpiredate(expiry);
        if (!SecurityUpdatePasswordValidator.isUnchanged(password)) {
            row.setPassword(securityManager.encodePassword(password));
            row.setPasswordUpdateDate(new Date());
        }
        // Controls hidden by policy or disabled by MFA must not silently clear existing protection.
        if (!properties.getBooleanProperty("mandatory_password_reset", "false")
                && request.getParameter("forcePasswordReset") != null) {
            row.setForcePasswordReset(checked(request, "forcePasswordReset"));
        }
        if (MfaManager.isOscarMfaEnabled()) row.setUsingMfa(checked(request, "enableMfa"));
        if (MfaManager.isOscarLegacyPinEnabled() && !row.isUsingMfa()) {
            row.setBLocallockset(checked(request, "b_LocalLockSet") ? 1 : 0);
            row.setBRemotelockset(checked(request, "b_RemoteLockSet") ? 1 : 0);
            // "****" is the unchanged-PIN sentinel the form renders and a null PIN means the control
            // was omitted: both keep the stored PIN and its update date. A blank PIN clears it; any
            // other value is stored only as a salted hash (legacy PIN encodings are read-only).
            if (pin != null && !"****".equals(pin)) {
                String hashed = pin.isEmpty() ? null : securityManager.encodePin(pin);
                row.setPin(hashed);
                row.setPinUpdateDate(hashed == null ? null : new Date());
                pinRotated = true;
            }
        }
        // The manager reads the pre-edit row (detached above) for the archive and MFA audit, then
        // merges this edit onto it. Its completeness preconditions were checked above, so any
        // exception here is a failure, logged and refused by execute() with the transaction rolled back.
        securityManager.updateSecurityRecord(loggedInInfo, row);
        if (new io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability().isOntarioBillingRegion()
                && SpringUtils.getBeanFactory() != null
                && SpringUtils.getBeanFactory().containsBean("oneIdLifecycleInvalidationService")) {
            boolean expiredNow = io.github.carlos_emr.carlos.login.NativeLocalAuthBridge
                    .isAccountExpired(row, java.time.Instant.now());
            String actorProviderNo = (String) request.getSession().getAttribute("user");
            SpringUtils.getBean(
                    io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService.class)
                    .onSecurityUpdated(
                            id,
                            previousProviderNo,
                            row.getProviderNo(),
                            expiredNow,
                            actorProviderNo,
                            request.getRemoteAddr());
        }
        // An edit that changes what the login may do deletes its persisted grants in this
        // transaction, so a failure rolls the edit back; its sessions end only after commit.
        boolean revokesAccess = !SecurityUpdatePasswordValidator.isUnchanged(password) || pinRotated
                || !Objects.equals(previousUserName, row.getUserName())
                || !Objects.equals(previousProviderNo, row.getProviderNo())
                || previousUsingMfa != row.isUsingMfa()
                || previousForceReset != Boolean.TRUE.equals(row.isForcePasswordReset())
                || previouslyExpired || !AccountLivenessResolver.isSecurityUnexpired(row);
        if (revokesAccess) {
            accountAccessRevocationService.revokeAfterAdminEdit(loggedInInfo, id, previousProviderNo, row.getProviderNo());
        }
        LogAction.addLogSynchronous((String) request.getSession().getAttribute("user"), LogConst.UPDATE, LogConst.CON_SECURITY,
                id + "->" + row.getUserName(), request.getRemoteAddr());
        return SUCCESS;
    }

    private static boolean checked(HttpServletRequest request, String name) {
        return "1".equals(request.getParameter(name));
    }

    private static String refuse(HttpServletRequest request, HttpServletResponse response, int id, int status, String key) {
        response.setStatus(status);
        Security draft = new Security();
        draft.setId(id);
        draft.setUserName(request.getParameter("user_name"));
        draft.setProviderNo(request.getParameter("provider_no"));
        draft.setBExpireset(checked(request, "b_ExpireSet") ? 1 : 0);
        draft.setBLocallockset(checked(request, "b_LocalLockSet") ? 1 : 0);
        draft.setBRemotelockset(checked(request, "b_RemoteLockSet") ? 1 : 0);
        draft.setForcePasswordReset(checked(request, "forcePasswordReset"));
        draft.setUsingMfa(checked(request, "enableMfa"));
        request.setAttribute("securityEditDraft", draft);
        request.setAttribute("securityEditErrorKey", key);
        request.setAttribute("securityReviewAvailable", status != 404);
        return "conflict";
    }
}
