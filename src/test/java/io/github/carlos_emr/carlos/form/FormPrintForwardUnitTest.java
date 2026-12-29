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
import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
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
import java.util.Properties;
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

/**
 * The chain a form's Print Pdf button travels, pinned at the three places it broke (issue #3735).
 *
 * <p>A form JSP puts a token in {@code document.forms[0].submit.value} and posts to
 * {@code /form/formname}. {@link Frm2Action} asks {@link FrmRecordHelp#findActionValue(String)} what
 * that token means, and returns the answer as the <strong>name of an outcome</strong>, or forwards to
 * the servlet that writes the PDF. Three things have to line up, and none of them is checked by the
 * compiler:
 *
 * <ol>
 *   <li>every token a JSP actually emits has to be one {@code findActionValue} recognises — seven
 *       JSPs send {@code printall} where the rest send {@code printAll}, and the exact-case lookup
 *       answered {@code failure};</li>
 *   <li>what the action returns has to be the name of an outcome, not a Struts 1 style path with a
 *       query string appended;</li>
 *   <li>the endpoint the action forwards to has to be reachable — the PDF servlets are declared in
 *       web.xml, and an address there that is missing or misspelt is one of the form pages
 *       ({@code /form/*}) and 404s.</li>
 * </ol>
 *
 * <p>Each of the three produced a different failure for the clinician (500, the error page, 404),
 * which is why the issue reads as several bugs at once.
 *
 * @since 2026-09-25
 */
@DisplayName("Form Print Pdf forward chain")
@Tag("unit")
@Tag("form")
class FormPrintForwardUnitTest extends CarlosUnitTestBase {

    private static final String BASEDIR_PROPERTY = "basedir";
    private static final Path FORM_JSP_DIR = Path.of("src", "main", "webapp", "WEB-INF", "jsp", "form");
    private static final Path FRM2ACTION_JAVA = Path.of("src", "main", "java", "io", "github",
            "carlos_emr", "carlos", "form", "Frm2Action.java");

    /**
     * Every way a form JSP names its submit token.
     *
     * <p>Two syntaxes, because both are in use and only scanning one would let an invented spelling
     * through the very test that exists to catch it: {@code document.forms[0].submit.value =
     * "printall"}, and the token appended to the action instead, as the Rourke completion pages do
     * ({@code document.forms["frmP1"].action += "&submit=printAll"}). Single and double quotes.</p>
     */
    private static final Pattern SUBMIT_VALUE =
            Pattern.compile("submit\\.value\\s*=\\s*[\"']([A-Za-z]+)[\"']");

    /**
     * The token appended to the form's own action instead of assigned to the field.
     *
     * <p>Matched only on a line that also names {@code .action}, because {@code submit=} appears in
     * URLs for other endpoints too — {@code formConsultant.jsp} builds a referring-doctor search
     * against {@code /billing/CA/ON/ViewSearchRefDoc?...&submit=Search}, which this action never
     * sees and no result here is declared for.</p>
     */
    private static final Pattern SUBMIT_IN_ACTION = Pattern.compile("[?&]submit=([A-Za-z]+)");
    /** What the PDF servlet answers, see {@link #shouldForwardSavedFormId_forThePrintActions}. */
    private static final Set<String> PRINTED = Set.of("printAll", "printAllJasperReport", "graph");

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
    @DisplayName("should resolve every submit token the form JSPs emit to a declared outcome or the PDF servlet")
    void shouldResolveSubmitToken_forEveryFormJsp() throws IOException {
        FrmRecordHelp help = new FrmRecordHelp();
        Set<String> declaredOutcomes = PageRoutes.of("/form/formname").outcomes().keySet();
        assertThat(declaredOutcomes)
                .as("the form/formname action declares outcomes at all (guards against a vacuous pass)")
                .contains("exit", "print", "failure")
                .doesNotContainAnyElementsOf(PRINTED);

        Set<String> unresolved = new TreeSet<>();
        for (String token : submitTokensEmittedByFormJsps()) {
            if (HANDLED_BEFORE_FORWARD.contains(token)) {
                continue;
            }
            String resolved = help.findActionValue(token);
            if ("failure".equals(resolved) || !declaredOutcomes.contains(resolved) && !PRINTED.contains(resolved)) {
                unresolved.add(token + " -> " + resolved);
            }
        }

        assertThat(unresolved)
                .as("a submit token no outcome is declared for reaches the clinician as the error "
                        + "page instead of the form's PDF or next screen (issue #3735)")
                .isEmpty();
    }

    @Test
    @DisplayName("should reach the PDF servlets rather than a form page")
    void shouldReachThePdfServlets_atTheirAddresses(@TempDir Path directory) throws Exception {
        try (ShippedServlets servlets = ShippedServlets.start(directory)) {
            assertThat(servlets.answering("/form/createpdf?formId=99"))
                    .as("the endpoint every non-Jasper form print forwards to").isEqualTo("pdfCreator");
            assertThat(servlets.answering("/form/createcustomedpdf")).isEqualTo("pdfCustomedCreator");
            assertThat(servlets.answering("/eform/createpdf"))
                    .as("its eForm counterpart, reached the same way").isEqualTo("pdfCreatorEform");
            assertThat(servlets.answering("/form/createpdfs")).isEqualTo(PageDispatcherServlet.NAME);
        }
    }

