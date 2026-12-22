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

import static io.github.carlos_emr.carlos.form.engine.store.StoreDatabase.OTHER_PATIENT;
import static io.github.carlos_emr.carlos.form.engine.store.StoreDatabase.PATIENT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/** The tables refuse a damaged or foreign row also when a statement does not come from the engine. */
@Tag("integration")
@EnabledIfSystemProperty(named = StoreDatabase.PROPERTY, matches = ".+")
class StoreConstraintsIntegrationTest {
    private static final String REVISION = "INSERT INTO native_form_revision (instance_id, demographic_no, revision_no, previous_no, release_id, provider_no, security_no, recorded_at, submission, "
            + "is_complete, language_tag, snapshot, snapshot_sha256, lastUpdateUser) SELECT instance_id, %s, %s, %s, release_id, provider_no, security_no, recorded_at, submission, "
            + "is_complete, language_tag, %s, %s, lastUpdateUser FROM native_form_revision WHERE revision_id = ?";
    private static final String ANSWER = "INSERT INTO native_form_answer (revision_id, demographic_no, link_id, row_key, ordinal, answer_state, value_text, lastUpdateUser) VALUES (?, ?, %s, 'test')";
    private StoreDatabase database;
    private int first;

    @BeforeEach
    void open() {
        database = new StoreDatabase(StoreDatabase.PACKAGED);
        var answers = new Answers(Map.of("comments", Answer.of("FAKE")), Map.of("medicines", List.of()));
        first = database.save(database.generic, SamplePackage.plan("visit-check"), StoreDatabase.revision(null, answers, Map.of(), LocalDateTime.of(2026, 3, 4, 10, 20))).ref().id();
    }

    @AfterEach
    void close() throws Exception {
        database.close();
    }

    private void refused(String constraint, String statement, Object... values) {
        assertThatThrownBy(() -> database.sql(statement, values)).as(constraint).rootCause().hasMessageContaining(constraint);
    }

    @Test
    void shouldRefuseRevision_whenChainPatientOrDigestIsWrong() {
        String sha = "UNHEX(SHA2(snapshot, 256))";
        refused("ck_native_revision_snapshot", REVISION.formatted("demographic_no", "2", "1", "REPLACE(snapshot, 'FAKE', 'OTHER')", "snapshot_sha256"), first);
        refused("ck_native_revision_snapshot", REVISION.formatted("demographic_no", "2", "1", "'[]'", "UNHEX(SHA2('[]', 256))"), first);
        refused("ck_native_revision_chain", REVISION.formatted("demographic_no", "3", "1", "snapshot", sha), first);
        refused("ck_native_revision_chain", REVISION.formatted("demographic_no", "2", "NULL", "snapshot", sha), first);
        refused("fk_native_revision_previous", REVISION.formatted("demographic_no", "3", "2", "snapshot", sha), first);
        refused("fk_native_revision_instance", REVISION.formatted(Integer.toString(OTHER_PATIENT), "2", "1", "snapshot", sha), first);
        refused("uq_native_revision_number", REVISION.formatted("demographic_no", "1", "NULL", "snapshot", sha), first);

        // The right row is accepted, so each refusal above has the one reason that it names.
        assertThat(database.sql(REVISION.formatted("demographic_no", "2", "1", "snapshot", sha), first)).isPositive();
    }

    @Test
    void shouldRefuseChange_ofWhatWasSaved() {
        refused("ck_native_revision_snapshot", "UPDATE native_form_revision SET snapshot = REPLACE(snapshot, 'FAKE', 'OTHER') WHERE revision_id = ?", first);
        refused("fk_native_answer_revision", "DELETE FROM native_form_revision WHERE revision_id = ?", first);
        refused("fk_native_revision_instance", "DELETE FROM native_form_instance WHERE demographic_no = ?", PATIENT);
        refused("fk_native_revision_instance", "UPDATE native_form_instance SET demographic_no = ? WHERE demographic_no = ?", OTHER_PATIENT, PATIENT);
        refused("fk_native_answer_revision", "UPDATE native_form_answer SET demographic_no = ? WHERE revision_id = ?", OTHER_PATIENT, first);
        refused("fk_native_revision_release", "DELETE r FROM native_form_release r JOIN native_form_revision v ON v.release_id = r.release_id WHERE v.revision_id = ?", first);
    }

    @Test
    void shouldRefuseAnswer_whenPatientStateOrRowIsWrong() {
        refused("fk_native_answer_revision", ANSWER.formatted("'x', '', 0, 'VALUE', 'a'"), first, OTHER_PATIENT);
        refused("ck_native_answer_state", ANSWER.formatted("'x', '', 0, 'NULL', 'a'"), first, PATIENT);
        refused("ck_native_answer_state", ANSWER.formatted("'x', '', 0, 'VALUE', ''"), first, PATIENT);
        refused("ck_native_answer_state", ANSWER.formatted("'x', '', 0, 'BLANK', ' '"), first, PATIENT);
        refused("ck_native_answer_state", ANSWER.formatted("'x', '', 0, 'VALUE', NULL"), first, PATIENT);
        refused("ck_native_answer_state", ANSWER.formatted("'x', '', 0, 'OTHER', 'a'"), first, PATIENT);
        refused("ck_native_answer_row", ANSWER.formatted("'x', 'r1', 0, 'VALUE', 'a'"), first, PATIENT);
        refused("ck_native_answer_row", ANSWER.formatted("'x', '', 1, 'VALUE', 'a'"), first, PATIENT);
        refused("PRIMARY", ANSWER.formatted("'comments', '', 0, 'VALUE', 'a'"), first, PATIENT);
        database.sql(ANSWER.formatted("'x', 'r1', 1, 'VALUE', 'a'"), first, PATIENT);
    }

    @Test
    void shouldRefuseSource_whenContinuationIsIncomplete() {
        String insert = "INSERT INTO native_form_source (source_key, label, form_names, origin, relations, access_policy, counts, listed, write_mode, high_water_id, next_id, lastUpdateUser) "
                + "VALUES ('fakeRow', 'FAKE', '[]', 'carlos', '{\"record\":{\"table\":\"x\"}}', '{}', 'revisions', 'listed', %s, 'test')";
        for (String marks : List.of("'frozen', NULL, NULL", "'frozen', 5, 5", "'frozen', -1, 1", "'append', 5, 6", "'none', NULL, 6")) refused("ck_native_source_continuation", insert.formatted(marks));
        refused("ck_native_source_codes", insert.formatted("'other', NULL, NULL"));
        refused("ck_native_source_json", insert.formatted("'none', NULL, NULL").replace("\"table\"", "\"name\""));
        database.sql(insert.formatted("'frozen', 5, 6"));
    }
}
