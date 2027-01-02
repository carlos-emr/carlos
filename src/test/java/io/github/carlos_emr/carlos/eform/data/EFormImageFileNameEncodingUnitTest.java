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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

package io.github.carlos_emr.carlos.eform.data;

import java.util.ArrayList;
import java.util.List;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Entities;
import org.jsoup.parser.Parser;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins percent-encoding of image filenames at {@code ${oscar_image_path}} substitution.
 *
 * <p>Real OSCAR Galaxy packages ship images whose names contain characters that are legal on disk
 * but illegal unencoded in a request target — {@code fe00622c-1[1].png}, a Windows duplicate-download
 * artifact. The ZIP importer stores the name verbatim, so the form emits
 * {@code …/displayImage?imagefile=fe00622c-1[1].png} and Tomcat rejects the whole request at the
 * HTTP parser ({@code Invalid character found in the request target}, HTTP 400) before any CARLOS
 * code runs. Two of five packages in one corpus batch failed this way, on both the viewer and the
 * render paths.</p>
 *
 * <p>Encoding at substitution time is preferred over renaming on disk because it also repairs forms
 * that are already imported.</p>
 */
@DisplayName("EForm image filename URL encoding")
@Tag("unit")
@Tag("fast")
@Tag("eform")
class EFormImageFileNameEncodingUnitTest {

    private static String substituted(String bodyHtml) {
        EForm eform = new EForm();
        eform.setFormHtml("<html><body>" + bodyHtml + "</body></html>");
        eform.setImagePath("/carlos");
        return eform.getFormHtml();
    }

    @Test
    @DisplayName("should run only the first routed script when reopening a saved instance")
    void shouldKeepFirstRoutedScript_whenReopeningSavedInstance() {
        String first = "<script id='first' src='/carlos/eform/displayImage?imagefile=datecalculator.js'></script>";
        String second = "<SCRIPT type='text/javascript' src='/carlos/eform/displayImage?imagefile=%64atecalculator.js#v2'></SCRIPT>";
        String between = "<textarea name='notes'>" + second + "</textarea>\n<script>init()</script>";
        String stored = first + between + second + "<p>after</p>";
        EForm reopened = new EForm();
        reopened.fdid = "42";
        reopened.setFormHtml(stored);
        reopened.setImagePath("/carlos");

        assertThat(reopened.getFormHtml()).isEqualTo(first + between + "<p>after</p>");
        // Saves expand the template without loading a saved instance.
        assertThat(substituted(stored)).isEqualTo("<html><body>" + stored + "</body></html>");
    }

    @Test
    @DisplayName("should ignore inert scripts and unrelated routes when finding saved twins")
    void shouldPreserveScripts_whenNoEarlierClassicScriptLoadsTheAsset() {
        String script = "<script src='/eform/displayImage?imagefile=a+b.js'></script>";
        String stored = "<template>" + script + "</template>"
                + script.replace("<script", "<script type='text/template'")
                + script.replace("<script", "<script type='module'")
                + script.replace("<script", "<script nomodule")
                + script.replace("/eform", "https://example.org/eform")
                + script.replace("/eform", "/other/eform")
                + script.replace("+", "%2B") + script;
        EForm reopened = new EForm();
        reopened.fdid = "42";
        reopened.setFormHtml(stored);
        reopened.setImagePath("");

        assertThat(reopened.getFormHtml()).isEqualTo(stored);
    }

    @Test
    @DisplayName("should compare saved imagefile query values as the servlet receives them")
    void shouldKeepLiteralPlus_whenSpaceHasTwoSpellings() {
        String first = "<script src='/eform/displayImage?imagefile=a+b.js'></script>";
        String literalPlus = first.replace("+", "%2B");
        EForm reopened = new EForm();
        reopened.fdid = "42";
        reopened.setFormHtml(first + literalPlus + first.replace("+", "%20"));
        reopened.setImagePath("");

        assertThat(reopened.getFormHtml()).isEqualTo(first + literalPlus);
    }

    @Test
    @DisplayName("should percent-encode square brackets so Tomcat accepts the request target")
    void shouldPercentEncodeSquareBrackets_inImageFileName() {
        String html = substituted("<img src=\"${oscar_image_path}fe00622c-1[1].png\">");

        assertThat(html).contains("/carlos/eform/displayImage?imagefile=fe00622c-1%5B1%5D.png");
        assertThat(html).doesNotContain("[1].png");
    }

    @Test
    @DisplayName("should encode a space inside a quoted filename rather than stopping at it")
    void shouldEncodeSpace_insideQuotedFileName() {
        // Inside a quoted attribute the space belongs to the filename; only the closing quote ends
        // the value.
        String html = substituted("<img src=\"${oscar_image_path}my scan.png\">");

        assertThat(html).contains("imagefile=my%20scan.png");
    }

