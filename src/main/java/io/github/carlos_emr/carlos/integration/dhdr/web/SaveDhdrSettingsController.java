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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrSettingsViewModelAssembler;
import io.github.carlos_emr.carlos.integration.dhdr.config.DhdrPrivileges;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAvailability;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSettingsSaveOutcome;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrAvailabilityResolver;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrGatewayTimeoutResolver;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrSearchService;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrSettingsPersister;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrText;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.OptimisticLockException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.ResourceBundle;

/**
 * {@code POST admin/dhdr/settings/save}: saves the DHDR settings (plan section 13).
 *
 * <p>Requires {@code _admin.dhdr.config} write and an Ontario install (404 elsewhere). A form with
 * problems is shown again as posted, with each problem beside its field. A saved or unchanged
 * form is answered with a {@code 303} to the settings page, so that reloading the page never
 * posts it again. A form rendered from settings that someone else has since changed is refused,
 * and the page shows their settings instead, with a notice; a race the version check misses is
 * refused the same way by the row's version column.</p>
 *
 * @since 2026-12-08
 */
@PageController
public class SaveDhdrSettingsController extends PageSupport {

    private static final long serialVersionUID = 1L;
    private static final Logger LOGGER = LogManager.getLogger(SaveDhdrSettingsController.class);

    private final transient SecurityInfoManager securityInfoManager;
    private final ObjectProvider<DhdrAvailabilityResolver> availabilityResolver;
    private final ObjectProvider<DhdrSettingsValidator> validator;
    private final ObjectProvider<DhdrSettingsPersister> persister;
    private final ObjectProvider<DhdrGatewayTimeoutResolver> timeoutResolver;
    private final ObjectProvider<DhdrSearchService> searchService;
    private final ObjectProvider<DhdrSettingsViewModelAssembler> assembler;

    /**
     * @param securityInfoManager  SecurityInfoManager checks the privileges
     * @param availabilityResolver DhdrAvailabilityResolver reads DHDR's state and settings
     * @param validator            DhdrSettingsValidator reads the posted form
     * @param persister            DhdrSettingsPersister saves and audits the settings
     * @param timeoutResolver      DhdrGatewayTimeoutResolver reads the gateway timeout in force
     * @param searchService        DhdrSearchService gives today's date at the clinic
     * @param assembler            DhdrSettingsViewModelAssembler builds the page's model
     */
    public SaveDhdrSettingsController(SecurityInfoManager securityInfoManager,
            ObjectProvider<DhdrAvailabilityResolver> availabilityResolver,
            ObjectProvider<DhdrSettingsValidator> validator,
            ObjectProvider<DhdrSettingsPersister> persister,
            ObjectProvider<DhdrGatewayTimeoutResolver> timeoutResolver,
            ObjectProvider<DhdrSearchService> searchService,
            ObjectProvider<DhdrSettingsViewModelAssembler> assembler) {
        this.securityInfoManager = securityInfoManager;
        this.availabilityResolver = availabilityResolver;
        this.validator = validator;
        this.persister = persister;
        this.timeoutResolver = timeoutResolver;
        this.searchService = searchService;
        this.assembler = assembler;
    }

    @RequestMapping(path = "/admin/dhdr/settings/save", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/admin/dhdr/settings.jsp")
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, DhdrPrivileges.ADMIN_CONFIG, "w", null)) {
            throw new SecurityException("missing required sec object (" + DhdrPrivileges.ADMIN_CONFIG + ")");
        }
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            DhdrWebReplies.sendError(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        DhdrAvailability availability = availabilityResolver.getObject().resolve();
        if (!availability.isOntario()) {
            DhdrWebReplies.sendError(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        ResourceBundle bundle = ResourceBundle.getBundle(DhdrText.BUNDLE, LocaleUtils.resolveBundleLocale(request));
        DhdrWebReplies.applySensitiveHeaders(response);
        if (availability.settings() == null) {
            // The tables cannot be read: the page names the migration, and nothing is saved.
            return show(request, availability, null, List.of(), DhdrSettingsViewModelAssembler.Outcome.FAILED, bundle);
        }

        Map<String, String> posted = new LinkedHashMap<>();
        for (String field : DhdrSettingsValidator.FIELDS) {
            posted.put(field, request.getParameter(field));
        }
        DhdrSettingsValidator.Result result = validator.getObject().validate(posted, searchService.getObject().today());
        if (!result.isValid()) {
            return show(request, availability, posted, result.errors(), DhdrSettingsViewModelAssembler.Outcome.INVALID, bundle);
        }

        DhdrSettingsSaveOutcome saved;
        try {
            saved = persister.getObject().save(loggedInInfo, result.command());
        } catch (OptimisticLockingFailureException | OptimisticLockException stale) {
            saved = DhdrSettingsSaveOutcome.CONFLICT;
        } catch (SecurityException refused) {
            throw refused;
        } catch (RuntimeException unexpected) {
            LOGGER.error("DHDR settings could not be saved: {}", unexpected.getClass().getName());
            return show(request, availability, posted, List.of(), DhdrSettingsViewModelAssembler.Outcome.FAILED, bundle);
        }

        return switch (saved) {
            case SAVED, UNCHANGED -> {
                redirectToSettings(request, response, saved);
                yield NONE;
            }
            // Someone else saved first: show their settings, so that nothing is overwritten unseen.
            case CONFLICT -> show(request, availabilityResolver.getObject().resolve(), null, List.of(), DhdrSettingsViewModelAssembler.Outcome.CONFLICT, bundle);
            case NOT_FOUND -> show(request, DhdrAvailability.schemaNotReady(), null, List.of(), DhdrSettingsViewModelAssembler.Outcome.FAILED, bundle);
        };
    }

    // FindSecBugs UNVALIDATED_REDIRECT: the target is this application's own context path plus a literal route,
    // and the only interpolated value is the name of a save outcome constant; no request text reaches it.
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "same-application redirect: the context path plus a literal route and the name of a save outcome constant; no request text reaches the Location header")
    private static void redirectToSettings(HttpServletRequest request, HttpServletResponse response,
            DhdrSettingsSaveOutcome saved) {
        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        response.setHeader("Location", request.getContextPath() + "/admin/dhdr/settings?outcome=" + saved.name());
    }

    private String show(HttpServletRequest request, DhdrAvailability availability, Map<String, String> posted,
            List<DhdrSettingsValidator.FieldError> errors, DhdrSettingsViewModelAssembler.Outcome outcome, ResourceBundle bundle) {
        request.setAttribute("model", assembler.getObject().assemble(availability, true, posted, errors, outcome,
                timeoutResolver.getObject().readTimeoutSeconds(), bundle));
        return SUCCESS;
    }
}
