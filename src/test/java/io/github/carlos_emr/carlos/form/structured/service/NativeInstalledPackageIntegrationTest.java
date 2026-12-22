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
package io.github.carlos_emr.carlos.form.structured.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.commn.dao.forms.RehabStudyFormDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.form.RehabStudyFormService;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import io.github.carlos_emr.carlos.form.model.rehab.RehabStudyAssessment;
import io.github.carlos_emr.carlos.form.structured.assembler.NativeFormPageAssembler;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;
import java.security.MessageDigest;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Contract tests against the separate package repository. Supply its absolute path
 * with -Dcarlos.forms.test.root=... . The DAO boundary is mocked, not a database substitute.
 */
@Tag("integration")
@Tag("form")
@EnabledIfSystemProperty(named = "carlos.forms.test.root", matches = ".+")
class NativeInstalledPackageIntegrationTest {
    private static final String ROOT = System.getProperty("carlos.forms.test.root");

    @ParameterizedTest
    @CsvSource({"form2minwalk,2minwalk,Q1tried", "formInternetAccess,internet-access,computerY",
            "formtreatmentpref,treatment-preference,controlGr"})
    void mountedReleaseRendersFiveLocalesAndAppendsTheBoundEntity(String view, String id, String answer)
            throws Exception {
        var release = new NativeFormRegistry().lookup(view, ROOT).orElseThrow();
        assertThat(release.bindings().id()).isEqualTo(id);
        var actor = mock(LoggedInInfo.class);
        var dao = mock(RehabStudyFormDao.class);
        var security = mock(SecurityInfoManager.class);
        var patients = mock(DemographicManager.class);
        var service = new RehabStudyFormService(dao, patients, security, mock(RecordDirectory.class));
        var patient = new Demographic();
        patient.setDemographicNo(12);
        patient.setYearOfBirth("1950");
        patient.setMonthOfBirth("02");
        patient.setDateOfBirth("28");
        when(patients.getDemographic(actor, 12)).thenReturn(patient);
        when(actor.getLoggedInProviderNo()).thenReturn("4001");
        when(security.hasPrivilege(any(), anyString(), anyString(), anyString())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, 12)).thenReturn(true);
        var snapshot = service.openStructured(actor, release, 12, 0);
        var json = new ObjectMapper();
        for (var locale : List.of(Locale.ENGLISH, Locale.CANADA_FRENCH, Locale.of("es"), Locale.of("pl"),
                Locale.of("pt", "BR"))) {
            var page = new NativeFormPageAssembler().assemble(release, snapshot, "editor", locale);
            var payload = json.readTree(page.scriptData());
            assertThat(payload.required("issues").size()).isZero();
            assertThat(payload.path("record").size()).isEqualTo(release.bindings().fields().size());
            assertThat(payload.at("/context/labels/saveExit").textValue()).isNotBlank();
            assertThat(payload.at("/context/studyID").textValue()).isEqualTo("N/A");
            assertThat(page.language()).startsWith(locale.getLanguage());
        }

        var fields = new HashMap<>(snapshot.values().columns());
        fields.put("confirmedIncomplete", "true");
        fields.put("submit", "save");
        fields.put("formCreated", snapshot.created());
        fields.put("studyID", snapshot.studyId());
        fields.put(answer, "on");
        if ("2minwalk".equals(id)) fields.put("distance", "188.2");
        if ("internet-access".equals(id)) {
            fields.put("timeDaily", "123");
            assertThatThrownBy(() -> new RehabSubmission(snapshot.fingerprint(), fields)
                    .validate(snapshot, release.bindings())).isInstanceOf(FormSubmissionValidator.Rejected.class);
            fields.put("timeDaily", "11");
            fields.put("timeWeekly", "100");
        }
        var written = new AtomicReference<RehabStudyAssessment>();
        doAnswer(invocation -> {
            written.set(invocation.getArgument(0, RehabStudyAssessment.class));
            ReflectionTestUtils.setField(written.get(), "id", 10);
            return null;
        }).when(dao).persist(any());
        int version = service.saveStructured(actor, release, 12, 0, new RehabSubmission(snapshot.fingerprint(), fields));
        assertThat(version).isEqualTo(10);
        assertThat(written.get()).isInstanceOf(RehabAdapter.type(release).entity());
        assertThat(written.get().getDemographicNo()).isEqualTo(12);
        assertThat(written.get().getProviderNo()).isEqualTo(4001);
        assertThat(ReflectionTestUtils.getField(written.get(), answer.equals("Q1tried") ? "q1tried" : answer))
                .isEqualTo((byte) 1);
        verify(dao).flush();
    }

    @Test
    void removedPackageAndSelfRehashedDefinitionAreRefused(@TempDir Path root) throws Exception {
        var registry = new NativeFormRegistry();
        String view = "form2minwalk";
        assertThat(registry.lookup(view, ROOT)).isPresent();
        assertThatThrownBy(() -> registry.lookup(view, root.toString())).isInstanceOf(IOException.class);

        Path source = Path.of(ROOT, "2minwalk");
        Path destination = root.resolve("2minwalk");
        try (var entries = Files.walk(source)) {
            for (Path path : entries.toList()) Files.copy(path, destination.resolve(source.relativize(path)));
        }
        var data = destination.resolve("form.json");
        String original = Files.readString(data);
        Files.writeString(data, original + "\n");
        var digest = MessageDigest.getInstance("SHA-256");
        var manifest = destination.resolve("manifest.json");
        String oldHash = HexFormat.of().formatHex(digest.digest(Files.readAllBytes(source.resolve("form.json"))));
        String newHash = HexFormat.of().formatHex(digest.digest(Files.readAllBytes(data)));
        Files.writeString(manifest, Files.readString(manifest).replace(oldHash, newHash));
        assertThat(new InstalledFormService().discover(root)).containsKey("2minwalk");
        assertThatThrownBy(() -> registry.lookup(view, root.toString()))
                .isInstanceOf(IOException.class).hasMessage("Unreviewed native form release");
    }
}
