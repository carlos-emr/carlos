/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.store;

import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.store.StoreRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord.Beginning;
import io.github.carlos_emr.carlos.form.model.nativeforms.NativeFormAnswer;
import io.github.carlos_emr.carlos.form.model.nativeforms.NativeFormInstance;
import io.github.carlos_emr.carlos.form.model.nativeforms.NativeFormRevision;
import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQuery;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/** Rows of {@code native_form_instance}, {@code native_form_revision} and {@code native_form_answer}. They are only ever added. */
@Repository
class RevisionDao {
    static final List<String> TABLES = List.of("native_form_source", "native_form_release", "native_form_instance", "native_form_revision", "native_form_answer", "native_form_ledger");
    private static final DateTimeFormatter MICROSECOND = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSSSSS", Locale.ROOT);
    private static final BigDecimal DECIMAL_LIMIT = BigDecimal.TEN.pow(26);
    private static final int DECIMAL_SCALE = 12;
    private static final int CODE_LENGTH = 255;
    private final FormPersistence persistence;

    RevisionDao(FormPersistence persistence) {
        this.persistence = persistence;
    }

    /**
     * @param record identifier in the source, 0 for a record that belongs to the engine alone
     * @param continued source row that the record continues, 0 when it continues none
     * @param first release of revision 1
     */
    record Row(int id, int instance, int number, int newest, String source, int record, String provider, int security, String created, String recorded, String submission,
               boolean complete, String language, String manifest, String snapshot, int continued, Beginning first) {
        RecordRef ref(String formKey) {
            return source == null ? new RecordRef(formKey, id) : new RecordRef(source, record);
        }

        String fingerprint() {
            return Fingerprint.of(Arrays.asList(Integer.toString(id), Integer.toString(instance), Integer.toString(number), source, Integer.toString(record), provider,
                    created, recorded, submission, Boolean.toString(complete), language, manifest, snapshot));
        }
    }

    private static final String REVISION = """
            select r.revisionId, r.instanceId, r.revisionNo,
                   (select max(n.revisionNo) from NativeFormRevision n where n.instanceId = r.instanceId),
                   r.sourceKey, coalesce(r.sourceRecordId, 0), r.providerNo, r.securityNo, i.createdAt, r.recordedAt, r.submission, r.isComplete,
                   r.languageTag, l.manifestSha256, r.snapshot, r.snapshotSha256, coalesce(i.sourceRecordId, 0), b.manifestSha256, b.formRelease
              from NativeFormRevision r
              join NativeFormInstance i on i.instanceId = r.instanceId and i.demographicNo = r.demographicNo
              join NativeFormRelease l on l.releaseId = r.releaseId
              join NativeFormRevision f on f.instanceId = r.instanceId and f.revisionNo = 1
              join NativeFormRelease b on b.releaseId = f.releaseId
             where i.formKey = :form and r.demographicNo = :patient and
            """;
    private static final String LATEST = """
             and r.revisionNo = (select max(m.revisionNo) from NativeFormRevision m where m.instanceId = r.instanceId)
             order by r.recordedAt desc, r.revisionId desc
            """;

    /** One revision of a form. {@code source} null means the engine's own numbering. */
    Optional<Row> find(String formKey, int demographicNo, String source, int id) {
        var query = source == null
                ? persistence.em.createQuery(REVISION + "r.sourceKey is null and r.revisionId = :id", Stored.class)
                : persistence.em.createQuery(REVISION + "r.sourceRecordId = :id and r.sourceKey = :source", Stored.class).setParameter("source", source);
        return select(query.setParameter("id", id), formKey, demographicNo);
    }

    /** Compare only with the preceding completion of this instance, never a draft or another visit. */
    boolean amended(String formKey, StoredRecord record, String source) {
        Row current = find(formKey, record.demographicNo(), source, record.ref().id()).orElseThrow(() -> altered("revision"));
        if (!current.fingerprint().equals(record.fingerprint())) throw altered("revision");
        if (!current.complete() || current.number() == 1) return false;
        var query = persistence.em.createQuery(REVISION + """
                r.instanceId = :instance and r.revisionNo < :number and r.isComplete = true
                order by r.revisionNo desc
                """, Stored.class).setParameter("instance", current.instance()).setParameter("number", current.number()).setMaxResults(1);
        return select(query, formKey, record.demographicNo())
                .map(previous -> differentAnswers(Snapshot.parse(previous.snapshot()), Snapshot.parse(current.snapshot()))).orElse(false);
    }

