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

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrSearchResultViewModelAssembler;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrPrintCommand;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAvailability;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchResult;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrAvailabilityResolver;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrHistoryPdfComposer;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrResultCacheService;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrSearchService;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrDisplayDates;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrText;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrSearchResultViewModel;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.ZoneId;
import java.util.Map;
import java.util.Optional;
import java.util.ResourceBundle;

/**
 * {@code POST dhdr/print}: the printout of the search the user ran a moment ago (plan section
 * 11.4). The result is read from the short-lived cache by the token the search answered with, and
 * only for the user who searched and the patient searched for. When it has expired, or the
 * request reached another server, the reply is 409 and the page searches again and prints.
 *
 * <p>The PDF is built in memory and checked before any header is set, so a failure is answered
 * with an error status and never with a broken download.</p>
 *
 * @since 2026-12-08
 */
@PageController
public class PrintDhdrHistoryController extends PageSupport {

    private static final long serialVersionUID = 1L;
    private static final Logger LOGGER = LogManager.getLogger(PrintDhdrHistoryController.class);
    private static final byte[] PDF_SIGNATURE = "%PDF-".getBytes(StandardCharsets.US_ASCII);

    private final transient SecurityInfoManager securityInfoManager;
    private final ObjectProvider<DhdrAvailabilityResolver> availabilityResolver;
    private final ObjectProvider<DhdrResultCacheService> resultCache;
    private final ObjectProvider<DhdrSearchResultViewModelAssembler> assembler;
    private final ObjectProvider<DhdrHistoryPdfComposer> composer;
    private final ObjectProvider<DhdrSearchService> searchService;

    /**
     * @param securityInfoManager  SecurityInfoManager checks the privileges
     * @param availabilityResolver DhdrAvailabilityResolver reads DHDR's state
     * @param resultCache          DhdrResultCacheService holds recent results
     * @param assembler            DhdrSearchResultViewModelAssembler prepares the result for print
     * @param composer             DhdrHistoryPdfComposer builds the PDF
     * @param searchService        DhdrSearchService gives the clinic's date
     */
    public PrintDhdrHistoryController(SecurityInfoManager securityInfoManager,
            ObjectProvider<DhdrAvailabilityResolver> availabilityResolver,
            ObjectProvider<DhdrResultCacheService> resultCache,
            ObjectProvider<DhdrSearchResultViewModelAssembler> assembler,
            ObjectProvider<DhdrHistoryPdfComposer> composer,
            ObjectProvider<DhdrSearchService> searchService) {
        this.securityInfoManager = securityInfoManager;
        this.availabilityResolver = availabilityResolver;
        this.resultCache = resultCache;
        this.assembler = assembler;
        this.composer = composer;
        this.searchService = searchService;
    }

    @RequestMapping(path = "/dhdr/print", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        RxRequestedPatientAccess.require(securityInfoManager, loggedInInfo, request, "_rx", "r");
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            DhdrWebReplies.sendError(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        DhdrAvailability availability = availabilityResolver.getObject().resolve();
        if (!availability.isEnabled()) {
            DhdrWebReplies.sendError(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        String token = request.getParameter("printToken");
        if (token == null || token.isBlank()) {
            DhdrWebReplies.sendError(response, HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        DhdrPrintCommand command = new DhdrPrintCommand(loggedInInfo.getLoggedInProviderNo(),
                RxSessionBeanResolver.requestedDemographicNo(request), token.trim());

        Optional<DhdrSearchResult> result = resultCache.getObject().find(
                command.printToken(), command.providerNo(), command.demographicNo());
        ResourceBundle bundle = ResourceBundle.getBundle(DhdrText.BUNDLE, LocaleUtils.resolveBundleLocale(request));
        if (result.isEmpty()) {
            DhdrWebReplies.writeJson(response, HttpServletResponse.SC_CONFLICT, Map.of(
                    "outcome", "PRINT_EXPIRED",
                    "message", DhdrText.get(bundle, "dhdr.history.msg.printExpired")));
            return NONE;
        }

        byte[] pdf;
        try {
            ZoneId zone = ZoneId.systemDefault();
            DhdrSearchResultViewModel view = assembler.getObject().assemble(
                    result.get(), command.demographicNo(), bundle, zone, searchService.getObject().today());
            String url = availability.settings() == null ? null : availability.settings().disclaimerInfoUrl();
            pdf = composer.getObject().compose(view, url, DhdrDisplayDates.dateTime(Clock.systemUTC().instant(), zone), bundle);
        } catch (RuntimeException unexpected) {
            LOGGER.error("DHDR printout failed: {}", unexpected.getClass().getName());
            DhdrWebReplies.sendError(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            return NONE;
        }
        if (!startsWithPdfSignature(pdf)) {
            LOGGER.error("DHDR printout was not a PDF");
            DhdrWebReplies.sendError(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            return NONE;
        }
        // The audit row is written before the bytes go out, so a failure cannot follow the download.
        LogAction.addLog(loggedInInfo, LogConst.READ, LogConst.CON_DHDR, String.valueOf(command.demographicNo()),
                String.valueOf(command.demographicNo()), "print");

        DhdrWebReplies.applySensitiveHeaders(response);
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType("application/pdf");
        response.setHeader("Content-Disposition", "inline; filename=\"dhdr-history.pdf\"");
        response.setContentLength(pdf.length);
        response.getOutputStream().write(pdf); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- application/pdf bytes from DhdrHistoryPdfComposer, checked for the %PDF signature above; no request text reaches an HTML context
        response.getOutputStream().flush();
        return NONE;
    }

    private static boolean startsWithPdfSignature(byte[] bytes) {
        if (bytes == null || bytes.length < PDF_SIGNATURE.length) {
            return false;
        }
        for (int i = 0; i < PDF_SIGNATURE.length; i++) {
            if (bytes[i] != PDF_SIGNATURE[i]) {
                return false;
            }
        }
        return true;
    }
}