    @Test
    @DisplayName("should fold the OSCAR 19 slash after the marker so the asset route gets a base name")
    void shouldFoldLeadingSlash_afterImagePathMarker() {
        // NDDS follow-up forms write ${oscar_image_path}/NDDS_6month.png; "imagefile=/NDDS..." is
        // refused with 403 by DisplayImageController's base-name check (#7050).
        String html = substituted("<img src=\"${oscar_image_path}/NDDS_6month.png\">");

        assertThat(html).contains("/carlos/eform/displayImage?imagefile=NDDS_6month.png")
                .doesNotContain("imagefile=/");
    }

    @Test
    @DisplayName("should leave URL-structural characters untouched")
    void shouldLeaveUrlStructuralCharacters_untouched() {
        // Encoding '/', '?', '&' or '=' would break references that work today, so the encoded set
        // is deliberately narrow rather than a general URL encode.
        String html = substituted("<img src=\"${oscar_image_path}sub/dir/bg.png?v=2&amp;x=1\">");

        assertThat(html).contains("imagefile=sub/dir/bg.png?v=2");
        assertThat(html).doesNotContain("%2F");
        assertThat(html).doesNotContain("%3F");
    }

    @Test
    @DisplayName("should stop at the closing paren of a CSS url() rather than encoding it")
    void shouldStopAtClosingParen_ofCssUrl() {
        String html = substituted(
                "<div style=\"background-image:url(${oscar_image_path}bg[1].png)\"></div>");

        assertThat(html).contains("bg%5B1%5D.png)");
        // The CSS must still terminate; encoding the paren would corrupt the declaration.
        assertThat(html).doesNotContain("%29");
    }

    @Test
    @DisplayName("should leave a JavaScript concatenation of the marker alone")
    void shouldLeaveJavaScriptConcatenation_alone() {
        // Forms using the off-line authoring idiom build the URL at runtime:
        //   var prefix = (…) ? '${oscar_image_path}' : '';
        // The closing quote immediately follows the prefix, so there is no filename to encode and
        // the pass must not run on into the surrounding script.
        String html = substituted("<script>var p = '${oscar_image_path}' + name;</script>");

        assertThat(html).contains("'/carlos/eform/displayImage?imagefile=' + name");
    }

    @Test
    @DisplayName("should encode every occurrence, not only the first")
    void shouldEncodeEveryOccurrence_notOnlyTheFirst() {
        String html = substituted(
                "<img src=\"${oscar_image_path}a[1].png\"><img src=\"${oscar_image_path}b[2].png\">");

        assertThat(html).contains("imagefile=a%5B1%5D.png");
        assertThat(html).contains("imagefile=b%5B2%5D.png");
    }

    @Test
    @DisplayName("should encode parentheses in a quoted filename so the render grant can match it")
    void shouldEncodeParentheses_inQuotedFileName() {
        // The render grant's asset-URL pattern excludes ')' so it cannot swallow a CSS url(...)
        // terminator. A raw paren in the filename was therefore captured truncated, the grant held
        // a name that did not exist, and the real request was refused 403 - the background could
        // never render. Observed on a real clinic form shipping
        // "Diagnostic-Breast-Imaging-Requisition-(2021).png".
        String html = substituted("<img src=\"${oscar_image_path}Requisition-(2021).png\">");

        assertThat(html).contains("imagefile=Requisition-%282021%29.png");
    }

