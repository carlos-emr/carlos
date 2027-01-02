/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.eform;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
class EFormContentSecurityPolicyUnitTest {

    @Test
    void shouldBlockDocumentScripts_forClinicEditorDocuments() {
        assertThat(EFormContentSecurityPolicy.STORED_EDITOR_DOCUMENT).isEqualTo(
                "default-src 'none'; script-src 'none'; style-src 'self' 'unsafe-inline'; "
                + "img-src 'self' data:; font-src 'self' data:; base-uri 'none'; form-action 'none'; "
                + "frame-ancestors 'self'");
    }

    @ParameterizedTest
    @ValueSource(strings = {"efmformadd_data", "efmshowform_data"})
    void shouldApplySharedPolicy_forNewAndSavedForms(String page) throws IOException {
        assertThat(EFormContentSecurityPolicy.RENDERED_FORM).isEqualTo(
                "default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; "
                + "img-src 'self' data:; font-src 'self' data:; connect-src 'self'; object-src 'none'; "
                + "frame-src 'self' blob:; base-uri 'none'; form-action 'self'; frame-ancestors 'self'");

        String jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/eform", page + ".jsp"));
        assertThat(jsp)
                .contains("response.setHeader(\"Content-Security-Policy\","
                        + " io.github.carlos_emr.carlos.eform.EFormContentSecurityPolicy.RENDERED_FORM);")
                .doesNotContain("script-src");
    }

    @ParameterizedTest
    @ValueSource(strings = {"blank", "clinic_letter", "patient_letter", "consultation_letter"})
    void shouldKeepShippedLetterEditable_withoutDocumentScripts(String template) throws IOException {
        String rtl = Files.readString(Path.of("src/main/webapp/WEB-INF/eform-assets", template + ".rtl"));
        assertThat(rtl).contains("<body contenteditable>")
                .doesNotContainPattern("(?i)<script|\\son[a-z]+\\s*=|javascript:");
    }
}
