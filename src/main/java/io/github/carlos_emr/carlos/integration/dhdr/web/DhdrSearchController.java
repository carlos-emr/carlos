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

import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince.Province;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrSearchResultViewModelAssembler;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrSearchCommand;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrSearchDefaultCommand;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchDefault;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchOutcome;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchResult;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrSearchDefaultPersister;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrSearchService;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrText;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSearchValidator;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrSearchDefaultSavedViewModel;
import io.github.carlos_emr.carlos.integration.dhdr.web.DhdrRequestResolver.PatientRequest;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.ResourceBundle;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * The search of the DHDR page, its printout and the usual period of the user. The script of the page shows the answers,
 * which are JSON.
 *
 * @since 2026-12-08
 */
@Controller
@OnlyInProvince(Province.ONTARIO)
public class DhdrSearchController {

    private static final Logger LOGGER = LogManager.getLogger(DhdrSearchController.class);

    private final SecurityInfoManager rights;
    private final DhdrRequestResolver requests;
    private final DhdrSearchValidator periods;
    private final DhdrSearchDefaultPersister defaults;
    // Created on first use, because not every clinic has DHDR: each is asked for by the request that needs it.
    private final ObjectProvider<DhdrSearchResultViewModelAssembler> results;
    private final ObjectProvider<DhdrPrintoutComposer> printouts;
    private final ObjectProvider<DhdrSearchService> searches;

    public DhdrSearchController(SecurityInfoManager rights, DhdrRequestResolver requests, DhdrSearchValidator periods,
            ObjectProvider<DhdrSearchResultViewModelAssembler> results, ObjectProvider<DhdrPrintoutComposer> printouts,
            DhdrSearchDefaultPersister defaults, ObjectProvider<DhdrSearchService> searches) {
        this.rights = rights;
        this.requests = requests;
        this.periods = periods;
        this.results = results;
        this.printouts = printouts;
        this.defaults = defaults;
        this.searches = searches;
    }

    /**
     * One search for one patient (plan section 5.2). How it ended, for example "not set up" or "connect ONE ID", is in
     * the answer with status 200. A period that is not accepted is 400 and not logged, an unexpected failure 503.
     */
    @PostMapping("/dhdr/search")
    @RequiresSignIn("asks for _rx for the patient itself")
    public void search(HttpServletRequest request, HttpServletResponse response, @ModelAttribute DhdrPeriodForm form,
            LoggedInInfo user, Locale locale) throws IOException {
        PatientRequest asked = requests.patient(request, user, locale);
        try {
            LocalDate today = searches.getObject().today();
            DhdrSearchValidator.Result period = read(form, today);
            DhdrSearchResult result;
            if (period.isValid()) {
                result = searches.getObject().search(request, asked.providerNo(), asked.availability(),
                        DhdrSearchCommand.retrieval(asked.demographicNo(), period.period()));
                asked.log(LogConst.READ, "search " + result.outcome().name());
            } else {
                result = DhdrSearchResult.invalidRequest(period.errors(), Instant.now());
            }
            DhdrWebReplies.writeJson(response,
                    result.outcome() == DhdrSearchOutcome.INVALID_REQUEST
                            ? HttpServletResponse.SC_BAD_REQUEST : HttpServletResponse.SC_OK,
                    results.getObject().assemble(
                            result, asked.demographicNo(), asked.texts(), ZoneId.systemDefault(), today));
        } catch (SecurityException refused) {
            throw refused;
        } catch (RuntimeException unexpected) {
            LOGGER.error("DHDR search failed unexpectedly: {}", LogSafe.exceptionTrace(unexpected));
            DhdrWebReplies.writeJson(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE, Map.of(
                    "outcome", "INTERNAL_ERROR",
                    "message", DhdrText.get(asked.texts(), "dhdr.history.msg.INTERNAL_ERROR")));
        }
    }

    /**
     * Prints the result that the search answered with. When it is not held any more, or the request reached another
     * server, the answer is 409, and the page searches again and prints.
     */
    @PostMapping("/dhdr/print")
    @RequiresSignIn("asks for _rx for the patient itself")
    public void print(HttpServletRequest request, HttpServletResponse response,
            @RequestParam(required = false) String printToken, LoggedInInfo user, Locale locale) throws IOException {
        PatientRequest asked = requests.patient(request, user, locale);
        if (StringUtils.isBlank(printToken)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        Optional<byte[]> pdf = printouts.getObject().compose(asked, printToken.trim(), searches.getObject().today());
        if (pdf.isEmpty()) {
            DhdrWebReplies.writeJson(response, HttpServletResponse.SC_CONFLICT, Map.of(
                    "outcome", "PRINT_EXPIRED",
                    "message", DhdrText.get(asked.texts(), "dhdr.history.msg.printExpired")));
            return;
        }
        // Before the first byte, so that a failure cannot follow the download.
        asked.log(LogConst.READ, "print");
        DhdrWebReplies.applySensitiveHeaders(response);
        response.setContentType("application/pdf");
        response.setHeader("Content-Disposition", "inline; filename=\"dhdr-history.pdf\"");
        response.setContentLength(pdf.get().length);
        response.getOutputStream().write(pdf.get()); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- application/pdf bytes from DhdrPrintoutComposer, which checks the %PDF signature; no request text reaches an HTML context
        response.getOutputStream().flush();
    }

    /**
     * Keeps the period on the page as the user's own default (plan section 13), a range as "from N days ago to M days
     * ago", so that it moves with the date. A search with another period never changes it.
     */
    @PostMapping("/dhdr/searchDefault")
    @RequiresPrivilege("_rx")
    public void saveDefault(HttpServletResponse response, @ModelAttribute DhdrPeriodForm form, LoggedInInfo user,
            Locale locale) throws IOException {
        if (!rights.hasPrivilege(user, "_pref", "w", null)) {
            throw new SecurityException("missing required sec object (_pref)");
        }
        requests.enabled();
        ResourceBundle texts = DhdrRequestResolver.texts(locale);
        LocalDate today = searches.getObject().today();
        DhdrSearchValidator.Result period = read(form, today);
        if (!period.isValid()) {
            DhdrWebReplies.writeJson(response, HttpServletResponse.SC_BAD_REQUEST, new DhdrSearchDefaultSavedViewModel(
                    false, DhdrText.get(texts, "dhdr.history.msg.INVALID_REQUEST"), period.errors()));
            return;
        }
        defaults.save(new DhdrSearchDefaultCommand(user.getLoggedInProviderNo(),
                DhdrSearchDefault.ofPeriod(period.period(), today)));
        DhdrWebReplies.writeJson(response, HttpServletResponse.SC_OK, new DhdrSearchDefaultSavedViewModel(
                true, DhdrText.get(texts, "dhdr.history.msg.defaultSaved"), List.of()));
    }

    private DhdrSearchValidator.Result read(DhdrPeriodForm form, LocalDate today) {
        return periods.parse(form.mode(), form.days(), form.from(), form.to(), today);
    }
}
