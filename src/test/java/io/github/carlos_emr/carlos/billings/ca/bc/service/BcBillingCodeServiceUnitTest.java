/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.CtlServiceCodesDxCodesDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.BillingreferralDao;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.model.DiagnosticCode;

/**
 * What the lists of codes beside a BC bill look for, and what a new description changes.
 *
 * @since 2026-12-29
 */
@DisplayName("Codes of a BC bill")
@Tag("unit")
@Tag("billing")
class BcBillingCodeServiceUnitTest {

    private final DiagnosticCodeDao diagnoses = mock(DiagnosticCodeDao.class);
    private final BillingreferralDao referralDoctors = mock(BillingreferralDao.class);
    private final BcBillingCodeService codes = new BcBillingCodeService(diagnoses, mock(BillingServiceDao.class),
            mock(CtlServiceCodesDxCodesDao.class), referralDoctors);

    @Test
    @DisplayName("should look for digits among the codes and for words among the descriptions")
    void shouldLookForDigitsAndWords_whenTextHasBoth() {
        when(diagnoses.searchText("|DIABETES")).thenReturn(List.of(diagnosis("DIABETES")));
        when(diagnoses.searchCode("250%")).thenReturn(List.of(diagnosis("DIABETES MELLITUS")));

        assertThat(codes.findDiagnoses("250|DIABETES")).extracting(DiagnosticCode::getDescription)
                .containsExactly("DIABETES", "DIABETES MELLITUS");
    }

    @ParameterizedTest
    @CsvSource({"V01, V01%", "v01, v01%", "01A, 01A%", "E906, E906%", "V01|FAKE CONTACT 2, V01%"})
    @DisplayName("should keep the letter of a code")
    void shouldLookForTheWholeCode_whenItHasALetter(String text, String pattern) {
        when(diagnoses.searchCode(pattern)).thenReturn(List.of(diagnosis("FAKE found")));

        assertThat(codes.findDiagnoses(text)).extracting(DiagnosticCode::getDescription).containsExactly("FAKE found");
    }

    @Test
    @DisplayName("should look among the descriptions when no code begins with the text")
    void shouldLookAmongDescriptions_whenThereIsNoSuchCode() {
        when(diagnoses.searchText("B12")).thenReturn(List.of(diagnosis("FAKE LACK OF B12")));

        assertThat(codes.findDiagnoses("B12")).extracting(DiagnosticCode::getDescription).containsExactly("FAKE LACK OF B12");
    }

    @Test
    @DisplayName("should not look among the codes for a text without digits")
    void shouldLookAmongDescriptionsOnly_forWords() {
        codes.findDiagnoses("asthma");

        verify(diagnoses).searchText("asthma");
        verifyNoMoreInteractions(diagnoses);
    }

    @Test
    @DisplayName("should list all diagnoses for an empty text")
    void shouldListAllDiagnoses_forEmptyText() {
        codes.findDiagnoses("");

        verify(diagnoses).searchCode("%");
        verifyNoMoreInteractions(diagnoses);
    }

    @Test
    @DisplayName("should find nothing for an empty field, not everything")
    void shouldFindNothing_forEmptyField() {
        codes.findDiagnoses("250", "", "asthma");

        verify(diagnoses).newSearch("250%", " ", "asthma%", "%250%", " ", "%asthma%");
    }

    @Test
    @DisplayName("should take what follows a comma for the first name of a referral doctor")
    void shouldLookForFirstName_afterComma() {
        codes.findReferralDoctors("Fake, Do", "Fake", "");

        verify(referralDoctors).searchReferralCode("Fake, Do%", "Fake%", " ", "Fake%", "Do%", "Fake%", "%", " ", "%");
    }

    @Test
    @DisplayName("should change the description in every row of a code")
    void shouldChangeEveryRow_ofCode() {
        List<DiagnosticCode> rows = List.of(diagnosis("FAKE old text"), diagnosis("FAKE other old text"));
        when(diagnoses.findByDiagnosticCode("V03")).thenReturn(rows);

        assertThat(codes.describeDiagnosis("V03", "FAKE new text")).isTrue();

        assertThat(rows).extracting(DiagnosticCode::getDescription).containsOnly("FAKE new text");
        rows.forEach(row -> verify(diagnoses).merge(row));
    }

    @Test
    @DisplayName("should say when there is no such code")
    void shouldSaySo_forUnknownCode() {
        when(diagnoses.findByDiagnosticCode(any())).thenReturn(List.of());

        assertThat(codes.describeDiagnosis("000", "FAKE new text")).isFalse();
    }

    private static DiagnosticCode diagnosis(String description) {
        DiagnosticCode row = new DiagnosticCode();
        row.setDescription(description);
        return row;
    }

    @Test
    void shouldAddOnlyTheUnknownCodes_whenMspSendsItsList() {
        when(diagnoses.getByDxCode("250")).thenReturn(List.of(diagnosis("FAKE KNOWN")));

        assertThat(codes.addUnknownDiagnoses(Map.of("250", "FAKE OTHER TEXT", "998", "FAKE NEW CODE"))).isEqualTo(1);

        verify(diagnoses, times(1)).persist(argThat((DiagnosticCode code) -> "998".equals(code.getDiagnosticCode())
                && "FAKE NEW CODE".equals(code.getDescription()) && "BC".equals(code.getRegion())
                && "A".equals(code.getStatus())));
    }
}
