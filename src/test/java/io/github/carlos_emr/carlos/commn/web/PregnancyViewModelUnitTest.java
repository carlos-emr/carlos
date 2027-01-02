/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.web;

import io.github.carlos_emr.carlos.commn.model.Episode;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link PregnancyListViewModel} and {@link PregnancyFormViewModel}.
 *
 * @since 2027-01-01
 */
@Tag("unit")
@DisplayName("Pregnancy view models")
class PregnancyViewModelUnitTest {

    private static final Path JSP_ROOT = Path.of("src/main/webapp/WEB-INF/jsp/pregnancy");

    @Test
    void shouldBuildListViewModel_withAddChoicesWhenWritable() {
        Episode current = episode(7, "Normal", "Current", "2026-01-02", null, "FAKE note");

        PregnancyListViewModel model = PregnancyListViewModel.of("/carlos", 101, true, true, List.of(current));

        assertThat(model.demographicNo()).isEqualTo("101");
        assertThat(model.saved()).isTrue();
        assertThat(model.canWrite()).isTrue();
        assertThat(model.addChoices()).extracting(PregnancyListViewModel.AddChoice::url)
                .containsExactly(
                        "/carlos/PregnancyNew?demographicNo=101&code=72892002",
                        "/carlos/PregnancyNew?demographicNo=101&code=47200007",
                        "/carlos/PregnancyNew?demographicNo=101&code=16356006",
                        "/carlos/PregnancyNew?demographicNo=101&code=34801009");
        assertThat(model.episodes()).singleElement().satisfies(row -> {
            assertThat(row.id()).isEqualTo("7");
            assertThat(row.description()).isEqualTo("Normal");
            assertThat(row.status()).isEqualTo("Current");
            assertThat(row.startDate()).isEqualTo("2026-01-02");
            assertThat(row.endDate()).isEmpty();
            assertThat(row.url()).isEqualTo("/carlos/PregnancyEdit?demographicNo=101&episodeId=7");
        });
    }

    @Test
    void shouldOmitAddChoices_whenReadOnly() {
        PregnancyListViewModel model = PregnancyListViewModel.of("/carlos", 101, false, false, null);

        assertThat(model.saved()).isFalse();
        assertThat(model.canWrite()).isFalse();
        assertThat(model.addChoices()).isEmpty();
        assertThat(model.episodes()).isEmpty();
    }

    @Test
    void shouldBuildNewFormViewModel_withGuardTokenAndCreateAddress() {
        PregnancyFormViewModel model = PregnancyFormViewModel.forNew(
                "/carlos", 101, true, "72892002", "Normal", "2026-01-02", "token-123");

        assertThat(model.creating()).isTrue();
        assertThat(model.editable()).isTrue();
        assertThat(model.actionUrl()).isEqualTo("/carlos/PregnancyCreate");
        assertThat(model.historyUrl()).isEqualTo("/carlos/Pregnancy?demographicNo=101");
        assertThat(model.formSubmissionParameter()).isEqualTo(FormSubmissionGuard.PARAMETER);
        assertThat(model.formSubmissionToken()).isEqualTo("token-123");
        assertThat(model.code()).isEqualTo("72892002");
        assertThat(model.episodeId()).isEmpty();
    }

    @Test
    void shouldBuildEditableEpisodeViewModel_withTodayAsDefaultEndDate() {
        Episode current = episode(7, "High Risk", "Current", "2026-01-02", null, "Literal <script> & ' notes");

        PregnancyFormViewModel model = PregnancyFormViewModel.forEpisode("/carlos", 101, true, current);

        assertThat(model.creating()).isFalse();
        assertThat(model.editable()).isTrue();
        assertThat(model.actionUrl()).isEqualTo("/carlos/PregnancyComplete");
        assertThat(model.endDate()).isEqualTo(LocalDate.now(ZoneId.systemDefault()).toString());
        assertThat(model.notes()).isEqualTo("Literal <script> & ' notes");
        assertThat(model.episodeId()).isEqualTo("7");
    }

    @Test
    void shouldBuildReadOnlyEpisodeViewModel_whenCompleted() {
        Episode completed = episode(9, "Normal", "Complete", "2026-01-02", "2026-02-03", null);

        PregnancyFormViewModel model = PregnancyFormViewModel.forEpisode("/carlos", 101, true, completed);

        assertThat(model.creating()).isFalse();
        assertThat(model.editable()).isFalse();
        assertThat(model.endDate()).isEqualTo("2026-02-03");
        assertThat(model.notes()).isEmpty();
    }

    @Test
    void shouldContainNoScriptletsOrImports_inPregnancyPages() throws IOException {
        for (String name : List.of("list.jsp", "form.jsp")) {
            String content = Files.readString(JSP_ROOT.resolve(name), StandardCharsets.UTF_8);
            assertThat(content).as(name)
                    .contains("<carlos:scriptPolicy/>")
                    .doesNotContain("<%=")
                    .doesNotContain("<% ")
                    .doesNotContain("<%!")
                    .doesNotContain("import=");
        }
    }

    private static Episode episode(
            int id, String description, String status, String startDate, String endDate, String notes) {
        Episode episode = new Episode();
        episode.setId(id);
        episode.setDescription(description);
        episode.setStatus(status);
        episode.setStartDateStr(startDate);
        if (endDate != null) {
            episode.setEndDateStr(endDate);
        }
        episode.setNotes(notes);
        return episode;
    }
}