    /** Match the exported answers. Metadata, unused keys and absent answers carry no new clinical information. */
    static boolean differentAnswers(Snapshot previous, Snapshot current) {
        if (!recorded(previous.values()).equals(recorded(current.values()))) return true;
        var groups = new HashSet<>(previous.rows().keySet());
        groups.addAll(current.rows().keySet());
        for (String group : groups) {
            var before = previous.rows().getOrDefault(group, List.of());
            var after = current.rows().getOrDefault(group, List.of());
            if (before.size() != after.size()) return true;
            for (int i = 0; i < before.size(); i++) {
                if (!recorded(before.get(i).values()).equals(recorded(after.get(i).values()))) return true;
            }
        }
        return false;
    }

    private static Map<String, Answer> recorded(Map<String, Answer> values) {
        var answers = new HashMap<>(values);
        answers.values().removeIf(answer -> !answer.isRecorded());
        return answers;
    }

    /** Rank revisions within a record by sequence, and records by save time. */
    Optional<Row> latest(String formKey, int demographicNo, String source) {
        var query = source == null
                ? persistence.em.createQuery(REVISION + "r.sourceKey is null" + LATEST, Stored.class)
                : persistence.em.createQuery(REVISION + "r.sourceKey = :source" + LATEST, Stored.class).setParameter("source", source);
        return select(query.setMaxResults(1), formKey, demographicNo);
    }

    Optional<Row> newest(String formKey, int demographicNo, int instance) {
        var query = persistence.em.createQuery(REVISION + "r.instanceId = :instance order by r.revisionNo desc", Stored.class)
                .setParameter("instance", instance).setMaxResults(1);
        return select(query, formKey, demographicNo);
    }

    /** Record that continues one row of a frozen source. */
    Optional<Integer> continuation(String source, int record) {
        return Optional.ofNullable(persistence.em.createQuery("""
                select i.instanceId from NativeFormInstance i where i.sourceKey = :source and i.sourceRecordId = :record
                """, Integer.class).setParameter("source", source).setParameter("record", record).getSingleResultOrNull());
    }

    /**
     * @param origin identifier of the source row that the record continues, 0 when it continues none
     * @param newest whether no later revision of the same record exists
     */
    record Listed(int instance, int origin, RecordSummary summary, boolean newest) {
        private Listed(int instance, int origin, String source, int record, String form, LocalDateTime created, LocalDateTime recorded,
                       String provider, byte[] manifest, boolean complete, boolean newest) {
            this(instance, origin, new RecordSummary(new RecordRef(source == null ? form : source, record), form, created, recorded, provider,
                    HexFormat.of().formatHex(manifest), "carlos", complete, newest), newest);
        }
    }

    private static final String SUMMARY = """
            select r.instanceId, coalesce(i.sourceRecordId, 0), r.sourceKey, coalesce(r.sourceRecordId, r.revisionId),
                   i.formKey, i.createdAt, r.recordedAt, r.providerNo, l.manifestSha256, r.isComplete,
                   r.revisionNo = (select max(n.revisionNo) from NativeFormRevision n where n.instanceId = r.instanceId)
              from NativeFormRevision r join NativeFormInstance i on i.instanceId = r.instanceId and i.demographicNo = r.demographicNo
              join NativeFormRelease l on l.releaseId = r.releaseId
             where r.demographicNo = :patient and
            """;

