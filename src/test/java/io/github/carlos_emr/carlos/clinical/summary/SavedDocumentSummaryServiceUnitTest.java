/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.clinical.summary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/** The saved-summary service against an in-memory table: the save re-checks, rights, approval, withdrawal and opt-out. */
@Tag("unit")
class SavedDocumentSummaryServiceUnitTest {
    private static final int DOCUMENT = 56;
    private static final int PATIENT = 6002;
    private static final String SHA = DocumentSummaryKey.sha256Hex("FAKE lab report".getBytes(StandardCharsets.UTF_8));

    private final FakeDao dao = new FakeDao();
    private final Map<Integer, SavedSummaryDocumentDao.Current> documentsNow = new LinkedHashMap<>();
    private final List<String> withdrawals = new ArrayList<>();
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final LoggedInInfo viewer = mock(LoggedInInfo.class);
    private MockedStatic<LogAction> log;
    private SavedDocumentSummaryService service;

    @BeforeEach
    void setUp() {
        log = Mockito.mockStatic(LogAction.class);
        documentsNow.put(DOCUMENT, current(PATIENT, SHA));
        when(viewer.getLoggedInProviderNo()).thenReturn("999998");
        when(security.hasPrivilege(eq(viewer), anyString(), anyString(), isNull(String.class))).thenReturn(true);
        when(security.hasPrivilege(eq(viewer), anyString(), anyString(), anyInt())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(eq(viewer), any())).thenReturn(true);
        byte[] material = new byte[32];
        Arrays.fill(material, (byte) 3);
        var keyring = SavedSummaryKeyringParser.parse(("format=1\ncurrent=1\nkey.1="
                + Base64.getEncoder().encodeToString(material) + "\n").getBytes(StandardCharsets.US_ASCII));
        SavedSummaryDocumentDao documents = new SavedSummaryDocumentDao() {
            @Override public Optional<Current> read(int documentNo) { return Optional.ofNullable(documentsNow.get(documentNo)); }
            @Override public Optional<Current> lockAndRead(int documentNo) { return read(documentNo); }
            @Override public Optional<Integer> currentOwner(int documentNo) {
                return lockAndRead(documentNo).map(Current::demographicNo);
            }
        };
        service = new SavedDocumentSummaryService(dao, documents, security, () -> keyring,
                () -> List.of((document, patient, reason) -> withdrawals.add(document + "/" + patient + "/" + reason)),
                Clock.fixed(Instant.parse("2026-12-03T12:00:00Z"), ZoneOffset.UTC),
                record -> mergeGroups.getOrDefault(record, new TreeSet<>(Set.of(record))));
    }

    /** The merge groups in force: an unmerged record is its own group. */
    private final Map<Integer, SortedSet<Integer>> mergeGroups = new HashMap<>();

    private void merge(int... records) {
        SortedSet<Integer> group = new TreeSet<>();
        for (int record : records) group.add(record);
        for (int record : records) mergeGroups.put(record, group);
    }

    @AfterEach
    void tearDown() {
        log.close();
    }

    private static SavedSummaryDocumentDao.Current current(int patient, String sha) {
        return new SavedSummaryDocumentDao.Current(patient, sha, "en");
    }

    private static DocumentSummaryKey key() throws Exception {
        return DocumentSummaryKey.of(DOCUMENT, SHA, new SavedSummaryTestAgent("ollama/fake@sha256:01"), "en").orElseThrow();
    }

    private static DraftPayload payload(String overview) {
        var json = ClinicalSummaryAgentProtocol.JSON.createObjectNode().put("overview", overview);
        json.putArray("points");
        return DraftPayload.of(new DocumentSummary(json));
    }

    private DocumentSummarySaveResult save() throws Exception {
        return service.saveDraft(key(), PATIENT, Origin.INTERACTIVE, "999998", payload("FAKE draft"), TraceCounts.NONE);
    }

    @Test
    void shouldSaveSealedAndReturnTheSameRow_whenTheSameKeyIsSavedTwice() throws Exception {
        var first = save();
        assertThat(first.outcome()).isEqualTo(DocumentSummarySaveResult.Outcome.SAVED);
        assertThat(new String(dao.rows.get(0).sealedDraft(), StandardCharsets.ISO_8859_1)).doesNotContain("FAKE draft");
        var second = save();
        assertThat(second.outcome()).isEqualTo(DocumentSummarySaveResult.Outcome.EXISTING);
        assertThat(second.summary().orElseThrow().id()).isEqualTo(first.summary().orElseThrow().id());
        assertThat(dao.rows).hasSize(1);
    }

