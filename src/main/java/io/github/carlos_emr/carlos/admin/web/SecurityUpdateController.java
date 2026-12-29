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
 */
package io.github.carlos_emr.carlos.admin.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.admin.service.SecurityRecordUpdateCommand;
import io.github.carlos_emr.carlos.admin.service.SecurityRecordUpdateService;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.security.CarlosMethodSecurity;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.www.admin.SecurityEditVersion;
import io.github.carlos_emr.carlos.www.admin.SecurityUpdatePasswordValidator;
import io.github.carlos_emr.carlos.www.admin.SecurityUpdatePinHandler;
import io.github.carlos_emr.carlos.security.PinCredentials;

import org.apache.logging.log4j.Logger;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Saves the Security Records edit form (Administration, Search/Edit/Delete Security Records,
 * Update Record) and forwards to {@code securityupdate.jsp}, which only reports the outcome.
 *
 * <p>Requires either {@code _admin} or {@code _admin.userAdmin} write privilege.
 * POST method is enforced; non-POST requests receive HTTP 405. Target login and provider
 * scope are enforced through {@link UserAdminTargetValidator} and
 * {@link SecurityRecordUpdateService}.</p>
 *
 * @since 2026-04-05
 */
@PageController
public class SecurityUpdateController extends PageSupport {

    /** Request attribute naming the outcome {@code securityupdate.jsp} reports (one of the {@code OUTCOME_*} values). */
    public static final String OUTCOME_ATTRIBUTE = "securityUpdateOutcome";
    /** Request attribute: the message key of a refused password, set with {@link #OUTCOME_PASSWORD_INVALID}. */
    public static final String PASSWORD_ERROR_ATTRIBUTE = "securityUpdatePasswordError";

    public static final String OUTCOME_SAVED = "saved";
    public static final String OUTCOME_USER_NAME_INVALID = "userNameInvalid";
    public static final String OUTCOME_PASSWORD_INVALID = "passwordInvalid";
    public static final String OUTCOME_PIN_INVALID = "pinInvalid";
    public static final String OUTCOME_FAILED = "failed";
    /** The form was rendered before another save changed the login; answered with HTTP 409. */
    public static final String OUTCOME_EDIT_CONFLICT = "editConflict";
    /** Request attribute: the {@code security_no} the conflict page offers to reopen. */
    public static final String CONFLICT_NO_ATTRIBUTE = "securityUpdateConflictNo";

    private static final String USER_NAME_PATTERN = "[a-zA-Z0-9]{1,30}";
    private static final Logger logger = MiscUtils.getLogger();

    private final transient CarlosMethodSecurity methodSecurity;
    private final transient SecurityRecordUpdateService securityRecordUpdateService;
    private final transient UserAdminTargetValidator targetValidator;

    /** Struts creates this action through its no-argument constructor when Spring does not. */
    public SecurityUpdateController() {
        this(SpringUtils.getBean(CarlosMethodSecurity.class),
                SpringUtils.getBean(SecurityRecordUpdateService.class),
                SpringUtils.getBean(UserAdminTargetValidator.class));
    }

