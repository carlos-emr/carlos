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

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.admin.service.LoginRecordAddService;
import io.github.carlos_emr.carlos.admin.service.SecurityRecordUpdateCommand;
import io.github.carlos_emr.carlos.admin.service.SecurityRecordUpdateService;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.security.AccountAccessRevocationService;
import io.github.carlos_emr.carlos.security.PinCredentials;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.www.admin.SecurityEditVersion;
import io.github.carlos_emr.carlos.www.admin.SecurityUpdatePasswordValidator;
import io.github.carlos_emr.carlos.www.admin.SecurityUpdatePinHandler;

/**
 * The login records of the users: search, add, change, delete.
 *
 * @since 2026-12-29
 */
@Controller
public class LoginRecordController {

    /** Model value: the {@link SecurityUpdateOutcome} that {@code securityupdate.jsp} reports. */
    static final String OUTCOME_ATTRIBUTE = "securityUpdateOutcome";
    /** Model value: the message key of a refused password, set with {@link SecurityUpdateOutcome#PASSWORD_INVALID}. */
    static final String PASSWORD_ERROR_ATTRIBUTE = "securityUpdatePasswordError";
    /** Model value: the {@code security_no} that the conflict page offers to open again. */
    static final String CONFLICT_NO_ATTRIBUTE = "securityUpdateConflictNo";

    /** The login page accepts no other name, and a longer one does not fit into {@code security.user_name}. */
    private static final String USER_NAME_PATTERN = "[a-zA-Z0-9]{1,30}";
    private static final Logger logger = MiscUtils.getLogger();

    private final SecurityDao logins;
    private final UserAdminTargetValidator scope;
    private final SecurityRecordUpdateService updates;
    private final AccountAccessRevocationService revocations;
    private final LoginSearchViewModelAssembler searches;
    private final LoginRecordAddService creator;
    private final SecurityAddFormViewModelAssembler addForms;
    private final SecurityEditFormViewModelAssembler editForms;

    public LoginRecordController(SecurityDao logins, UserAdminTargetValidator scope,
                                 SecurityRecordUpdateService updates, AccountAccessRevocationService revocations,
                                 LoginSearchViewModelAssembler searches, LoginRecordAddService creator,
                                 SecurityAddFormViewModelAssembler addForms,
                                 SecurityEditFormViewModelAssembler editForms) {
        this.logins = logins;
        this.scope = scope;
        this.updates = updates;
        this.revocations = revocations;
        this.searches = searches;
        this.creator = creator;
        this.addForms = addForms;
        this.editForms = editForms;
    }

    @GetOrPostMapping("/admin/ViewSecuritySearchRecordsHtm")
    @RequiresPrivilege({"_admin", "_admin.userAdmin"})
    public String showSearch() {
        return "admin/securitysearchrecordshtm";
    }

    @GetOrPostMapping("/admin/SecuritySearchResults")
    @RequiresPrivilege({"_admin", "_admin.userAdmin"})
    public String search(@RequestParam(name = "search_mode", required = false) String mode,
                         @RequestParam(required = false) String keyword, LoggedInInfo user, Model model) {
        model.addAttribute("page", searches.assemble(user, mode, keyword));
        return "admin/securitysearchresults";
    }

    @GetOrPostMapping("/admin/ViewSecurityAddARecord")
    @RequiresPrivilege({"_admin", "_admin.userAdmin"})
    public String showAddForm(LoggedInInfo user, HttpServletRequest request, Model model) {
        model.addAttribute("page", addForms.assemble(user, request));
        return "admin/securityaddarecord";
    }

    /** Creates the new login with its chosen role in one transaction. */
    @PostMapping("/admin/SecurityAddSecurity")
    @RequiresPrivilege(value = {"_admin", "_admin.userAdmin"}, level = SecurityInfoManager.WRITE)
    public String add(@ModelAttribute LoginRecordCreateForm form, LoggedInInfo user, Model model) {
        LoginRecordAddService.AddResult result = creator.addLogin(user, form);
        model.addAttribute("message", result.messageKey());
        if (result.assignedRole() != null) {
            model.addAttribute("assignedRole", result.assignedRole());
        }
        model.addAttribute("page", new SecurityAddResultViewModel(result.messageKey(), result.assignedRole()));
        return "admin/securityaddsecurity";
    }

