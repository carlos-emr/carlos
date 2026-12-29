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

import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.KeptGroup;
import io.github.carlos_emr.carlos.form.engine.plan.Message;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.plan.Question.Type;
import io.github.carlos_emr.carlos.form.engine.plan.Storage;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Codec;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/** Plans of the FAKE samples with changes, and one plan whose record has every kind of column. */
final class FakePlans {
    /** Number of plain text columns that make the wide record wide. */
    static final int FILLERS = 150;

    private FakePlans() { }

    static FormPlan compile(SamplePackage sample, Path directory) {
        try {
            sample.write(directory);
            return SamplePackage.compiler().compile(directory);
        } catch (SpecException failure) {
            throw new IllegalStateException(failure);
        }
    }

    static Question question(String linkId, Type type, String... codes) {
        return new Question(linkId, type, linkId, "page-1", null, Arrays.stream(codes).map(code -> new Question.Option(null, code, code)).toList(), false, false, 0, null);
    }

    static Storage.Field field(String linkId, Codec codec, String cleared, String unset) {
        return new Storage.Field(linkId, linkId, null, List.of(), codec, null, null, cleared, unset, null, false, Set.of(), false);
    }

    /** The plan with other questions and storage, as a later release of the same package could have them. */
    static FormPlan with(FormPlan plan, String manifest, List<Question> questions, Storage storage) {
        var byId = new LinkedHashMap<String, Question>();
        questions.forEach(question -> byId.put(question.linkId(), question));
        return new FormPlan(plan.id(), plan.edition(), plan.release(), plan.specification(), plan.title(), plan.language(), plan.region(), manifest, byId, plan.groups(), plan.pages(),
                plan.layout(), plan.layoutExpressions(), plan.registration(), plan.behaviour(), storage, plan.reports(), plan.locales(), plan.alternates(), plan.operations(), plan.assets());
    }

    /** The sample as another release of the same form. */
    static FormPlan release(String sample, String release, Path directory) {
        return compile(SamplePackage.of(sample).edit("manifest.json", manifest -> manifest.put("release", release))
                .edit(SamplePackage.QUESTIONNAIRE, questionnaire -> questionnaire.put("version", release)), directory.resolve(sample + release));
    }

    static FormPlan wide() {
        return wide(wideRecord(new Storage.Moment("formCreated", "date", false, false, null), null));
    }

    static Storage.RecordColumns wideRecord(Storage.Moment created, Storage.SavedPage page) {
        return new Storage.RecordColumns("ID", "demographic_no", "provider_no", true, created, new Storage.Moment("formEdited", "timestamp", true, true, null), null, Set.of(), page);
    }

