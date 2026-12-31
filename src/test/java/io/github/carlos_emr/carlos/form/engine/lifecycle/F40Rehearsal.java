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
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import static io.github.carlos_emr.carlos.form.engine.store.StoreDatabase.PATIENT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.documentManager.htmlpdf.service.HtmlPdfTestServices;
import io.github.carlos_emr.carlos.form.engine.availability.FormAvailability;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.catalog.SampleGeneration;
import io.github.carlos_emr.carlos.form.engine.compiler.DefaultPackageCompiler;
import io.github.carlos_emr.carlos.form.engine.contract.DeclaredContracts;
import io.github.carlos_emr.carlos.form.engine.expression.DefaultExpressionCompiler;
import io.github.carlos_emr.carlos.form.engine.history.ChartHistory;
import io.github.carlos_emr.carlos.form.engine.report.PdfReportRenderer;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.StoreDatabase;
import io.github.carlos_emr.carlos.form.engine.web.NativeFormRouter;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege.PrivilegeRow;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;

/** Opt-in F40 exercise against the external package. Use a fresh disposable migrated database for each run. */
public final class F40Rehearsal {
    private static final String ID = "mental-health";
    private static final String SOURCE = "formMentalHealth";
    private static final String MANIFEST = "b05440349e200c2a3a1a849739374ec3beeedb33df3e19cf20bfa40e3c566f50";
    private static final List<String> STAGES = List.of("referral", "assessment", "outcome");
    private static final List<List<String>> LISTS = List.of(
            List.of("r_rps", "r_rpi", "r_rmpi", "r_ir", "r_arm"),
            List.of("a_aps", "a_api", "a_ampi", "a_tp"),
            List.of("o_sp", "o_pe", "o_d", "o_pns"));

    private static final String REFERRED_BY = "Dr \"Sam\" O'Neil & <Co>";

    private F40Rehearsal() { }

