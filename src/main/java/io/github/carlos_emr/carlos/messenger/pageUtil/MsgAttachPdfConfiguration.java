/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.messenger.pageUtil;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementPrint;
import io.github.carlos_emr.carlos.casemgmt.util.ExtPrint;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsTemporalReadService;
import io.github.carlos_emr.carlos.form.util.FormTransportContainer;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prevention.PreventionDateService;
import io.github.carlos_emr.carlos.util.Doc2PDF;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Map;
import org.openpdf.text.DocumentException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * What {@link MsgAttachPDFController} renders, converts and prints chart items with. Each is a bean of
 * its own, so that the controller can be tested without a renderer.
 */
@Configuration
class MsgAttachPdfConfiguration {

    @Bean
    RouteRenderer messageRouteRenderer() {
        return (req, res, route) -> new FormTransportContainer(res, new IncludedViewRequest(req, route), route).getHTML();
    }

    @Bean
    PdfConverter messagePdfConverter() {
        return new PdfConverter() {
            @Override
            public void streamPdf(HttpServletRequest req, HttpServletResponse res, String html) {
                Doc2PDF.parseString2PDF(req, res, html);
            }

            @Override
            public String toBase64Pdf(HttpServletRequest req, HttpServletResponse res, String html) {
                return Doc2PDF.parseString2Bin(req, res, html);
            }
        };
    }

    @Bean
    EncounterPrinter messageEncounterPrinter(
            CdsLegacyProjectionService projections,
            CaseManagementManager caseManagementManager,
            PreventionManager preventionManager,
            @org.springframework.beans.factory.annotation.Qualifier("allergyDao") AllergyDao allergyDao,
            SecurityInfoManager securityInfoManager,
            ProviderDao providerDao,
            Hl7TextMessageDao hl7TextMessageDao,
            java.util.Optional<Map<String, ExtPrint>> printExtensions,
            ObjectProvider<PreventionDateService> preventionDates,
            ObjectProvider<CdsTemporalReadService> cdsTemporalReads,
            ObjectProvider<ProgramManager2> programManager2) {
        CaseManagementPrint.Collaborators collaborators = new CaseManagementPrint.Collaborators(
                caseManagementManager, preventionManager, allergyDao, securityInfoManager,
                providerDao, hl7TextMessageDao, printExtensions.orElse(Map.of()),
                preventionDates::getObject, cdsTemporalReads::getObject, programManager2::getObject);
        return (req, login, demo, maxBytes) ->
                MsgEncounterPdfComposer.composeWithChartServices(projections, collaborators, req, login, demo, maxBytes);
    }

    @Bean
    ChartNotesAudit messageChartNotesAudit() {
        return MsgEncounterPdfComposer::recordDisclosed;
    }

    /** Renders an application route inside the current request and returns its HTML. */
    @FunctionalInterface
    interface RouteRenderer {
        String render(HttpServletRequest request, HttpServletResponse response, String route)
                throws ServletException, IOException;
    }

    /** HTML-to-PDF conversion, separated so the controller can be unit tested without a renderer. */
    interface PdfConverter {
        void streamPdf(HttpServletRequest request, HttpServletResponse response, String html);

        String toBase64Pdf(HttpServletRequest request, HttpServletResponse response, String html);

        /** Streams a PDF an item printed itself, as a preview. */
        default void streamPdfBytes(HttpServletResponse response, byte[] pdf) {
            Doc2PDF.PrintPDFFromBytes(response, pdf);
        }
    }

    /**
     * Prints the chart notes as a PDF of at most {@code maxBytes} bytes
     * ({@link MsgEncounterPdfComposer#compose(HttpServletRequest, LoggedInInfo, int, long)}); a longer
     * finished print is refused with {@link MsgEncounterPdfComposer.PrintTooLargeException} before any of
     * it is copied into memory.
     */
    @FunctionalInterface
    interface EncounterPrinter {
        byte[] print(HttpServletRequest request, LoggedInInfo loggedInInfo, int demographicNo, long maxBytes)
                throws IOException, DocumentException;
    }

    /**
     * Audits chart notes leaving the chart through Messenger, attached or previewed
     * ({@link MsgEncounterPdfComposer#recordDisclosed}); strict.
     */
    @FunctionalInterface
    interface ChartNotesAudit {
        void record(LoggedInInfo loggedInInfo, int demographicNo, boolean preview);
    }

    /**
     * Presents the include to the item's route as a plain GET of that route: the method reads
     * {@code GET} and the only parameters visible are the route's own query parameters. The
     * item pages are read-only views behind GET-only gates (the encounter print's
     * {@code EncounterWindowController} refuses anything else, because some gated JSPs act on a
     * self-POST); without this the outer POST would be refused with 405, and its own
     * parameters would leak into the included page.
     *
     * <p>The parameters are parsed from the route here rather than left to the container's
     * include merge: Tomcat inserts its include wrapper beneath application wrappers, so this
     * wrapper is what the included page actually reads.</p>
     */
    static final class IncludedViewRequest extends HttpServletRequestWrapper {
        private final Map<String, String[]> parameters;

        IncludedViewRequest(HttpServletRequest request, String route) {
            super(request);
            this.parameters = Collections.unmodifiableMap(queryParameters(route));
        }

        private static Map<String, String[]> queryParameters(String route) {
            Map<String, java.util.List<String>> collected = new java.util.LinkedHashMap<>();
            int query = route == null ? -1 : route.indexOf('?');
            if (query >= 0) {
                for (String pair : route.substring(query + 1).split("&")) {
                    if (pair.isEmpty()) {
                        continue;
                    }
                    int eq = pair.indexOf('=');
                    String name = URLDecoder.decode(eq < 0 ? pair : pair.substring(0, eq), StandardCharsets.UTF_8);
                    String value = eq < 0 ? "" : URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
                    collected.computeIfAbsent(name, key -> new java.util.ArrayList<>()).add(value);
                }
            }
            Map<String, String[]> result = new java.util.LinkedHashMap<>();
            collected.forEach((name, values) -> result.put(name, values.toArray(new String[0])));
            return result;
        }

        @Override
        public String getMethod() {
            return "GET";
        }

        @Override
        public String getParameter(String name) {
            String[] values = parameters.get(name);
            return values == null || values.length == 0 ? null : values[0];
        }

        @Override
        public Map<String, String[]> getParameterMap() {
            return parameters;
        }

        @Override
        public Enumeration<String> getParameterNames() {
            return Collections.enumeration(parameters.keySet());
        }

        @Override
        public String[] getParameterValues(String name) {
            String[] values = parameters.get(name);
            return values == null ? null : values.clone();
        }
    }
}
