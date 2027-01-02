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
package io.github.carlos_emr.carlos.encounter.oscarMeasurements;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.MessageFormat;
import java.util.List;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.utility.SafeEncode;

/**
 * Verifies the Measurements JSP's canonicalization, context encoding, and localized confirmation contracts.
 */
@DisplayName("Measurements.jsp output encoding regressions")
@Tag("unit")
@Tag("clinical")
class MeasurementsJspEncodingRegressionTest extends io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase {

    private static final int MAX_PARENT_SEARCH_DEPTH = 8;
    private static final Pattern EL_EXPRESSION = Pattern.compile("\\$\\{([^}]*)}");
    private static final Pattern SCRIPTLET_EXPRESSION_OR_DECLARATION = Pattern.compile("<%(?!@|--)");
    private static final Pattern SCRIPTLET_OUTPUT =
            Pattern.compile("<%=\\s*+((?:[^%]++|%(?!>))*+)%>");
    private static final Pattern ATTRIBUTE_START = Pattern.compile("([\\w:-]+)\\s*=\\s*([\"'])");
    private static final Pattern CONTROL_EXPRESSION = Pattern.compile(
            "(?:empty page\\.groupName|not empty page\\.groupName|not empty page\\.dsHtml|not empty actionErrors"
                    + "|not empty measurementType\\.lastData|measurementType\\.radioValue"
                    + "|page\\.calendarLang == 'calendar-(?:es|fr|pl|pt)\\.js'"
                    + "|page\\.rows|measurementType\\.radioOptions)");
    private static final Pattern SAFE_RENDERED_EXPRESSION = Pattern.compile(
            "(?:ctr\\.index|instructionStatus\\.index|optionStatus\\.index"
                    + "|pageContext\\.request\\.(?:contextPath|locale\\.language)|pageContext\\.response\\.locale\\.language"
                    + "|fn:length\\(page\\.rows\\))");
    private static final Path JSP = resolveProjectPath(Path.of("src", "main", "webapp", "WEB-INF", "jsp",
            "encounter", "oscarMeasurements", "Measurements.jsp"));
    private static final Path ENTRY_SCRIPT = resolveProjectPath(Path.of("src", "main", "webapp", "js",
            "encounter", "measurements", "carlosMeasurementEntry.js"));
    private static final Path ENTRY_ASSEMBLER = resolveProjectPath(Path.of("src", "main", "java",
            "io", "github", "carlos_emr", "carlos", "encounter", "oscarMeasurements", "pageUtil",
            "CarlosMeasurementEntryViewModelAssembler.java"));
    private static final Path ADD_MEASUREMENT_JSP = resolveProjectPath(Path.of("src", "main", "webapp", "WEB-INF",
            "jsp", "encounter", "oscarMeasurements", "AddMeasurementData.jsp"));
    private static final Path ADD_MEASUREMENT_JS = resolveProjectPath(Path.of("src", "main", "webapp", "js",
            "encounter", "flowsheet", "carlosAddMeasurementData.js"));
    private static final Path CASE_MANAGEMENT_RECEIVER = resolveProjectPath(Path.of("src", "main", "webapp", "js",
            "newCaseManagementView.js"));
    private static final Path TEMPLATE_FLOWSHEET = resolveProjectPath(Path.of("src", "main", "webapp", "js",
            "encounter", "flowsheet", "carlosTemplateFlowsheet.js"));
    private static final Path TEMPLATE_FLOWSHEET_PRINT = resolveProjectPath(Path.of("src", "main", "webapp",
            "WEB-INF", "jsp", "encounter", "oscarMeasurements", "TemplateFlowSheetPrint.jsp"));
    private static final Path TEMPLATE_FLOWSHEET_PRINT_JS = resolveProjectPath(Path.of("src", "main", "webapp", "js",
            "encounter", "flowsheet", "carlosTemplateFlowsheetPrint.js"));
    private static final List<Path> RESOURCE_BUNDLES = List.of("en", "es", "fr", "pl", "pt_BR").stream()
            .map(locale -> resolveProjectPath(Path.of("src", "main", "resources", "oscarResources_" + locale + ".properties")))
            .toList();
    private static final String PARENT_CHANGED_KEY =
            "encounter.oscarMeasurements.Measurements.msgParentChanged";

