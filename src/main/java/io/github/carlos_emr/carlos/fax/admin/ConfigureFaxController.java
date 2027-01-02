/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2017-2024. Juno EMR. All Rights Reserved.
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
 * Originally written for the Department of Family Medicine, McMaster University.
 * Portions contributed by Juno EMR.
 * Now maintained by the CARLOS EMR Project.
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.fax.admin;

import java.io.IOException;
import java.util.Collection;
import java.util.Locale;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.fax.core.FaxImporter;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * The page "Configure Fax": the fax accounts, the test of an account at the provider, the scheduler that sends and
 * fetches, and the received files that are not imported yet.
 *
 * <p>The script of the page shows {@code message} of every answer with {@code success: false}. That is why the three
 * operations on the scheduler and the received files answer a missing right with JSON as well.</p>
 */
@Controller
public class ConfigureFaxController {

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final String MISSING_RIGHT = "A fax administration request was refused ({})";

    private final SecurityInfoManager rights;
    private final FaxAccountsViewModelAssembler pages;
    private final FaxAccountSettingsService accounts;
    private final FaxConnectionTestService connections;
    private final FaxManager faxes;
    private final FaxImporter received;

    public ConfigureFaxController(SecurityInfoManager rights, FaxAccountsViewModelAssembler pages,
            FaxAccountSettingsService accounts, FaxConnectionTestService connections, FaxManager faxes, FaxImporter received) {
        this.rights = rights;
        this.pages = pages;
        this.accounts = accounts;
        this.connections = connections;
        this.faxes = faxes;
        this.received = received;
    }

    /** @param faxAccountId the account to edit, -1 for a new one; without it the first one is shown */
    @GetMapping("/admin/ViewConfigureFax")
    @RequiresPrivilege(value = "_admin.fax", level = SecurityInfoManager.WRITE)
    public String show(@RequestParam(required = false) Integer faxAccountId, LoggedInInfo user, Model model) {
        model.addAttribute("page", pages.assemble(user, faxAccountId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST)));
        return "admin/configureFax";
    }

    /** Saves the accounts of the form. One that the form does not name stays as it is. */
    @PostMapping("/admin/ConfigureFax")
    @RequiresPrivilege(value = "_admin.fax", level = SecurityInfoManager.WRITE)
    public void save(@ModelAttribute FaxAccountsForm form, LoggedInInfo user, Locale language,
            HttpServletResponse response) throws IOException {
        JsonResponseWriter.write(response, accounts.save(user, form, language));
    }

    /** Asks the provider whether it accepts the account number and the password as they stand in the form. Saves nothing. */
    @PostMapping("/admin/TestFaxConnection")
    @RequiresPrivilege(value = "_admin.fax", level = SecurityInfoManager.WRITE)
    public void testConnection(@ModelAttribute FaxConnectionTestForm form, Locale language,
            HttpServletResponse response) throws IOException {
        JsonResponseWriter.write(response, connections.test(form, language));
    }

    @GetMapping("/admin/FaxSchedulerStatus")
    @RequiresSignIn("answers a missing _admin.fax.restart right with JSON")
    public void schedulerStatus(LoggedInInfo user, HttpServletResponse response) throws IOException {
        Object answer;
        try {
            require(user, "_admin.fax.restart", SecurityInfoManager.READ);
            answer = faxes.getFaxSchedularStatus(user);
        } catch (SecurityException refused) {
            LOGGER.warn(MISSING_RIGHT, refused.getClass().getSimpleName());
            answer = FaxSettingsAnswerDto.refused("Insufficient privileges to view fax scheduler status.");
        } catch (RuntimeException failure) {
            LOGGER.error("The state of the fax scheduler cannot be read{}", LogSafe.exceptionTrace(failure));
            answer = FaxSettingsAnswerDto.refused("Fax scheduler status check failed unexpectedly.");
        }
        JsonResponseWriter.write(response, answer);
    }

    @PostMapping("/admin/RestartFaxScheduler")
    @RequiresSignIn("answers a missing _admin.fax.restart right with JSON")
    public void restartScheduler(LoggedInInfo user, HttpServletResponse response) throws IOException {
        FaxSettingsAnswerDto answer;
        try {
            require(user, "_admin.fax.restart", SecurityInfoManager.WRITE);
            faxes.restartFaxScheduler(user);
            answer = FaxSettingsAnswerDto.done(null);
        } catch (SecurityException refused) {
            LOGGER.warn(MISSING_RIGHT, refused.getClass().getSimpleName());
            answer = FaxSettingsAnswerDto.refused("Insufficient privileges to restart fax scheduler.");
        } catch (RuntimeException failure) {
            LOGGER.error("The fax scheduler cannot be restarted{}", LogSafe.exceptionTrace(failure));
            answer = FaxSettingsAnswerDto.refused("Fax scheduler restart failed unexpectedly.");
        }
        JsonResponseWriter.write(response, answer);
    }

    /** Lists the received files that are not imported yet. The number is only there if every folder could be read. */
    @GetMapping("/admin/PendingIncomingFaxes")
    @RequiresSignIn("answers a missing _admin.fax right with JSON")
    public void pendingIncomingFaxes(LoggedInInfo user, HttpServletResponse response) throws IOException {
        Object answer;
        try {
            require(user, "_admin.fax", SecurityInfoManager.READ);
            FaxImporter.PendingInbox inbox = received.listPendingIncomingFaxes();
            answer = new PendingFaxes(inbox.complete(), inbox.complete() ? inbox.files().size() : null, inbox.files());
        } catch (SecurityException refused) {
            LOGGER.warn(MISSING_RIGHT, refused.getClass().getSimpleName());
            answer = FaxSettingsAnswerDto.refused("Insufficient privileges.");
        } catch (RuntimeException failure) {
            LOGGER.error("The received faxes cannot be listed{}", LogSafe.exceptionTrace(failure));
            answer = FaxSettingsAnswerDto.refused("Failed to list pending faxes.");
        }
        JsonResponseWriter.write(response, answer);
    }

    private void require(LoggedInInfo user, String object, String level) {
        if (!rights.hasPrivilege(user, object, level, null)) {
            throw new SecurityException("missing required sec object (" + object + ")");
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private record PendingFaxes(boolean success, Integer count, Collection<?> faxes) {
    }
}