    @Test
    void shouldReturnTheWinner_whenAConcurrentSaveInsertedFirst() throws Exception {
        dao.raceOnce = true;
        var result = save();
        assertThat(result.outcome()).isEqualTo(DocumentSummarySaveResult.Outcome.EXISTING);
        assertThat(result.summary().orElseThrow().id()).isEqualTo(dao.rows.get(0).summaryId());
        assertThat(dao.rows).hasSize(1);
    }

    @Test
    void shouldRefuse_whenTheDocumentIsGoneMovedOrChanged() throws Exception {
        documentsNow.put(DOCUMENT, current(PATIENT, "c".repeat(64)));
        assertThat(save().outcome()).isEqualTo(DocumentSummarySaveResult.Outcome.REFUSED_DOCUMENT_CHANGED);
        documentsNow.put(DOCUMENT, current(PATIENT + 1, SHA));
        assertThat(save().outcome()).isEqualTo(DocumentSummarySaveResult.Outcome.REFUSED_DOCUMENT_CHANGED);
        documentsNow.remove(DOCUMENT);
        assertThat(save().outcome()).isEqualTo(DocumentSummarySaveResult.Outcome.REFUSED_DOCUMENT_CHANGED);
        assertThat(dao.rows).isEmpty();
    }

    @Test
    void shouldRefuseAndDelete_whenThePatientOptsOut() throws Exception {
        save();
        service.setOptedOut(viewer, PATIENT, true);
        assertThat(dao.rows).isEmpty();
        assertThat(withdrawals).containsExactly("null/6002/PATIENT_OPTED_OUT");
        assertThat(service.optedOut(PATIENT)).isTrue();
        assertThat(save().outcome()).isEqualTo(DocumentSummarySaveResult.Outcome.REFUSED_OPTED_OUT);
        service.setOptedOut(viewer, PATIENT, false);
        assertThat(save().outcome()).isEqualTo(DocumentSummarySaveResult.Outcome.SAVED);
    }

    /** Ben, 4 Dec 2026: when two records merge, either record's opt-out applies to the merged record. */
    private static final int MERGED_IN = 6003;

    @Test
    void shouldRefuseTheMergedRecord_whenTheRecordMergedIntoItOptedOut() throws Exception {
        merge(PATIENT, MERGED_IN);
        dao.optOuts.add(MERGED_IN);
        assertThat(service.summariesRefused(PATIENT)).isTrue();
        assertThat(service.optedOut(PATIENT)).isTrue();
        assertThat(save().outcome()).isEqualTo(DocumentSummarySaveResult.Outcome.REFUSED_OPTED_OUT);
        assertThat(dao.rows).isEmpty();
    }

    @Test
    void shouldRefuseTheMergedInRecord_whenTheRecordItMergedIntoOptedOut() throws Exception {
        merge(PATIENT, MERGED_IN);
        dao.optOuts.add(PATIENT);
        assertThat(service.summariesRefused(MERGED_IN)).isTrue();
        assertThat(service.optedOut(MERGED_IN)).isTrue();
        documentsNow.put(DOCUMENT, current(MERGED_IN, SHA));
        assertThat(service.saveDraft(key(), MERGED_IN, Origin.INTERACTIVE, "999998", payload("FAKE draft"),
                TraceCounts.NONE).outcome()).isEqualTo(DocumentSummarySaveResult.Outcome.REFUSED_OPTED_OUT);
        assertThat(dao.rows).isEmpty();
    }

    @Test
    void shouldRefuseUntilEveryOptOutIsCleared_whenBothMergedRecordsOptedOut() throws Exception {
        merge(PATIENT, MERGED_IN);
        dao.optOuts.addAll(Set.of(PATIENT, MERGED_IN));
        assertThat(service.summariesRefused(PATIENT)).isTrue();
        assertThat(service.summariesRefused(MERGED_IN)).isTrue();
        // Opting the merged record back in clears both; leaving either would still refuse.
        service.setOptedOut(viewer, PATIENT, false);
        assertThat(dao.optOuts).isEmpty();
        assertThat(service.summariesRefused(MERGED_IN)).isFalse();
        assertThat(save().outcome()).isEqualTo(DocumentSummarySaveResult.Outcome.SAVED);
        log.verify(() -> LogAction.addLogSynchronous(viewer, SavedDocumentSummaryService.OPT_IN,
                io.github.carlos_emr.carlos.log.LogConst.CON_AI_DOCUMENT_SUMMARY, null, PATIENT,
                "optedOut=false cleared=1 on=" + PATIENT));
        log.verify(() -> LogAction.addLogSynchronous(viewer, SavedDocumentSummaryService.OPT_IN,
                io.github.carlos_emr.carlos.log.LogConst.CON_AI_DOCUMENT_SUMMARY, null, MERGED_IN,
                "optedOut=false cleared=1 on=" + PATIENT));
    }