    @Test
    @DisplayName("should ignore a second Submit while a save is out and re-enable it for a retry (issue #4410)")
    void shouldGuardSubmit_whileMeasurementSaveIsInFlight() throws Exception {
        String jsp = readJsp();
        String script = Files.readString(ENTRY_SCRIPT, StandardCharsets.UTF_8);
        int check = script.indexOf("function check() {");
        int fetch = script.indexOf("fetch(", check);
        int errors = script.indexOf("if (data.errors && data.errors.length > 0) {", fetch);
        int failure = script.indexOf(".catch((error) => {", fetch);

        assertThat(check).isPositive();
        assertThat(fetch).isGreaterThan(check);
        assertThat(errors).isGreaterThan(fetch);
        assertThat(failure).isGreaterThan(fetch);
        // The guard is the first thing check() does, and the save is marked out before it is sent.
        assertThat(script.substring(check, check + 120)).contains("if (measurementSaveInFlight) {");
        assertThat(script.lastIndexOf("setMeasurementSaving(true);", fetch)).isGreaterThan(check);
        // Validation errors and failures hand the button back; only a stored save closes the window.
        assertThat(script.indexOf("setMeasurementSaving(false);", errors)).isBetween(errors, errors + 120);
        assertThat(script.indexOf("setMeasurementSaving(false);", failure)).isBetween(failure, failure + 120);
        assertThat(jsp).contains("id=\"measurementSubmit\"")
                .contains("data-on-click=\"measurements.submit\"");
        assertThat(script).contains("const submit = document.getElementById('measurementSubmit');");
    }

    @Test
    @DisplayName("should canonicalize the demographic identifier before rendering patient data")
    void shouldCanonicalizeDemographicIdentifier_beforeRenderingPatientData() throws Exception {
        String jsp = readJsp();
        String assembler = Files.readString(ENTRY_ASSEMBLER, StandardCharsets.UTF_8);

        assertThat(assembler)
                .contains("ConversionUtils.fromIntString(")
                .contains("getNameAgeString(");
        assertThat(jsp)
                .doesNotContain("String demo = request.getParameter(\"demographicNo\")")
                .doesNotContain("<oscar:nameage")
                .doesNotContainPattern(SCRIPTLET_EXPRESSION_OR_DECLARATION);
    }

    @Test
    @DisplayName("should keep sensitive output expressions behind an encoder")
    void shouldKeepSensitiveOutputExpressions_behindAnEncoder() throws Exception {
        String jsp = readJsp();

        Matcher expressions = EL_EXPRESSION.matcher(jsp);
        while (expressions.find()) {
            String expression = expressions.group(1).trim();
            if (!isNonRenderingExpression(jsp, expressions.start(), expression)
                    && !SAFE_RENDERED_EXPRESSION.matcher(expression).matches()) {
                assertThat(expression)
                        .as("rendered sensitive expression at character %s", expressions.start())
                        .startsWith(expectedEncoderForSink(jsp, expressions.start()));
            }
        }

        Matcher scriptletOutputs = SCRIPTLET_OUTPUT.matcher(jsp);
        assertThat(scriptletOutputs.find()).isFalse();

        assertThat(jsp)
                .contains("<carlos:scriptPolicy/>")
                .doesNotContain("<oscar:nameage")
                .doesNotContain("request.getServerName()")
                .contains("data-settings=\"${carlos:forJsonAttribute(page.settings)}\"")
                .contains("data-ds-html=\"${carlos:forHtmlAttribute(page.dsHtml)}\"")
                .contains("<carlos:messages value=\"${actionErrors}\" cssClass=\"errorMessage\"/>");
    }

    @Test
    @DisplayName("should exempt the instruction collection only as a forEach items binding")
    void shouldRecognizeInstructionCollection_onlyWithinForEachItems() {
        String expression = "measurementType.instructions";
        String binding = "${" + expression + "}";
        String loop = "<c:forEach var=\"mInstrc\" items=\"" + binding + "\">";

        assertThat(isNonRenderingExpression(loop, loop.indexOf(binding), expression)).isTrue();
        for (String sink : List.of("<span>" + binding + "</span>",
                "<input value=\"" + binding + "\"/>",
                "<button onclick=\"use('" + binding + "')\">",
                "<script>const value = '" + binding + "';</script>",
                "<c:forEach var=\"" + binding + "\" items=\"${other}\">")) {
            assertThat(isNonRenderingExpression(sink, sink.indexOf(binding), expression))
                    .as("rendered or non-collection use: %s", sink).isFalse();
        }
        String otherExpression = "measurementType.unencodedValue";
        String otherLoop = "<c:forEach items=\"${" + otherExpression + "}\">";
        assertThat(isNonRenderingExpression(otherLoop, otherLoop.indexOf("${"), otherExpression)).isFalse();
    }