    /**
     * One record relation with a question for each conversion, many plain texts, and columns that have no question.
     *
     * @param more questions without any rule for an empty answer, on columns of the same name, on the date of creation, the date of the edit or the page of the last save
     */
    static FormPlan wide(Storage.RecordColumns record, Question... more) {
        var questions = new ArrayList<Question>();
        var fields = new LinkedHashMap<String, Storage.Field>();
        add(questions, fields, question("w_latin", Type.STRING), Codec.TEXT, null, "blank");
        add(questions, fields, question("w_utf3", Type.TEXT), Codec.TEXT, "blank", "null");
        add(questions, fields, question("w_utf4", Type.TEXT), Codec.TEXT, "null", "null");
        add(questions, fields, question("w_char", Type.STRING), Codec.TEXT, "null", "null");
        add(questions, fields, question("w_flag", Type.BOOLEAN), Codec.FLAG, "zero", "zero");
        add(questions, fields, question("w_nullflag", Type.BOOLEAN), Codec.FLAG, "null", "null");
        questions.add(question("w_word", Type.BOOLEAN));
        fields.put("w_word", new Storage.Field("w_word", "w_word", null, List.of(), Codec.FLAG_TEXT, "on", null, null, null, null, false, Set.of(), false));
        add(questions, fields, question("w_int", Type.DECIMAL), Codec.INTEGER, "null", "null");
        add(questions, fields, question("w_dec", Type.DECIMAL), Codec.DECIMAL, "null", "null");
        add(questions, fields, question("w_double", Type.DECIMAL), Codec.DECIMAL, "null", "null");
        add(questions, fields, question("w_float", Type.DECIMAL), Codec.DECIMAL, "null", "null");
        add(questions, fields, question("w_free", Type.DECIMAL), Codec.DECIMAL, "null", "null");
        add(questions, fields, question("w_date", Type.DATE), Codec.DATE, "null", "null");
        add(questions, fields, question("w_stamp", Type.DATE), Codec.TIMESTAMP, "null", "null");
        add(questions, fields, question("w_moment", Type.STRING), Codec.TIMESTAMP, "null", "null");
        add(questions, fields, question("w_time", Type.STRING), Codec.TIME, "null", "null");
        questions.add(question("w_dmy", Type.DATE));
        fields.put("w_dmy", new Storage.Field("w_dmy", "w_dmy", null, List.of(), Codec.DATE_TEXT, null, null, "blank", "null", "dd/MM/yyyy", false, Set.of(), false));
        add(questions, fields, question("w_code", Type.CHOICE, "A", "B"), Codec.CODE, "null", "null");
        add(questions, fields, question("w_number", Type.CHOICE, "1", "2"), Codec.CODE, "null", "null");
        add(questions, fields, question("w_opaque", Type.STRING), Codec.OPAQUE, "null", "null");
        for (String filler : fillers()) add(questions, fields, question(filler, Type.STRING), Codec.TEXT, "blank", "null");
        for (Question question : more) {
            boolean hasOwnColumn = question.linkId().equals(record.created().item()) || question.linkId().equals(record.edited().item()) || record.page() != null && question.linkId().equals(record.page().item());
            if (hasOwnColumn) questions.add(question);
            else add(questions, fields, question, null, null, null);
        }
        var storage = new Storage(Storage.Backend.MAPPED, "fakeWide", record, Map.of(), fields, Map.of(), List.of(new Storage.Retained("x_note", Message.of("FAKE note"), KeptGroup.ANSWERS, Set.of(), null),
                new Storage.Retained("x_hidden", Message.of("FAKE hidden"), KeptGroup.DETAILS, Set.of(), null)), false);
        return with(SamplePackage.plan("shape-map"), "cd".repeat(32), questions, storage);
    }

    static List<String> fillers() {
        return Stream.iterate(1, number -> number + 1).limit(FILLERS).map("f%03d"::formatted).toList();
    }

    private static void add(List<Question> questions, Map<String, Storage.Field> fields, Question question, Codec codec, String cleared, String unset) {
        questions.add(question);
        fields.put(question.linkId(), field(question.linkId(), codec, cleared, unset));
    }

    /** The visit check as a form whose old records hold their medicines as a list in the column {@code drugs}. */
    static FormPlan withList(Path directory) {
        return compile(listSample(), directory);
    }

    /** The same, except that a question reads the number of the clinician that stands beside the list. */
    static FormPlan withBeside(Path directory) {
        return compile(listSample().edit("assets/storage.json", storage -> storage.withObject("/fields").remove("patientName"))
                .set("storage", "/children/list/beside", "{'patientName': 'providerNo'}"), directory);
    }

    static SamplePackage listSample() {
        var sample = SamplePackage.of("visit-check");
        var fields = new StringBuilder();
        for (var page : sample.json(SamplePackage.QUESTIONNAIRE).get("item")) {
            for (var item : page.get("item")) if (!item.has("item")) fields.append("'%1$s': {'column': '%1$s'},".formatted(item.get("linkId").textValue()));
        }
        // The questions of a list are texts.
        for (int question : new int[] {2, 3}) sample.set("questionnaire", "/item/1/item/0/item/" + question + "/type", "'string'");
        return sample.edit("assets/storage.json", storage -> storage.put("backend", "continued").put("source", "fakeVisits"))
                .set("storage", "/record", "{'id': 'ID', 'patient': 'demographic_no'}")
                .set("storage", "/children", "{'list': {'kind': 'list', 'column': 'drugs', 'group': 'medicines', 'at': 'entries'}}")
                .set("storage", "/fields", "{" + fields + """
                        'medicineName': {'child': 'list', 'key': ['what']}, 'medicineDose': {'child': 'list', 'key': ['how much']},
                        'medicineStart': {'child': 'list', 'key': ['since']}, 'medicineDaily': {'child': 'list', 'key': ['daily']}}""");
    }