    @Test
    void shouldWriteOneAuditRowPerRecord_whenAThreeRecordGroupOptsOutAndBackIn() throws Exception {
        // Ben, 4 Dec 2026: the change applies to every record of the group, so each record gets its own audit row,
        // naming itself and the record the change was made on.
        save(); // PATIENT's saved summary
        merge(6017, PATIENT, MERGED_IN);
        service.setOptedOut(viewer, MERGED_IN, true);
        log.verify(() -> LogAction.addLogSynchronous(eq(viewer), eq(SavedDocumentSummaryService.OPT_OUT), anyString(),
                any(), anyInt(), anyString()), times(3));
        for (int record : List.of(MERGED_IN, 6017)) {
            log.verify(() -> LogAction.addLogSynchronous(viewer, SavedDocumentSummaryService.OPT_OUT,
                    io.github.carlos_emr.carlos.log.LogConst.CON_AI_DOCUMENT_SUMMARY, null, record,
                    "optedOut=true removed=0 on=" + MERGED_IN));
        }
        log.verify(() -> LogAction.addLogSynchronous(viewer, SavedDocumentSummaryService.OPT_OUT,
                io.github.carlos_emr.carlos.log.LogConst.CON_AI_DOCUMENT_SUMMARY, null, PATIENT,
                "optedOut=true removed=1 on=" + MERGED_IN));

        service.setOptedOut(viewer, 6017, false);
        log.verify(() -> LogAction.addLogSynchronous(eq(viewer), eq(SavedDocumentSummaryService.OPT_IN), anyString(),
                any(), anyInt(), anyString()), times(3));
        for (int record : List.of(PATIENT, 6017)) {
            log.verify(() -> LogAction.addLogSynchronous(viewer, SavedDocumentSummaryService.OPT_IN,
                    io.github.carlos_emr.carlos.log.LogConst.CON_AI_DOCUMENT_SUMMARY, null, record,
                    "optedOut=false cleared=0 on=6017"));
        }
        log.verify(() -> LogAction.addLogSynchronous(viewer, SavedDocumentSummaryService.OPT_IN,
                io.github.carlos_emr.carlos.log.LogConst.CON_AI_DOCUMENT_SUMMARY, null, MERGED_IN,
                "optedOut=false cleared=1 on=6017"));
    }

    @Test
    void shouldWriteNoOptInRow_whenNoRecordOfTheGroupHadOptedOut() throws Exception {
        merge(6017, PATIENT, MERGED_IN);
        service.setOptedOut(viewer, PATIENT, false);
        log.verify(() -> LogAction.addLogSynchronous(any(LoggedInInfo.class), eq(SavedDocumentSummaryService.OPT_IN),
                anyString(), any(), anyInt(), anyString()), never());
    }

    @Test
    void shouldSaveForTheMergedRecord_whenNeitherMergedRecordOptedOut() throws Exception {
        merge(PATIENT, MERGED_IN);
        assertThat(service.summariesRefused(PATIENT)).isFalse();
        assertThat(service.summariesRefused(MERGED_IN)).isFalse();
        assertThat(service.optedOut(PATIENT)).isFalse();
        assertThat(save().outcome()).isEqualTo(DocumentSummarySaveResult.Outcome.SAVED);
    }

    @Test
    void shouldKeepAnotherRecordsOptOutToItself_whenTheRecordsAreNotMerged() throws Exception {
        dao.optOuts.add(MERGED_IN);
        assertThat(service.summariesRefused(PATIENT)).isFalse();
        assertThat(save().outcome()).isEqualTo(DocumentSummarySaveResult.Outcome.SAVED);
    }