    @Test
    @DisplayName("should neutralize hostile values in every output context used by the page")
    void shouldNeutralizeHostileValues_inEveryOutputContext() {
        String hostile = "\"><script>alert('measurements')</script>&";

        assertThat(SafeEncode.forHtmlContent(hostile))
                .doesNotContain("<script>")
                .contains("&lt;script&gt;");
        assertThat(SafeEncode.forHtmlAttribute(hostile))
                .doesNotContain("\"")
                .doesNotContain("<script>");
        assertThat(SafeEncode.forJavaScript(hostile))
                .doesNotContain("\"")
                .doesNotContain("'")
                .doesNotContain("</script>");

        String encodedUriComponent = SafeEncode.forUriComponent(hostile);
        assertThat(encodedUriComponent)
                .doesNotContain("\"")
                .doesNotContain("<")
                .doesNotContain("&");
        assertThat(SafeEncode.forJavaScriptAttribute(encodedUriComponent))
                .doesNotContain("\"")
                .doesNotContain("'")
                .doesNotContain("<");
    }

    @Test
    @DisplayName("should associate radio controls with their visible labels")
    void shouldAssociateRadioControls_withVisibleLabels() throws Exception {
        String jsp = readJsp();

        assertThat(jsp)
                .contains("id=\"inputMInstrc-${ctr.index}-${instructionStatus.index}\"")
                .contains("for=\"inputMInstrc-${ctr.index}-${instructionStatus.index}\"")
                .contains("id=\"inputValue-${ctr.index}-${optionStatus.index}\"")
                .contains("for=\"inputValue-${ctr.index}-${optionStatus.index}\"");
    }

    @Test
    @DisplayName("should keep measurement messages on the same origin")
    void shouldKeepMeasurementMessages_onSameOrigin() throws Exception {
        String script = Files.readString(ENTRY_SCRIPT, StandardCharsets.UTF_8);
        String addMeasurementJs = Files.readString(ADD_MEASUREMENT_JS, StandardCharsets.UTF_8);
        String receiver = Files.readString(CASE_MANAGEMENT_RECEIVER, StandardCharsets.UTF_8);
        String templateFlowsheet = Files.readString(TEMPLATE_FLOWSHEET, StandardCharsets.UTF_8);
        String templateFlowsheetPrint = Files.readString(TEMPLATE_FLOWSHEET_PRINT, StandardCharsets.UTF_8);
        String templateFlowsheetPrintJs = Files.readString(TEMPLATE_FLOWSHEET_PRINT_JS, StandardCharsets.UTF_8);

        assertThat(script)
                .contains("if (!response.ok)")
                .contains("const target = carlosPage.opener();")
                .contains("target.postMessage(data, window.location.origin)")
                .doesNotContain("postMessage(data, \"*\")");
        assertThat(addMeasurementJs)
                .contains("window.opener.opener.postMessage(data, window.location.origin)")
                .doesNotContain("postMessage(data, \"*\")");
        assertThat(receiver)
                .contains("page.includes(\"/encounter/oscarMeasurements/SetupMeasurements\")")
                .contains("page.includes(\"/encounter/oscarMeasurements/ViewTemplateFlowSheet\")")
                .contains("page.includes(\"/encounter/oscarMeasurements/ViewAddMeasurementData\")")
                .contains("if (!isExpectedMeasurementSource(parentWindow))")
                .contains("if (event.origin !== window.location.origin)")
                .contains("if (!isExpectedMeasurementSource(event.source))")
                .contains("typeof data.encounterText !== 'string'")
                .contains("String(data.demographicNo) !== String(demographicNo)")
                .contains("try {")
                .contains("data = JSON.parse(data);");
        assertThat(templateFlowsheet)
                .contains("carlosPage.opener()")
                .contains("opener.registerNestedMeasurementWindow(window, measurementPopup)");
        assertThat(templateFlowsheetPrint)
                .contains("data-on-click=\"flowsheetPrint.openMeasurement\"")
                .contains("data-height=\"465\" data-width=\"635\"");
        assertThat(templateFlowsheetPrintJs)
                .contains("openMeasurementPopup(height, width, url, windowName)")
                .contains("window.opener.registerNestedMeasurementWindow(window, measurementPopup)");
    }

    @Test
    @DisplayName("should render AJAX validation errors as text")
    void shouldRenderAjaxValidationErrors_asText() throws Exception {
        String script = Files.readString(ENTRY_SCRIPT, StandardCharsets.UTF_8);
        String addMeasurementJs = Files.readString(ADD_MEASUREMENT_JS, StandardCharsets.UTF_8);

        assertThat(script)
                .contains("li.textContent = messages[i]")
                .doesNotContain("append(data.errors");
        assertThat(addMeasurementJs)
                .contains("showErrors(data.errors)", "li.textContent = message", "list.appendChild(li)")
                .doesNotContain("append(data.errors[x])");
    }