    /** All revisions of one patient. {@code sources} empty means those with the engine's own numbering. */
    List<Listed> list(int demographicNo, List<String> sources) {
        var query = sources.isEmpty()
                ? persistence.em.createQuery(SUMMARY + "r.sourceKey is null order by r.recordedAt desc, r.revisionId desc", Listed.class)
                : persistence.em.createQuery(SUMMARY + "r.sourceKey in :sources order by r.recordedAt desc, r.revisionId desc", Listed.class)
                        .setParameter("sources", sources);
        return query.setParameter("patient", demographicNo).getResultList();
    }

    Optional<RecordSummary> findSummary(int demographicNo, RecordRef ref) {
        return Optional.ofNullable(persistence.em.createQuery(SUMMARY
                + "r.sourceKey is null and i.formKey = :form and r.revisionId = :id", Listed.class)
                .setParameter("patient", demographicNo).setParameter("form", ref.source()).setParameter("id", ref.id())
                .getSingleResultOrNull()).map(Listed::summary);
    }

    /** Scalar projection also bypasses the persistence context during read-back verification. */
    private record Stored(Row row, boolean intact) {
        private Stored(int id, int instance, int number, int newest, String source, int record, String provider, int security,
                       LocalDateTime created, LocalDateTime recorded, String submission, boolean complete, String language,
                       byte[] manifest, String snapshot, byte[] digest, int continued, byte[] firstManifest, String firstRelease) {
            this(new Row(id, instance, number, newest, source, record, provider, security, created.format(MICROSECOND), recorded.format(MICROSECOND),
                    submission, complete, language, HexFormat.of().formatHex(manifest), snapshot, continued,
                    new Beginning(HexFormat.of().formatHex(firstManifest), firstRelease)), Arrays.equals(Fingerprint.sha256(snapshot), digest));
        }

        Row verified() {
            if (!intact) throw new StoreRefusal(Code.ALTERED, "A stored snapshot does not match its digest");
            return row;
        }
    }

    private static Optional<Row> select(TypedQuery<Stored> query, String formKey, int demographicNo) {
        return Optional.ofNullable(query.setParameter("form", formKey).setParameter("patient", demographicNo)
                .getSingleResultOrNull()).map(Stored::verified);
    }

    void lock(int revision) {
        persistence.em.createQuery("select r.revisionId from NativeFormRevision r where r.revisionId = :id", Integer.class)
                .setParameter("id", revision).setLockMode(LockModeType.PESSIMISTIC_WRITE).getSingleResultOrNull();
    }

    private record Instance(int patient, String form, String provider, int security, Integer appointment,
                            LocalDateTime created, String source, Integer record) { }

    int insertInstance(FormPlan plan, Revision revision, LocalDateTime created, String source, Integer record) {
        var time = created.truncatedTo(ChronoUnit.MICROS);
        Integer id = persistence.insert(new NativeFormInstance(revision.demographicNo(), plan.id(), revision.providerNo(), revision.securityNo(),
                revision.appointmentNo(), time, source, record)).instanceId();
        if (id == null || id <= 0) throw altered("instance identifier");
        // Verify the initial chart and appointment too. The first revision alone cannot establish these values.
        var expected = new Instance(revision.demographicNo(), plan.id(), revision.providerNo(), revision.securityNo(),
                revision.appointmentNo(), time, source, record);
        var stored = persistence.em.createQuery("""
                select i.demographicNo, i.formKey, i.providerNo, i.securityNo, i.appointmentNo, i.createdAt, i.sourceKey, i.sourceRecordId
                from NativeFormInstance i where i.instanceId = :id
                """, Instance.class).setParameter("id", id).getSingleResultOrNull();
        if (!expected.equals(stored)) throw altered("instance");
        return id;
    }