    /** @param keyword the number of the login, as the list of results sends it */
    @GetOrPostMapping("/admin/ViewSecurityUpdateSecurity")
    @RequiresPrivilege({"_admin", "_admin.userAdmin"})
    public String showEditForm(@RequestParam(name = "keyword", required = false) String keyword, LoggedInInfo user,
                               HttpServletRequest request, HttpServletResponse response, Model model)
            throws IOException {
        Integer securityNo = securityNo(keyword);
        if (securityNo == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid security record identifier");
            return null;
        }
        if (!scope.mayAdministerLogin(user, securityNo)) {
            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        }
        // The page reads this checked number, never the parameter, so it shows only this login.
        model.addAttribute("securityEditId", securityNo);
        model.addAttribute("page", editForms.assemble(securityNo, request));
        return "admin/securityupdatesecurity";
    }

    @PostMapping("/admin/SecurityUpdate")
    @RequiresPrivilege(value = {"_admin", "_admin.userAdmin"}, level = SecurityInfoManager.WRITE)
    public String update(@ModelAttribute LoginRecordForm form, LoggedInInfo user, HttpServletRequest request,
                         HttpServletResponse response, Model model) {
        // Before anything is stored: a refused password must not leave a new name or PIN behind.
        SecurityUpdateOutcome refusal = refusal(form, model);
        SecurityUpdateOutcome outcome = refusal != null ? refusal : save(form, user, request, response, model);
        model.addAttribute(OUTCOME_ATTRIBUTE, outcome);
        model.addAttribute("page", new SecurityUpdateResultViewModel(
                outcome.name(),
                StringUtils.defaultString(form.provider_no()),
                (String) model.getAttribute(PASSWORD_ERROR_ATTRIBUTE),
                SecurityUpdatePasswordValidator.MAX_PASSWORD_LENGTH,
                (String) model.getAttribute(CONFLICT_NO_ATTRIBUTE)));
        return "admin/securityupdate";
    }

    /** What is wrong with the name, the password or the PIN of the form; {@code null} if nothing is. */
    private static SecurityUpdateOutcome refusal(LoginRecordForm form, Model model) {
        if (!StringUtils.trimToEmpty(form.user_name()).matches(USER_NAME_PATTERN)) {
            return SecurityUpdateOutcome.USER_NAME_INVALID;
        }
        String passwordError = SecurityUpdatePasswordValidator.validate(form.password(), form.conPassword(),
                CarlosProperties.getInstance());
        if (passwordError != null) {
            model.addAttribute(PASSWORD_ERROR_ATTRIBUTE, passwordError);
            return SecurityUpdateOutcome.PASSWORD_INVALID;
        }
        String pin = form.pin();
        if (!SecurityUpdatePinHandler.keepsStoredPin(pin) && !pin.isEmpty() && !PinCredentials.validForLogin(pin)) {
            return SecurityUpdateOutcome.PIN_INVALID;
        }
        return null;
    }

    /** Stores the form in the login that it names, and says what became of it. */
    private SecurityUpdateOutcome save(LoginRecordForm form, LoggedInInfo user, HttpServletRequest request,
                                       HttpServletResponse response, Model model) {
        Integer securityNo = securityNo(form.security_no());
        if (securityNo == null) {
            return SecurityUpdateOutcome.FAILED;
        }
        if (!scope.mayAdministerLogin(user, securityNo) || StringUtils.isBlank(form.provider_no())
                || !scope.mayAdministerProvider(user, form.provider_no())) {
            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        }
        SecurityRecordUpdateCommand edit = edit(securityNo, form);
        SecurityRecordUpdateService.Outcome outcome;
        try {
            outcome = updates.updateAndRevoke(edit, user).outcome();
        } catch (SecurityException outOfScope) {
            // The service checks the scope again under the administration lock. A refusal is not a failed save.
            throw outOfScope;
        } catch (RuntimeException failure) {
            logger.error("Security record update failed for securityNo={}: {}", LogSafe.sanitizeObject(securityNo),
                    LogSafe.exceptionTrace(failure));
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return SecurityUpdateOutcome.FAILED;
        }
        return switch (outcome) {
            case SAVED -> {
                LogAction.addLog(user.getLoggedInProviderNo(), LogConst.UPDATE, LogConst.CON_SECURITY,
                        securityNo + "->" + edit.userName(), request.getRemoteAddr());
                yield SecurityUpdateOutcome.SAVED;
            }
            // Mostly the second click on a form whose first click has saved. The browser shows this later
            // answer, so it reports the save; nothing was written, so there is no audit row.
            case ALREADY_STORED -> SecurityUpdateOutcome.SAVED;
            case STALE -> {
                logger.info("Refused a stale Security Records edit: securityNo={}", LogSafe.sanitizeObject(securityNo));
                response.setStatus(HttpServletResponse.SC_CONFLICT);
                response.setHeader("Cache-Control", "no-store");
                model.addAttribute(CONFLICT_NO_ATTRIBUTE, String.valueOf(securityNo));
                yield SecurityUpdateOutcome.EDIT_CONFLICT;
            }
            case NOT_FOUND -> SecurityUpdateOutcome.FAILED;
        };
    }