    @Test
    @DisplayName("should let every locale position the patient label in the confirmation")
    void shouldParameterizeParentChangedMessage_forEverySupportedLocale() throws Exception {
        for (Path bundle : RESOURCE_BUNDLES) {
            Properties messages = new Properties();
            try (var reader = Files.newBufferedReader(bundle, StandardCharsets.UTF_8)) {
                messages.load(reader);
            }
            String pattern = messages.getProperty(PARENT_CHANGED_KEY);
            assertThat(pattern).as("parent-changed message in %s", bundle.getFileName()).isNotNull();
            String formatted = MessageFormat.format(pattern, "PATIENT_LABEL");

            assertThat(formatted)
                    .as("parameterized parent-changed message in %s", bundle.getFileName())
                    .contains("PATIENT_LABEL")
                    .doesNotContain("{0}", "&#");
            if (bundle.getFileName().toString().equals("oscarResources_fr.properties")) {
                assertThat(formatted).contains("L'\u00e9cran", "L'information");
            }
            if (bundle.getFileName().toString().equals("oscarResources_pl.properties")) {
                assertThat(formatted).contains("si\u0119 ju\u017c");
            }
        }
    }

    private static String readJsp() throws Exception {
        return Files.readString(JSP, StandardCharsets.UTF_8);
    }

    private static boolean isNonRenderingExpression(String jsp, int expressionStart, String expression) {
        if (CONTROL_EXPRESSION.matcher(expression).matches()) {
            return true;
        }
        int tagStart = jsp.lastIndexOf('<', expressionStart);
        int tagEnd = jsp.indexOf('>', tagStart);
        if (tagStart >= 0 && tagEnd >= expressionStart
                && expression.equals("measurementType.instructions")) {
            String tagPrefix = jsp.substring(tagStart, expressionStart);
            // JSTL consumes this collection as data; its rendered child values still require encoders.
            if (tagPrefix.startsWith("<c:forEach ")
                    && (tagPrefix.endsWith(" items=\"") || tagPrefix.endsWith(" items='"))) {
                return true;
            }
        }
        // carlos:encode and carlos:messages encode each value they receive.
        return tagStart >= 0 && tagEnd >= expressionStart
                && (jsp.startsWith("<fmt:param ", tagStart)
                        || jsp.startsWith("<carlos:messages ", tagStart)
                        || jsp.startsWith("<carlos:encode ", tagStart));
    }

    private static String expectedEncoderForSink(String jsp, int expressionStart) {
        Matcher attributes = ATTRIBUTE_START.matcher(jsp);
        String containingAttribute = "";
        while (attributes.find() && attributes.start() < expressionStart) {
            char quote = attributes.group(2).charAt(0);
            int attributeEnd = jsp.indexOf(quote, attributes.end());
            if (attributeEnd >= expressionStart) {
                containingAttribute = attributes.group(1);
            }
        }
        if ("data-settings".equals(containingAttribute)) {
            return "carlos:forJsonAttribute(";
        }
        if (!containingAttribute.isEmpty()) {
            return containingAttribute.toLowerCase().startsWith("on")
                    ? "carlos:forJavaScriptAttribute("
                    : "carlos:forHtmlAttribute(";
        }

        int scriptStart = jsp.lastIndexOf("<script", expressionStart);
        int scriptEnd = jsp.lastIndexOf("</script", expressionStart);
        return scriptStart > scriptEnd ? "carlos:forJavaScript(" : "carlos:forHtmlContent(";
    }

    private static boolean isInsideEncodingTag(String jsp, int expressionStart, int expressionEnd) {
        int encodeTagStart = jsp.lastIndexOf("<carlos:encode", expressionStart);
        int encodeTagEnd = encodeTagStart < 0 ? -1 : jsp.indexOf("/>", encodeTagStart);
        return encodeTagStart >= 0 && encodeTagEnd >= expressionEnd
                && jsp.substring(encodeTagStart, encodeTagEnd).contains("context=");
    }

    private static Path resolveProjectPath(Path relativePath) {
        Path current = Path.of("").toAbsolutePath().normalize();
        for (int depth = 0; depth <= MAX_PARENT_SEARCH_DEPTH && current != null; depth++) {
            Path candidate = current.resolve(relativePath);
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Unable to locate project file: " + relativePath);
    }
}
