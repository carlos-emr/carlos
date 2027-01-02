/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import io.github.carlos_emr.carlos.phone.PhoneFields;
import io.github.carlos_emr.carlos.phone.PhoneStorageState;
import io.github.carlos_emr.carlos.phone.PhoneStorageStateTestSupport;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow;
import io.github.carlos_emr.carlos.phone.review.PhoneReviewViewModel.ListName;
import io.github.carlos_emr.carlos.phone.review.PhoneReviewViewModel.Query;
import io.github.carlos_emr.carlos.phone.review.PhoneReviewViewModel.Row;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

@Tag("unit")
@ResourceLock(PhoneStorageStateTestSupport.LOCK)
class PhoneReviewViewModelAssemblerUnitTest {
    private final PhoneReviewDao.Reader db = mock(PhoneReviewDao.Reader.class);

    private PhoneReviewViewModelAssembler list(ListName name, boolean allowed) throws Exception {
        when(db.chartsAllowed(anyString(), anyString(), any())).thenReturn(allowed);
        return new PhoneReviewViewModelAssembler(new Query(name, 1, false, true, false, null, null),
                true, allowed, id -> allowed, db);
    }

    @AfterEach void resetState() {
        PhoneStorageStateTestSupport.reset();
    }

    @Test void shouldGroupByValue_withoutCombiningDifferentRestrictedReasons() throws Exception {
        var field = PhoneFields.contact().getFirst();
        for (boolean allowed : new boolean[]{true, false}) {
            var page = list(ListName.toReview, allowed);
            page.live(field, "1", "+2505551234", null);
            page.live(field, "2", "+2505551234", null);
            page.live(field, "3", "+16045551234;ext=7785550000", null);
            page.live(field, "4", "+16045550100", null);
            page.live(field, "5", "  ", null);
            var rows = page.finish(null).rows();
            assertThat(rows).extracting(Row::count).containsExactly(2L, 1L);
            assertThat(rows).extracting(Row::reason).containsExactly("phone.review.range", "phone.review.extension");
            assertThat(rows.getFirst().before()).isEqualTo(allowed ? "+2505551234" : null);
        }
    }

    @Test void shouldNeverLeakAnAdjacentXmlValueOrSparseClinicEntry() throws Exception {
        var page = list(ListName.typosFixed, true);
        page.archive(1, new PhoneOriginalRow(null, "form", "typo-fixed", "provider", "comments", "11",
                "<other>PRIVATE</other><xml_p_cell>604=5550100</xml_p_cell>",
                "<other>PRIVATE</other><xml_p_cell>+16045550100</xml_p_cell>", "A",
                "{\"tags\":[{\"tag\":\"xml_p_cell\",\"fix\":\"A\"}]}"), "");
        page.archive(2, new PhoneOriginalRow(null, "form", "typo-fixed", "clinic", "clinic_delim_phone", "13",
                "PRIVATE||604=5550102", "PRIVATE||+16045550102", "A",
                "{\"entries\":[{\"entry\":3,\"fix\":\"B\"}]}"), "");
        var rows = page.finish(null).rows();
        assertThat(rows).extracting(Row::field).containsExactly("xml_p_cell", "clinic_delim_phone [3]");
        assertThat(rows).extracting(Row::before).containsExactly("604=5550100", "604=5550102");
        assertThat(rows).extracting(Row::after).containsExactly("+16045550100", "+16045550102");
        assertThat(rows).extracting(Row::detail).containsExactly("A", "B");
    }

    @Test void shouldHideAllPatientAndProviderArchiveMaterial() throws Exception {
        var page = list(ListName.typosFixed, false);
        page.archive(1, new PhoneOriginalRow(null, "form", "typo-fixed", "provider", "comments", "11",
                "<xml_p_cell>secret</xml_p_cell>", "<xml_p_cell>edited</xml_p_cell>", "D",
                "{\"entries\":[{\"tag\":\"xml_p_cell\",\"fix\":\"D\"}]}"), "");
        page.archive(2, new PhoneOriginalRow(null, "form", "typo-fixed", "demographic", "phone", "12",
                "original", "edited", "D", "{}"), "");
        assertThat(page.finish(null).rows()).hasSize(2).allSatisfy(row -> {
            assertThat(row.hidden()).isTrue();
            assertThat(row.before()).isNull();
            assertThat(row.after()).isNull();
            assertThat(row.detail()).isNull();
            assertThat(row.id()).isNull();
            assertThat(row.reason()).isEqualTo("phone.review.typosFixed");
        });
        verifyNoInteractions(db);
    }

