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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.eform;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the browser-side half of the Rich Text Letter print / PDF fix.
 *
 * <p>Two assets are involved. {@code printControl.js} injects the "PDF" / "Submit &amp; PDF" buttons and
 * posts {@code print=true}, which {@code AddEForm2Action} treats as the save-and-download workflow.
 * It used to guard its hidden inputs with {@code if (printHolder == null || !printHolder)} on a
 * jQuery object, which is never falsy, so the flag was never posted and the buttons were a plain
 * Save; it must also serialize the letter through {@code saveRTL()} so the stored value carries the
 * same escaping as a plain Save. {@code editControl2.js} must re-register its dirty-flag listener after every
 * template load, because the load navigates the editor iframe and drops listeners on the old
 * Window — without it, typing into a new letter never set {@code needToConfirm}, so the toolbar's
 * Print printed without saving. These are text assertions on the shipped assets; the behaviour
 * itself was verified in a browser against the assembled page.</p>
 *
 * @since 2026-09-02
 */
@DisplayName("Rich Text Letter print/PDF asset regressions")
@Tag("unit")
@Tag("eform")
class RichTextLetterPrintAssetRegressionTest {

    private static final Path PRINT_CONTROL_JS =
            Path.of("src", "main", "webapp", "library", "eforms", "printControl.js");
    private static final Path EDIT_CONTROL_2_JS =
            Path.of("src", "main", "webapp", "WEB-INF", "eform-assets", "editControl2.js");
    private static final Path RELEASE_EDIT_CONTROL_2_JS =
            Path.of("release", "editControl2.js");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /** The script with block and line comments removed, so assertions see only what executes. */
    private static String executableCode(String script) {
        return script.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)^\\s*//.*$", "");
    }

    /**
     * {@link #executableCode(String)} without whitespace and with every string in double quotes, so an
     * assertion holds however the script is reformatted or whichever quote style it is written in.
     */
    private static String compactCode(String script) {
        return executableCode(script).replaceAll("\\s+", "").replace('\'', '"');
    }

    @Test
    @DisplayName("should post the legacy print flag and serialize the letter through saveRTL when present")
    void shouldSerializeThroughSaveRtl_whenPostingPrintFlag() throws IOException {
        String code = compactCode(read(PRINT_CONTROL_JS));

        // The legacy flag is a hidden input named "print"; it is switched to "true" before the form
        // is submitted, whatever value it was created with.
        assertThat(code).containsPattern("\\{[^{}]*id:\"printHolder\"[^{}]*name:\"print\"[^{}]*\\}");
        String flagSet = "jQuery(\"#printHolder\").val(\"true\")";
        assertThat(code).contains(flagSet);
        assertThat(code.indexOf(flagSet))
                .as("the print flag is set before the form is submitted")
                .isLessThan(code.indexOf(".submit()"));
        // The hidden inputs must be created on an emptiness test, not on a jQuery object's truthiness.
        assertThat(code).contains("jQuery(\"#printHolder\").length===0");
        // Comment-blind: the old guard must not survive as executable code, however the file is
        // reformatted or the fix is described in a comment.
        assertThat(code).doesNotContain("if(printHolder==null||!printHolder)");
        assertThat(code).contains("if(typeofsaveRTL===\"function\"){saveRTL();}");
        // Raw fallback stays for non-letter forms that declare #Letter without the RTL serializer.
        assertThat(code).contains("varletterField=jQuery(\"#Letter\")");
        assertThat(code).contains("letterField.val(editControlContents(\"edit\"))");
    }

    @Test
    @DisplayName("should not rely on string-form timers under the eForm CSP")
    void shouldAvoidStringTimers_underEformCsp() throws IOException {
        String script = read(PRINT_CONTROL_JS);

        assertThat(script).doesNotContain("setTimeout(\"");
        assertThat(script).doesNotContain("setTimeout('");
    }

    @Test
    @DisplayName("should exempt the letter payload from WAF content scoring on the packaged save route")
    void shouldExemptLetterPayload_fromPackagedWafScoring() throws IOException {
        // Verified on a packaged Ubuntu 26.04 install: CRS 932100 scored ordinary letter prose in
        // ARGS:Letter (entity-decoded by the WAF first) and answered the save with a 403, so a typed
        // letter was lost while the application log stayed silent. A leading pasted IP URL also
        // triggers 931100: unlike formHtml, the first line can be plain text. Keep the exception
        // scoped to ARGS:Letter on POST /carlos/eform/addEForm.
        String exclusions = read(Path.of("debian", "assets", "modsecurity",
                "REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf"));
        int ruleStart = exclusions.indexOf("id:1045,");
        assertThat(ruleStart).as("exclusion 1045 for ARGS:Letter is present").isGreaterThanOrEqualTo(0);
        String rule = exclusions.substring(exclusions.lastIndexOf("SecRule REQUEST_URI", ruleStart),
                exclusions.indexOf("ARGS:Letter\"", ruleStart) + "ARGS:Letter\"".length());
        assertThat(rule).contains("^/carlos/eform/addEForm(?:[;?]|$)");
        assertThat(rule).contains("@streq POST");
        for (String tag : new String[] {"attack-sqli", "attack-xss", "attack-rce",
                "attack-injection-php", "attack-protocol", "attack-lfi", "attack-rfi"}) {
            assertThat(rule).contains("ctl:ruleRemoveTargetByTag=" + tag + ";ARGS:Letter");
        }
        // Per-argument only: nothing here may remove a rule request-wide.
        assertThat(rule).doesNotContain("ruleRemoveById");
    }

    @Test
    @DisplayName("should re-attach the dirty-flag listener after every editor template load")
    void shouldReattachDirtyFlagListener_afterTemplateLoad() throws IOException {
        String packaged = read(EDIT_CONTROL_2_JS);
        String release = read(RELEASE_EDIT_CONTROL_2_JS);

        assertThat(release).as("release copy must track the packaged asset").isEqualTo(packaged);

        assertThat(packaged).contains("function attachDirtyFlagListener()");
        // Start() registers once; loadDefaultTemplate (both branches) and loadTemplate re-register.
        assertThat(packaged.split("attachDirtyFlagListener\\(\\);", -1).length - 1)
                .as("one initial registration plus one per template-load path")
                .isGreaterThanOrEqualTo(4);
        // Loading-state bookkeeping may surround these calls; retain the ordering
        // which makes the newly navigated document editable before parsing/listening.
        assertThat(executableCode(packaged)).containsPattern(
                "obj\\.onload\\s*=\\s*function\\(\\)\\s*\\{[^}]*"
                        + "enableEditorDesignMode\\(\\);\\s*parseTemplate\\(\\);\\s*attachDirtyFlagListener\\(\\);");
        // The old single registration on the pre-template window must be gone: in Start() it was
        // the last statement of an if-block, so the listener call was followed directly by the
        // block's closing brace. The surviving registration inside attachDirtyFlagListener() is
        // followed by the 'input' registration instead. Comment-blind and whitespace-insensitive.
        assertThat(executableCode(packaged).replaceAll("\\s+", ""))
                .doesNotContain("addEventListener('keypress',setDirtyFlag,true);}");
    }
}