    /**
     * Creates the action with explicit collaborators for Spring injection and testing.
     *
     * @param methodSecurity              CarlosMethodSecurity the shared admin write policy
     * @param securityRecordUpdateService SecurityRecordUpdateService the locked write of the form
     * @param targetValidator             UserAdminTargetValidator target login/provider scope validator
     */
    @Autowired
    public SecurityUpdateController(CarlosMethodSecurity methodSecurity,
                                 SecurityRecordUpdateService securityRecordUpdateService,
                                 UserAdminTargetValidator targetValidator) {
        this.methodSecurity = methodSecurity;
        this.securityRecordUpdateService = securityRecordUpdateService;
        this.targetValidator = targetValidator;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @RequestMapping(path = "/admin/SecurityUpdate", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/admin/securityupdate.jsp")
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();

        if (!methodSecurity.hasAdminWrite()) {
            throw new SecurityException("missing required sec object (_admin or _admin.userAdmin)");
        }

        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);

        // Must stay aligned with the Login2Action username pattern and security.user_name
        // varchar(30): the form maxlength is browser-side only, so a direct POST outside
        // this charset or length must be rejected before the save (an over-length value
        // fails as a DB truncation error page; other charsets are rejected at login).
        String rawUserName = request.getParameter("user_name");
        String userName = rawUserName == null ? "" : rawUserName.trim();
        if (!userName.matches(USER_NAME_PATTERN)) {
            return outcome(request, OUTCOME_USER_NAME_INVALID);
        }
        // Validate before changing any field: a rejected password must not partially apply a
        // rename, PIN, or account-flag edit.
        String password = request.getParameter("password");
        String passwordError = SecurityUpdatePasswordValidator.validate(password,
                request.getParameter("conPassword"), CarlosProperties.getInstance());
        if (passwordError != null) {
            request.setAttribute(PASSWORD_ERROR_ATTRIBUTE, passwordError);
            return outcome(request, OUTCOME_PASSWORD_INVALID);
        }
        String pin = request.getParameter("pin");
        if (!SecurityUpdatePinHandler.keepsStoredPin(pin) && !pin.isEmpty() && !PinCredentials.validForLogin(pin)) {
            return outcome(request, OUTCOME_PIN_INVALID);
        }
        Integer securityNo = securityNo(request.getParameter("security_no"));
        if (securityNo == null) {
            return outcome(request, OUTCOME_FAILED);
        }

        String submittedProviderNo = request.getParameter("provider_no");
        if (!targetValidator.mayAdministerLogin(loggedInInfo, securityNo)
                || submittedProviderNo == null || submittedProviderNo.isBlank()
                    || !targetValidator.mayAdministerProvider(loggedInInfo, submittedProviderNo)) {
            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        }

        String expireSet = request.getParameter("b_ExpireSet");
        String renderedVersion = request.getParameter(SecurityEditVersion.PARAMETER);
        SecurityRecordUpdateCommand edit = new SecurityRecordUpdateCommand(
                securityNo,
                userName,
                submittedProviderNo,
                expireSet == null ? 0 : Integer.parseInt(expireSet),
                request.getParameter("date_ExpireDate"),
                // Lock flags change only when the form says the checkboxes were editable; they are
                // disabled while MFA is ticked and absent without the legacy PIN section
                // (finding 62 / #4503).
                "1".equals(request.getParameter("lockFlagsEditable")),
                request.getParameter("b_LocalLockSet"),
                request.getParameter("b_RemoteLockSet"),
                password,
                pin,
                "1".equals(request.getParameter("forcePasswordReset")),
                "1".equals(request.getParameter("enableMfa")),
                SecurityEditVersion.isPresent(renderedVersion) ? renderedVersion.trim() : null);

        // Read before the save: revoking the edited login's access can end this session too.
        String auditProvider = (String) request.getSession().getAttribute("user");
        SecurityRecordUpdateService.UpdateResult result;
        try {
            result = securityRecordUpdateService.updateAndRevoke(edit, loggedInInfo);
        } catch (SecurityException outOfScope) {
            // The service re-checks scope under the administration lock; a refusal is not a failed save.
            throw outOfScope;
        } catch (RuntimeException failure) {
            logger.error("Security record update failed for securityNo={}", LogSafe.sanitizeObject(securityNo), failure);
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return outcome(request, OUTCOME_FAILED);
        }
        switch (result.outcome()) {
            case SAVED -> {
                LogAction.addLog(auditProvider, LogConst.UPDATE, LogConst.CON_SECURITY,
                        request.getParameter("security_no") + "->" + rawUserName, request.getRemoteAddr());
                return outcome(request, OUTCOME_SAVED);
            }
            case ALREADY_STORED -> {
                // The login already holds what this stale form posts (most often the second click
                // of a form whose first click saved; the browser shows this later response). Nothing
                // was written, so no audit row; the page reports the save the first click made.
                return outcome(request, OUTCOME_SAVED);
            }
            case STALE -> {
                // Another save changed the login after this form was opened: refused whole, before
                // anything (password and PIN included) was written. Only the login number is passed
                // on, for the page's offer to reopen the record as it is now.
                logger.info("Refused a stale Security Records edit: securityNo={}", LogSafe.sanitizeObject(securityNo));
                response.setStatus(HttpServletResponse.SC_CONFLICT);
                response.setHeader("Cache-Control", "no-store");
                request.setAttribute(CONFLICT_NO_ATTRIBUTE, String.valueOf(securityNo));
                return outcome(request, OUTCOME_EDIT_CONFLICT);
            }
            default -> {
                return outcome(request, OUTCOME_FAILED);
            }
        }
    }

    private static String outcome(HttpServletRequest request, String outcome) {
        request.setAttribute(OUTCOME_ATTRIBUTE, outcome);
        return SUCCESS;
    }

    /** The posted {@code security_no}, or {@code null} when it names no possible login. */
    private static Integer securityNo(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (c < '0' || c > '9') {
                return null;
            }
        }
        try {
            int parsed = Integer.parseInt(trimmed);
            return parsed > 0 ? parsed : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