    @Test void shouldUseTheArchivedAreaCodeWhenReplayingMovedNotes() throws Exception {
        var page = list(ListName.notesMoved, true);
        page.archive(1, new PhoneOriginalRow(1L, "migration", "text-moved", "demographic", "phone", "1",
                "555-0100 (mom)", "+16045550100", null, "{\"completed\":true}"), "");
        assertThat(page.finish(null).rows().getFirst().detail()).contains("mom").doesNotContain("555-0100");
    }

    @ParameterizedTest
    @EnumSource(value = ListName.class, names = {"rangeUnrecognised", "plainAmbiguous", "multipleMarked",
            "extensionDiffers", "leftoverDropped", "extensionAtLimit"})
    void shouldReadAllSixWorthALookFlags(ListName name) throws Exception {
        var page = list(name, true);
        page.archive(1, new PhoneOriginalRow(1L, "migration", "noted", "demographic", "phone", "1",
                "old", "new", null, "{\"" + name.name() + "\":true}"), "");
        assertThat(page.finish(null).rows()).extracting(Row::id).containsExactly("1");
    }

    @Test void shouldLimitCorrectionLinksToPublicHttpsUrls() throws Exception {
        var page = list(ListName.corrected, true);
        for (String url : new String[]{"https://example.org/clinic", "javascript:alert(1)", "//example.org"}) {
            page.archive(1, new PhoneOriginalRow(1L, "migration", "corrected", "billingreferral", "phone", "1",
                    "old", "new", null, "{\"source\":\"" + url + "\"}"), "");
        }
        assertThat(page.finish(null).rows()).extracting(Row::source).containsExactly("https://example.org/clinic", null, null);
    }

    @Test void shouldProjectOnlyInventoryAndAggregateCountsFromRunDetails() throws Exception {
        var run = new PhoneOriginalRow(null, "operator-command", "run", "*", "*", "*", null, null, null, """
                {"changed":5,"byFix":{"B":1},"byField":[{"table":"clinic","field":"clinic_phone","kind":"converted","count":4}],
                  "clinicSqlFindings":[{"kind":"sql","id":"12","name":"Directory","column":"provider.phone","sql":"SECRET"}]}
                """);
        var counts = list(ListName.conversion, false);
        counts.archive(9, run, "2026-12-10");
        assertThat(counts.finish(null).rows()).extracting(Row::count).containsExactly(5L, 4L, 1L);
        var reports = list(ListName.clinicSql, false);
        reports.archive(9, run, "2026-12-10");
        assertThat(reports.finish(null).rows()).extracting(Row::before).containsExactly("Directory");
    }

    @Test void shouldUseTheSameWaitingCountAsTheMenu() throws Exception {
        PhoneStorageStateTestSupport.reset();
        assertThat(list(ListName.conversion, false).finish(null).noRun()).isTrue();
        PhoneStorageStateTestSupport.set(PhoneStorageState.Status.VALUES_WAITING, 18);
        var model = list(ListName.toReview, true).finish(null);
        assertThat(model.waiting()).isEqualTo(18);
        assertThat(model.noRun()).isFalse();
        String menu = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/administration/leftNav.jspf"));
        String assembler = Files.readString(
                Path.of("src/main/java/io/github/carlos_emr/carlos/admin/web/AdministrationIndexViewModelAssembler.java"));
        assertThat(assembler).containsSubsequence(
                "new AdministrationIndexViewModel(",
                "canSeeSystemManagement,",
                "PhoneStorageState.waitingCount(),");
        assertThat(menu).contains(
                "<c:if test=\"${page.phoneWaiting gt 0}\">(<carlos:encode value=\"${page.phoneWaiting}\"/>)</c:if>",
                "/admin/phoneReview\"");
    }

    @Test void shouldEncodeAllArchiveTextAndLinks() throws Exception {
        var page = list(ListName.notesMoved, true);
        page.archive(1, new PhoneOriginalRow(null, "machine", "text-moved", "demographic", "phone", "2",
                "<script>", "", null, null), "");
        assertThat(page.finish(null).rows().getFirst().detail()).isEqualTo("<script>");
        String jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/admin/phoneReview.jsp"));
        assertThat(jsp).contains("<carlos:encode value=\"${row.before()}\"/>",
                "<carlos:encode value=\"${row.after()}\"/>",
                "<carlos:encode value=\"${row.detail()}\"/>",
                "<carlos:encode value='${row.source()}' context='htmlAttribute'/>");
    }
}
