/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.documentManager;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.catalina.Context;
import org.apache.catalina.startup.Tomcat;
import org.apache.jasper.servlet.JasperInitializer;
import org.apache.jasper.servlet.JspServlet;
import org.apache.tomcat.util.scan.StandardJarScanner;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Renders the real {@code aiDocumentSummary.jsp} in an embedded Tomcat (Jasper, no browser) and reads which
 * summary points show their quote open.
 *
 * <p>A point holding a number opens its quote, so the clinician checks the number against the document's own
 * words without a click. The gateway keeps a point only when each of its numbers is in its own quote, so an
 * open quote always shows the number. The points loop is shared by the plain summary route and the review
 * route; this renders the plain route, which needs no CSRFGuard runtime.
 *
 * @since 2026-12-04
 */
@DisplayName("aiDocumentSummary.jsp rendered: which quotes open")
@Tag("integration")
@Tag("documentManager")
class AiDocumentSummaryJspRenderIntegrationTest {

    private static final Pattern POINT = Pattern.compile(
            "<p class=\"card-text document-summary-text\">(.*?)</p>\\s*<details( open)?>",
            Pattern.DOTALL);

    @TempDir
    Path directory;

    @Test
    @DisplayName("should open the quote of a point holding a digit and keep a plain point's quote closed")
    void shouldOpenQuote_onlyForPointsHoldingADigit() throws Exception {
        Map<String, Boolean> opened = render(List.of(
                point("Take 2 tablets twice a day."),
                point("Rest and drink plenty of fluids."),
                point("Follow up with the clinic\nin 3 weeks."),
                point("Blood pressure ١٢٠ over ٨٠."),
                point("No numbers: two, three, four.")));

        assertThat(opened).containsExactly(
                Map.entry("Take 2 tablets twice a day.", true),
                Map.entry("Rest and drink plenty of fluids.", false),
                // A digit after a line break still counts: the pattern matches across lines.
                Map.entry("Follow up with the clinic\nin 3 weeks.", true),
                // Python's \d (the gateway's numbers) counts any decimal digit, Arabic-Indic ones included.
                Map.entry("Blood pressure ١٢٠ over ٨٠.", true),
                // Numbers written as words are not digits; the gateway's check does not count them either.
                Map.entry("No numbers: two, three, four.", false));
    }

    private static Map<String, Object> point(String text) {
        Map<String, Object> point = new LinkedHashMap<>();
        point.put("text", text);
        point.put("evidence", List.of("FAKE quote from the document"));
        point.put("repaired", false);
        return point;
    }

    /** The page's points in order: each point's text and whether its quote is open. */
    private Map<String, Boolean> render(List<Map<String, Object>> points) throws Exception {
        Path web = Files.createDirectories(directory.resolve("web"));
        copy(Path.of("src/main/webapp/WEB-INF/jsp/documentManager/aiDocumentSummary.jsp"),
                web.resolve("WEB-INF/jsp/documentManager/aiDocumentSummary.jsp"));
        copy(Path.of("src/main/webapp/WEB-INF/jspf/bootstrap-css.jspf"), web.resolve("WEB-INF/jspf/bootstrap-css.jspf"));
        copy(Path.of("src/main/webapp/WEB-INF/jspf/chart-update-error-dialog.jspf"),
                web.resolve("WEB-INF/jspf/chart-update-error-dialog.jspf"));
        copy(Path.of("src/main/webapp/WEB-INF/carlos-tag.tld"), web.resolve("WEB-INF/carlos-tag.tld"));
        Path libs = Files.createDirectories(web.resolve("WEB-INF/lib"));
        // JSTL and the CSRFGuard tags resolve their TLDs from jars under WEB-INF/lib, as in the WAR.
        for (Class<?> type : List.of(jakarta.servlet.jsp.jstl.core.Config.class,
                org.apache.taglibs.standard.tag.rt.fmt.SetBundleTag.class,
                org.owasp.csrfguard.tag.TokenNameTag.class)) {
            Path jar = Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI());
            copy(jar, libs.resolve(jar.getFileName()));
        }

        Tomcat tomcat = new Tomcat();
        try {
            tomcat.setBaseDir(directory.resolve("tomcat").toString());
            tomcat.setPort(0);
            tomcat.getConnector();
            tomcat.getHost().setAutoDeploy(false);
            Context context = tomcat.addContext("/fixture", web.toString());
            context.setParentClassLoader(getClass().getClassLoader());
            StandardJarScanner scanner = new StandardJarScanner();
            scanner.setScanClassPath(false);
            context.setJarScanner(scanner);
            context.addServletContainerInitializer(new JasperInitializer(), null);
            Tomcat.addServlet(context, "jsp", new JspServlet());
            context.addServletMappingDecoded("*.jsp", "jsp");
            Tomcat.addServlet(context, "summary", new HttpServlet() {
                @Override
                protected void doGet(HttpServletRequest request, HttpServletResponse response)
                        throws java.io.IOException, jakarta.servlet.ServletException {
                    request.setAttribute("documentSummaryLocale", "en");
                    request.setAttribute("documentSummaryLanguageTag", "en");
                    request.setAttribute("documentSummaryTitle", "FAKE letter");
                    request.setAttribute("documentSummaryExtraction", "FAKE extraction note");
                    request.setAttribute("documentSummaryReviewWorkflow", false);
                    request.setAttribute("documentSummaryReviewAvailable", false);
                    request.setAttribute("documentSummaryGenerated", true);
                    request.setAttribute("documentSummaryOverview", "FAKE overview");
                    request.setAttribute("documentSummaryLeftOut", 0);
                    request.setAttribute("documentSummaryPoints", points);
                    request.setAttribute("chartUpdatesEnabled", false);
                    request.getRequestDispatcher("/WEB-INF/jsp/documentManager/aiDocumentSummary.jsp")
                            .forward(request, response);
                }
            });
            context.addServletMappingDecoded("/summary", "summary");
            tomcat.start();

            HttpResponse<String> response = HttpClient.newHttpClient().send(
                    HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + tomcat.getConnector().getLocalPort()
                            + "/fixture/summary")).build(),
                    HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).as(response.body()).isEqualTo(200);

            Map<String, Boolean> opened = new LinkedHashMap<>();
            List<String> texts = new ArrayList<>();
            Matcher matcher = POINT.matcher(response.body());
            while (matcher.find()) {
                String text = unescape(matcher.group(1));
                texts.add(text);
                opened.put(text, matcher.group(2) != null);
            }
            assertThat(texts).as(response.body()).hasSize(points.size());
            return opened;
        } finally {
            tomcat.stop();
            tomcat.destroy();
        }
    }

    /** The page encodes point text with OWASP's HTML content encoder; the fixture texts use only these. */
    private static String unescape(String html) {
        return html.replace("&#10;", "\n").replace("&amp;", "&");
    }

    private static void copy(Path from, Path to) throws Exception {
        Files.createDirectories(to.getParent());
        Files.copy(from, to, StandardCopyOption.REPLACE_EXISTING);
    }
}