    /** Appends the revision and its answers and returns it as stored, after an exact comparison. */
    Row insert(FormPlan plan, Revision revision, int instance, int number, int release, String source, int record, Snapshot content) {
        String snapshot = content.json(plan);
        String recorded = revision.recorded().format(MICROSECOND);
        Integer id = persistence.insert(new NativeFormRevision(instance, revision.demographicNo(), number, number == 1 ? null : number - 1, source,
                source == null ? null : record, release, revision.providerNo(), revision.securityNo(), revision.recorded().truncatedTo(ChronoUnit.MICROS),
                revision.submission(), revision.complete(), revision.language(), snapshot, Fingerprint.sha256(snapshot))).revisionId();
        if (id == null || id <= 0) throw altered("revision identifier");
        var answers = answers(plan, content);
        for (var answer : answers) {
            persistence.em.persist(new NativeFormAnswer(id, revision.demographicNo(), answer.linkId(), answer.rowKey(), answer.ordinal(),
                    answer.state(), answer.text(), answer.decimal(), answer.date(), answer.code(), revision.providerNo()));
        }
        persistence.em.flush();
        Row stored = newest(plan.id(), revision.demographicNo(), instance).orElseThrow(() -> altered("revision"));
        var expected = new Row(id, instance, number, number, source, record, revision.providerNo(), revision.securityNo(), stored.created(), recorded, revision.submission(), revision.complete(), revision.language(),
                plan.manifest(), snapshot, stored.continued(), stored.first());
        if (!stored.equals(expected)) throw altered("revision");
        if (!sorted(answers).equals(sorted(storedAnswers(id, revision.demographicNo())))) throw altered("answers");
        return stored;
    }

    private static StoreRefusal altered(String what) {
        return new StoreRefusal(Code.ALTERED, "Stored content differs from the submitted revision: " + what);
    }

    private record AnswerRow(String linkId, String rowKey, int ordinal, String state, String text, BigDecimal decimal,
                             LocalDate date, String code) { }

    private static List<AnswerRow> sorted(List<AnswerRow> rows) {
        return rows.stream().sorted(Comparator.comparing(AnswerRow::linkId).thenComparing(AnswerRow::rowKey)).toList();
    }

    private List<AnswerRow> storedAnswers(int revision, int demographicNo) {
        return persistence.em.createQuery("""
                select a.linkId, a.rowKey, a.ordinal, a.answerState, a.valueText, a.valueDecimal, a.valueDate, a.valueCode
                  from NativeFormAnswer a where a.revisionId = :revision and a.demographicNo = :patient
                """, AnswerRow.class).setParameter("revision", revision).setParameter("patient", demographicNo).getResultList();
    }

    private static List<AnswerRow> answers(FormPlan plan, Snapshot content) {
        var rows = new ArrayList<AnswerRow>();
        content.values().forEach((linkId, answer) -> rows.add(answer(plan, linkId, "", 0, answer)));
        content.rows().values().forEach(list -> {
            for (int i = 0; i < list.size(); i++) {
                int ordinal = i + 1;
                Answers.Row row = list.get(i);
                row.values().forEach((linkId, answer) -> rows.add(answer(plan, linkId, row.key(), ordinal, answer)));
            }
        });
        return rows;
    }

    private static AnswerRow answer(FormPlan plan, String linkId, String rowKey, int ordinal, Answer answer) {
        Question question = plan.questions().get(linkId);
        BigDecimal decimal = null;
        LocalDate date = null;
        String code = null;
        if (question != null && answer.state() == Answer.State.VALUE && AnswerText.expresses(question, answer.text())) {
            switch (question.type()) {
                case DECIMAL -> decimal = AnswerText.decimal(answer.text()).filter(RevisionDao::isInRange).map(value -> value.setScale(DECIMAL_SCALE, RoundingMode.UNNECESSARY)).orElse(null);
                // Earlier years are outside the range of the column type.
                case DATE -> {
                    LocalDate parsed = LocalDate.parse(answer.text());
                    if (parsed.getYear() >= 1000) date = parsed;
                }
                case CHOICE -> code = answer.text().codePointCount(0, answer.text().length()) > CODE_LENGTH ? null : answer.text();
                default -> { } // BOOLEAN, STRING and TEXT have no typed column of their own.
            }
        }
        return new AnswerRow(linkId, rowKey, ordinal, answer.state().name(), answer.text(), decimal, date, code);
    }

    private static boolean isInRange(BigDecimal value) {
        return value.stripTrailingZeros().scale() <= DECIMAL_SCALE && value.abs().compareTo(DECIMAL_LIMIT) < 0;
    }
}