    private static SecurityRecordUpdateCommand edit(int securityNo, LoginRecordForm form) {
        return new SecurityRecordUpdateCommand(securityNo, form.user_name().trim(), form.provider_no(),
                form.b_ExpireSet() == null ? 0 : form.b_ExpireSet(), form.date_ExpireDate(),
                "1".equals(form.lockFlagsEditable()), form.b_LocalLockSet(), form.b_RemoteLockSet(),
                form.password(), form.pin(), "1".equals(form.forcePasswordReset()), "1".equals(form.enableMfa()),
                SecurityEditVersion.isPresent(form.securityVersion()) ? form.securityVersion().trim() : null);
    }

    /** @param keyword the number of the login, as the edit form sends it */
    @PostMapping("/admin/SecurityDelete")
    @RequiresPrivilege(value = {"_admin", "_admin.userAdmin"}, level = SecurityInfoManager.WRITE)
    public String delete(@RequestParam(name = "keyword", required = false) String keyword, LoggedInInfo user,
                         HttpServletRequest request, Model model) {
        model.addAttribute("msg", deleteLogin(keyword, user, request));
        return "admin/securitydelete";
    }

    /** Deletes the login together with its SOAP and OAuth grants, and says what became of it. */
    private String deleteLogin(String keyword, LoggedInInfo user, HttpServletRequest request) {
        if (StringUtils.isEmpty(keyword)) {
            return "No security identifier was provided.";
        }
        Integer securityNo = securityNo(keyword);
        if (securityNo == null) {
            return "Invalid security identifier.";
        }
        Security deleted;
        try {
            // The administration lock, the check of the scope and the delete share one transaction, so the login
            // cannot be given to another provider between the check and the delete.
            deleted = scope.changeStaffLogin(user, () -> {
                Security login = logins.findForUpdate(securityNo);
                if (login == null) {
                    return null;
                }
                if (!scope.mayAdministerProvider(user, login.getProviderNo())) {
                    throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
                }
                return revocations.deleteLoginAndRevoke(user, securityNo, request.getSession(false));
            });
        } catch (SecurityException outOfScope) {
            throw outOfScope;
        } catch (RuntimeException failure) {
            logger.error("Failed to delete security entry and revoke its access: {}", LogSafe.exceptionTrace(failure));
            return "Failed to delete security entry. Nothing was changed; try again.";
        }
        if (deleted == null) {
            return "Security entry not found.";
        }
        try {
            LogAction.addLog(user.getLoggedInProviderNo(), LogConst.DELETE, LogConst.CON_SECURITY, keyword,
                    request.getRemoteAddr());
        } catch (RuntimeException failure) {
            logger.error("Audit log failed after security entry deletion: {}", LogSafe.exceptionTrace(failure));
            return "Security entry was deleted, but audit logging failed. Escalate for review.";
        }
        return "Security entry deleted for user: " + deleted.getUserName();
    }

    /** The number of a login as a request gives it; {@code null} if no login can have it. */
    private static Integer securityNo(String value) {
        try {
            int number = Integer.parseInt(StringUtils.trimToEmpty(value));
            return number > 0 ? number : null;
        } catch (NumberFormatException _) {
            return null;
        }
    }
}
