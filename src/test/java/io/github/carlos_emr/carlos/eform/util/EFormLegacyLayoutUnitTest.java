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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("unit")
@Tag("eform")
class EFormLegacyLayoutUnitTest {

    @Test
    void shouldConvertOnlyLengthTokens() {
        String css = "td{ /* top:2 */ WIDTH:30!important; padding: 0 -1.5 3px 20%;"
                + "line-height:1.2;z-index:5;--width:6;color:000000;left:.5;top:-0.0}";
        assertThat(EFormLegacyLayout.addPixels(css)).isEqualTo(
                "td{ /* top:2 */ WIDTH:30px!important; padding: 0 -1.5px 3px 20%;"
                        + "line-height:1.2;z-index:5;--width:6;color:000000;left:.5px;top:-0.0}");
        String literals = "a{content:';left:3;';background:url(data:x;height:5;);width:calc(2 * 1px)}";
        assertThat(EFormLegacyLayout.addPixels(literals)).isEqualTo(literals);
    }

    @Test
    void shouldPrependLayer_withoutChangingScriptsTextOrUnrelatedSheets() {
        var doc = Jsoup.parse("<style>input{box-sizing:content-box}</style>"
                + "<script>const s = 'style=\"top:8\"';</script>"
                + "<link rel=stylesheet href='/css/toolbar.css'>"
                + "<link rel=stylesheet href='https://example.org/eform/displayImage?imagefile=other.css'>"
                + "<link rel=stylesheet href='/carlos/eform/displayImage?imagefile=clinic.css#part'>"
                + "<textarea>width:20</textarea>");
        EFormLegacyLayout.apply(doc);
        assertThat(doc.head().firstElementChild().data()).startsWith("@layer carlos-quirks");
        assertThat(doc.select("link").eachAttr("href")).containsExactly("/css/toolbar.css",
                "https://example.org/eform/displayImage?imagefile=other.css",
                "/carlos/eform/displayImage?imagefile=clinic.css&carlosQuirks=1#part");
        assertThat(doc.select("script").first().data()).contains("top:8\"");
        assertThat(doc.select("textarea").text()).isEqualTo("width:20");
    }

    @ParameterizedTest
    @ValueSource(strings = {"displayImage", "./displayImage.do", "../eform/displayImage",
            "/eform/displayImage", "/carlos/eform/displayImage.do", "/carlos/EFormImageViewForPdfGenerationServlet"})
    void shouldRewriteClinicStylesheets_forViewerAndPdfRoutes(String route) {
        String address = route + "?imagefile=clinic.css";
        var document = Jsoup.parse("<link rel='alternate stylesheet' href='" + address + "'>");
        EFormLegacyLayout.apply(document);
        assertThat(document.selectFirst("link").attr("href")).isEqualTo(address + "&carlosQuirks=1");
    }

    @Test
    void shouldRewriteOnlyOptedInCssAssets_andPreserveOriginalBytes() throws IOException {
        String css = "/* café */ .x{left:10}";
        assertThat(transfer(css, "text/css", "1")).isEqualTo("/* café */ .x{left:10px}");
        assertThat(transfer(css, "text/css", null)).isEqualTo(css);
        assertThat(transfer(css, "text/javascript", "1")).isEqualTo(css);
    }

    private static String transfer(String text, String type, String flag) throws IOException {
        var output = new ByteArrayOutputStream();
        EFormLegacyLayout.transferAsset(new ByteArrayInputStream(text.getBytes(StandardCharsets.ISO_8859_1)),
                output, type, flag);
        return output.toString(StandardCharsets.ISO_8859_1);
    }
}