    @Test
    @DisplayName("should still let the closing paren terminate an unquoted CSS url()")
    void shouldKeepClosingParen_forUnquotedCssUrl() {
        // Where the reference is embedded rather than the whole value, ')' is structural and must
        // survive, or the CSS declaration is corrupted.
        String html = substituted(
                "<div style=\"background-image:url(${oscar_image_path}bg.png)\"></div>");

        assertThat(html).contains("imagefile=bg.png)");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', quoteCharacter = '~', value = {
            "double quotes | document.write(\"<img src=\\\"${oscar_image_path}bg.png\\\" alt=\\\"\\\">\");"
                    + "| <img src=\\\"/carlos/eform/displayImage?imagefile=bg.png\\\" alt=\\\"\\\">",
            "single quotes | document.write('<img src=\\'${oscar_image_path}my scan[1].png\\' alt=\\'\\'>');"
                    + "| <img src=\\'/carlos/eform/displayImage?imagefile=my%20scan%5B1%5D.png\\' alt=\\'\\'>",
            "quotes escaped twice | s = \"<a onclick=\\\"show('<img src=\\\\\\\"${oscar_image_path}bg.png\\\\\\\">')\\\">\";"
                    + "| <img src=\\\\\\\"/carlos/eform/displayImage?imagefile=bg.png\\\\\\\">')\\\">\";",
            "another escape | var u = \"${oscar_image_path}FAKE\\x2Dbg.png\";"
                    + "| imagefile=FAKE\\x2Dbg.png\";"})
    @DisplayName("should leave a script's backslashes alone where they end the file name")
    void shouldKeepBackslash_whenScriptEscapesCharacter(String name, String script, String expected) {
        // Encoded as part of the name, the backslash no longer escapes what follows it. Before a quote this
        // ends the string literal early and the browser drops the whole script.
        assertThat(substituted("<script>" + script + "</script>")).contains(expected).doesNotContain("%5C");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', quoteCharacter = '~', value = {
            "markup in single quotes | s = \"<img src='${oscar_image_path}\" + names[i] + \"' alt='a (b)'>\";"
                    + "| imagefile=\" + names[i] + \"' alt='a (b)'>\";",
            "markup in double quotes | s = '<img src=\"${oscar_image_path}' + names[i] + '\" alt=\"a (b)\">';"
                    + "| imagefile=' + names[i] + '\" alt=\"a (b)\">';",
            "escaped quotes | s = \"<img src=\\\"${oscar_image_path}\" + names[i] + \"\\\">\";"
                    + "| imagefile=\" + names[i] + \"\\\">\";",
            "template text | s = `<img src=\"${oscar_image_path}${names[i]}\" alt=\"a (b)\">`;"
                    + "| imagefile=${names[i]}\" alt=\"a (b)\">`;",
            "whole template text | s = `${oscar_image_path}`+names[i]+\"\";"
                    + "| imagefile=`+names[i]+\"\";"})
    @DisplayName("should leave the program text after the marker alone when a script adds the file name")
    void shouldLeaveProgramText_whenScriptAddsFileName(String name, String script, String expected) {
        assertThat(substituted("<script type=\"text/javascript\">" + script + "</script>"))
                .contains(expected).doesNotContain("%");
    }

    @Test
    @DisplayName("should still encode a file name a script spells out in full")
    void shouldEncodeFileName_whenScriptSpellsItOut() {
        String html = substituted("<script>var u = \"${oscar_image_path}my scan[1].png\"; "
                + "document.write(\"<img src='${oscar_image_path}Requisition-(2021).png'>\");</script>");

        assertThat(html).contains("var u = \"/carlos/eform/displayImage?imagefile=my%20scan%5B1%5D.png\";")
                .contains("<img src='/carlos/eform/displayImage?imagefile=Requisition-%282021%29.png'>");
    }

    @Test
    @DisplayName("should treat an apostrophe as part of the name in attributes, before, on and after a script")
    void shouldKeepApostropheInFileName_whenMarkerIsInAttribute() {
        // Only the matching quote closes an attribute. A script's own src is an attribute too, and markup a
        // script writes does not open a second script.
        String image = "<img src=\"${oscar_image_path}Dr O'Fake [1].png\">";
        String html = substituted(image
                + "<script data-note='a > b' src=\"${oscar_image_path}O'Fake (1).js\"></script>"
                + "<SCRIPT>document.write(\"<script>var a = 1;<\\/script>\");</SCRIPT >" + image);

        assertThat(html.split(java.util.regex.Pattern.quote("imagefile=Dr%20O'Fake%20%5B1%5D.png\""), -1)).hasSize(3);
        assertThat(html).contains("imagefile=O'Fake%20%281%29.js\"></script>");
    }

    @Test
    @DisplayName("should keep the words beside a picture when a saved letter is opened again")
    void shouldKeepWordsBesidePicture_whenSavedLetterIsOpenedAgain() {
        // A letter is markup kept in a text box: the editor escapes it, and the saved form escapes it again.
        String letter = "<img alt=\"\" src=\"${oscar_image_path}logo[1].png\"><br>(416) 555-0100 [FAKE]<p>FAKE {letter}</p>";
        EForm saved = new EForm();
        saved.setFormHtml("<html><body><form><textarea name=\"Letter\"></textarea></form></body></html>");
        saved.setValues(new ArrayList<>(List.of("Letter")), new ArrayList<>(List.of(Entities.escape(letter))));

        EForm reopened = new EForm();
        reopened.setFormHtml(saved.getFormHtml());
        reopened.setImagePath("/carlos");

        String shown = Jsoup.parse(reopened.getFormHtml()).selectFirst("textarea").wholeText();
        assertThat(Parser.unescapeEntities(shown, false)).isEqualTo(letter
                .replace("${oscar_image_path}logo[1].png", "/carlos/eform/displayImage?imagefile=logo%5B1%5D.png"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"&quot;", "&amp;quot;", "&amp;amp;quot;", "&#34;", "&#x22;", "&#39;", "&#039;", "&apos;"})
    @DisplayName("should end the file name at an escaped quote")
    void shouldEndFileName_atEscapedQuote(String quote) {
        String after = quote + "&gt;(416)&nbsp;555-0100[FAKE]";

        assertThat(substituted("<input value=\"" + quote + "${oscar_image_path}logo[1].png" + after + "\">"))
                .contains("imagefile=logo%5B1%5D.png" + after + "\">");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "<a onclick=\"show(&quot;${oscar_image_path}&quot;+names[i])\">FAKE</a>",
            "<a onclick=\"show(&quot;&lt;img src=&#39;${oscar_image_path}&quot;+names[i]+&quot;&#39;&gt;&quot;)\">FAKE</a>",
            "<textarea>&lt;img src=${oscar_image_path}logo.png&gt;(416)&nbsp;555-0100</textarea>"})
    @DisplayName("should leave what follows an escaped quote or bracket alone")
    void shouldLeaveFollowingText_afterEscapedDelimiter(String markup) {
        assertThat(substituted(markup))
                .contains(markup.replace("${oscar_image_path}", "/carlos/eform/displayImage?imagefile="));
    }
}