    @Test
    void shouldDeleteTheWholeMergedRecordsSummaries_whenOneOfItsRecordsOptsOut() throws Exception {
        save(); // PATIENT's saved summary
        merge(PATIENT, MERGED_IN);
        service.setOptedOut(viewer, MERGED_IN, true);
        assertThat(dao.optOuts).containsExactly(MERGED_IN);
        assertThat(dao.rows).isEmpty();
        assertThat(withdrawals).containsExactly("null/6002/PATIENT_OPTED_OUT");
        assertThat(service.optedOut(PATIENT)).isTrue();
    }

    @Test
    void shouldLockEveryRecordOfTheGroupInAscendingOrder_whenSavingForAMergedRecord() throws Exception {
        // Two saves for records of one group take the rows in the same order, so they cannot deadlock. 6017 hashes
        // below 6002 and 6003 (bucket 1 of 16), so a hash-ordered copy of the group would put it first.
        merge(6017, PATIENT, MERGED_IN);
        assertThat(save().outcome()).isEqualTo(DocumentSummarySaveResult.Outcome.SAVED);
        assertThat(dao.locked).containsExactly(PATIENT, MERGED_IN, 6017);
    }

    @Test
    void shouldStillLockEveryRecord_whenTheFirstRecordLockedHasOptedOut() throws Exception {
        // The lock set must not depend on the data: stopping at the first opt-out would leave the rest unlocked.
        merge(6017, PATIENT, MERGED_IN);
        dao.optOuts.add(PATIENT);
        assertThat(save().outcome()).isEqualTo(DocumentSummarySaveResult.Outcome.REFUSED_OPTED_OUT);
        assertThat(dao.locked).containsExactly(PATIENT, MERGED_IN, 6017);
    }

    @Test
    void shouldRefuseSummaries_whenTheMergeGroupCannotBeRead() throws Exception {
        service = new SavedDocumentSummaryService(dao, new SavedSummaryDocumentDao() {
            @Override public Optional<Current> read(int documentNo) { return Optional.empty(); }
            @Override public Optional<Current> lockAndRead(int documentNo) { return Optional.empty(); }
            @Override public Optional<Integer> currentOwner(int documentNo) { return Optional.empty(); }
        }, security, () -> null, List::of, Clock.systemUTC(), record -> {
            throw new IllegalStateException("FAKE unreadable merge table");
        });
        assertThat(service.summariesRefused(PATIENT)).isTrue();
    }

    @Test
    void shouldRefuseTheOptOut_withoutDemographicWriteRights() {
        when(security.hasPrivilege(viewer, "_demographic", "w", PATIENT)).thenReturn(false);
        assertThatThrownBy(() -> service.setOptedOut(viewer, PATIENT, true)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");
        assertThat(service.optedOut(PATIENT)).isFalse();
    }

    @Test
    void shouldBuildTheCurrentKey_fromThePresentBytesAndThePatientsLanguage() throws Exception {
        var summarizer = new DocumentSummaryService(new SavedSummaryTestAgent("ollama/fake@sha256:01"));
        documentsNow.put(DOCUMENT, new SavedSummaryDocumentDao.Current(PATIENT, SHA, "fr"));
        var key = service.currentKey(DOCUMENT, PATIENT, summarizer).orElseThrow();
        assertThat(key.sourceSha256()).isEqualTo(SHA);
        assertThat(key.noticeLanguage()).isEqualTo("fr");
        assertThat(service.currentKey(DOCUMENT, PATIENT + 1, summarizer)).isEmpty();
        documentsNow.remove(DOCUMENT);
        assertThat(service.currentKey(DOCUMENT, PATIENT, summarizer)).isEmpty();
    }

    @Test
    void shouldRefuseAMispairedOrigin_beforeReadingAnything() throws Exception {
        assertThatThrownBy(() -> service.saveDraft(key(), PATIENT, Origin.SCHEDULED, "999998", payload("x"), TraceCounts.NONE))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.saveDraft(key(), PATIENT, Origin.INTERACTIVE, null, payload("x"), TraceCounts.NONE))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(dao.rows).isEmpty();
    }

    @Test
    void shouldShowTheRow_onlyToAViewerOfThePresentOwner() throws Exception {
        save();
        assertThat(service.findCurrent(viewer, key())).map(s -> s.shown().toSummary().overview()).contains("FAKE draft");
        documentsNow.put(DOCUMENT, current(PATIENT + 1, SHA));
        assertThat(service.findCurrent(viewer, key())).isEmpty();
        documentsNow.put(DOCUMENT, current(PATIENT, SHA));
        when(security.isAllowedAccessToPatientRecord(viewer, PATIENT)).thenReturn(false);
        assertThat(service.findCurrent(viewer, key())).isEmpty();
        when(security.hasPrivilege(eq(viewer), eq("_edoc"), eq("r"), isNull(String.class))).thenReturn(false);
        assertThatThrownBy(() -> service.findCurrent(viewer, key())).isInstanceOf(SecurityException.class);
        assertThat(service.currentOrigin(key())).contains(Origin.INTERACTIVE);
    }