    public static void main(String[] args) throws Exception {
        String province = args[0];
        String mode = args[1];
        assertThat(province).isIn("ON", "BC");
        assertThat(mode).isIn("mapped", "generic");
        Path sites = Path.of(args[2]);
        assertThat(System.getProperty(StoreDatabase.PROPERTY)).startsWith(
                "jdbc:mariadb://127.0.0.1:3306/f40_" + province.toLowerCase(java.util.Locale.ROOT) + "_" + mode + "?");
        try (var database = new StoreDatabase(StoreDatabase.PACKAGED)) {
            assertThat(database.one("SELECT COUNT(*) FROM formMentalHealth")).isEqualTo("0");
            if (mode.equals("mapped")) {
                database.sql("""
                        INSERT INTO formMentalHealth (demographic_no, provider_no, formCreated, formEdited, c_lastVisited,
                          r_rpi1, r_rpi2, r_rpi3, r_rps1, r_rps2, r_rps3, r_rpiOther)
                        VALUES (?, 101, '2025-05-01', '2025-05-01', 'assessment/ /', '30', '31', '99', '', '49', 'ab', 'FAKE prior')
                        """, PATIENT);
            }
            var contracts = new DeclaredContracts();
            var compiler = new DefaultPackageCompiler(new DefaultExpressionCompiler(), contracts, contracts);
            var catalog = SampleGeneration.open(sites.resolve("active"), compiler, database.inventory(), province);
            assertThat(catalog.problems()).isEmpty();
            var plan = catalog.active(ID).orElseThrow();
            assertThat(plan.manifest()).isEqualTo(MANIFEST);
            assertThat(plan.numbering()).isEqualTo(mode.equals("mapped") ? SOURCE : ID);

            var site = new FakeClinic(new FakeClinic.Stores(database.backends(), database.directory(), database.ledger(),
                    database.drafts(), database.deliveries(), database.transactions(), List::of));
            site.patient = PATIENT;
            site.forms.province = province;
            // Enable the province's actual menu registration in the synthetic clinic only.
            String address = database.one("SELECT form_value FROM encounterForm WHERE form_table = ?", SOURCE);
            site.forms.register("Mental Health", address, SOURCE, 1);
            site.forms.inventory.add(database.directory().source(SOURCE).orElseThrow());
            site.install(plan);
            site.forms.granted.put(MANIFEST, catalog.grantedSources(MANIFEST));
            site.facts.putAll(Map.of("provider.lastName", "FAKE-Doc", "provider.firstName", "Ada", "patient.rosterStatus", "RO",
                    "patient.phone", "1".repeat(41), "patient.firstName", "FAKE-Test", "patient.lastName", "FAKE-Store"));
            var history = history(site, catalog, database);
            checkAccess(site, history);
            checkAddresses(new NativeFormRouter(catalog, site.forms.registry));

            var renderer = new PdfReportRenderer(HtmlPdfTestServices.newService());
            site.day("2026-03-10");
            var opened = site.open(ID, "latestOrNew");
            if (mode.equals("mapped")) {
                assertThat(opened.page()).isEqualTo("page-2");
                checkHistoricalReferral(site, renderer, opened);
                site.save(FakeClinic.edit(opened.token()).page("page-3").set("o_outComments", "FAKE outcome only"));
                opened = site.open(ID, "latest");
                assertThat(opened.page()).isEqualTo("page-3");
                checkHistoricalReferral(site, renderer, opened);
            } else {
                assertThat(opened.initial().get("c_referredBy").text()).isEqualTo("FAKE-Doc, Ada");
                assertThat(opened.initial().getOrDefault("c_homePhone", Answer.NULL).isRecorded()).isFalse();
            }
            var expected = new LinkedHashMap<String, Answer>();
            var revisions = new LinkedHashMap<Integer, String>();
            for (int stage = 1; stage <= 3; stage++) {
                String name = STAGES.get(stage - 1);
                String page = "page-" + stage;
                var edit = FakeClinic.edit(opened.token()).page(page);
                fill(edit, stage, expected);
                site.day("2026-03-1" + stage);
                var saved = site.save(edit).record();
                assertThat(saved.author()).isEqualTo("101");
                assertThat(saved.manifest()).isEqualTo(MANIFEST);
                var entry = history.form(site.user, PATIENT, ID).records().getFirst();
                assertThat(entry.ref()).isEqualTo(saved.ref());
                assertThat(entry.url()).contains("formId=" + saved.ref().id());
                revisions.put(stage, Integer.toString(saved.ref().id()));
                opened = site.open(ID, revisions.get(stage));
                if (mode.equals("mapped")) assertThat(opened.page()).isEqualTo(page);
                assertThat(opened.record().answers().values()).containsAllEntriesOf(expected);
                String paper = print(site, renderer, opened, stage);
                assertThat(paper).contains(REFERRED_BY);
                for (String list : LISTS.get(stage - 1)) assertThat(paper).contains("FAKE " + list);
                if (stage == 2) assertThat(paper).contains("2026/03/12", "FAKE assessor");
                if (stage == 3) assertThat(paper).contains("2026/03/13", "FAKE closer", "123", "Disposition");
                System.out.println(province + " " + mode + " " + name + " saved, reopened and printed " + saved.ref());
            }
            site.forms.active.clear();
            site.forms.releases.clear();
            assertThatThrownBy(() -> site.open(ID, "latest")).isInstanceOf(FormRefusal.class);
            for (String state : List.of("absent", "removed", "unreadable", "unapproved")) {
                var missing = SampleGeneration.open(sites.resolve(state), compiler, database.inventory(), province);
                assertThat(missing.active(ID)).isEmpty();
                var unavailable = history(site, missing, database).chart(site.user, PATIENT);
                assertThat(unavailable.offered()).noneMatch(offer -> offer.label().equals("Mental Health"));
                assertThat(unavailable.records()).hasSize(mode.equals("mapped") ? 5 : 3).allMatch(entry -> entry.problem() != null);
            }
            var restored = SampleGeneration.open(sites.resolve("active"), compiler, database.inventory(), province);
            site.install(restored.release(MANIFEST).orElseThrow());
            assertThat(site.open(ID, "latest").record().answers().values()).containsAllEntriesOf(expected);
            for (var entry : revisions.entrySet()) {
                var prior = site.open(ID, entry.getValue());
                assertThat(print(site, renderer, prior, entry.getKey())).contains(REFERRED_BY, "FAKE " + LISTS.get(entry.getKey() - 1).getFirst());
            }
            if (mode.equals("generic")) assertThat(database.one("SELECT COUNT(*) FROM formMentalHealth")).isEqualTo("0");
            System.out.println(province + " " + mode + " unavailable, restored and reprinted all three revisions");
        }
    }

