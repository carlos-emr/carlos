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
package io.github.carlos_emr.carlos.integration.dhdr.web;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince.Province;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrSettingsViewModelAssembler;
import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrSettingsViewModelAssembler.Outcome;
import io.github.carlos_emr.carlos.integration.dhdr.config.DhdrPrivileges;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAvailability;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSettingsSaveOutcome;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrGatewayTimeoutResolver;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrSearchService;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrSettingsPersister;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.OptimisticLockException;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The DHDR settings (plan sections 11.5 and 13). The page is there whether or not DHDR is switched on; while its tables
 * cannot be read it names the migration to apply, and nothing can be saved.
 *
 * @since 2026-12-08
 */
@Controller
@OnlyInProvince(Province.ONTARIO)
public class DhdrSettingsController {

    private static final Logger LOGGER = LogManager.getLogger(DhdrSettingsController.class);

    private final SecurityInfoManager rights;
    private final DhdrRequestResolver requests;
    private final DhdrSettingsValidator validator;
    private final DhdrSettingsViewModelAssembler assembler;
    // Created on first use, because not every clinic has DHDR: each is asked for by the request that needs it.
    private final ObjectProvider<DhdrSettingsPersister> persister;
    private final ObjectProvider<DhdrGatewayTimeoutResolver> timeouts;
    private final ObjectProvider<DhdrSearchService> searches;

    public DhdrSettingsController(SecurityInfoManager rights, DhdrRequestResolver requests,
            DhdrSettingsValidator validator, ObjectProvider<DhdrSettingsPersister> persister,
            DhdrSettingsViewModelAssembler assembler,
            ObjectProvider<DhdrGatewayTimeoutResolver> timeouts, ObjectProvider<DhdrSearchService> searches) {
        this.rights = rights;
        this.requests = requests;
        this.validator = validator;
        this.persister = persister;
        this.assembler = assembler;
        this.timeouts = timeouts;
        this.searches = searches;
    }

    /** @param outcome how the save before this page ended, {@code SAVED} or {@code UNCHANGED}; anything else is ignored */
    @GetMapping("/admin/dhdr/settings")
    @RequiresPrivilege(DhdrPrivileges.ADMIN_CONFIG)
    public String show(HttpServletResponse response, @RequestParam(required = false) String outcome, LoggedInInfo user,
            Locale locale, Model model) {
        boolean canWrite = rights.hasPrivilege(user, DhdrPrivileges.ADMIN_CONFIG, SecurityInfoManager.WRITE, null);
        Outcome saved = Stream.of(Outcome.SAVED, Outcome.UNCHANGED)
                .filter(known -> known.name().equals(outcome)).findFirst().orElse(null);
        return page(response, model, locale, requests.now(), canWrite, Shown.stored(saved));
    }

    /**
     * A form with mistakes is shown again as it was entered. One that was opened before somebody else saved is refused,
     * and the page shows their settings instead, so that nothing is overwritten unseen; the version of the row refuses
     * two saves at the same moment in the same way.
     */
    @PostMapping("/admin/dhdr/settings/save")
    @RequiresPrivilege(value = DhdrPrivileges.ADMIN_CONFIG, level = SecurityInfoManager.WRITE)
    public String save(HttpServletResponse response, @ModelAttribute DhdrSettingsForm form, LoggedInInfo user,
            Locale locale, Model model) {
        DhdrAvailability now = requests.now();
        if (now.settings() == null) {
            return page(response, model, locale, now, true, Shown.stored(Outcome.FAILED));
        }
        Map<String, String> entered = form.values();
        DhdrSettingsValidator.Result checked = validator.validate(entered, searches.getObject().today());
        if (!checked.isValid()) {
            return page(response, model, locale, now, true, new Shown(entered, checked.errors(), Outcome.INVALID));
        }
        DhdrSettingsSaveOutcome saved;
        try {
            saved = persister.getObject().save(user, checked.command());
        } catch (OptimisticLockingFailureException | OptimisticLockException _) {
            saved = DhdrSettingsSaveOutcome.CONFLICT;
        } catch (SecurityException refused) {
            throw refused;
        } catch (RuntimeException unexpected) {
            LOGGER.error("DHDR settings could not be saved: {}", LogSafe.exceptionTrace(unexpected));
            return page(response, model, locale, now, true, new Shown(entered, List.of(), Outcome.FAILED));
        }
        return switch (saved) {
            case SAVED, UNCHANGED ->
                    "redirect:" + LocalAddress.of("/admin/dhdr/settings").with("outcome", saved.name());
            case CONFLICT ->
                    page(response, model, locale, requests.now(), true, Shown.stored(Outcome.CONFLICT));
            case NOT_FOUND -> page(response, model, locale, DhdrAvailability.schemaNotReady(), true,
                    Shown.stored(Outcome.FAILED));
        };
    }

    /**
     * What the form shows.
     *
     * @param entered what the user has entered, or {@code null} for the stored settings
     * @param outcome how the save ended, or {@code null}
     */
    private record Shown(Map<String, String> entered, List<DhdrSettingsValidator.FieldError> errors, Outcome outcome) {

        private static Shown stored(Outcome outcome) {
            return new Shown(null, List.of(), outcome);
        }
    }

    private String page(HttpServletResponse response, Model model, Locale locale, DhdrAvailability now,
            boolean canWrite, Shown shown) {
        DhdrWebReplies.applySensitiveHeaders(response);
        model.addAttribute("model", assembler.assemble(now, canWrite, shown.entered(), shown.errors(), shown.outcome(),
                timeouts.getObject().readTimeoutSeconds(), DhdrRequestResolver.texts(locale)));
        return "admin/dhdr/settings";
    }
}
