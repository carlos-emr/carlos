/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.eform;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link EFormProseCarrier} and its cross-layer contract with
 * {@code eform_floating_toolbar.js}, {@code AddEFormController}, and ModSecurity rule 1168 (#7058).
 *
 * @since 2026-12-13
 */
@Tag("unit")
@Tag("security")
@Tag("eform")
@DisplayName("EFormProseCarrier unit tests")
class EFormProseCarrierUnitTest {

    private static final String NONCE = "0123456789abcdef0123456789abcdef";
    private static final String PROSE = "Wound clean, day 3 post op\nPt <?>; find attached";

    @Test
    @DisplayName("should leave plain values untouched when no carried prose was posted")
    void shouldLeaveValuesUntouched_whenCarriedIsNullOrEmpty() throws Exception {
        List<String> names = List.of("ClinicalNotes", "NullNote");
        List<String> values = new ArrayList<>();
        values.add("Routine follow up.");
        values.add(null);
        Map<String, List<String>> submitted = new HashMap<>();
        submitted.put("NullList", null);
        List<String> plainList = new ArrayList<>();
        plainList.add(null);
        plainList.add("Plain text");
        submitted.put("MultiNotes", plainList);

        assertThat(EFormProseCarrier.restore(names, values, null, null, null)).isZero();
        assertThat(EFormProseCarrier.restore(names, values, submitted, new String[0], "")).isZero();
        assertThat(values).containsExactly("Routine follow up.", null);
    }

    @Test
    @DisplayName("should reject prose references or stray nonce when carried values are absent")
    void shouldRejectReferencesAndStrayNonce_whenCarriedIsNullOrEmpty() {
        List<String> names = List.of("ClinicalNotes");
        List<String> refValues = new ArrayList<>(List.of(EFormProseCarrier.REFERENCE_PREFIX + NONCE + ":0"));

        assertThatThrownBy(() -> EFormProseCarrier.restore(names, refValues, null, null, null))
                .isInstanceOf(EFormProseCarrier.InvalidCarriedProseException.class)
                .hasMessageContaining("missing carried values");
        assertThatThrownBy(() -> EFormProseCarrier.restore(names, refValues, null, new String[0], null))
                .isInstanceOf(EFormProseCarrier.InvalidCarriedProseException.class)
                .hasMessageContaining("missing carried values");

        List<String> plainValues = new ArrayList<>(List.of("plain"));
        assertThatThrownBy(() -> EFormProseCarrier.restore(names, plainValues, null, null, NONCE))
                .isInstanceOf(EFormProseCarrier.InvalidCarriedProseException.class)
                .hasMessageContaining("without carried values");

        Map<String, List<String>> submittedWithRef = new HashMap<>();
        submittedWithRef.put("MultiNotes", List.of("plain", EFormProseCarrier.REFERENCE_PREFIX + NONCE + ":0"));
        assertThatThrownBy(() -> EFormProseCarrier.restore(names, plainValues, submittedWithRef, null, null))
                .isInstanceOf(EFormProseCarrier.InvalidCarriedProseException.class)
                .hasMessageContaining("missing carried values");
    }

    @Test
    @DisplayName("should restore author-named prose references and reject mismatched-nonce references")
    void shouldRestoreProseReferences_whenValidNonceAndIndex() throws Exception {
        List<String> names = List.of("ClinicalNotes", "OtherNotes", "PlainText");
        List<String> values = new ArrayList<>(List.of(
                EFormProseCarrier.REFERENCE_PREFIX + NONCE + ":0",
                EFormProseCarrier.REFERENCE_PREFIX + NONCE + ":1",
                "Routine follow up."
        ));
        String[] carried = {PROSE, "http://10.0.0.5/pacs/study"};

        int restored = EFormProseCarrier.restore(names, values, null, carried, NONCE);

        assertThat(restored).isEqualTo(2);
        assertThat(values).containsExactly(PROSE, "http://10.0.0.5/pacs/study", "Routine follow up.");

        String otherNonce = "fedcba9876543210fedcba9876543210";
        List<String> mismatch = new ArrayList<>(List.of(EFormProseCarrier.REFERENCE_PREFIX + otherNonce + ":0"));
        assertThatThrownBy(() -> EFormProseCarrier.restore(List.of("ClinicalNotes"), mismatch, null, carried, NONCE))
                .isInstanceOf(EFormProseCarrier.InvalidCarriedProseException.class)
                .hasMessageContaining("nonce mismatch");

        List<String> unnonced = new ArrayList<>(List.of("carlos-eform-prose:0"));
        assertThatThrownBy(() -> EFormProseCarrier.restore(List.of("ClinicalNotes"), unnonced, null, carried, NONCE))
                .isInstanceOf(EFormProseCarrier.InvalidCarriedProseException.class)
                .hasMessageContaining("nonce mismatch");
    }

    @Test
    @DisplayName("should also restore multi-valued submittedValues entries for non-reserved fields")
    void shouldRestoreSubmittedValues_whenMultiValuedFieldReferencesProse() throws Exception {
        List<String> names = List.of("MultiNotes");
        List<String> values = new ArrayList<>(List.of(EFormProseCarrier.REFERENCE_PREFIX + NONCE + ":0"));
        Map<String, List<String>> submitted = new HashMap<>();
        submitted.put("MultiNotes", List.of(
                EFormProseCarrier.REFERENCE_PREFIX + NONCE + ":0",
                EFormProseCarrier.REFERENCE_PREFIX + NONCE + ":1"));
        String[] carried = {PROSE, "head CT"};

        EFormProseCarrier.restore(names, values, submitted, carried, NONCE);

        assertThat(values).containsExactly(PROSE);
        assertThat(submitted.get("MultiNotes")).containsExactly(PROSE, "head CT");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "efmfid", "EFMFID", "efmdemographic_no", "eform_link", "CSRF-TOKEN",
            "docNo", "labNo", "faxEForm", "recipientFaxNumber", "Letter",
            "carlos-data-uri", "carlos-eform-prose", "carlosEformSubmission"
    })
    @DisplayName("should reject prose reference targeting a structural CARLOS parameter")
    void shouldRejectReference_whenTargetingReservedParameter(String reservedName) {
        List<String> names = List.of(reservedName);
        List<String> values = new ArrayList<>(List.of(EFormProseCarrier.REFERENCE_PREFIX + NONCE + ":0"));

        assertThat(EFormProseCarrier.isReservedParameter(reservedName)).isTrue();
        assertThatThrownBy(() -> EFormProseCarrier.restore(names, values, null, new String[] {PROSE}, NONCE))
                .isInstanceOf(EFormProseCarrier.InvalidCarriedProseException.class)
                .hasMessageContaining("reserved");
    }

    @Test
    @DisplayName("should reject missing or malformed nonce when prose is carried")
    void shouldReject_whenNonceMissingOrMalformed() {
        List<String> names = List.of("ClinicalNotes");
        List<String> values = new ArrayList<>(List.of(EFormProseCarrier.REFERENCE_PREFIX + NONCE + ":0"));

        for (String badNonce : new String[] {null, "", "not-hex", "0123456789ABCDEF0123456789ABCDEF", NONCE + "0"}) {
            assertThatThrownBy(() -> EFormProseCarrier.restore(names, values, null, new String[] {PROSE}, badNonce))
                    .isInstanceOf(EFormProseCarrier.InvalidCarriedProseException.class)
                    .hasMessageContaining("nonce");
        }
    }

    @Test
    @DisplayName("should reject malformed or out-of-range references without echoing PHI")
    void shouldReject_whenReferenceMalformedOrOutOfRange() {
        List<String> names = List.of("ClinicalNotes");
        String[] carried = {"FAKE-Patient-PHI-Note"};

        for (String badRef : new String[] {"", "-1", "01", "1", "abc"}) {
            List<String> values = new ArrayList<>(List.of(EFormProseCarrier.REFERENCE_PREFIX + NONCE + ":" + badRef));
            assertThatThrownBy(() -> EFormProseCarrier.restore(names, values, null, carried, NONCE))
                    .isInstanceOf(EFormProseCarrier.InvalidCarriedProseException.class)
                    .hasMessageNotContaining("FAKE-Patient-PHI-Note");
        }
    }

    @Test
    @DisplayName("should reject too many or oversized carried prose values")
    void shouldReject_whenCarrierExceedsBounds() {
        List<String> names = List.of("ClinicalNotes");
        List<String> values = new ArrayList<>(List.of(EFormProseCarrier.REFERENCE_PREFIX + NONCE + ":0"));

        String[] tooMany = new String[EFormProseCarrier.MAX_VALUES + 1];
        java.util.Arrays.fill(tooMany, "ok");
        assertThatThrownBy(() -> EFormProseCarrier.restore(names, values, null, tooMany, NONCE))
                .isInstanceOf(EFormProseCarrier.InvalidCarriedProseException.class)
                .hasMessageContaining("too many");

        String[] tooLong = {"x".repeat(EFormProseCarrier.MAX_VALUE_CHARS + 1)};
        assertThatThrownBy(() -> EFormProseCarrier.restore(names, values, null, tooLong, NONCE))
                .isInstanceOf(EFormProseCarrier.InvalidCarriedProseException.class)
                .hasMessageContaining("size limit");

        assertThatThrownBy(() -> EFormProseCarrier.restore(names, values, null, new String[] {null}, NONCE))
                .isInstanceOf(EFormProseCarrier.InvalidCarriedProseException.class)
                .hasMessageContaining("missing carried prose value");

        assertThatThrownBy(() -> EFormProseCarrier.restore(List.of("a", "b"), List.of("v"), null, new String[] {"x"}, NONCE))
                .isInstanceOf(EFormProseCarrier.InvalidCarriedProseException.class)
                .hasMessageContaining("differ in size");
    }

    @Test
    @DisplayName("should handle null values, untouched multi-valued entries, and reserved keys in submittedValues")
    void shouldHandleEdgeCases_whenRestoringSubmittedValues() throws Exception {
        assertThat(EFormProseCarrier.isReservedParameter(null)).isFalse();

        List<String> names = List.of("NullField", "PlainField", "Notes");
        List<String> values = new ArrayList<>();
        values.add(null);
        values.add("plain");
        values.add(EFormProseCarrier.REFERENCE_PREFIX + NONCE + ":0");

        java.util.Map<String, List<String>> submitted = new java.util.LinkedHashMap<>();
        submitted.put("NullList", null);
        List<String> plainWithNull = new ArrayList<>();
        plainWithNull.add(null);
        plainWithNull.add("untouched");
        submitted.put("PlainList", plainWithNull);
        submitted.put("Notes", new ArrayList<>(List.of("before", EFormProseCarrier.REFERENCE_PREFIX + NONCE + ":0")));

        int restored = EFormProseCarrier.restore(names, values, submitted, new String[] {"day 3 post op\nSutures out"}, NONCE);
        assertThat(restored).isEqualTo(1);
        assertThat(values.get(0)).isNull();
        assertThat(values.get(2)).isEqualTo("day 3 post op\nSutures out");
        assertThat(submitted.get("PlainList")).containsExactly(null, "untouched");
        assertThat(submitted.get("Notes")).containsExactly("before", "day 3 post op\nSutures out");

        java.util.Map<String, List<String>> reservedSubmitted = new java.util.LinkedHashMap<>();
        reservedSubmitted.put("efmdemographic_no", List.of(EFormProseCarrier.REFERENCE_PREFIX + NONCE + ":0"));
        assertThatThrownBy(() -> EFormProseCarrier.restore(List.of("Notes"), new ArrayList<>(List.of("plain")),
                reservedSubmitted, new String[] {"123"}, NONCE))
                .isInstanceOf(EFormProseCarrier.InvalidCarriedProseException.class)
                .hasMessageContaining("reserved");
    }

    @Test
    @DisplayName("should keep toolbar, AddEFormController, and WAF rule 1168 aligned and restore prose after data URIs")
    void shouldKeepContractAligned_acrossToolbarControllerAndWafRule() throws IOException {
        Path root = resolveProjectPath(Path.of("debian", "assets", "modsecurity",
                "REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf")).getParent().getParent().getParent().getParent();

        String toolbar = Files.readString(root.resolve(Path.of("src", "main", "webapp", "eform",
                "eformFloatingToolbar", "eform_floating_toolbar.js")), StandardCharsets.UTF_8);
        assertThat(toolbar)
                .contains("const PARAMETER = \"" + EFormProseCarrier.PARAMETER + "\";")
                .contains("const NONCE_PARAMETER = \"" + EFormProseCarrier.NONCE_PARAMETER + "\";")
                .contains("const REFERENCE_PREFIX = \"" + EFormProseCarrier.REFERENCE_PREFIX + "\";")
                .contains("const MAX_VALUES = " + EFormProseCarrier.MAX_VALUES + ";");

        String controller = Files.readString(root.resolve(Path.of("src", "main", "java", "io", "github",
                "carlos_emr", "carlos", "eform", "actions", "AddEFormController.java")), StandardCharsets.UTF_8);
        int dataUriIdx = controller.indexOf("EFormDataUriCarrier.restore(");
        int proseIdx = controller.indexOf("EFormProseCarrier.restore(");
        assertThat(dataUriIdx).isGreaterThan(0);
        assertThat(proseIdx).as("prose restore must run after data-URI restore").isGreaterThan(dataUriIdx);
    }

    private static Path resolveProjectPath(Path relativePath) {
        Path current = Path.of(System.getProperty(
                "maven.multiModuleProjectDirectory",
                System.getProperty("user.dir"))).toAbsolutePath();
        while (current != null) {
            Path candidate = current.resolve(relativePath);
            if (Files.exists(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Could not locate " + relativePath);
    }
}