    @Test
    void shouldApproveOnce_andRefuseAStaleVersion() throws Exception {
        var saved = save().summary().orElseThrow();
        var approved = service.approve(viewer, saved.id(), saved.rowVersion(), payload("FAKE reviewed"));
        assertThat(approved.approved()).isTrue();
        assertThat(approved.reviewedBy()).isEqualTo("999998");
        assertThat(approved.shown().toSummary().overview()).isEqualTo("FAKE reviewed");
        assertThat(approved.rowVersion()).isEqualTo(saved.rowVersion() + 1);
        assertThatThrownBy(() -> service.approve(viewer, saved.id(), saved.rowVersion(), payload("FAKE again")))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldRefuseTheApproval_whenTheDocumentChangedSinceTheSummary() throws Exception {
        var saved = save().summary().orElseThrow();
        documentsNow.put(DOCUMENT, current(PATIENT, "d".repeat(64)));
        assertThatThrownBy(() -> service.approve(viewer, saved.id(), saved.rowVersion(), payload("FAKE reviewed")))
                .isInstanceOf(IllegalStateException.class);
        assertThat(dao.rows.get(0).sealedReviewed()).isNull();
    }

    @Test
    void shouldHardDeleteAndTellListeners_whenADocumentIsWithdrawn() throws Exception {
        save();
        assertThat(service.withdrawForDocument(DOCUMENT, PATIENT, SavedSummaryWithdrawalListener.Reason.DOCUMENT_DELETED))
                .isEqualTo(1);
        assertThat(dao.rows).isEmpty();
        assertThat(withdrawals).containsExactly("56/6002/DOCUMENT_DELETED");
        assertThat(service.withdrawForDocument(DOCUMENT, PATIENT, SavedSummaryWithdrawalListener.Reason.DOCUMENT_DELETED))
                .isZero();
        assertThat(withdrawals).hasSize(1);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"true,0", "false,1", ",1"})
    void shouldWithdrawOnlyWithTheFeatureOn_whenTheDocumentManagerCallsTheHook(String flag, int left) throws Exception {
        save();
        var properties = mock(io.github.carlos_emr.CarlosProperties.class);
        when(properties.getProperty(SavedDocumentSummaryService.ENABLED_PROPERTY, "false")).thenReturn(flag == null ? "false" : flag);
        try (MockedStatic<io.github.carlos_emr.CarlosProperties> settings = Mockito.mockStatic(io.github.carlos_emr.CarlosProperties.class)) {
            settings.when(io.github.carlos_emr.CarlosProperties::getInstance).thenReturn(properties);
            service.withdrawDocumentIfEnabled(DOCUMENT, PATIENT, SavedSummaryWithdrawalListener.Reason.DOCUMENT_MOVED);
        }
        assertThat(dao.rows).hasSize(left);
        assertThat(withdrawals).hasSize(1 - left);
    }

    @Test
    void shouldRefuseSummaries_whenOptedOutOrTheOptOutIsUnreadable() throws Exception {
        assertThat(service.summariesRefused(PATIENT)).isFalse();
        dao.optOuts.add(PATIENT);
        assertThat(service.summariesRefused(PATIENT)).isTrue();
        dao.tableExists = false; // before the migration nobody can have opted out
        assertThat(service.summariesRefused(PATIENT)).isFalse();
        dao.tableExists = null;  // installed but unreadable: fail closed
        assertThat(service.summariesRefused(PATIENT)).isTrue();
    }

    @Test
    void shouldShowNothingAndAuditNothing_whenThePatientOptedOutAfterTheSave() throws Exception {
        save();
        dao.optOuts.add(PATIENT); // set around the service: setOptedOut would also have deleted the row
        assertThat(service.findCurrent(viewer, key())).isEmpty();
        log.verify(() -> LogAction.addLogSynchronous(any(), eq(SavedDocumentSummaryService.VIEW), anyString(), anyString(),
                anyInt(), anyString()), Mockito.never());
    }

