/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.WcbNoiCodeDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.WcbBpCode;
import io.github.carlos_emr.carlos.billing.CA.BC.model.WcbNoiCode;
import io.github.carlos_emr.carlos.billing.CA.dao.WcbBpCodeDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.commn.model.DiagnosticCode;

@Tag("unit")
@Tag("billing")
@DisplayName("SupportPickerViewModelAssembler")
class SupportPickerViewModelAssemblerUnitTest {

    private final BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
    private final DiagnosticCodeDao diagnosticCodeDao = mock(DiagnosticCodeDao.class);
    private final WcbBpCodeDao wcbBpCodeDao = mock(WcbBpCodeDao.class);
    private final WcbNoiCodeDao wcbNoiCodeDao = mock(WcbNoiCodeDao.class);
    private final SupportPickerViewModelAssembler assembler = new SupportPickerViewModelAssembler(
            billingServiceDao, diagnosticCodeDao, wcbBpCodeDao, wcbNoiCodeDao);

    @Test
    void shouldSanitizeInvalidIdentifiers_forServiceCodes() {
        BillingService service = new BillingService();
        service.setServiceCode("00100");
        service.setDescription("FAKE visit");
        when(billingServiceDao.findAll()).thenReturn(List.of(service));

        SupportPickerViewModel model = assembler.serviceCodes("bad.form", "xml_other1");

        assertThat(model.formName()).isEmpty();
        assertThat(model.fieldName()).isEqualTo("xml_other1");
        assertThat(model.isConfigured()).isFalse();
        assertThat(model.rows()).singleElement().satisfies(row -> {
            assertThat(row.code()).isEqualTo("00100");
            assertThat(row.description()).isEqualTo("FAKE visit");
        });
    }

    @Test
    void shouldPassParameterizedPatternAndFeeFlag_forFeeItems() {
        BillingService service = new BillingService();
        service.setServiceCode("19937");
        service.setDescription("FAKE O'Brien visit");
        service.setValue("75.00");
        when(billingServiceDao.search(eq("%O'Brien%"), eq(BillingServiceDao.BC), any(Date.class)))
                .thenReturn(List.of(service));

        SupportPickerViewModel model = assembler.feeItems(
                "reprocessBilling", "service_code", "billingAmount", "O'Brien", "20261201", "1");

        verify(billingServiceDao).search(eq("%O'Brien%"), eq(BillingServiceDao.BC), any(Date.class));
        assertThat(model.isConfigured()).isTrue();
        assertThat(model.correctionsMode()).isTrue();
        assertThat(model.feeFieldName()).isEqualTo("billingAmount");
        assertThat(model.rows()).singleElement().satisfies(row -> assertThat(row.feeValue()).isEqualTo("75.00"));
    }

    @Test
    void shouldDecodeUtf8UsageNoteAndMapLevels_forBodyPartAndNatureOfInjury() {
        WcbBpCode bp = new WcbBpCode();
        bp.setCode("01100");
        bp.setLevel1("HEAD");
        bp.setLevel2("BRAIN");
        bp.setLevel3("FAKE");
        bp.setUsagenote("FAKE body part note");
        when(wcbBpCodeDao.findByCodeOrAnyLevel("%BRAIN%")).thenReturn(List.of(bp));

        WcbNoiCode noi = new WcbNoiCode();
        noi.setCode("01000");
        noi.setLevel1("BONES");
        noi.setLevel2("FRACTURE");
        noi.setLevel3("FAKE");
        noi.setUsagenote("FAKE injury note".getBytes(StandardCharsets.UTF_8));
        when(wcbNoiCodeDao.findByCodeOrLevel("%")).thenReturn(List.of(noi));

        SupportPickerViewModel bpModel = assembler.bodyParts("WCBForm", "w_bp", "BRAIN");
        SupportPickerViewModel noiModel = assembler.naturesOfInjury("WCBForm", "w_noi", null);

        assertThat(bpModel.rows()).singleElement().satisfies(row -> {
            assertThat(row.code()).isEqualTo("01100");
            assertThat(row.usageNote()).isEqualTo("FAKE body part note");
        });
        assertThat(noiModel.rows()).singleElement().satisfies(row -> {
            assertThat(row.code()).isEqualTo("01000");
            assertThat(row.usageNote()).isEqualTo("FAKE injury note");
        });
    }

    @Test
    void shouldQueryDiagnosticCodes_withoutLegacyEscaping() {
        DiagnosticCode dx = new DiagnosticCode();
        dx.setDiagnosticCode("250");
        dx.setDescription("FAKE Diabetes");
        when(diagnosticCodeDao.search("250")).thenReturn(List.of(dx));

        SupportPickerViewModel model = assembler.diagnosisCodes("WCBForm", "w_icd9", "250");

        verify(diagnosticCodeDao).search("250");
        assertThat(model.rows()).singleElement().satisfies(row -> {
            assertThat(row.code()).isEqualTo("250");
            assertThat(row.description()).isEqualTo("FAKE Diabetes");
        });
    }
}
