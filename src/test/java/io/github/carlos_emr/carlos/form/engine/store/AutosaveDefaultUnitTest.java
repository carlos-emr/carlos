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

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour.Lifecycle;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.apache.commons.codec.digest.DigestUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A package that says nothing about timed saves keeps drafts. That is a rule of the engine and changes no release and no record. */
@Tag("unit")
@DisplayName("Drafts of a package that says nothing about them")
class AutosaveDefaultUnitTest {
    private static final String SAMPLE = "shape-map";

    @TempDir
    private Path directory;

    private static JsonNode withoutAutosave(Behaviour behaviour) {
        var browser = (ObjectNode) behaviour.browser().deepCopy();
        browser.withObjectProperty("lifecycle").remove("autosave");
        return browser;
    }

    /** The plan as it was compiled while such a package had no drafts. */
    private static FormPlan withoutDrafts(FormPlan plan) {
        Behaviour rules = plan.behaviour();
        Lifecycle old = rules.lifecycle();
        var lifecycle = new Lifecycle("off", old.autosaveSeconds(), old.saveAlways(), old.readOnlyAfterSave(), old.encounterText());
        var behaviour = new Behaviour(rules.prefill(), rules.live(), rules.chartRefresh(), rules.derived(), rules.calculations(), rules.choices(), rules.dependencies(), rules.copies(),
                rules.checks(), rules.operations(), rules.effects(), rules.submissions(), lifecycle, rules.links(), rules.order(), withoutAutosave(rules), rules.lookups());
        return new FormPlan(plan.id(), plan.edition(), plan.release(), plan.specification(), plan.title(), plan.language(), plan.region(), plan.manifest(), plan.questions(), plan.groups(),
                plan.pages(), plan.layout(), plan.layoutExpressions(), plan.registration(), behaviour, plan.storage(), plan.reports(), plan.locales(), plan.alternates(), plan.operations(),
                plan.settings(), plan.assets());
    }

    @Test
    @DisplayName("should keep a private draft unless the package refuses it, and change nothing else in the plan")
    void shouldKeepDrafts_whenThePackageSaysNothing() throws Exception {
        assertThat(SamplePackage.of(SAMPLE).json("assets/behaviour.json").at("/lifecycle/autosave").isMissingNode()).isTrue();
        Behaviour silent = SamplePackage.plan(SAMPLE).behaviour();
        assertThat(silent.lifecycle().autosave()).isEqualTo("draft");
        assertThat(silent.browser().at("/lifecycle/autosave")).isEqualTo(SamplePackage.parse("{'mode': 'draft'}"));

        SamplePackage.of(SAMPLE).edit("assets/behaviour.json", root -> root.withObjectProperty("lifecycle").putObject("autosave").put("mode", "off")).write(directory);
        Behaviour refused = SamplePackage.compiler().compile(directory).behaviour();
        assertThat(refused.lifecycle().autosave()).isEqualTo("off");
        assertThat(refused.browser().at("/lifecycle/autosave")).isEqualTo(SamplePackage.parse("{'mode': 'off'}"));

        // The programs of the expressions are made anew for every plan and cannot be compared.
        assertThat(silent).usingRecursiveComparison().ignoringFields("browser", "lifecycle.autosave").ignoringFieldsMatchingRegexes(".*node").isEqualTo(refused);
        assertThat(withoutAutosave(silent)).isEqualTo(withoutAutosave(refused));
    }

    /** Releases are pinned by the digest of the manifest and records by that of their snapshot. */
    @Test
    @DisplayName("should leave the digest of the release and of every record as it was")
    void shouldKeepEveryDigest_ofReleaseAndRecord() throws Exception {
        FormPlan now = SamplePackage.plan(SAMPLE);
        FormPlan before = withoutDrafts(now);
        var answers = new Answers(Map.of("remark", Answer.of("FAKE")), Map.of());

        assertThat(now.manifest()).isEqualTo(DigestUtils.sha256Hex(Files.readAllBytes(SamplePackage.directory(SAMPLE).resolve("manifest.json"))));
        String record = Snapshot.EMPTY.edited(now, answers).json(now);
        assertThat(record).contains("FAKE").contains(now.manifest()).isEqualTo(Snapshot.EMPTY.edited(before, answers).json(before));
        assertThat(Fingerprint.sha256(record)).isEqualTo(DigestUtils.sha256(Snapshot.EMPTY.edited(before, answers).json(before)));
    }
}
