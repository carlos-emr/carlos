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

import static io.github.carlos_emr.carlos.form.engine.store.StoreDatabase.OTHER_PATIENT;
import static io.github.carlos_emr.carlos.form.engine.store.StoreDatabase.PATIENT;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.FormBackend.Excerpt;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A few answers of many records are the same as those of the complete records. */
@Tag("integration")
@DisplayName("Some answers of many records")
class ExcerptsIntegrationTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 3, 4, 10, 20, 30);

    @TempDir
    Path directory;
    private StoreDatabase database;

    @BeforeEach
    void open() {
        database = new StoreDatabase(StoreDatabase.PACKAGED);
        database.script("/native-forms/samples/tables.sql");
    }

    @AfterEach
    void close() throws Exception {
        if (database != null) database.close();
    }

    private FormPlan shapes(String write) {
        database.grant(SamplePackage.parse("""
                {'format':1,'sources':[{'key':'fakeShapes','label':'FAKE','names':['FakeShapes'],'write':'%s','relations':{
                 'record':{'table':'formFakeShapes','id':'ID','patient':'demographic_no','created':'formCreated','edited':'formEdited','author':'provider_no'},
                 'marks':{'table':'formFakeShapeMarks','owner':'shape_id','match':{'form_class':'FakeShapes'}},'cells':{'table':'formFakeShapeCells','owner':'shape_id'}}}]}""".formatted(write)));
        var sample = SamplePackage.of("shape-map");
        return FakePlans.compile(write.equals("frozen") ? sample.continued() : sample, directory);
    }

    private RecordRef row(int patient, String remark, String area) {
        int id = database.sql("INSERT INTO formFakeShapes (demographic_no, provider_no, formCreated, formEdited, remark, area) VALUES (?, '7', '2014-01-01', '2015-01-02 10:00:00', ?, ?)",
                patient, remark, area);
        database.sql("INSERT INTO formFakeShapeMarks (shape_id, form_class, field_name, val) VALUES (?, 'FakeShapes', 'circle', 1)", id);
        return new RecordRef("fakeShapes", id);
    }

    private static Excerpt only(Excerpt one, Set<String> linkIds) {
        var answers = linkIds.stream().filter(linkId -> Objects.nonNull(one.answers().get(linkId))).collect(Collectors.toMap(linkId -> linkId, one.answers()::get));
        return new Excerpt(one.ref(), one.author(), one.created(), one.edited(), one.origin(), answers);
    }

    /** Compared with what a complete read gives for the same questions. */
    private void assertSame(FormBackend store, FormPlan plan, List<RecordRef> refs, Set<String> linkIds) {
        var found = store.excerpts(plan, PATIENT, refs, linkIds);
        assertThat(found).containsOnlyKeys(refs);
        for (var ref : refs) {
            assertThat(only(found.get(ref), linkIds)).isEqualTo(only(Excerpt.of(store.read(plan, PATIENT, ref).orElseThrow()), linkIds));
        }
    }

    @Test
    void shouldGiveSameAnswers_ofOriginalRows() {
        FormPlan plan = shapes("append");
        var old = List.of(row(PATIENT, "", "about 4"), row(PATIENT, "FAKE", null));
        var base = database.mapped.read(plan, PATIENT, old.getLast()).orElseThrow();
        var saved = database.save(database.mapped, plan, StoreDatabase.revision(base, base.answers(), Map.of(), NOW)).ref();
        var other = row(OTHER_PATIENT, "FAKE other", "1");

        assertSame(database.mapped, plan, List.of(old.getFirst(), old.getLast(), saved), Set.of("remark", "area", "measuredOn"));
        // This answer is in a relation of its own.
        assertSame(database.mapped, plan, List.of(old.getFirst(), old.getLast(), saved), Set.of("remark", "circleSeen"));

        assertThat(database.mapped.excerpts(plan, PATIENT, List.of(old.getLast(), saved), Set.of("area"))).containsOnlyKeys(old.getLast(), saved)
                .hasEntrySatisfying(old.getLast(), one -> assertThat(one).returns("unknown", Excerpt::origin).returns(Map.of("area", Answer.NULL), Excerpt::answers))
                .hasEntrySatisfying(saved, one -> assertThat(one).returns("carlos", Excerpt::origin).returns(NOW, Excerpt::edited));
        assertThat(database.mapped.excerpts(plan, PATIENT, List.of(other, new RecordRef("formGone", saved.id())), Set.of("remark"))).isEmpty();
    }

    @Test
    void shouldGiveSameAnswers_ofContinuedAndOwnRecords() {
        shapes("append");
        var old = row(PATIENT, "FAKE", "1");
        FormPlan plan = shapes("frozen");
        var base = database.continued.read(plan, PATIENT, old).orElseThrow();
        var saved = database.save(database.continued, plan, StoreDatabase.revision(base, base.answers(), Map.of(), NOW)).ref();
        assertSame(database.continued, plan, List.of(old, saved), Set.of("remark", "circleSeen"));

        FormPlan visits = SamplePackage.plan("visit-check");
        var one = database.save(database.generic, visits, StoreDatabase.revision(null, new Answers(Map.of("changeNote", Answer.of("FAKE")), Map.of()), Map.of(), NOW)).ref();
        assertSame(database.generic, visits, List.of(one), Set.of("changeNote", "totalScore"));
    }
}
