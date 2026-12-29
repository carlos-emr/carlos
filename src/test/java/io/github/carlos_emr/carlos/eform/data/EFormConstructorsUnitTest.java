/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.eform.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import java.util.HashMap;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.commn.dao.EFormValueDao;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * The constructors of {@link EForm}, each of which sets up the same per-form working state (the field
 * readings and the submitted-value map the select prefill uses) because none delegates to another. Synthetic
 * values only.
 */
@Tag("unit")
@Tag("fast")
@DisplayName("EForm constructors")
class EFormConstructorsUnitTest extends CarlosUnitTestBase {

    @BeforeEach
    void registerDependencies() {
        registerMock(NioFileManager.class, mock(NioFileManager.class));
        registerMock(EFormValueDao.class, mock(EFormValueDao.class));
    }

    private static HashMap<String, Object> storedForm() {
        HashMap<String, Object> loaded = new HashMap<>();
        loaded.put("formName", "FAKE form");
        loaded.put("formHtml", "<form></form>");
        loaded.put("formSubject", "FAKE subject");
        return loaded;
    }

    @Test
    void shouldLoadTheStoredForm_whenBuiltFromAFormAndPatient() {
        try (var util = mockStatic(EFormUtil.class)) {
            util.when(() -> EFormUtil.loadEForm(anyString())).thenReturn(storedForm());

            EForm form = new EForm("1", "7");

            assertThat(form.getFid()).isEqualTo("1");
            assertThat(form.getDemographicNo()).isEqualTo("7");
            assertThat(form.getProviderNo()).isNull();
            assertThat(form.getFormName()).isEqualTo("FAKE form");
            assertThat(form.getFormSubject()).isEqualTo("FAKE subject");
        }
    }

    @Test
    void shouldKeepTheProvider_whenBuiltFromAFormPatientAndProvider() {
        try (var util = mockStatic(EFormUtil.class)) {
            util.when(() -> EFormUtil.loadEForm(anyString())).thenReturn(storedForm());

            EForm form = new EForm("1", "7", "99");

            assertThat(form.getFid()).isEqualTo("1");
            assertThat(form.getDemographicNo()).isEqualTo("7");
            assertThat(form.getProviderNo()).isEqualTo("99");
            assertThat(form.getFormName()).isEqualTo("FAKE form");
        }
    }

    @Test
    void shouldDescribeAMissingForm_whenBuiltFromABlankSavedFormId() {
        EForm form = new EForm("");

        assertThat(form.getFormName()).isEmpty();
        assertThat(form.getFormSubject()).isEmpty();
        assertThat(form.getFormHtml()).isEqualTo("No Such Form in Database");
        assertThat(form.getFid()).isNull();
        assertThat(form.getDemographicNo()).isNull();
        assertThat(form.getProviderNo()).isNull();
    }
    @Test
    void shouldIssueSessionOwnedCapture_onlyWhenSignatureMarkerIsPresent() {
        var form = new EForm();
        var session = new org.springframework.mock.web.MockHttpSession();
        try {
            form.setFormHtml("<form></form>");
            form.setSignatureCode("/carlos", null, "7", "99", session);
            assertThat(session.getAttributeNames().hasMoreElements()).isFalse();
            form.setFormHtml("<form>${oscar_signature_code}</form>");
            form.setSignatureCode("/carlos", "iPad", "7", "99", session);
            String requestId = signatureRequestId(form.getFormHtml());
            var capture = io.github.carlos_emr.carlos.utility.DigitalSignatureUtils.find(session, "99", requestId);
            assertThat(capture.patient()).isEqualTo(7);
            assertThat(capture.module().name()).isEqualTo("E_FORM");
        } finally {
            session.invalidate();
        }
    }

    @Test
    void shouldReadTheBrowserValue_whenTheScriptContainsAHexEscape() {
        String id = "0123456789abcdef".repeat(2);
        assertThat(signatureRequestId("var _signatureRequestId = '0123456789\\x61bcdef0123456789abcdef';"))
                .isEqualTo(id);
    }

    private static String signatureRequestId(String html) {
        var matcher = java.util.regex.Pattern.compile("_signatureRequestId = '([^']+)'").matcher(html);
        assertThat(matcher.find()).isTrue();
        // The JavaScript encoder can escape a character inside an otherwise hexadecimal ID.
        // Match the value the browser reads before looking up its associated capture.
        String id = java.util.regex.Pattern.compile("\\\\x([0-9a-fA-F]{2})").matcher(matcher.group(1))
                .replaceAll(escape -> Character.toString(Integer.parseInt(escape.group(1), 16)));
        assertThat(id).matches("[0-9a-f]{32}");
        return id;
    }
}
