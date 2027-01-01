/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Source checks for the inbox result list ({@code oscarMDS/Page.jsp}).
 *
 * <p>Each row writes the lab's patient name, sex and date, and links that carry the provider numbers
 * and status of the request. Those values must reach the page encoded for where they land: HTML text,
 * an HTML attribute, or a URL. The links open their report from a real URL with {@code this.href}:
 * a {@code javascript:} link is percent-decoded before it runs, so URL encoding inside it does not hold.
 *
 * @since 2026-10-14
 */
@DisplayName("Inbox result list values")
@Tag("unit")
@Tag("lab")
class InboxPageValuesRegressionTest {

    private static final Path JSP = Path.of("src", "main", "webapp", "WEB-INF", "jsp", "oscarMDS", "Page.jsp");
    private static final Path PAGE_JS = Path.of("src", "main", "webapp", "js", "mds", "inboxPage.js");
    private static final Path INDEX_JS = Path.of("src", "main", "webapp", "share", "javascript", "oscarMDSIndex.js");
    private static final Path QUEUES_JS = Path.of("src", "main", "webapp", "js", "mds", "documentsInQueues.js");

    private static List<String> reportLinks(String jsp) {
        var matcher = java.util.regex.Pattern.compile("<a\\s+href=\"[^\"]+\"[\\s\\S]*?</a>").matcher(jsp);
        List<String> links = new java.util.ArrayList<>();
        while (matcher.find()) {
            String link = matcher.group();
            if (link.contains("mds.page.openReport") || link.contains("reportWindow(") || link.contains("popupConsultation(")) {
                links.add(link);
            }
        }
        return links;
    }

    @Test
    @DisplayName("should open each report from a real URL that carries every request value intact")
    void shouldOpenReports_fromRealUrls() throws IOException {
        String jsp = Files.readString(JSP, StandardCharsets.UTF_8);
        String pageJs = Files.readString(PAGE_JS, StandardCharsets.UTF_8);
        List<String> links = reportLinks(jsp);

        assertThat(links).isNotEmpty();
        assertThat(jsp).contains("<c:url var=\"rowUrl\" value=\"/lab/CA/ALL/ViewLabDisplay\">");
        assertThat(pageJs).contains("window.reportWindow(link.href)");
        for (String link : links) {
            assertThat(link).as(link.strip())
                    .doesNotContain("href=\"javascript:")
                    .contains("data-on-click=\"mds.page.openReport\"")
                    .doesNotContainPattern("(providerNo|searchProviderNo|status|segmentID|segmentId|id)=<%= ?(providerNo|searchProviderNo|status|segmentID) ?%>");
        }
    }

    @Test
    @DisplayName("should write the patient name into each link as HTML text")
    void shouldWritePatientName_asHtmlText() throws IOException {
        String jsp = Files.readString(JSP, StandardCharsets.UTF_8);

        assertThat(jsp).doesNotContain("<%=result.getPatientName()");
        for (String link : reportLinks(jsp)) {
            assertThat(link).as(link.strip())
                    .contains("<carlos:encode value=\"${row.patientName()}\"/>");
        }
    }

    @Test
    @DisplayName("should show the hidden name field, sex and date as stored with OWASP encoding")
    void shouldShowRowValues_asStored() throws IOException {
        String jsp = Files.readString(JSP, StandardCharsets.UTF_8);

        assertThat(jsp)
                .contains("value=\"${carlos:forHtmlAttribute(row.patientName())}\"")
                .contains("${carlos:forHtml(row.sex())}")
                .doesNotContain("<%=result.getSex() %>")
                .doesNotContain("<%=result.getDateTime() + ");
    }

    @Test
    @DisplayName("should hand the included pages the plain patient name, which they show as stored")
    void shouldPassPlainPatientName_toIncludedPages() throws IOException {
        String jsp = Files.readString(JSP, StandardCharsets.UTF_8);

        // A JavaScript-escaped name showed its escapes (\x27) on an unlinked document.
        assertThat(jsp)
                .doesNotContain("SafeEncode.forJavaScript(result.getPatientName())")
                .doesNotContain("<jsp:param name=\"demoName\" value=\"<%=demoName%>\"/>");
    }

    @Test
    @DisplayName("should open a report URL without encoding its escapes a second time")
    void shouldOpenReportUrl_withoutReEncoding() throws IOException {
        String js = Files.readString(INDEX_JS, StandardCharsets.UTF_8);

        // this.href already holds %27 and %25; encodeURI turned them into %2527 and %2525.
        assertThat(js)
                .doesNotContain("window.open(encodeURI(page)")
                .contains("window.open(normalizeReportUrl(page), \"labreport\", windowprops)")
                .contains("new URL(page, document.baseURI).href");
    }

    @Test
    @DisplayName("should open the consultation popup with a defined window name")
    void shouldOpenConsultationPopup_withDefinedWindowName() throws IOException {
        // The consult link now has a real href: if popupConsultation throws, the browser follows the link
        // in place. msgConsReq was never defined, so it always threw.
        for (Path file : new Path[] {INDEX_JS, QUEUES_JS}) {
            assertThat(Files.readString(file, StandardCharsets.UTF_8)).as(file.toString())
                    .doesNotContain("window.open(page, msgConsReq")
                    .contains("window.open(page, 'consultationRequest', windowprops)");
        }
    }
}
