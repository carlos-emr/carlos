/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.prescript;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A page that prints a floating-point dose directly shows a dose of 1 as "1.0" and ten million as
 * "1.0E7": {@code <%= rx.getTakeMin() %>} and {@code ${fav.takeMin}} both go through
 * {@code Float.toString}/{@code Double.toString}. ISMP Canada's <i>Do Not Use</i> list bans the
 * trailing zero, which is read as ten times the dose. Pages print the text
 * {@link io.github.carlos_emr.carlos.utility.DoseText} writes instead (#6185).
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("Dose text in JSP pages")
class RxDoseTextJspRegressionUnitTest {

    private static final Path WEBAPP = Path.of("src/main/webapp");
    private static final Path EDIT_FAVORITES = WEBAPP.resolve("WEB-INF/jsp/rx/EditFavorites2.jsp");
    private static final Path CARLOSRX_EDIT_FAVORITES = WEBAPP.resolve("WEB-INF/jsp/carlosrx/EditFavorites2.jsp");
    private static final Path COPY_FAVORITES = WEBAPP.resolve("WEB-INF/jsp/rx/CopyFavorites2.jsp");
    private static final Path CARLOSRX_COPY_FAVORITES = WEBAPP.resolve("WEB-INF/jsp/carlosrx/CopyFavorites2.jsp");
    private static final Path WRITE_SCRIPT = WEBAPP.resolve("WEB-INF/jsp/rx/WriteScript.jsp");
    private static final Path PREVENTION_REVIEW = WEBAPP.resolve("WEB-INF/jsp/prevention/review.jsp");
    private static final Path EDIT_FAVORITES_ASSEMBLER = Path.of(
            "src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxEditFavoritesViewModelAssembler.java");
    private static final Path EDIT_FAVORITES_VIEW_MODEL = Path.of(
            "src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxEditFavoritesViewModel.java");
    private static final Path COPY_FAVORITES_ASSEMBLER = Path.of(
            "src/main/java/io/github/carlos_emr/carlos/prescript/web/CopyFavoritesViewModelAssembler.java");
    private static final Path COPY_FAVORITES_VIEW_MODEL = Path.of(
            "src/main/java/io/github/carlos_emr/carlos/prescript/web/CopyFavoritesViewModel.java");
    private static final Path WRITE_SCRIPT_ASSEMBLER = Path.of(
            "src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScriptViewModelAssembler.java");
    private static final Path WRITE_SCRIPT_VIEW_MODEL = Path.of(
            "src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScriptViewModel.java");

    /** {@code <%= anything.getTakeMin() %>}: the float getter printed with nothing around it. */
    private static final Pattern RAW_SCRIPTLET_DOSE =
            Pattern.compile("<%=\\s*[\\w.()\\[\\]]*\\.getTakeM(?:in|ax)\\(\\)\\s*%>");

    /** {@code ${anything.takeMin}}: the float property printed with nothing around it. */
    private static final Pattern RAW_EL_DOSE =
            Pattern.compile("[$#]\\{\\s*[\\w.\\[\\]]*\\.takeM(?:in|ax)\\s*}");

    private static final Pattern JSP_COMMENT = Pattern.compile("<%--.*?--%>", Pattern.DOTALL);

    /**
     * Matches that are {@code String}-typed view-model properties populated from {@code DoseText} or
     * {@code getTakeMinString()}/{@code getTakeMaxString()} (each verified by a dedicated test below).
     */
    private static final Set<String> TEXT_TYPED = Set.of(
            "WEB-INF/jsp/rx/WriteScript.jsp: ${writeScriptView.takeMin}",
            "WEB-INF/jsp/rx/WriteScript.jsp: ${writeScriptView.takeMax}",
            "WEB-INF/jsp/rx/CopyFavorites2.jsp: ${fav.takeMin}",
            "WEB-INF/jsp/rx/CopyFavorites2.jsp: ${fav.takeMax}",
            "WEB-INF/jsp/carlosrx/CopyFavorites2.jsp: ${fav.takeMin}",
            "WEB-INF/jsp/carlosrx/CopyFavorites2.jsp: ${fav.takeMax}");

    private static String page(Path jsp) throws IOException {
        // Commented-out markup is never rendered, so it is not a page that prints a dose.
        return JSP_COMMENT.matcher(Files.readString(jsp, StandardCharsets.UTF_8)).replaceAll("");
    }

    @Test
    @DisplayName("should print the favourite's dose as dose text in the favourites editor")
    void shouldPrintDoseText_inEditFavorites() throws IOException {
        String assembler = Files.readString(EDIT_FAVORITES_ASSEMBLER, StandardCharsets.UTF_8);
        String viewModel = Files.readString(EDIT_FAVORITES_VIEW_MODEL, StandardCharsets.UTF_8);
        String rxJsp = page(EDIT_FAVORITES);
        String carlosRxJsp = page(CARLOSRX_EDIT_FAVORITES);

        assertThat(assembler)
                .doesNotContain("fav.getTakeMin()", "fav.getTakeMax()")
                .contains("fav.getTakeMinString()", "fav.getTakeMaxString()");
        assertThat(viewModel).contains("String takeMin,", "String takeMax,");
        for (String jsp : List.of(rxJsp, carlosRxJsp)) {
            assertThat(jsp)
                    .doesNotContain("<%= f.getTakeMin() %>", "<%= f.getTakeMax() %>")
                    .contains("value=\"${carlos:forHtmlAttribute(fav.takeMin)}\"")
                    .contains("value=\"${carlos:forHtmlAttribute(fav.takeMax)}\"");
        }
    }

    @Test
    @DisplayName("should print the shared favourite's dose as dose text on the copy page")
    void shouldPrintDoseText_inCopyFavorites() throws IOException {
        String assembler = Files.readString(COPY_FAVORITES_ASSEMBLER, StandardCharsets.UTF_8);
        String viewModel = Files.readString(COPY_FAVORITES_VIEW_MODEL, StandardCharsets.UTF_8);
        String rxJsp = page(COPY_FAVORITES);
        String carlosRxJsp = page(CARLOSRX_COPY_FAVORITES);

        assertThat(assembler)
                .contains("DoseText.of((float) fav.getTakeMin())")
                .contains("DoseText.of((float) fav.getTakeMax())");
        assertThat(viewModel).contains("String takeMin,", "String takeMax,");
        for (String jsp : List.of(rxJsp, carlosRxJsp)) {
            assertThat(jsp)
                    .contains("<carlos:encode value=\"${fav.takeMin}\"/>")
                    .contains("<carlos:encode value=\"${fav.takeMax}\"/>");
        }
    }

    @Test
    @DisplayName("should print the immunization dose as dose text on the submission review page")
    void shouldPrintDoseText_inPreventionReview() throws IOException {
        String assembler = Files.readString(Path.of(
                        "src/main/java/io/github/carlos_emr/carlos/prevention/web/DhirReviewViewModelAssembler.java"),
                StandardCharsets.UTF_8);
        String jsp = page(PREVENTION_REVIEW);

        assertThat(assembler)
                .doesNotContain("getDoseQuantity().getValue().toString()")
                .contains("return DoseText.of(i.getDoseQuantity().getValue());");
        assertThat(jsp).contains("<carlos:encode value=\"${imm.doseQty}\"/>");
    }

    @Test
    @DisplayName("should fill the legacy editor's text-typed take fields from the dose text")
    void shouldFillTextTypedTakeFields_fromDoseTextInWriteScript() throws IOException {
        // The exemption above holds only while the view model is filled from the dose text.
        String assembler = Files.readString(WRITE_SCRIPT_ASSEMBLER, StandardCharsets.UTF_8);
        String viewModel = Files.readString(WRITE_SCRIPT_VIEW_MODEL, StandardCharsets.UTF_8);
        String jsp = page(WRITE_SCRIPT);

        assertThat(assembler)
                .contains("thisForm.setTakeMin(rx.getTakeMinString());")
                .contains("thisForm.setTakeMax(rx.getTakeMaxString());");
        assertThat(viewModel).contains("String takeMin,", "String takeMax,");
        assertThat(jsp)
                .doesNotContain("getTakeMin()", "getTakeMax()")
                .contains("value=\"${carlos:forHtmlAttribute(writeScriptView.takeMin)}\"")
                .contains("value=\"${carlos:forHtmlAttribute(writeScriptView.takeMax)}\"");
    }

    @Test
    @DisplayName("should null-coalesce nullable repeat counts on DisplayRxRecord.jsp")
    void shouldNotPrintNullRepeat_inDisplayRxRecord() throws IOException {
        String jsp = page(WEBAPP.resolve("WEB-INF/jsp/common/rxRecordDetails.jspf"));
        String assembler = Files.readString(Path.of(
                "src/main/java/io/github/carlos_emr/carlos/prescript/web/RxRecordDetailsViewModelAssembler.java"),
                StandardCharsets.UTF_8);

        assertThat(jsp)
                .doesNotContain("<td><%= drug.getRepeat() %>")
                .contains("<carlos:encode value=\"${rxRecordDetails.repeats}\" context=\"html\"/>");
        assertThat(assembler)
                .contains("drug.getRepeat() != null ? String.valueOf(drug.getRepeat()) : \"\"");
    }

    @Test
    @DisplayName("should not print a floating-point dose directly in any page")
    void shouldNotPrintFloatDoseDirectly_inAnyPage() throws IOException {
        List<String> offenders = new ArrayList<>();
        try (Stream<Path> files = Files.walk(WEBAPP)) {
            for (Path file : (Iterable<Path>) files.filter(RxDoseTextJspRegressionUnitTest::isPage)::iterator) {
                String content = page(file);
                for (Pattern pattern : List.of(RAW_SCRIPTLET_DOSE, RAW_EL_DOSE)) {
                    Matcher matcher = pattern.matcher(content);
                    while (matcher.find()) {
                        String found = WEBAPP.relativize(file).toString().replace('\\', '/') + ": " + matcher.group();
                        if (!TEXT_TYPED.contains(found)) {
                            offenders.add(found);
                        }
                    }
                }
            }
        }

        assertThat(offenders)
                .as("pages that print takeMin/takeMax as a raw float; print DoseText or getTakeMinString() instead")
                .isEmpty();
    }

    private static boolean isPage(Path file) {
        String name = file.getFileName().toString();
        return Files.isRegularFile(file)
                && (name.endsWith(".jsp") || name.endsWith(".jspf") || name.endsWith(".tag"));
    }
}
