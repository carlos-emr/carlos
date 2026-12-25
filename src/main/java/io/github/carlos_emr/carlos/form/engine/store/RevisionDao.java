/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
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
    private final StoreJdbc jdbc;

    RevisionDao(StoreJdbc jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * @param record identifier in the source, 0 for a record that belongs to the engine alone
     * @param continued source row that the record continues, 0 when it continues none
     * @param first release of revision 1
     */
    record Row(int id, int instance, int number, int newest, String source, int record, String provider, String created, String recorded, String submission,
               boolean complete, String language, String manifest, String snapshot, int continued, Beginning first) {
        RecordRef ref(String formKey) {
            return source == null ? new RecordRef(formKey, id) : new RecordRef(source, record);
        }

        String fingerprint() {
            return Fingerprint.of(Arrays.asList(Integer.toString(id), Integer.toString(instance), Integer.toString(number), source, Integer.toString(record), provider,
                    created, recorded, submission, Boolean.toString(complete), language, manifest, snapshot));
        }
    }

    /** One revision of a form. {@code source} null means the engine's own numbering. */
    Optional<Row> find(String formKey, int demographicNo, String source, int id) {
        return select(source == null ? "r.source_key IS NULL AND r.revision_id = ?" : "r.source_record_id = ? AND r.source_key = ?",
                source == null ? List.of(formKey, demographicNo, id) : List.of(formKey, demographicNo, id, source));
    }

    /** Newest revision of the record of this form and patient that was saved last. Within a record the number counts, not the clock. */
    Optional<Row> latest(String formKey, int demographicNo, String source) {
        return select((source == null ? "r.source_key IS NULL" : "r.source_key = ?")
                + " AND r.revision_no = (SELECT MAX(m.revision_no) FROM native_form_revision m WHERE m.instance_id = r.instance_id) ORDER BY r.recorded_at DESC, r.revision_id DESC LIMIT 1",
                source == null ? List.of(formKey, demographicNo) : List.of(formKey, demographicNo, source));
    }

    Optional<Row> newest(String formKey, int demographicNo, int instance) {
        return select("r.instance_id = ? ORDER BY r.revision_no DESC LIMIT 1", List.of(formKey, demographicNo, instance));
    }

    /** Record that continues one row of a frozen source. */
    Optional<Integer> continuation(String source, int record) {
        return jdbc.sql("SELECT instance_id FROM native_form_instance WHERE source_key = ? AND source_record_id = ?").params(source, record).query(Integer.class).optional();
    }

    /**
     * @param origin identifier of the source row that the record continues, 0 when it continues none
     * @param newest whether no later revision of the same record exists
     */
    record Listed(int instance, int origin, RecordSummary summary, boolean newest) { }

    /** All revisions of one patient. {@code sources} empty means those with the engine's own numbering. */
    List<Listed> list(int demographicNo, List<String> sources) {
        return jdbc.sql("""
                SELECT r.instance_id, COALESCE(i.source_record_id, 0), r.source_key, COALESCE(r.source_record_id, r.revision_id), i.form_key, CAST(i.created_at AS CHAR),
                       CAST(r.recorded_at AS CHAR), r.provider_no, LOWER(HEX(l.manifest_sha256)), r.is_complete = 1,
                       r.revision_no = (SELECT MAX(n.revision_no) FROM native_form_revision n WHERE n.instance_id = r.instance_id)
                  FROM native_form_revision r JOIN native_form_instance i ON i.instance_id = r.instance_id JOIN native_form_release l ON l.release_id = r.release_id
                 WHERE r.demographic_no = :patient AND\s""" + (sources.isEmpty() ? "r.source_key IS NULL" : "r.source_key IN (:sources)")
                + " ORDER BY r.recorded_at DESC, r.revision_id DESC").param("patient", demographicNo).param("sources", sources).query((row, index) -> {
            String source = row.getString(3) == null ? row.getString(5) : row.getString(3);
            return new Listed(row.getInt(1), row.getInt(2), new RecordSummary(new RecordRef(source, row.getInt(4)), row.getString(5), AnswerText.moment(row.getString(6)),
                    AnswerText.moment(row.getString(7)), row.getString(8), row.getString(9), "carlos", row.getBoolean(10), row.getBoolean(11)), row.getBoolean(11));
        }).list();
    }

    /** Point lookup of one engine-numbered revision for a patient, avoiding a full scan of all patient revisions. */
    Optional<RecordSummary> findSummary(int demographicNo, RecordRef ref) {
        return jdbc.sql("""
                SELECT i.form_key, CAST(i.created_at AS CHAR), CAST(r.recorded_at AS CHAR), r.provider_no, LOWER(HEX(l.manifest_sha256)), r.is_complete = 1,
                       r.revision_no = (SELECT MAX(n.revision_no) FROM native_form_revision n WHERE n.instance_id = r.instance_id)
                  FROM native_form_revision r JOIN native_form_instance i ON i.instance_id = r.instance_id JOIN native_form_release l ON l.release_id = r.release_id
                 WHERE r.demographic_no = :patient AND r.source_key IS NULL AND i.form_key = :formKey AND r.revision_id = :revisionId""")
                .param("patient", demographicNo).param("formKey", ref.source()).param("revisionId", ref.id())
                .query((row, index) -> new RecordSummary(ref, row.getString(1), AnswerText.moment(row.getString(2)),
                        AnswerText.moment(row.getString(3)), row.getString(4), row.getString(5), "carlos", row.getBoolean(6), row.getBoolean(7)))
                .optional();
    }

    private Optional<Row> select(String condition, List<Object> values) {
        record Found(Row row, String digest) { }
        return jdbc.sql("""
                SELECT r.revision_id, r.instance_id, r.revision_no, (SELECT MAX(n.revision_no) FROM native_form_revision n WHERE n.instance_id = r.instance_id),
                       r.source_key, COALESCE(r.source_record_id, 0), r.provider_no, CAST(i.created_at AS CHAR), CAST(r.recorded_at AS CHAR), r.submission, r.is_complete = 1,
                       r.language_tag, LOWER(HEX(l.manifest_sha256)), r.snapshot, LOWER(HEX(r.snapshot_sha256)),
                       COALESCE(i.source_record_id, 0), LOWER(HEX(b.manifest_sha256)), b.form_release
                  FROM native_form_revision r
                  JOIN native_form_instance i ON i.instance_id = r.instance_id AND i.demographic_no = r.demographic_no
                  JOIN native_form_release l ON l.release_id = r.release_id
                  JOIN native_form_revision f ON f.instance_id = r.instance_id AND f.revision_no = 1
                  JOIN native_form_release b ON b.release_id = f.release_id
                 WHERE i.form_key = ? AND r.demographic_no = ? AND\s""" + condition).params(values)
                .query((row, index) -> new Found(new Row(row.getInt(1), row.getInt(2), row.getInt(3), row.getInt(4), row.getString(5), row.getInt(6), row.getString(7), row.getString(8),
                        row.getString(9), row.getString(10), row.getBoolean(11), row.getString(12), row.getString(13), row.getString(14),
                        row.getInt(16), new Beginning(row.getString(17), row.getString(18))), row.getString(15))).optional()
                .map(found -> {
                    if (!HexFormat.of().formatHex(Fingerprint.sha256(found.row().snapshot())).equals(found.digest())) throw new StoreRefusal(Code.ALTERED, "A stored snapshot does not match its digest");
                    return found.row();
                });
    }

    void lock(int revision) {
        jdbc.sql("SELECT revision_id FROM native_form_revision WHERE revision_id = ? FOR UPDATE").param(revision).query(Integer.class).optional();
    }

    int insertInstance(FormPlan plan, Revision revision, LocalDateTime created, String source, Integer record) {
        return jdbc.insert("""
                INSERT INTO native_form_instance (demographic_no, form_key, provider_no, security_no, appointment_no, created_at, source_key, source_record_id, lastUpdateUser)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""", Arrays.asList(revision.demographicNo(), plan.id(), revision.providerNo(), revision.securityNo(), revision.appointmentNo(),
                created.format(MICROSECOND), source, record, revision.providerNo()));
    }

    /** Appends the revision and its answers and returns it as stored, after an exact comparison. */
    Row insert(FormPlan plan, Revision revision, int instance, int number, int release, String source, int record, Snapshot content) {
        String snapshot = content.json(plan);
        String recorded = revision.recorded().format(MICROSECOND);
        int id = jdbc.insert("""
                INSERT INTO native_form_revision (instance_id, demographic_no, revision_no, previous_no, source_key, source_record_id, release_id, provider_no, security_no,
                                                  recorded_at, submission, is_complete, language_tag, snapshot, snapshot_sha256, lastUpdateUser)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", Arrays.asList(instance, revision.demographicNo(), number, number == 1 ? null : number - 1, source,
                source == null ? null : record, release, revision.providerNo(), revision.securityNo(), recorded, revision.submission(), revision.complete() ? 1 : 0, revision.language(),
                snapshot, Fingerprint.sha256(snapshot), revision.providerNo()));
        var answers = answers(plan, content);
        jdbc.insertAll("""
                INSERT INTO native_form_answer (revision_id, demographic_no, link_id, row_key, ordinal, answer_state, value_text, value_decimal, value_date, value_code, lastUpdateUser)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", answers.stream().map(answer -> {
            var values = new ArrayList<Object>(List.of(id, revision.demographicNo()));
            values.addAll(answer);
            values.add(revision.providerNo());
            return values.toArray();
        }).toList());
        Row stored = newest(plan.id(), revision.demographicNo(), instance).orElseThrow(() -> altered("revision"));
        var expected = new Row(id, instance, number, number, source, record, revision.providerNo(), stored.created(), recorded, revision.submission(), revision.complete(), revision.language(),
                plan.manifest(), snapshot, stored.continued(), stored.first());
        if (!stored.equals(expected)) throw altered("revision");
        if (!sorted(answers).equals(sorted(storedAnswers(id, revision.demographicNo())))) throw altered("answers");
        return stored;
    }

    private static StoreRefusal altered(String what) {
        return new StoreRefusal(Code.ALTERED, "Stored content differs from the submitted revision: " + what);
    }

    private static List<List<String>> sorted(List<List<String>> rows) {
        return rows.stream().sorted(Comparator.comparing(row -> row.get(0) + "\n" + row.get(1))).toList();
    }

    private List<List<String>> storedAnswers(int revision, int demographicNo) {
        return jdbc.sql("""
                SELECT link_id, row_key, CAST(ordinal AS CHAR), answer_state, value_text, CAST(value_decimal AS CHAR), CAST(value_date AS CHAR), value_code
                  FROM native_form_answer WHERE revision_id = ? AND demographic_no = ?""").params(revision, demographicNo).query((row, index) -> {
            var values = new ArrayList<String>();
            for (int i = 1; i <= 8; i++) values.add(row.getString(i));
            return (List<String>) values;
        }).list();
    }

    /** Columns of the typed copy, as the database prints them. */
    private static List<List<String>> answers(FormPlan plan, Snapshot content) {
        var rows = new ArrayList<List<String>>();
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

    private static List<String> answer(FormPlan plan, String linkId, String rowKey, int ordinal, Answer answer) {
        Question question = plan.questions().get(linkId);
        String decimal = null;
        String date = null;
        String code = null;
        if (question != null && answer.state() == Answer.State.VALUE && AnswerText.expresses(question, answer.text())) {
            switch (question.type()) {
                case DECIMAL -> decimal = AnswerText.decimal(answer.text()).filter(RevisionDao::isInRange).map(value -> value.setScale(DECIMAL_SCALE, RoundingMode.UNNECESSARY).toPlainString()).orElse(null);
                // Earlier years are outside the range of the column type.
                case DATE -> date = LocalDate.parse(answer.text()).getYear() < 1000 ? null : answer.text();
                case CHOICE -> code = answer.text().codePointCount(0, answer.text().length()) > CODE_LENGTH ? null : answer.text();
                default -> { } // BOOLEAN, STRING and TEXT have no typed column of their own.
            }
        }
        return Arrays.asList(linkId, rowKey, Integer.toString(ordinal), answer.state().name(), answer.text(), decimal, date, code);
    }

    private static boolean isInRange(BigDecimal value) {
        return value.stripTrailingZeros().scale() <= DECIMAL_SCALE && value.abs().compareTo(DECIMAL_LIMIT) < 0;
    }
}
