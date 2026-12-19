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
import com.fasterxml.jackson.databind.ObjectMapper;
import org.hl7.fhir.model.core.StructureDefinition;
import org.hl7.fhir.model.core.VersionResolutionRules;
import org.hl7.fhir.model.utilities.formats.FhirFormat;
import org.hl7.fhir.utilities.http.ManagedWebAccess;
import org.hl7.fhir.validation.IgLoader;
import org.hl7.fhir.validation.ValidationEngine;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.TreeMap;

/**
 * Offline release check for native Questionnaire definitions using the HL7 validator distribution.
 * See docs/native-forms/fhir/validation.md for the package cache and command line.
 */
public final class VerifyNativeFormProfiles {
    private static final String SDC = "http://hl7.org/fhir/uv/sdc/StructureDefinition/";
    private static final String RENDER = "sdc-questionnaire-render";
    private static final String LAYOUT = "https://carlos-emr.github.io/native-forms/StructureDefinition/native-layout";
    private static final ObjectMapper JSON = new ObjectMapper();

    private VerifyNativeFormProfiles() {}

    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            throw new IllegalArgumentException(
                    "Usage: VerifyNativeFormProfiles native-layout.json questionnaire.json [questionnaire.json ...]");
        }
        ManagedWebAccess.setAccessPolicy(ManagedWebAccess.WebAccessPolicy.PROHIBITED);
        Path layout = Path.of(args[0]);
        var engine = loadEngine(layout);
        int failures = validate(engine, layout, Files.readAllBytes(layout), List.of());
        for (int i = 1; i < args.length; i++) {
            Path file = Path.of(args[i]);
            byte[] data = Files.readAllBytes(file);
            if (!"Questionnaire".equals(JSON.readTree(data).path("resourceType").textValue())) {
                throw new IOException("Expected a Questionnaire in " + file);
            }
            failures += validate(engine, file, data, List.of());
            failures += validate(engine, file, data, List.of(SDC + RENDER));
        }
        if (failures > 0) {
            throw new IllegalStateException("HL7 validator reported " + failures + " error or fatal issues");
        }
    }

    private static ValidationEngine loadEngine(Path layout) throws Exception {
        Path sdc = Path.of(System.getProperty("user.home"), ".fhir", "packages", "hl7.fhir.uv.sdc#4.0.0", "package");
        var engine = new ValidationEngine.ValidationEngineBuilder()
                .withVersion("4.0.1")
                .withNoTerminologyServer()
                .withCanRunWithoutTerminologyServer(true)
                .withThoVersion("6.5.0")
                .withExtensionsVersion("5.3.0-ballot-tc1")
                .fromSource("hl7.fhir.r4.core#4.0.1");
        var loader = new IgLoader(engine.getPcm(), engine.getContext(), engine.getVersion());
        // Use the rendering profile, its base profiles and the referenced SDC extensions.
        for (String id : List.of("sdc-rendering-criticalExtension", "sdc-questionnaire-performerType",
                "sdc-questionnaire-assemble-expectation", "sdc-questionnairecommon", "sdc-questionnaire", RENDER)) {
            Path file = sdc.resolve("StructureDefinition-" + id + ".json");
            var profile = loadProfile(engine, loader, file, SDC + id);
            if (!"4.0.0".equals(profile.getVersion())) {
                throw new IOException("Expected SDC 4.0.0 in " + file);
            }
        }
        loadProfile(engine, loader, layout, LAYOUT);
        engine.prepare();
        return engine;
    }

    private static StructureDefinition loadProfile(ValidationEngine engine, IgLoader loader, Path file,
                                                    String canonical) throws Exception {
        if (!Files.isRegularFile(file)) {
            throw new IOException("Missing profile " + file);
        }
        loader.loadIg(engine.getIgs(), engine.getBinaries(), file.toRealPath().toString(), false);
        var profile = engine.getContext().fetchResource(StructureDefinition.class, canonical,
                VersionResolutionRules.defaultRule());
        if (profile == null) {
            throw new IOException("Failed to load " + canonical + " from " + file);
        }
        return profile;
    }

    private static int validate(ValidationEngine engine, Path file, byte[] data, List<String> profiles) throws Exception {
        String target = profiles.isEmpty() ? "R4 4.0.1" : profiles.getFirst();
        var outcome = engine.validate(FhirFormat.JSON, new ByteArrayInputStream(data), profiles);
        var counts = new TreeMap<String, Integer>();
        int failures = 0;
        for (var issue : outcome.getIssueList()) {
            String severity = issue.getSeverity().toCode();
            counts.merge(severity, 1, Integer::sum);
            if ("error".equals(severity) || "fatal".equals(severity)) failures++;
            System.out.printf("%s %s %s%n", severity, issue.getExpressionList(),
                    issue.getDetails().hasText() ? issue.getDetails().getText() : issue.getDiagnostics());
        }
        System.out.printf("%s [%s] %s%n", file, target, counts);
        return failures;
    }
}