    private static ChartHistory history(FakeClinic site, FormCatalog catalog, StoreDatabase database) {
        return new ChartHistory(catalog, new FormAvailability(catalog, database.backends()), database.directory(),
                site.forms.access(), site.forms.registry, site.forms.merges);
    }

    private static void checkAccess(FakeClinic site, ChartHistory history) {
        assertThat(history.chart(site.user, PATIENT).offered()).anyMatch(offer -> ID.equals(offer.formId()) && offer.writable());
        site.forms.privileges.add(new PrivilegeRow("_formMentalHealth", "101", "o", 0));
        assertThat(history.chart(site.user, PATIENT).offered()).noneMatch(offer -> ID.equals(offer.formId()));
        assertThatThrownBy(() -> site.open(ID, "new")).isInstanceOf(FormRefusal.class);
        site.forms.privileges.clear();
        site.forms.locked.add(PATIENT);
        assertThatThrownBy(() -> site.open(ID, "new")).isInstanceOf(SecurityException.class);
        site.forms.locked.clear();
    }

    private static void checkAddresses(NativeFormRouter router) throws Exception {
        var query = new LinkedHashMap<String, String[]>();
        query.put("demographic_no", new String[]{String.valueOf(PATIENT)});
        query.put("formId", new String[]{"latest"});
        assertThat(router.claim("/form/formmentalhealth.jsp", query).orElseThrow().url()).contains("form=" + ID, "formId=latest");
        query.put("formname", new String[]{"Mental Health"});
        assertThat(router.claim("/form/forwardshortcutname", query).orElseThrow().url()).contains("form=" + ID, "formId=latestOrNew");
        query.remove("formname");
        query.put("formId", new String[]{"41"});
        for (int stage = 1; stage <= STAGES.size(); stage++) {
            String view = "formmh" + STAGES.get(stage - 1);
            String path = "/form/" + view;
            String page = "page=page-" + stage;
            assertThat(router.claim(path, query).orElseThrow().url()).contains(page, "formId=41");
            assertThat(router.claim(path + "print.jsp", query).orElseThrow().url()).contains(page, "formId=41", "view=print");
            query.put("form_link", new String[]{view + ".jsp"});
            assertThat(router.claim("/form/forwardname", query).orElseThrow().url()).contains(page, "formId=41");
            query.remove("form_link");
        }
    }

    private static void checkHistoricalReferral(FakeClinic site, PdfReportRenderer renderer, OpenedForm opened) throws Exception {
        var values = opened.record().answers().values();
        assertThat(values.get("r_rps1").isRecorded()).isFalse();
        assertThat(values).containsEntry("r_rps2", Answer.of("49")).containsEntry("r_rps3", Answer.of("ab"))
                .containsEntry("r_rpi1", Answer.of("30")).containsEntry("r_rpi2", Answer.of("31")).containsEntry("r_rpi3", Answer.of("99"));
        assertThat(print(site, renderer, opened, 1)).contains("communication problem (30)", "communication problem (31)",
                "99 (this number is not in the list)", "49 (this number is not in the list)", "ab", "FAKE prior");
    }

    private static void fill(FakeClinic.Edit edit, int stage, Map<String, Answer> expected) {
        for (String list : LISTS.get(stage - 1)) {
            for (int slot = 1; slot <= 3; slot++) {
                String value = Integer.toString(slot);
                edit.set(list + slot, value);
                expected.put(list + slot, Answer.of(value));
            }
            edit.set(list + "Other", "FAKE " + list);
            expected.put(list + "Other", Answer.of("FAKE " + list));
        }
        if (stage == 1) edit.set("c_referredBy", REFERRED_BY);
        if (stage == 2) edit.set("a_formDate", "2026-03-12").set("a_specialist", "FAKE assessor");
        if (stage == 3) edit.set("o_formDate", "2026-03-13").set("o_specialist", "FAKE closer").set("o_numVisits", "123");
    }

    private static String print(FakeClinic site, PdfReportRenderer renderer, OpenedForm opened, int stage) throws Exception {
        var record = opened.record().ref();
        site.lifecycle.report(site.user, site.session, new ReportCommand(ID, PATIENT, Integer.toString(record.id()),
                record.source(), null, null, "print", "page" + stage));
        var request = site.printed.getLast();
        assertThat(request.plan().manifest()).isEqualTo(MANIFEST);
        try (var pdf = Loader.loadPDF(renderer.render(request))) {
            return new PDFTextStripper().getText(pdf).replaceAll("\\s+", " ");
        }
    }
}
