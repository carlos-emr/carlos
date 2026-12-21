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
package io.github.carlos_emr.carlos.eform;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the packaged WAF's exemption for the HTML source editor's save (exclusion 1050 in the
 * BEFORE-CRS file), including its single REQUEST_BODY exception.
 *
 * <p>Verified on a packaged Ubuntu 26.04 install while making the Visual eForm Editor the library's
 * default (#3166): saving a visual-editor form from "Edit HTML source (Advanced)" was answered 403,
 * and the audit log showed CRS 921110 (request smuggling) alone on REQUEST_BODY. The editor's own
 * stylesheet, emitted into every form it saves, contains {@code .gen-widget input,} followed by a
 * line break, which that unanchored pattern reads as a request line ("get input"). This test pins
 * the shape of the rule so the exception cannot quietly widen to other rules, targets or routes;
 * {@code scripts/eform-visual-editor-default-edit-playwright-checks.js} drives the save through the
 * front door.</p>
 *
 * @since 2026-10-22
 */
@Tag("unit")
@Tag("security")
@Tag("eform")
@DisplayName("eForm HTML editor save WAF exclusion")
class EFormEditFormWafExclusionRegressionTest {

    private static final Path EXCLUSIONS = resolveProjectPath(
            Path.of("debian", "assets", "modsecurity", "REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf"));
    private static final Path VISUAL_EDITOR_JSP = resolveProjectPath(
            Path.of("src", "main", "webapp", "WEB-INF", "jsp", "eform", "visualEformEditor.jsp"));

    @Test
    @DisplayName("should exempt only formHtml from the eForm families and only 921110 from the raw body, on POST")
    void shouldExemptOnlyFormHtmlAndOneBodyRule_forEditFormRoute() throws IOException {
        List<RuleLink> links = readRuleLinks("1050");

        assertThat(links).hasSize(2);
        assertThat(links.get(0).variables()).isEqualTo("REQUEST_URI");
        assertThat(links.get(0).operator()).isEqualTo("@rx ^/carlos/eform/editForm(?:[;?]|$)");
        assertThat(links.get(0).actions()).containsExactlyInAnyOrder("id:1050", "phase:1", "pass", "nolog", "chain");
        assertThat(links.get(0).ctlActions()).isEmpty();

        assertThat(links.get(1).variables()).isEqualTo("REQUEST_METHOD");
        assertThat(links.get(1).operator()).isEqualTo("@streq POST");
        assertThat(links.get(1).ctlActions()).containsExactlyInAnyOrder(
                "ruleRemoveTargetByTag=attack-sqli;ARGS:formHtml",
                "ruleRemoveTargetByTag=attack-xss;ARGS:formHtml",
                "ruleRemoveTargetByTag=attack-rce;ARGS:formHtml",
                "ruleRemoveTargetByTag=attack-injection-php;ARGS:formHtml",
                "ruleRemoveTargetByTag=attack-protocol;ARGS:formHtml",
                "ruleRemoveTargetByTag=attack-lfi;ARGS:formHtml",
                "ruleRemoveTargetById=921110;REQUEST_BODY");
    }

    @Test
    @DisplayName("should still be needed: the visual editor's stylesheet carries the line 921110 matches")
    void shouldMatchVisualEditorStylesheet_forRequestBodyException() throws IOException {
        // If the editor's stylesheet stops emitting this selector at a line end, re-measure: the
        // REQUEST_BODY exception may then be removable.
        String jsp = Files.readString(VISUAL_EDITOR_JSP, StandardCharsets.UTF_8);
        assertThat(Pattern.compile("\\.gen-widget input,\\r?\\n").matcher(jsp).find()).isTrue();
    }

    @Test
    @DisplayName("should bind POST to /eform/json (1069) and PUT to /eform/{id}/json (1070) with all six ARGS:json.formHtml removals on the method link")
    void shouldExemptOnlyJsonFormHtml_forRestAndOAuthEformTemplateRoutes() throws IOException {
        List<String> expectedJsonRemovals = List.of(
                "ruleRemoveTargetByTag=attack-sqli;ARGS:json.formHtml",
                "ruleRemoveTargetByTag=attack-xss;ARGS:json.formHtml",
                "ruleRemoveTargetByTag=attack-rce;ARGS:json.formHtml",
                "ruleRemoveTargetByTag=attack-injection-php;ARGS:json.formHtml",
                "ruleRemoveTargetByTag=attack-protocol;ARGS:json.formHtml",
                "ruleRemoveTargetByTag=attack-lfi;ARGS:json.formHtml");

        List<RuleLink> createLinks = readRuleLinks("1069");
        assertThat(createLinks).hasSize(2);
        assertThat(createLinks.get(0).variables()).isEqualTo("REQUEST_URI");
        assertThat(createLinks.get(0).operator()).isEqualTo("@rx ^/carlos/ws/(?:rs|services)/eform/json(?:[;?]|$)");
        assertThat(createLinks.get(0).actions()).contains("id:1069", "phase:1", "pass", "nolog", "chain");
        assertThat(createLinks.get(0).ctlActions()).isEmpty();
        assertThat(createLinks.get(1).variables()).isEqualTo("REQUEST_METHOD");
        assertThat(createLinks.get(1).operator()).isEqualTo("@streq POST");
        assertThat(createLinks.get(1).ctlActions()).containsExactlyInAnyOrderElementsOf(expectedJsonRemovals);

        List<RuleLink> updateLinks = readRuleLinks("1070");
        assertThat(updateLinks).hasSize(2);
        assertThat(updateLinks.get(0).variables()).isEqualTo("REQUEST_URI");
        assertThat(updateLinks.get(0).operator()).isEqualTo("@rx ^/carlos/ws/(?:rs|services)/eform/[0-9]+/json(?:[;?]|$)");
        assertThat(updateLinks.get(0).actions()).contains("id:1070", "phase:1", "pass", "nolog", "chain");
        assertThat(updateLinks.get(0).ctlActions()).isEmpty();
        assertThat(updateLinks.get(1).variables()).isEqualTo("REQUEST_METHOD");
        assertThat(updateLinks.get(1).operator()).isEqualTo("@streq PUT");
        assertThat(updateLinks.get(1).ctlActions()).containsExactlyInAnyOrderElementsOf(expectedJsonRemovals);
    }

    @Test
    @DisplayName("should exempt only ignored json.formHtml on PUT for eForm instance revisions")
    void shouldExemptOnlyIgnoredJsonFormHtml_forEformInstancePutRoute() throws IOException {
        List<RuleLink> links = readRuleLinks("1076");

        assertThat(links).hasSize(2);
        assertThat(links.get(0).variables()).isEqualTo("REQUEST_URI");
        assertThat(links.get(0).operator()).isEqualTo("@rx ^/carlos/ws/(?:rs|services)/eform/instance/[0-9]+(?:\\.json)?(?:[;?]|$)");
        assertThat(links.get(0).actions()).contains("id:1076", "phase:1", "pass", "nolog", "chain");
        assertThat(links.get(0).ctlActions()).isEmpty();

        assertThat(links.get(1).variables()).isEqualTo("REQUEST_METHOD");
        assertThat(links.get(1).operator()).isEqualTo("@streq PUT");
        assertThat(links.get(1).ctlActions()).containsExactlyInAnyOrder(
                "ruleRemoveTargetByTag=attack-sqli;ARGS:json.formHtml",
                "ruleRemoveTargetByTag=attack-xss;ARGS:json.formHtml",
                "ruleRemoveTargetByTag=attack-rce;ARGS:json.formHtml",
                "ruleRemoveTargetByTag=attack-injection-php;ARGS:json.formHtml",
                "ruleRemoveTargetByTag=attack-protocol;ARGS:json.formHtml",
                "ruleRemoveTargetByTag=attack-lfi;ARGS:json.formHtml");
    }

    private record RuleLink(String variables, String operator, List<String> actions, List<String> ctlActions) {
    }

    private static final Pattern SEC_RULE_LINK = Pattern.compile(
            "^\\s*SecRule\\s+(\\S+)\\s+\"([^\"]+)\"(?:\\s+\"([^\"]+)\")?\\s*$");

    private static List<RuleLink> readRuleLinks(String ruleId) throws IOException {
        String exclusions = read();
        int idPosition = exclusions.indexOf("\"id:" + ruleId + ",");
        assertThat(idPosition).as("exclusion %s is present", ruleId).isGreaterThanOrEqualTo(0);
        int ruleStart = exclusions.lastIndexOf("SecRule REQUEST_URI", idPosition);
        assertThat(ruleStart).as("exclusion %s starts with a REQUEST_URI match", ruleId).isGreaterThanOrEqualTo(0);
        int ruleEnd = exclusions.indexOf("\n\n", idPosition);
        String rawRule = exclusions.substring(ruleStart, ruleEnd < 0 ? exclusions.length() : ruleEnd);
        String normalized = rawRule.replaceAll("\\\\\\n\\s*", " ");
        List<RuleLink> parsedLinks = new ArrayList<>();
        for (String rawLine : normalized.split("\\n")) {
            String trimmed = rawLine.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            Matcher linkMatcher = SEC_RULE_LINK.matcher(trimmed);
            assertThat(linkMatcher.matches()).as("valid SecRule directive: %s", trimmed).isTrue();
            String actionText = linkMatcher.group(3) == null ? "" : linkMatcher.group(3);
            List<String> actions = new ArrayList<>();
            List<String> ctlActions = new ArrayList<>();
            for (String token : actionText.split(",")) {
                String item = token.trim();
                if (!item.isEmpty()) {
                    actions.add(item);
                    if (item.startsWith("ctl:")) {
                        ctlActions.add(item.substring(4));
                    }
                }
            }
            parsedLinks.add(new RuleLink(linkMatcher.group(1), linkMatcher.group(2), actions, ctlActions));
        }
        for (int i = 0; i < parsedLinks.size() - 1; i++) {
            assertThat(parsedLinks.get(i).actions()).as("exclusion %s link %d chains", ruleId, i).contains("chain");
            assertThat(parsedLinks.get(i).ctlActions())
                    .as("exclusion %s intermediate link %d has no ctl removals", ruleId, i).isEmpty();
        }
        assertThat(parsedLinks.get(parsedLinks.size() - 1).actions())
                .as("exclusion %s final link terminates chain", ruleId).doesNotContain("chain");
        return parsedLinks;
    }

    private static String read() throws IOException {
        return Files.readString(EXCLUSIONS, StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    private static Path resolveProjectPath(Path relativePath) {
        Path current = Path.of(System.getProperty(
                "maven.multiModuleProjectDirectory",
                System.getProperty("user.dir"))).toAbsolutePath();
        while (current != null) {
            Path candidate = current.resolve(relativePath);
            if (Files.exists(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Could not locate " + relativePath + " from " + System.getProperty("user.dir"));
    }
}
