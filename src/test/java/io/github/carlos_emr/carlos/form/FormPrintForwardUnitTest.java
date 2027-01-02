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
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.app.mvc.PageDispatcherServlet;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.app.mvc.ShippedServlets;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Pins the outcomes used by legacy print and save-and-print buttons (issue #3735).
 * Read-only requests go directly to the refusal. Lowercase printall and other save-and-print
 * commands save first and resolve the outcome through FrmRecordHelp. The servlet that answers
 * must keep its own address beside the form pages so the explanation reaches the user.
 *
 * @since 2026-09-25
 */
@DisplayName("Form Print Pdf forward chain")
@Tag("unit")
@Tag("form")
class FormPrintForwardUnitTest extends CarlosUnitTestBase {

    private static final String BASEDIR_PROPERTY = "basedir";
    private static final Path FORM_JSP_DIR = Path.of("src", "main", "webapp", "WEB-INF", "jsp", "form");
    private static final Path FORM_JS_DIR = Path.of("src", "main", "webapp", "js", "form");
    private static final Path FRM2ACTION_JAVA = Path.of("src", "main", "java", "io", "github",
            "carlos_emr", "carlos", "form", "FrmController.java");

    /**
     * Every way a form JSP names its submit token.
     *
     * <p>Two syntaxes, because both are in use and only scanning one would let an invented spelling
     * through the very test that exists to catch it: {@code document.forms[0].submit.value =
     * "printall"}, and the token appended to the action instead, as the Rourke completion pages do
     * ({@code document.forms["frmP1"].action += "&submit=printAll"}). Single and double quotes.</p>
     */
    private static final Pattern SUBMIT_VALUE =
            Pattern.compile("submit(?:Input\\(form\\)|Field)?\\.value\\s*=\\s*([^;]+)");
    private static final Pattern SUBMIT_HELPER =
            Pattern.compile("setSubmit(?:Mode|Value)\\([^)]*[\"']([A-Za-z]+)[\"']");

    /**
     * The token appended to the form's own action instead of assigned to the field.
     *
     * <p>Matched only on a line that also names {@code .action}, because {@code submit=} may appear in
     * addresses of other pages too, which this action never sees and no result here is declared for.</p>
     */
    private static final Pattern SUBMIT_IN_ACTION = Pattern.compile("[?&]submit=([A-Za-z]+)");

    /**
     * Tokens the JSPs emit that this action deliberately handles before the forward, so they never
     * reach an outcome: the AJAX quick-save and the letter save both write their own response and
     * return null, and a successful {@code save} redirects to {@code /form/forwardname} (pinned by
     * {@link #shouldReturnActionName_forEveryForwardButSave}), so no {@code save} outcome is
     * declared (issue #3394).
     */
    private static final Set<String> HANDLED_BEFORE_FORWARD = Set.of("autosaveAjax", "saveFormLetter", "save");

    @Test
    @DisplayName("should canonicalise a known action token regardless of case")
    void shouldCanonicaliseActionToken_forAnyCase() {
        FrmRecordHelp help = new FrmRecordHelp();

        assertThat(help.findActionValue("printall"))
                .as("the lab requisition and mental health JSPs have always sent this spelling")
                .isEqualTo("printAll");
        assertThat(help.findActionValue("PRINTALL")).isEqualTo("printAll");
        assertThat(help.findActionValue("printAll"))
                .as("the canonical spelling still answers itself")
                .isEqualTo("printAll");
        assertThat(help.findActionValue("save")).isEqualTo("save");
    }

    @Test
    @DisplayName("should refuse an unknown or absent action token")
    void shouldRefuseActionToken_whenUnknown() {
        FrmRecordHelp help = new FrmRecordHelp();

        assertThat(help.findActionValue("printEverything")).isEqualTo("failure");
        assertThat(help.findActionValue("")).isEqualTo("failure");
        assertThat(help.findActionValue(null)).isEqualTo("failure");
    }

    @Test
    @DisplayName("should resolve every submit token the form JSPs emit to a supported action")
    void shouldResolveSubmitToken_forEveryFormJsp() throws IOException {
        FrmRecordHelp help = new FrmRecordHelp();
        Set<String> supportedActions = Set.of("exit", "print", "printAll", "printAllJasperReport", "printLabReq", "graph");

        Set<String> unresolved = new TreeSet<>();
        for (String token : submitTokensEmittedByFormJsps()) {
            if (HANDLED_BEFORE_FORWARD.contains(token)) {
                continue;
            }
            String resolved = help.findActionValue(token);
            if ("failure".equals(resolved) || !supportedActions.contains(resolved)) {
                unresolved.add(token + " -> " + resolved);
            }
        }

        assertThat(unresolved)
                .as("a submit token no endpoint handles reaches the clinician as the error "
                        + "page instead of the form's PDF or next screen (issue #3735)")
                .isEmpty();
    }

    @Test
    @DisplayName("should reach the PDF servlets rather than a form page")
    void shouldReachThePdfServlets_atTheirAddresses(@TempDir Path directory) throws Exception {
        try (ShippedServlets servlets = ShippedServlets.start(directory)) {
            assertThat(servlets.answering("/form/createpdf"))
                    .as("the refusal endpoint for the original print actions").isEqualTo(PageDispatcherServlet.NAME);
            assertThat(servlets.answering("/form/createcustomedpdf")).isEqualTo(PageDispatcherServlet.NAME);
            assertThat(servlets.answering("/eform/createpdf"))
                    .as("the independent eForm print endpoint").isEqualTo(PageDispatcherServlet.NAME);
            assertThat(servlets.answering("/form/createpdfs")).isEqualTo(PageDispatcherServlet.NAME);
        }
    }

    @Test
    @DisplayName("should redirect save to FormSaved and forward print to createpdf")
    void shouldReturnActionName_forEveryForwardButSave() throws IOException {
        String source = read(FRM2ACTION_JAVA);
        assertThat(source)
                .as("FrmController is a plain Spring MVC @Controller")
                .contains("@Controller")
                .doesNotContain("@PageController", "extends PageSupport")
                .contains("formSavedRedirectUrl(")
                .contains("actionUrl.startsWith(SAVE_ACTION_PREFIX)")
                .contains("CREATE_PDF_FORWARD = \"forward:/form/createpdf\"")
                .doesNotContain("actionForward = rec.createActionURL(");
    }

    @ParameterizedTest(name = "{0} is refused after {1} save(s)")
    @CsvSource({"printall, 1", "printLabReq, 1", "print, 1", "'', 1", "printAll, 0", "printAllJasperReport, 0", "graph, 0"})
    @DisplayName("should send every legacy print command to the same refusal, including the HTML lab requisition")
    void shouldRefuseEveryLegacyPrintCommand_afterTheSaveItAsksFor(String submit, int saves) throws Exception {
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_form"), any(), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(123))).thenReturn(true);
        FrmRecordHelp help = new FrmRecordHelp();
        FrmRecord formRecord = mock(FrmRecord.class);
        when(formRecord.saveFormRecord(any(), any())).thenReturn(99);
        when(formRecord.findActionValue(any())).thenAnswer(call -> help.findActionValue(call.getArgument(0)));
        when(formRecord.createActionURL(any(), any(), any(), any())).thenAnswer(call -> help.createActionURL(
                call.getArgument(0), call.getArgument(1), call.getArgument(2), call.getArgument(3)));

        try (var pages = PageServletFixture.with(security, FrmController.class, () -> newController(FrmController.class));
             var _ = mockConstruction(FrmRecordFactory.class,
                     (factory, _) -> when(factory.factory("FAKE")).thenReturn(formRecord))) {
            MockHttpServletRequest request = pages.signedIn("POST", "/form/SaveFormAndPrint");
            if (!submit.isEmpty()) {
                request.addParameter("submit", submit);
            }
            request.addParameter("form_class", "FAKE");
            request.addParameter("demographic_no", "123");
            request.addParameter("formId", "7");

            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getForwardedUrl()).isEqualTo("/form/createpdf");
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getContentAsByteArray()).isEmpty();
        }
        verify(formRecord, times(saves)).saveFormRecord(any(), any());
        assertThat(resolveProjectPath(FORM_JSP_DIR).resolve("formlabreqprint.jsp")).doesNotExist();
    }

    /** Every distinct token any form JSP or form script writes into the submit field. */
    private static Set<String> submitTokensEmittedByFormJsps() throws IOException {
        Set<String> tokens = new LinkedHashSet<>();
        List<Path> sources = new java.util.ArrayList<>();
        try (Stream<Path> jsps = Files.list(resolveProjectPath(FORM_JSP_DIR))) {
            List<Path> files = jsps.filter(path -> path.toString().endsWith(".jsp")).toList();
            assertThat(files)
                    .as("the form JSP directory holds JSPs at all (guards against a vacuous pass)")
                    .isNotEmpty();
            sources.addAll(files);
        }
        Path jsDir = resolveProjectPath(FORM_JS_DIR);
        assertThat(jsDir)
                .as("the form script directory exists (guards against a vacuous pass)")
                .isDirectory();
        try (Stream<Path> scripts = Files.list(jsDir)) {
            sources.addAll(scripts.filter(path -> path.toString().endsWith(".js")).toList());
        }
        Pattern plainToken = Pattern.compile("^[\"']([A-Za-z]+)[\"']$");
        Pattern ternaryTokens = Pattern.compile("\\?\\s*[\"']([A-Za-z]+)[\"']\\s*:\\s*[\"']([A-Za-z]+)[\"']$");
        for (Path source : sources) {
            for (String line : Files.readAllLines(source, StandardCharsets.UTF_8)) {
                // Several JSPs and scripts keep a commented-out print token; it is
                // not emitted, so matching it would fail this test on dead text.
                if (line.stripLeading().startsWith("//")) {
                    continue;
                }
                Matcher matcher = SUBMIT_VALUE.matcher(line);
                while (matcher.find()) {
                    String rhs = matcher.group(1).trim();
                    Matcher plain = plainToken.matcher(rhs);
                    if (plain.matches()) {
                        tokens.add(plain.group(1));
                    } else {
                        Matcher ternary = ternaryTokens.matcher(rhs);
                        if (ternary.find()) {
                            tokens.add(ternary.group(1));
                            tokens.add(ternary.group(2));
                        }
                    }
                }
                Matcher helper = SUBMIT_HELPER.matcher(line);
                while (helper.find()) {
                    tokens.add(helper.group(1));
                }
                if (line.contains(".action")) {
                    Matcher appended = SUBMIT_IN_ACTION.matcher(line);
                    while (appended.find()) {
                        tokens.add(appended.group(1));
                    }
                }
            }
        }
        assertThat(tokens)
                .as("the form JSPs and form scripts emit submit tokens (guards against a vacuous pass)")
                .isNotEmpty();
        return tokens;
    }

    private static String read(Path relative) throws IOException {
        Path absolute = resolveProjectPath(relative);
        assertThat(absolute)
                .as("config file not found — run tests from the project root or set -Dbasedir=<project-root>")
                .exists();
        return Files.readString(absolute, StandardCharsets.UTF_8);
    }

    private static Path resolveProjectPath(Path relativePath) {
        return Path.of(System.getProperty(BASEDIR_PROPERTY, System.getProperty("user.dir")))
                .toAbsolutePath()
                .resolve(relativePath)
                .normalize();
    }
}