    @Test
    void shouldHideARowOfAnotherOrigin_withoutOpeningOrAuditingIt() throws Exception {
        save(); // INTERACTIVE
        assertThat(service.findCurrent(viewer, key(), java.util.EnumSet.of(Origin.SCHEDULED))).isEmpty();
        log.verify(() -> LogAction.addLogSynchronous(any(), eq(SavedDocumentSummaryService.VIEW), anyString(), anyString(),
                anyInt(), anyString()), Mockito.never());
        assertThat(service.findCurrent(viewer, key(), java.util.EnumSet.of(Origin.INTERACTIVE))).isPresent();
    }

    /** The table in memory, with the DAO's contract: idempotent on the key, versioned approval. */
    private static final class FakeDao extends SavedDocumentSummaryDao {
        final List<StoredRow> rows = new ArrayList<>();
        final Set<Integer> optOuts = new HashSet<>();
        /** Each opt-out row taken FOR UPDATE, in the order taken. */
        final List<Integer> locked = new ArrayList<>();
        boolean raceOnce;

        @Override public boolean insertIfAbsent(StoredRow row) {
            if (raceOnce) {
                raceOnce = false;
                // Another transaction's row under the same key commits first.
                rows.add(new StoredRow("7c9e6679-7425-40de-944b-e07fc1f90ae7", row.key(), row.demographicNo(), row.origin(),
                        row.requestedBy(), SavedSummaryEnvelope.seal(sameKeyring(),
                        "7c9e6679-7425-40de-944b-e07fc1f90ae7", row.key(), row.demographicNo(),
                        SavedSummaryEnvelope.Column.DRAFT, "{\"overview\":\"FAKE other\",\"points\":[]}".getBytes(StandardCharsets.UTF_8)),
                        null, null, null, row.traceCounts(), row.createdAtEpoch(), 0));
            }
            if (findByKey(row.key()).isPresent()) return false;
            rows.add(row);
            return true;
        }
        @Override public Optional<StoredRow> findByKey(DocumentSummaryKey key) {
            return rows.stream().filter(r -> r.key().equals(key)).findFirst();
        }
        @Override public Optional<StoredRow> findById(String id) {
            return rows.stream().filter(r -> r.summaryId().equals(id)).findFirst();
        }
        @Override public List<StoredRow> findForDocument(int documentNo) {
            return rows.stream().filter(r -> r.key().documentNo() == documentNo).toList();
        }
        @Override public boolean approve(String id, int version, byte[] sealed, String by, long at) {
            for (int i = 0; i < rows.size(); i++) {
                var r = rows.get(i);
                if (r.summaryId().equals(id) && r.rowVersion() == version) {
                    rows.set(i, new StoredRow(r.summaryId(), r.key(), r.demographicNo(), r.origin(), r.requestedBy(),
                            r.sealedDraft(), sealed, by, at, r.traceCounts(), r.createdAtEpoch(), version + 1));
                    return true;
                }
            }
            return false;
        }
        @Override public int deleteForDocument(int documentNo) {
            int before = rows.size();
            rows.removeIf(r -> r.key().documentNo() == documentNo);
            return before - rows.size();
        }
        @Override public int deleteForPatient(int demographicNo) {
            int before = rows.size();
            rows.removeIf(r -> r.demographicNo() == demographicNo);
            return before - rows.size();
        }
        /** null: the table read fails; false: the migration is not installed. */
        Boolean tableExists = true;
        @Override public boolean optOutTableExists() {
            if (tableExists == null) throw new IllegalStateException("FAKE unreadable");
            return tableExists;
        }
        @Override public boolean optedOut(int demographicNo) { return optOuts.contains(demographicNo); }
        @Override public boolean optedOutForUpdate(int demographicNo) {
            locked.add(demographicNo);
            return optOuts.contains(demographicNo);
        }
        @Override public void addOptOut(int demographicNo, String setBy, long at) { optOuts.add(demographicNo); }
        @Override public boolean removeOptOut(int demographicNo) { return optOuts.remove(demographicNo); }

        /** The service's keyring (same key material), so the winning row opens. */
        private static SavedSummaryKeyring sameKeyring() {
            byte[] material = new byte[32];
            Arrays.fill(material, (byte) 3);
            return SavedSummaryKeyringParser.parse(("format=1\ncurrent=1\nkey.1="
                    + Base64.getEncoder().encodeToString(material) + "\n").getBytes(StandardCharsets.US_ASCII));
        }
    }
}