    @Test
    @DisplayName("should return the action name rather than a Struts 1 forward path")
    void shouldReturnActionName_forEveryForwardButSave() throws IOException {
        String source = read(FRM2ACTION_JAVA);
        int blockStart = source.indexOf("if (newID > -1) {");
        assertThat(blockStart).as("Frm2Action still has the forward block this pins").isGreaterThan(-1);
        String block = source.substring(blockStart, source.indexOf("} catch (Exception ex)", blockStart));

        assertThat(block)
                .as("the outcome the action returns is the action name, not a path with a query "
                        + "string (issue #3735)")
                .contains("actionForward = strAction;");
        assertThat(block)
                .as("createActionURL()'s output must not become the name of an outcome again")
                .doesNotContain("actionForward = rec.createActionURL(");
        assertThat(block)
                .as("the save branch still redirects through the URL createActionURL builds")
                .contains("actionUrl.startsWith(SAVE_ACTION_PREFIX)");
    }

    /**
     * FrmPDFServlet reads the record by {@code getParameter("formId")}, and the POST still carries the id the page was
     * loaded with -- 0 on a first save. A forward's own query string takes precedence over the request's parameters of
     * the same name, so the id has to travel there.
     */
    @ParameterizedTest(name = "{0} of a page opened with record {1} prints record {2}")
    @CsvSource({"printall, 0, 99", "printall, 7, 99", "printAll, 7, 7", "printAllJasperReport, 7, 7", "graph, 7, 7"})
    @DisplayName("should forward the record that was just saved, or the one on the screen, to the PDF servlet")
    void shouldForwardSavedFormId_forThePrintActions(String submit, int opened, int printed) throws Exception {
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_form"), any(), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(123))).thenReturn(true);
        FrmRecordHelp help = new FrmRecordHelp();
        FrmRecord formRecord = mock(FrmRecord.class);
        when(formRecord.saveFormRecord(any(), any())).thenReturn(99);
        when(formRecord.getFormRecord(any(), eq(123), eq(7))).thenReturn(new Properties());
        when(formRecord.getGraph(any(), eq(123), eq(7))).thenReturn(new Properties());
        when(formRecord.findActionValue(any())).thenAnswer(call -> help.findActionValue(call.getArgument(0)));
        when(formRecord.createActionURL(any(), any(), any(), any())).thenAnswer(call -> help.createActionURL(
                call.getArgument(0), call.getArgument(1), call.getArgument(2), call.getArgument(3)));

        try (var pages = PageServletFixture.with(Frm2Action.class, Frm2Action::new);
             var _ = mockConstruction(FrmRecordFactory.class,
                     (factory, _) -> when(factory.factory("FAKE")).thenReturn(formRecord))) {
            MockHttpServletRequest request = pages.signedIn("POST", "/form/formname");
            request.addParameter("submit", submit);
            request.addParameter("form_class", "FAKE");
            request.addParameter("demographic_no", "123");
            request.addParameter("formId", String.valueOf(opened));

            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getForwardedUrl()).isEqualTo("/form/createpdf?formId=" + printed);
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getContentAsByteArray()).isEmpty();
        }
        verify(formRecord, times(printed == 99 ? 1 : 0)).saveFormRecord(any(), any());
    }

    /** Every distinct token any form JSP writes into the submit field. */
    private static Set<String> submitTokensEmittedByFormJsps() throws IOException {
        Set<String> tokens = new LinkedHashSet<>();
        try (Stream<Path> jsps = Files.list(resolveProjectPath(FORM_JSP_DIR))) {
            List<Path> files = jsps.filter(path -> path.toString().endsWith(".jsp")).toList();
            assertThat(files)
                    .as("the form JSP directory holds JSPs at all (guards against a vacuous pass)")
                    .isNotEmpty();
            for (Path jsp : files) {
                for (String line : Files.readAllLines(jsp, StandardCharsets.UTF_8)) {
                    // Several JSPs keep a commented-out print token from the Struts 1 days; it is
                    // not emitted, so matching it would fail this test on dead text.
                    if (line.stripLeading().startsWith("//")) {
                        continue;
                    }
                    Matcher matcher = SUBMIT_VALUE.matcher(line);
                    while (matcher.find()) {
                        tokens.add(matcher.group(1));
                    }
                    if (line.contains(".action")) {
                        Matcher appended = SUBMIT_IN_ACTION.matcher(line);
                        while (appended.find()) {
                            tokens.add(appended.group(1));
                        }
                    }
                }
            }
        }
        assertThat(tokens)
                .as("the form JSPs emit submit tokens at all, by BOTH syntaxes (guards against a "
                        + "vacuous pass, and against the appended-to-action form being missed again)")
                .contains("save", "printAll", "printall");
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
