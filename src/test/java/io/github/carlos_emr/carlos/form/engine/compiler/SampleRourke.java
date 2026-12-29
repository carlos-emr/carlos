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
package io.github.carlos_emr.carlos.form.engine.compiler;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;

/** Synthetic fields and artwork on the real visit, flag and supplemental-note relations. */
public final class SampleRourke {
    private SampleRourke() { }

    /**
     * Writes the synthetic Rourke package to a test directory and compiles it.
     *
     * @param destination package directory in the test workspace, created if necessary
     * @param year Rourke edition, either {@code "2017"} or {@code "2020"}
     * @return the compiled {@link FormPlan} for the requested edition
     * @throws IllegalArgumentException if the edition is unsupported
     * @throws UncheckedIOException if the sample cannot be read or written
     * @throws SpecException if the compiler rejects the written package
     */
    public static FormPlan plan(Path destination, String year) throws SpecException {
        of(year).write(destination);
        return SamplePackage.compiler().compile(destination);
    }

    /**
     * Builds an editable in-memory package with synthetic guide artwork and the edition's storage mapping.
     *
     * @param year Rourke edition, either {@code "2017"} or {@code "2020"}
     * @return a new {@link SamplePackage} for the requested edition
     * @throws IllegalArgumentException if the edition is unsupported
     * @throws UncheckedIOException if the underlying sample cannot be read
     */
    public static SamplePackage of(String year) {
        if (!"2017".equals(year) && !"2020".equals(year)) throw new IllegalArgumentException("Unsupported Rourke edition");
        String id = "rourke-" + year;
        String source = "formRourke" + year;
        // The real package supplies the title and edition separately. Keep the questions and artwork synthetic.
        String title = "Rourke Baby Record";
        return SamplePackage.of("shape-map")
                .edit("manifest.json", file -> file.put("id", id).put("edition", year).put("title", title).putObject("requires").putArray("operations"))
                .edit(SamplePackage.QUESTIONNAIRE, file -> {
                    file.put("url", "https://carlos-emr.github.io/native-forms/Questionnaire/" + id).put("title", title);
                    file.set("item", SamplePackage.parse("""
                            [{'linkId':'page-1','text':'Guide','type':'group','item':[
                              {'linkId':'c_pName','type':'string','text':'Saved name'},
                              {'linkId':'c_birthDate','type':'date','text':'Saved birthday'},
                              {'linkId':'p1_birthRemarksr1','type':'boolean','text':'Checked'},
                              {'linkId':'p3_immunization','type':'text','text':'First note'},
                              {'linkId':'p4_immunization','type':'text','text':'Second note'}]}]
                            """));
                })
                .layout(layout -> {
                    layout.removeAll();
                    layout.putObject("controls").putObject("p1_birthRemarksr1").put("control", "checkbox");
                    layout.putArray("pages").addObject().put("id", "guide").put("label", "Guide");
                })
                .edit("assets/registration.json", file -> {
                    file.removeAll().put("format", 1).putObject("names").put("en", title);
                    file.putArray("entries").addObject().put("id", id).put("label", title);
                    file.putObject("chartExport").put("report", "print").put("selection", "all");
                    file.putObject("history").putArray("sources").add(source);
                })
                .edit("assets/behaviour.json", file -> file.removeAll().put("format", 1))
                .edit("assets/storage.json", storage -> storage(storage, source))
                .edit("assets/reports.json", SampleRourke::reports);
    }

    private static void storage(ObjectNode storage, String source) {
        storage.remove(List.of("columns", "retained"));
        storage.put("source", source);
        var children = storage.putObject("children");
        children.set("flags", SamplePackage.parse("""
                {'kind':'flags','owner':'form_id','match':{'form_name':'%s'},'key':['field_name'],'value':'value'}
                """.formatted(source)));
        var fields = storage.putObject("fields");
        fields.putObject("c_pName").put("column", "c_pName").put("unset", "blank");
        fields.putObject("c_birthDate").put("column", "c_birthDate");
        fields.set("p1_birthRemarksr1", SamplePackage.parse("""
                {'child':'flags','key':['p1_birthRemarksr1'],'cleared':'remove','unset':'absent'}
                """));
        boolean supplemental = "formRourke2017".equals(source);
        if (supplemental) children.set("notes", SamplePackage.parse("""
                {'kind':'cells','owner':'form_id','patient':'demographic_no','match':{'form_class':'Rourke2017'},
                 'key':['note_key'],'value':'note_text','author':'lastUpdateUser','edited':'lastUpdateDate','optional':true}
                """));
        for (String key : List.of("p3_immunization", "p4_immunization")) {
            var field = fields.putObject(key);
            if (supplemental) {
                field.put("child", "notes").put("cleared", "remove").put("unset", "absent").putArray("key").add(key);
            } else field.put("column", key).put("unset", "blank");
        }
    }

    private static void reports(ObjectNode file) {
        var print = file.putObject("reports").putObject("print");
        print.put("title", "FAKE Guides").put("file", "guides").put("shows", "saved");
        var sheets = print.putArray("sheets");
        for (int page = 1; page <= 5; page++) {
            var sheet = sheets.addObject().put("id", "page" + page);
            sheet.putArray("size").add(612).add(792);
            sheet.putObject("background").put("asset", "assets/grid.png");
            var marks = sheet.putArray("marks");
            marks.addObject().put("kind", "caption").put("text", page == 5 ? "FAKE Growth" : "FAKE Guide " + page).put("x", 72).put("y", 740);
            switch (page) {
                case 1 -> {
                    marks.add(SamplePackage.parse("{'kind':'text','value':{'item':'c_pName'},'x':72,'y':700}"));
                    marks.add(SamplePackage.parse("""
                            {'kind':'text','value':{'format':[{'item':'c_birthDate'},'yyyy-MM-dd']},'item':['c_birthDate'],'x':72,'y':670}
                            """));
                }
                case 2 -> marks.add(SamplePackage.parse("""
                        {'kind':'text','value':{'if':[{'item':'p1_birthRemarksr1'},'FAKE Tick','']},'item':['p1_birthRemarksr1'],'x':72,'y':700}
                        """));
                case 3, 4 -> marks.add(SamplePackage.parse("""
                        {'kind':'text','value':{'item':'p%d_immunization'},'x':72,'y':700,
                         'width':400,'height':60,'wrap':true,'minSize':7,'overflow':'continue'}
                        """.formatted(page)));
            }
        }
        print.set("selections", SamplePackage.parse("""
                {'all':{'label':'All guides','sheets':['page1','page2','page3','page4']},
                 'growth':{'label':'Other sheet','sheets':['page5']}}
                """));
    }
}