    /** Its old relation. Like the first forms with such lists it knows only the day of a save. */
    static String listTable(FormPlan plan, String type) {
        var columns = plan.questions().values().stream().filter(question -> question.group() == null).map(question -> question.linkId() + switch (question.type()) {
            case BOOLEAN -> " tinyint(1)";
            case DECIMAL -> " decimal(10,2)";
            case DATE -> " date";
            default -> " varchar(500)";
        } + " DEFAULT NULL,").toList();
        return "CREATE TABLE formFakeVisits (ID int(11) NOT NULL AUTO_INCREMENT PRIMARY KEY, demographic_no int(10) NOT NULL, provider_no int(10) NOT NULL, formCreated date DEFAULT NULL, "
                + "formEdited date DEFAULT NULL, " + String.join(" ", columns) + " drugs " + type + " DEFAULT NULL) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4";
    }

    static final String WIDE_TABLE = """
            CREATE TABLE formFakeWide (
              ID int(10) NOT NULL AUTO_INCREMENT PRIMARY KEY, demographic_no int(10) NOT NULL DEFAULT 0, provider_no int(10) DEFAULT NULL, formCreated date DEFAULT NULL,
              formEdited timestamp NOT NULL DEFAULT current_timestamp() ON UPDATE current_timestamp(),
              w_latin varchar(10) NOT NULL DEFAULT '', w_utf3 text CHARACTER SET utf8mb3, w_utf4 text CHARACTER SET utf8mb4, w_char char(5) DEFAULT NULL,
              w_flag tinyint(1) NOT NULL DEFAULT 0, w_nullflag tinyint(1) DEFAULT NULL, w_word varchar(3) DEFAULT NULL, w_int smallint(6) DEFAULT NULL, w_dec decimal(5,2) DEFAULT NULL,
              w_double double DEFAULT NULL, w_float float DEFAULT NULL, w_free varchar(10) DEFAULT NULL, w_date date DEFAULT NULL, w_stamp datetime DEFAULT NULL, w_moment datetime DEFAULT NULL,
              w_time time DEFAULT NULL, w_dmy varchar(10) DEFAULT NULL, w_code char(1) DEFAULT NULL, w_number tinyint(4) DEFAULT NULL, w_opaque blob DEFAULT NULL,
              x_note varchar(50) DEFAULT NULL, x_hidden varchar(50) DEFAULT NULL, x_bits bit(5) DEFAULT NULL, x_zero datetime NOT NULL DEFAULT '0000-00-00 00:00:00', x_year year(4) DEFAULT NULL,
              x_enum enum('a','b') NOT NULL, x_blob varbinary(20) DEFAULT NULL, x_required varchar(20) NOT NULL, x_count int(11) NOT NULL, x_moment timestamp NULL DEFAULT NULL,
              x_fine datetime(6) DEFAULT NULL, x_sum int(11) GENERATED ALWAYS AS (w_int + 1) VIRTUAL,
            """ + String.join("\n", fillers().stream().map(name -> name + " varchar(20) DEFAULT NULL,").toList()) + """

              KEY patient (demographic_no)) ENGINE=InnoDB DEFAULT CHARSET=latin1""";

    static com.fasterxml.jackson.databind.JsonNode source(String key, String table, String write) {
        return SamplePackage.parse("""
                {'format':1,'sources':[{'key':'%s','label':'FAKE %s','names':['%s'],'write':'%s','relations':{'record':{'table':'%s','id':'ID','patient':'demographic_no',
                 'created':'formCreated','edited':'formEdited','author':'provider_no'}}}]}""".formatted(key, key, key, write, table));
    }
}
