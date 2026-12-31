/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.casemgmt.dao;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteExt;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.web.NoteDisplayLocal;
import io.github.carlos_emr.carlos.commn.dao.CaseManagementIssueNotesDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.webserv.rest.to.model.NoteTo1;
import org.hibernate.Hibernate;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestReporter;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TimelineNoteDaoIntegrationTest extends CaseManagementNoteDaoBaseIntegrationTest {
    private static final String PATIENT = "967911";
    private static final String FIRST = "t67A01";
    private static final String SECOND = "t67B02";
    @Autowired private CaseManagementIssueNotesDao issueReader;

    @BeforeEach
    void addEditors() {
        for (String number : List.of(FIRST, SECOND)) {
            entityManager.createNativeQuery("insert into provider (provider_no, first_name, last_name, provider_type, sex, specialty, status) "
                    + "values (:number, 'Synthetic', 'Timeline', 'doctor', 'M', 'GP', '1')").setParameter("number", number).executeUpdate();
        }
    }

    private CaseManagementNote note(String uuid, String provider) {
        var note = new CaseManagementNote();
        note.setDemographic_no(PATIENT);
        note.setProviderNo(provider);
        note.setNote("Synthetic timeline note");
        note.setHistory("");
        note.setSigning_provider_no("");
        note.setProgram_no("0");
        note.setReporter_caisi_role("0");
        note.setReporter_program_team("");
        note.setObservation_date(new Date());
        note.setUuid(uuid);
        caseManagementNoteDAO.saveNote(note);
        if (uuid == null) {
            // Model an existing legacy row. New notes receive a UUID on first save.
            note.setUuid(null);
        }
        return note;
    }

    private static List<String> editors(List<Provider> providers) {
        return providers.stream().map(Provider::getProviderNo).toList();
    }

    private CaseManagementIssue linkedIssue(String code) {
        var definition = createIssue(code, "Synthetic timeline issue");
        var issue = new CaseManagementIssue();
        issue.setDemographic_no(Integer.valueOf(PATIENT));
        issue.setIssue_id(definition.getId());
        issue.setType("system");
        issue.setProgram_id(0);
        issue.setUpdate_date(new Date());
        entityManager.persist(issue);
        return issue;
    }

    @Test
    void shouldFetchOnlyDisplayAssociations_whenNotesAndIssuesAreDetached() {
        var linked = note("tl-detach", FIRST);
        var issue = linkedIssue("TLD");
        linked.getIssues().add(issue);
        var missing = note("tl-missing", "t67x99");
        var blank = note("tl-blank", "");
        entityManager.flush();
        entityManager.clear();

        var raw = entityManager.find(CaseManagementNote.class, linked.getId());
        assertThat(Hibernate.isInitialized(raw.getIssues())).isFalse();
        assertThat(Hibernate.isInitialized(raw.getExtend())).isFalse();
        assertThat(raw.getProvider()).isNull();
        var rawLink = entityManager.find(CaseManagementIssue.class, issue.getId());
        assertThat(Hibernate.isInitialized(rawLink.getIssue())).isFalse();
        Hibernate.initialize(rawLink.getIssue());
        entityManager.clear();
        assertThat(Issue.copyOf(rawLink.getIssue()).getCode()).isEqualTo("TLD");

        var detail = caseManagementNoteDAO.getNote(linked.getId());
        entityManager.clear();
        assertThat(detail.getProviderName()).contains("Timeline");
        assertThat(detail.getAuditString()).contains("Synthetic timeline issue");
        var response = new NoteTo1();
        response.setIssues(detail.getIssues());
        var json = new ObjectMapper().valueToTree(response);
        assertThat(json.at("/issues/0/issue/code").asText()).isEqualTo("TLD");
        assertThat(json.at("/issues/0/notes").isNull()).isTrue();
        assertThat(Hibernate.isInitialized(detail.getExtend())).isFalse();

        var issues = caseManagementIssueDAO.getIssuesByDemographic(PATIENT);
        entityManager.clear();
        assertThat(issues).singleElement().satisfies(i -> assertThat(i.getIssue().getCode()).isEqualTo("TLD"));
        var forDisplay = issueReader.getNoteIssues(linked.getId().intValue());
        entityManager.clear();
        assertThat(forDisplay).singleElement().satisfies(i -> assertThat(i.getIssue().getCode()).isEqualTo("TLD"));
        var duplicate = new NoteDisplayLocal(null, detail, List.of(forDisplay.getFirst(), forDisplay.getFirst()));
        assertThat(duplicate.getIssueDescriptions()).containsExactly("Synthetic timeline issue");

        var notes = caseManagementNoteDAO.getNotesByDemographic(PATIENT);
        entityManager.clear();
        assertThat(notes).hasSize(3);
        assertThat(notes).filteredOn(n -> n.getId().equals(missing.getId())).singleElement().satisfies(n -> {
            assertThat(n.getProviderName()).isEqualTo("DELETED");
            assertThat(n.getProviderNo()).isEqualTo("t67x99");
        });
        assertThat(notes).filteredOn(n -> n.getId().equals(blank.getId())).singleElement()
                .satisfies(n -> assertThat(n.getProviderName()).isEqualTo("UNKNOWN"));
        assertThat(notes).filteredOn(n -> n.getId().equals(linked.getId())).singleElement()
                .satisfies(n -> assertThat(n.getAuditString()).contains("Synthetic timeline issue"));
    }

    @Test
    void shouldKeepIssueLinks_whenNoteIdsSpanMultipleBatches() {
        var first = note("tl-batch-first", FIRST);
        var second = note("tl-batch-second", SECOND);
        var issue = linkedIssue("TLBATCH");
        second.getIssues().add(issue);
        entityManager.flush();
        entityManager.clear();

        // Place the linked note in the second batch. Duplicates must not repeat results.
        List<Long> ids = new ArrayList<>();
        ids.add(first.getId());
        for (long id = -1; id > -500; id--) ids.add(id);
        ids.add(second.getId());
        ids.add(first.getId());
        ids.add(second.getId());
        var links = issueReader.getNoteIssuesByNoteIds(ids.stream().map(Long::intValue).toList());
        assertThat(links).containsOnlyKeys(second.getId().intValue());
        assertThat(links.get(second.getId().intValue())).extracting(CaseManagementIssue::getId)
                .containsExactly(issue.getId());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldFetchActiveNoteExtensionsWithoutSecondarySelects_whenFilteringIssues(boolean multiple) {
        var first = linkedIssue("TLA1");
        var second = linkedIssue("TLA2");
        String[] selected = multiple
                ? new String[]{String.valueOf(first.getIssue_id()), String.valueOf(second.getIssue_id())}
                : new String[]{String.valueOf(first.getIssue_id())};
        var expected = new ArrayList<Long>();
        var previous = note("tl-active-0", FIRST);
        previous.getIssues().add(first);
        for (int i = 0; i < 20; i++) {
            var current = note("tl-active-" + i, SECOND);
            current.setPosition(i + 1);
            current.getIssues().add(first);
            current.getIssues().add(second);
            expected.add(current.getId());
            for (String value : List.of("older", "newer")) {
                var extension = new CaseManagementNoteExt();
                extension.setNoteId(current.getId());
                extension.setKeyVal("timeline-test");
                extension.setValue(value);
                entityManager.persist(extension);
            }
        }
        var empty = note("tl-active-empty", FIRST);
        empty.setPosition(21);
        empty.getIssues().add(second);
        if (multiple) expected.add(empty.getId());
        entityManager.flush();
        entityManager.clear();

        var stats = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        boolean wasEnabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            stats.clear();
            var notes = caseManagementNoteDAO.getActiveNotesByDemographic(PATIENT, selected);
            entityManager.clear();
            assertThat(notes).extracting(CaseManagementNote::getId).containsExactlyElementsOf(expected);
            for (var current : notes) {
                if (current.getId().equals(empty.getId())) {
                    assertThat(current.getExtend()).isEmpty();
                } else {
                    assertThat(current.getIssues()).extracting(link -> link.getIssue().getCode())
                            .containsExactlyInAnyOrder("TLA1", "TLA2");
                    assertThat(current.getProvider().getLastName()).isEqualTo("Timeline");
                    assertThat(current.getExtend()).extracting(CaseManagementNoteExt::getValue)
                            .containsExactlyInAnyOrder("older", "newer");
                }
            }
            assertThat(stats.getCollectionStatistics(CaseManagementNote.class.getName() + ".extend")
                    .getFetchCount()).isZero();
            assertThat(stats.getPrepareStatementCount()).as("note bodies and one issue batch").isLessThanOrEqualTo(2);
        } finally {
            stats.setStatisticsEnabled(wasEnabled);
        }
    }

    @Test
    void shouldOrderTimelineRowsByIdWhenUpdateDatesAreTied() {
        var first = note(null, FIRST);
        var second = note("", FIRST);
        var third = note("  ", FIRST);
        Date tied = new Date();
        for (var row : List.of(first, second, third)) {
            row.setUpdate_date(tied);
            row.setObservation_date(tied);
        }
        entityManager.flush();
        entityManager.clear();

        assertThat(caseManagementNoteDAO.getRawNoteInfoMapByDemographic(PATIENT))
                .extracting(row -> row.get("id"))
                .containsExactly(third.getId(), second.getId(), first.getId());
    }

    @Test
    void shouldPreserveEditorsAndIssuesForTwentyNotes_withBoundedPageQueries() {
        var issue = linkedIssue("TL67");
        var page = new ArrayList<CaseManagementNote>();
        for (int index = 0; index < 20; index++) {
            var current = note("tl-revision-" + index, FIRST);
            note(current.getUuid(), SECOND);
            if (index % 2 == 0) current.getIssues().add(issue);
            page.add(current);
        }
        var outside = note("not-selected", SECOND);
        entityManager.flush();
        var ids = page.stream().map(CaseManagementNote::getId).toList();
        var expectedEditors = new HashMap<Long, List<String>>();
        var expectedIssues = new HashMap<Long, List<Long>>();
        var stats = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        boolean wasEnabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            stats.clear();
            for (var current : page) {
                expectedEditors.put(current.getId(), editors(caseManagementNoteDAO.getEditors(current)));
                expectedIssues.put(current.getId(), issueReader.getNoteIssues(current.getId().intValue()).stream()
                        .map(CaseManagementIssue::getId).toList());
            }
            assertThat(stats.getPrepareStatementCount()).isGreaterThanOrEqualTo(40);
            stats.clear();
            var actualEditors = caseManagementNoteDAO.getTimelineEditors(page);
            var actualIssues = caseManagementNoteDAO.getTimelineIssues(ids);
            assertThat(stats.getPrepareStatementCount()).isEqualTo(2);
            for (var id : ids) {
                assertThat(editors(actualEditors.get(id))).containsExactlyElementsOf(expectedEditors.get(id));
                assertThat(actualIssues.getOrDefault(id, List.of())).extracting(CaseManagementIssue::getId)
                        .containsExactlyElementsOf(expectedIssues.get(id));
            }
            assertThat(actualEditors).doesNotContainKey(outside.getId());
            assertThat(actualIssues).doesNotContainKey(outside.getId());
        } finally {
            stats.setStatisticsEnabled(wasEnabled);
        }
    }

    @Test
    void shouldFetchDistinctIssueDefinitionsInOneQuery_whenThePersistenceContextIsCold() {
        var expectedCodes = new HashMap<Long, String>();
        for (int index = 0; index < 8; index++) {
            var current = note("tl-cold-" + index, FIRST);
            String code = "TLC" + index;
            current.getIssues().add(linkedIssue(code));
            expectedCodes.put(current.getId(), code);
        }
        entityManager.flush();
        entityManager.clear();
        var stats = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        boolean wasEnabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            stats.clear();
            var results = caseManagementNoteDAO.getTimelineIssues(List.copyOf(expectedCodes.keySet()));
            assertThat(results).containsOnlyKeys(expectedCodes.keySet());
            expectedCodes.forEach((id, code) -> assertThat(results.get(id))
                    .singleElement().satisfies(issue -> assertThat(issue.getIssue().getCode()).isEqualTo(code)));
            assertThat(stats.getPrepareStatementCount()).isEqualTo(1);
        } finally {
            stats.setStatisticsEnabled(wasEnabled);
        }
    }

    @Test
    void shouldHydrateIssuesOnlyForReturnedNotes_whenLatestNotesAreLimited() {
        var expected = new ArrayList<Long>();
        for (int i = 0; i < 10; i++) {
            var current = note("tl-limit-" + i, FIRST);
            current.setObservation_date(new Date(1_750_000_000_000L + i * 60_000L));
            current.getIssues().add(linkedIssue("TLL" + i));
            expected.addFirst(current.getId());
        }
        entityManager.flush();
        entityManager.clear();

        var stats = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        boolean wasEnabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            stats.clear();
            var notes = caseManagementNoteDAO.getNotesByDemographic(PATIENT, 2);
            entityManager.clear();
            assertThat(notes).extracting(CaseManagementNote::getId).containsExactlyElementsOf(expected.subList(0, 2));
            assertThat(notes).allSatisfy(note -> {
                assertThat(org.hibernate.Hibernate.isInitialized(note.getIssues())).isTrue();
                assertThat(note.getIssues()).hasSize(1);
            });
            assertThat(notes).extracting(note -> note.getIssues().iterator().next().getIssue().getCode())
                    .containsExactly("TLL9", "TLL8");
            assertThat(stats.getEntityStatistics(CaseManagementIssue.class.getName()).getLoadCount())
                    .as("issue entities hydrated for the two returned notes").isEqualTo(2);
        } finally {
            stats.setStatisticsEnabled(wasEnabled);
        }
    }

    @Test
    void shouldBoundIssueReadsAcrossColdBodyHydrationAndDisplay(TestReporter reporter) {
        var expected = new HashMap<Long, String>();
        for (int index = 0; index < 20; index++) {
            var current = note("tl-body-" + index, FIRST);
            String code = "TLB" + index;
            current.getIssues().add(linkedIssue(code));
            expected.put(current.getId(), code);
            var extension = new CaseManagementNoteExt();
            extension.setNoteId(current.getId());
            extension.setKeyVal("timeline-test");
            extension.setValue("Synthetic extension");
            entityManager.persist(extension);
        }
        var extra = new CaseManagementNoteExt();
        var doubleExtensionId = expected.keySet().iterator().next();
        extra.setNoteId(doubleExtensionId);
        extra.setKeyVal("second-timeline-test");
        extra.setValue("Additional extension");
        entityManager.persist(extra);
        var empty = note("tl-empty", SECOND);
        var unrelated = note("tl-unrelated", FIRST);
        var ids = new ArrayList<>(expected.keySet());
        ids.add(empty.getId());
        entityManager.flush();
        entityManager.clear();

        var stats = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        boolean wasEnabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            stats.clear();
            var bodies = caseManagementNoteDAO.getNotes(ids);
            var editors = caseManagementNoteDAO.getTimelineEditorNames(bodies);
            var pageIssues = caseManagementNoteDAO.getTimelineIssues(ids);
            entityManager.clear();
            assertThat(bodies).extracting(CaseManagementNote::getId).containsExactlyInAnyOrderElementsOf(ids);
            assertThat(editors).doesNotContainKey(unrelated.getId());
            assertThat(pageIssues).containsOnlyKeys(expected.keySet());
            for (var body : bodies) {
                assertThat(body.getProvider().getProviderNo()).isEqualTo(body.getProviderNo());
                assertThat(editors.get(body.getId())).containsExactly(body.getProvider().getFormattedName());
                assertThat(Hibernate.isInitialized(body.getIssues())).isFalse();
                assertThat(Hibernate.isInitialized(body.getExtend())).isFalse();
                var display = new NoteDisplayLocal(null, body, pageIssues.getOrDefault(body.getId(), List.of()));
                if (body.getId().equals(empty.getId())) {
                    assertThat(display.getIssueDescriptions()).isEmpty();
                } else {
                    assertThat(display.getIssueDescriptions()).containsExactly("Synthetic timeline issue");
                    assertThat(display.containsIssue(expected.get(body.getId()))).isTrue();
                }
            }
            long issueFetches = stats.getCollectionStatistics(CaseManagementNote.class.getName() + ".issues").getFetchCount();
            reporter.publishEntry("Cold timeline statements", Long.toString(stats.getPrepareStatementCount()));
            reporter.publishEntry("Cold timeline issue collection fetches", Long.toString(issueFetches));
            assertThat(issueFetches).as("Cold issue collection fetches; %d total statements", stats.getPrepareStatementCount())
                    .isZero();
            assertThat(stats.getPrepareStatementCount()).isEqualTo(3);
        } finally {
            stats.setStatisticsEnabled(wasEnabled);
        }
    }

    @Test
    void shouldKeepNamesakesAndRevisionOrder_withoutLoadingProviderEntities() {
        var first = note("tl-names", FIRST);
        note("tl-names", FIRST);
        note("tl-names", SECOND);
        note("tl-names", "t67x99");
        var missing = note("tl-gone", "t67x99");
        var author = note("", SECOND);
        entityManager.flush();
        entityManager.clear();
        var page = List.of(first, missing, author);
        var stats = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        boolean wasEnabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            stats.clear();
            var names = caseManagementNoteDAO.getTimelineEditorNames(page);
            assertThat(stats.getPrepareStatementCount()).isEqualTo(2);
            assertThat(stats.getEntityLoadCount()).isZero();
            assertThat(names.get(first.getId())).containsExactly("Timeline, Synthetic", "Timeline, Synthetic");
            assertThat(names.get(missing.getId())).isEmpty();
            assertThat(names.get(author.getId())).containsExactly("Timeline, Synthetic");
        } finally {
            stats.setStatisticsEnabled(wasEnabled);
        }

        entityManager.createQuery("update Provider p set p.lastName = :last, p.firstName = :first where p.providerNo = :id")
                .setParameter("last", "  Another ").setParameter("first", " Editor ").setParameter("id", SECOND).executeUpdate();
        var providers = caseManagementNoteDAO.getTimelineEditors(page);
        var names = caseManagementNoteDAO.getTimelineEditorNames(page);
        assertThat(names.get(author.getId())).containsExactly("Another, Editor");
        for (var current : page) {
            assertThat(names.get(current.getId())).containsExactlyElementsOf(
                    providers.get(current.getId()).stream().map(Provider::getFormattedName).toList());
        }
    }

    @Test
    void shouldUseTheRecordedAuthorAndDatabaseCollation_forLegacyAndMixedCaseKeys() {
        var upper = note("TL-AbC", FIRST);
        var lower = note("tl-abc", SECOND);
        var legacy = note(null, FIRST.toLowerCase(java.util.Locale.ROOT));
        var blanks = note("   ", SECOND);
        var missing = note("", "t67x99");
        var blankAuthor = note(null, " ");
        var absentAuthor = note(null, "");
        entityManager.flush();
        entityManager.detach(absentAuthor);
        absentAuthor.setProviderNo(null);
        var page = List.of(upper, lower, legacy, blanks, missing, blankAuthor, absentAuthor);
        var grouped = caseManagementNoteDAO.getTimelineEditors(page);
        var names = caseManagementNoteDAO.getTimelineEditorNames(page);
        for (var current : page) {
            assertThat(names.get(current.getId())).containsExactlyElementsOf(
                    grouped.get(current.getId()).stream().map(Provider::getFormattedName).toList());
            assertThat(editors(grouped.get(current.getId()))).containsExactlyElementsOf(editors(caseManagementNoteDAO.getEditors(current)));
        }
        assertThat(grouped.get(missing.getId())).isEmpty();
        assertThat(grouped.get(blankAuthor.getId())).isEmpty();
        assertThat(grouped.get(absentAuthor.getId())).isEmpty();
        var association = caseManagementNoteDAO.getTimelineIssues(List.of(upper.getId(), upper.getId()));
        assertThat(association).isEmpty();
    }

    @Test
    void shouldKeepTheLoadedUuidAndAuthor_whenRowsChangeBeforeEditorLookup() {
        var removed = note("tl-deleted", FIRST);
        note("tl-deleted", SECOND);
        var revised = note("tl-original", FIRST);
        note("tl-original", SECOND);
        var legacy = note(null, FIRST);
        entityManager.flush();
        entityManager.clear();
        entityManager.createQuery("update CaseManagementNote n set n.uuid = :newKey where n.id = :id")
                .setParameter("newKey", "tl-replacement").setParameter("id", revised.getId()).executeUpdate();
        entityManager.createQuery("update CaseManagementNote n set n.providerNo = :provider where n.id = :id")
                .setParameter("provider", SECOND).setParameter("id", legacy.getId()).executeUpdate();
        entityManager.createQuery("delete from CaseManagementNote n where n.id = :id")
                .setParameter("id", removed.getId()).executeUpdate();
        entityManager.createQuery("update Provider p set p.firstName = 'Other' where p.providerNo = :id")
                .setParameter("id", SECOND).executeUpdate();
        var names = caseManagementNoteDAO.getTimelineEditorNames(List.of(revised, legacy, removed));
        assertThat(names.get(revised.getId())).containsExactly("Timeline, Other");
        assertThat(names.get(legacy.getId())).containsExactly("Timeline, Synthetic");
        assertThat(names.get(removed.getId())).containsExactly("Timeline, Other");
        Map<Long, List<Provider>> actual = caseManagementNoteDAO.getTimelineEditors(List.of(revised, legacy));
        assertThat(editors(actual.get(revised.getId()))).containsExactly(SECOND);
        assertThat(editors(actual.get(legacy.getId()))).containsExactly(FIRST);
    }

    @Test
    void shouldAvoidAllQueries_whenThePageHasNoLocalOrGroupNotes() {
        var stats = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        boolean wasEnabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            stats.clear();
            assertThat(caseManagementNoteDAO.getTimelineEditors(List.of())).isEmpty();
            assertThat(caseManagementNoteDAO.getTimelineEditorNames(List.of())).isEmpty();
            assertThat(caseManagementNoteDAO.getTimelineIssues(List.of())).isEmpty();
            assertThat(stats.getPrepareStatementCount()).isZero();
        } finally {
            stats.setStatisticsEnabled(wasEnabled);
        }
    }

    @Test
    void shouldBoundLargePageQueriesAndKeepEditorListsIndependent_acrossTheBatchBoundary() {
        var page = new ArrayList<CaseManagementNote>();
        for (int i = 0; i < 501; i++) page.add(note("tl-page-" + i, FIRST));
        entityManager.flush();
        page.add(page.getFirst());
        caseManagementNoteDAO.getEditors(page.getFirst());
        var stats = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        boolean wasEnabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            stats.clear();
            var names = caseManagementNoteDAO.getTimelineEditorNames(page);
            assertThat(stats.getPrepareStatementCount()).isEqualTo(2);
            assertThat(names).hasSize(501);
            assertThat(names.get(page.get(500).getId())).containsExactly("Timeline, Synthetic");
            stats.clear();
            var result = caseManagementNoteDAO.getTimelineEditors(page);
            assertThat(caseManagementNoteDAO.getTimelineIssues(page.stream().map(CaseManagementNote::getId).toList())).isEmpty();
            assertThat(stats.getPrepareStatementCount()).isEqualTo(4);
            assertThat(result).hasSize(501);
            assertThat(editors(result.get(page.getFirst().getId()))).containsExactly(FIRST);
            assertThat(editors(result.get(page.get(500).getId()))).containsExactly(FIRST);
            assertThat(result.get(page.getFirst().getId())).isNotSameAs(result.get(page.get(500).getId()));
        } finally {
            stats.setStatisticsEnabled(wasEnabled);
        }
    }

}
