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
package io.github.carlos_emr.carlos.chartspace;

import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

/** Compile and render both paths with the container's EL and tag libraries. */
@Tag("integration")
@Tag("chartspace")
class ChartSpaceJspIntegrationTest {

    private static final String JSP = "/WEB-INF/jsp/chartspace/chartSpace.jsp";

    @Test
    void shouldKeepChartAndSampleSeparate_whenRenderingTypedPageModel(@TempDir Path directory) throws Exception {
        var layout = new ChartSpaceViewModel.Layout("{\"version\":2}", "{}", "chartspace.layout.eyeCare",
                "eyeCare", "PROVIDER", true, true, false, false, true, "FAKE-version", "FAKE-clinic-version");
        var ocean = new ChartSpaceViewModel.Ocean(false, false, false, "");
        var live = new ChartSpaceViewModel.Chart(2, "FAKE-context", "/carlos/legacy?demographicNo=2",
                "/carlos/notes?demographicNo=2&chartContext=FAKE-context", "{}", "{}", true);
        var chart = new ChartSpaceViewModel("FAKE <Family>", "44", "{}", "abc", layout, ocean, live, null);
        var sample = new ChartSpaceViewModel("FAKE Sample", "", "{}", "abc", layout, ocean,
                null, new ChartSpaceViewModel.Sample("lots", "preferences"));

        try (var server = JspRenderServer.builder(directory).jsp(JSP).start()) {
            var rendered = server.render(JSP, request -> request.setAttribute(ChartSpaceViewModel.ATTRIBUTE, chart))
                    .assertOk();
            var html = rendered.document();
            assertThat(html.title()).contains("FAKE <Family>", "44");
            assertThat(html.select("h1.cs-title").text()).isEqualTo("FAKE <Family>");
            assertThat(html.select("iframe#cs-notes-frame").attr("src")).isEqualTo(live.notesUrl());
            assertThat(html.select("#cs-layout-unavailable[hidden]")).isEmpty();
            assertThat(html.select("#cs-layout-unavailable").text()).isNotBlank();
            assertThat(html.select("#cs-edit-bar")).isEmpty();
            assertThat(html.select("#cs-config").attr("data-can-write")).isEqualTo("true");
            assertThat(html.select("script:not([src]), script:not([integrity^=sha384-])")).isEmpty();
            var script = html.expectFirst("script[src*=chartspace-preventions.js]");
            byte[] source = Files.readAllBytes(Path.of(System.getProperty("basedir", "."),
                    "src/main/webapp/js/chartspace/chartspace-preventions.js"));
            byte[] digest = MessageDigest.getInstance("SHA-384").digest(source);
            assertThat(script.attr("integrity")).isEqualTo("sha384-" + Base64.getEncoder().encodeToString(digest));
            assertThat(html.select("#cs-config [data-label=oceanUnavailable]").text()).startsWith("The Ocean toolbar");
            assertThat(html.select("#cs-config [data-label=oceanAddressRefused]").text()).contains("ocean_host");
            assertThat(rendered.body()).contains("chartspace-widgets.js?v=abc", "chartspace-init.js?v=abc");

            var editor = server.render(JSP, request -> request.setAttribute(ChartSpaceViewModel.ATTRIBUTE, sample))
                    .assertOk();
            assertThat(editor.document().select("iframe")).isEmpty();
            assertThat(editor.document().select("#cs-layout-preset option[selected]").val()).isEqualTo("eyeCare");
            assertThat(editor.document().select("#cs-template-sample option")).hasSize(3);
            assertThat(editor.document().body().attr("data-sample")).isEqualTo("lots");
            assertThat(editor.document().select("script#mainScript")).isEmpty();
            assertThat(editor.document().select("#cs-config").attr("data-can-write")).isEqualTo("false");
            assertThat(editor.document().select("#cs-config[data-legacy-boxes]").eachAttr("data-legacy-boxes"))
                    .containsExactly("");
            assertThat(editor.body())
                    .doesNotContain("FAKE-context", "FAKE &lt;Family", "/carlos/notes");
        }
    }
}
