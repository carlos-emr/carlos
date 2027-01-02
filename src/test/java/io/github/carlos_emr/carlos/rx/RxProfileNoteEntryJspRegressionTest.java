/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.rx;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The drug profile row of a Note (Rx page ▸ Note). A note has no name, brand or identifier, so the static
 * script its created date, start date and text linked to matched nothing and opened empty. Each of those three
 * cells is now one {@code <a>} with the same id and colour on every row; only rows other than a Note's get its
 * href, which is unchanged. One element per cell keeps the page's ids unique, and the page's scripts (Delete,
 * Discontinue) still find each cell by id and strike or read it.
 */
@DisplayName("Rx drug profile row for a Note")
@Tag("unit")
@Tag("rx")
@Tag("regression")
class RxProfileNoteEntryJspRegressionTest {

    private static final Path LIST_DRUGS_JSP = Path.of("src/main/webapp/WEB-INF/jsp/rx/ListDrugs.jsp");
    private static final Path ASSEMBLER = Path.of(
            "src/main/java/io/github/carlos_emr/carlos/prescript/web/MedicationListViewModelAssembler.java");
    private static final String NOTE_ROW = "boolean noteRow = Boolean.TRUE.equals(prescriptDrug.isCustomNote());";
    private static final String LINK_GUARD = "localRow && !noteRow";
    private static final String LINKED_WHEN = "<c:when test=\"${row.linkedToStaticScript}\">";
    private static final String STATIC_SCRIPT = "${pageContext.request.contextPath}/rx/ViewStaticScript2?demographicNo="
            + "${carlos:forUriComponent(row.ownerDemographicNo)}"
            + "&amp;regionalIdentifier=${carlos:forUriComponent(row.regionalIdentifier)}"
            + "&amp;cn=${carlos:forUriComponent(row.customName)}"
            + "&amp;bn=${carlos:forUriComponent(row.brandName)}";
    private static final String ATC = "&amp;atc=${carlos:forUriComponent(row.atc)}";
    private static final String ID_SUFFIX = "${carlos:forHtmlAttribute(row.drugId)}";
    private static final String STYLE_CLASS = "class=\"${carlos:forHtmlAttribute(row.styleClasses)}\"";

    /** The row's three cells that open the static script: the href each has on linked rows and its id prefix. */
    enum Cell {
        CREATED("createDate_", STATIC_SCRIPT + ATC, "<carlos:encode value=\"${row.createDate}\"/>"),
        START("rxDate_", STATIC_SCRIPT, "<carlos:encode value=\"${row.startDate}\"/>"),
        TEXT_CELL("prescrip_", STATIC_SCRIPT + ATC, "<carlos:encode value=\"${row.fullOutline}\"/>");

        final String id;
        final String href;
        final String body;

        Cell(String id, String href, String body) {
            this.id = id;
            this.href = href;
            this.body = body;
        }
    }

    /** The {@code <c:choose>} block enclosing the cell's linked and unlinked {@code <a>} elements. */
    private static String chooseBlock(Cell cell) {
        String idAttr = "id=\"" + cell.id + ID_SUFFIX + "\"";
        int firstId = source.indexOf(idAttr);
        assertThat(firstId).as("%s is an <a> element", cell).isPositive();
        int chooseStart = source.lastIndexOf("<c:choose>", firstId);
        assertThat(chooseStart).as("%s is enclosed in <c:choose>", cell).isNotNegative();
        int chooseEnd = source.indexOf("</c:choose>", firstId);
        assertThat(chooseEnd).as("%s closes </c:choose>", cell).isPositive();
        return source.substring(chooseStart, chooseEnd + "</c:choose>".length());
    }

    /** The linked branch ({@code <c:when test="${row.linkedToStaticScript}">}) for local non-Note rows. */
    private static String linkedBranch(Cell cell) {
        String block = chooseBlock(cell);
        int start = block.indexOf(LINKED_WHEN);
        assertThat(start).as("%s guards its static script link on row.linkedToStaticScript", cell).isPositive();
        int end = block.indexOf("</c:when>", start);
        assertThat(end).isPositive();
        return block.substring(start + LINKED_WHEN.length(), end);
    }

    /** The unlinked branch ({@code <c:otherwise>}) rendered for Note and non-local rows. */
    private static String otherwiseBranch(Cell cell) {
        String block = chooseBlock(cell);
        int start = block.indexOf("<c:otherwise>");
        assertThat(start).as("%s has an unlinked <c:otherwise> branch", cell).isPositive();
        int end = block.indexOf("</c:otherwise>", start);
        assertThat(end).isPositive();
        return block.substring(start + "<c:otherwise>".length(), end);
    }

    private static String source;
    private static String assemblerSource;

    @BeforeAll
    static void readPage() throws IOException {
        source = Files.readString(LIST_DRUGS_JSP, StandardCharsets.UTF_8);
        assemblerSource = Files.readString(ASSEMBLER, StandardCharsets.UTF_8);
    }

    @ParameterizedTest
    @EnumSource(Cell.class)
    @DisplayName("should render each cell as one element, whatever the row")
    void shouldRenderOneElement_forEveryRow(Cell cell) {
        String idAttr = "id=\"" + cell.id + ID_SUFFIX + "\"";
        assertThat(assemblerSource).contains(NOTE_ROW, LINK_GUARD);
        assertThat(source.split(java.util.regex.Pattern.quote(idAttr), -1))
                .as("%s's id appears only in its two mutually exclusive <c:choose> branches", cell).hasSize(3);
        assertThat(linkedBranch(cell)).contains("<a " + idAttr, STYLE_CLASS, cell.body);
        assertThat(otherwiseBranch(cell)).contains("<a " + idAttr, STYLE_CLASS, cell.body);
    }

    @ParameterizedTest
    @EnumSource(Cell.class)
    @DisplayName("should keep the local medication link to its static script unchanged")
    void shouldKeepHrefUnchanged_onOtherRows(Cell cell) {
        assertThat(linkedBranch(cell)).contains("href=\"" + cell.href + "\"");
    }

    @ParameterizedTest
    @EnumSource(Cell.class)
    @DisplayName("should give a Note row's cell no href, keeping its id and colour")
    void shouldOmitHref_onNoteRow(Cell cell) {
        String noteBranch = otherwiseBranch(cell);

        // Same id and colour, so the page's scripts (Delete, Discontinue) still find and strike it.
        assertThat(noteBranch)
                .contains("<a id=\"" + cell.id + ID_SUFFIX + "\"")
                .contains(STYLE_CLASS)
                .doesNotContain("href")
                .doesNotContain("ViewStaticScript2");
    }
}
