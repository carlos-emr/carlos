/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.validator;

import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.DiagnosticCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link BillingOnReviewValidator}.
 *
 * <p>Locks down the three validation surfaces the validator owns:
 * service-code validity, diagnostic-code validity, and the A003A
 * annual-physical warning. Every assertion targets the {@link
 * BillingOnReviewValidator.Result} record so a future refactor that
 * silently changes the validation contract (e.g., swallows an error
 * into a warning, or vice versa) fails loudly.</p>
 *
 * @since 2026-04-26
 */
@DisplayName("BillingOnReviewValidator")
@Tag("unit")
@Tag("billing")
@Tag("validator")
class BillingOnReviewValidatorUnitTest {

    private BillingONCHeader1Dao bCh1Dao;
    private BillingServiceDao billingServiceDao;
    private DiagnosticCodeDao diagnosticCodeDao;

    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        bCh1Dao = Mockito.mock(BillingONCHeader1Dao.class);
        billingServiceDao = Mockito.mock(BillingServiceDao.class);
        diagnosticCodeDao = Mockito.mock(DiagnosticCodeDao.class);
        request = new MockHttpServletRequest();
    }

    private BillingOnReviewValidator newValidator() {
        return new BillingOnReviewValidator(bCh1Dao, billingServiceDao, diagnosticCodeDao);
    }

    @Test
    @DisplayName("returns codeValid=true and no messages on empty request")
    void shouldReturnCodeValid_whenNoCodesSubmitted() {
        BillingOnReviewValidator.Result result =
                newValidator().validate(request, "1", "2026-04-26");

        assertThat(result.codeValid()).isTrue();
        assertThat(result.messages()).isEmpty();
    }

    @Test
    @DisplayName("checks the last service-code row the bill entry page renders (#7168)")
    void shouldEmitError_whenUnknownCodeIsInTheLastRow() {
        request.setParameter("serviceCode11", "BOGUS");
        when(billingServiceDao.findBillingCodesByCodeAndTerminationDate(anyString(), any(Date.class)))
                .thenReturn(Collections.emptyList());

        BillingOnReviewValidator.Result result =
                newValidator().validate(request, "1", "2026-04-26");

        assertThat(result.codeValid()).isFalse();
        assertThat(result.messages())
                .singleElement()
                .satisfies(m -> assertThat(m.text()).contains("BOGUS"));
    }

    @Test
    @DisplayName("emits ERROR when a service code is unknown")
    void shouldEmitError_whenServiceCodeNotFound() {
        request.setParameter("serviceCode0", "BOGUS");
        when(billingServiceDao.findBillingCodesByCodeAndTerminationDate(anyString(), any(Date.class)))
                .thenReturn(Collections.emptyList());

        BillingOnReviewValidator.Result result =
                newValidator().validate(request, "1", "2026-04-26");

        assertThat(result.codeValid()).isFalse();
        assertThat(result.messages())
                .singleElement()
                .satisfies(m -> {
                    assertThat(m.severity())
                            .isEqualTo(BillingOnReviewValidator.Message.Severity.ERROR);
                    assertThat(m.text()).contains("BOGUS");
                });
    }

    @Test
    @DisplayName("does NOT emit error when every service code resolves")
    void shouldStayValid_whenEveryServiceCodeResolves() {
        request.setParameter("serviceCode0", "A007A");
        // findBillingCodesByCodeAndTerminationDate returns a non-empty list:
        when(billingServiceDao.findBillingCodesByCodeAndTerminationDate(anyString(), any(Date.class)))
                .thenReturn(List.of(new Object()));

        BillingOnReviewValidator.Result result =
                newValidator().validate(request, "1", "2026-04-26");

        assertThat(result.codeValid()).isTrue();
        assertThat(result.messages()).isEmpty();
    }

    @Test
    @DisplayName("passes underscore codes unescaped because the DAO lookup is an equality match")
    void shouldPassUnderscoresUnescaped_inServiceCodeLookup() {
        request.setParameter("serviceCode0", " _OMA_A003 ");
        when(billingServiceDao.findBillingCodesByCodeAndTerminationDate(anyString(), any(Date.class)))
                .thenReturn(List.of(new Object()));

        BillingOnReviewValidator.Result result =
                newValidator().validate(request, "1", "2026-04-26");

        // findBillingCodesByCodeAndTerminationDate compares with '=', so a LIKE-style
        // "\_" escape would look up a code that does not exist.
        assertThat(result.codeValid()).isTrue();
        Mockito.verify(billingServiceDao)
                .findBillingCodesByCodeAndTerminationDate(eq("_OMA_A003"), any(Date.class));
    }

    @Test
    @DisplayName("passes the bill's service date to the effective-row lookup and rejects a code not in effect")
    void shouldEmitError_whenServiceCodeNotEffectiveOnServiceDate() {
        // The DAO answers empty for a fee whose row in effect on the service date does not
        // exist yet (e.g. _OMA_F09, effective 2026-03-01, billed on 2026-02-01) or has
        // terminated; the validator must reject it exactly like an unknown code.
        request.setParameter("serviceCode0", "_OMA_F09");
        Date serviceDate = Date.from(java.time.LocalDate.of(2026, 2, 1)
                .atStartOfDay(java.time.ZoneId.systemDefault()).toInstant());
        when(billingServiceDao.findBillingCodesByCodeAndTerminationDate(eq("_OMA_F09"), eq(serviceDate)))
                .thenReturn(Collections.emptyList());

        BillingOnReviewValidator.Result result =
                newValidator().validate(request, "1", "2026-02-01");

        assertThat(result.codeValid()).isFalse();
        assertThat(result.messages())
                .singleElement()
                .satisfies(m -> {
                    assertThat(m.severity())
                            .isEqualTo(BillingOnReviewValidator.Message.Severity.ERROR);
                    assertThat(m.text()).contains("_OMA_F09").contains("is invalid");
                });
        verify(billingServiceDao).findBillingCodesByCodeAndTerminationDate(eq("_OMA_F09"), eq(serviceDate));
    }

    @Test
    @DisplayName("uses non-null fallback date when bill reference date is invalid")
    void shouldUseNonNullFallbackDate_whenBillReferenceDateInvalid() {
        request.setParameter("serviceCode0", "A007A");
        when(billingServiceDao.findBillingCodesByCodeAndTerminationDate(anyString(), any(Date.class)))
                .thenReturn(List.of(new Object()));

        BillingOnReviewValidator.Result result =
                newValidator().validate(request, "1", "not-a-date");

        assertThat(result.codeValid()).isTrue();
        verify(billingServiceDao)
                .findBillingCodesByCodeAndTerminationDate(eq("A007A"), any(Date.class));
    }

    @Test
    @DisplayName("emits ERROR when a primary dx code is unknown")
    void shouldEmitError_whenPrimaryDxCodeNotFound() {
        request.setParameter("dxCode", "Z999");
        when(diagnosticCodeDao.findByDiagnosticCode("Z999"))
                .thenReturn(Collections.emptyList());

        BillingOnReviewValidator.Result result =
                newValidator().validate(request, "1", "2026-04-26");

        assertThat(result.codeValid()).isFalse();
        assertThat(result.messages())
                .anySatisfy(m -> {
                    assertThat(m.severity())
                            .isEqualTo(BillingOnReviewValidator.Message.Severity.ERROR);
                    assertThat(m.text()).contains("Z999");
                });
    }

    @Test
    @DisplayName("checks dxCode + dxCode1 + dxCode2 (3 dx slots)")
    void shouldCheckAllThreeDxSlots_forValidationContract() {
        request.setParameter("dxCode", "401");
        request.setParameter("dxCode1", "402");
        request.setParameter("dxCode2", "BOGUS");
        when(diagnosticCodeDao.findByDiagnosticCode("401")).thenReturn(List.of(new DiagnosticCode()));
        when(diagnosticCodeDao.findByDiagnosticCode("402")).thenReturn(List.of(new DiagnosticCode()));
        when(diagnosticCodeDao.findByDiagnosticCode("BOGUS")).thenReturn(Collections.emptyList());

        BillingOnReviewValidator.Result result =
                newValidator().validate(request, "1", "2026-04-26");

        assertThat(result.codeValid()).isFalse();
        // Only the bogus one becomes a message.
        assertThat(result.messages()).hasSize(1);
        assertThat(result.messages().get(0).text()).contains("BOGUS");
    }

    @Test
    @DisplayName("emits WARNING (not ERROR) when A003A was billed within the past year")
    void shouldEmitWarning_whenA003ABilledWithinPastYear() {
        request.setParameter("serviceCode0", "A003A");
        request.setParameter("xml_billtype", "ODP");
        request.setParameter("service_date", "2026-04-26");
        when(billingServiceDao.findBillingCodesByCodeAndTerminationDate(anyString(), any(Date.class)))
                .thenReturn(List.of(new Object()));
        // Last A003A bill was 6 months ago — within the 1-year guard.
        BillingONCHeader1 lastBill = new BillingONCHeader1();
        lastBill.setHeaderId(42);
        Calendar c = Calendar.getInstance();
        c.set(2025, Calendar.OCTOBER, 26);
        lastBill.setBillingDate(c.getTime());
        when(bCh1Dao.getLastOHIPBillingDateForServiceCode(eq(1), eq("A003A")))
                .thenReturn(lastBill);

        BillingOnReviewValidator.Result result =
                newValidator().validate(request, "1", "2026-04-26");

        // codeValid stays TRUE — the legacy scriptlet emitted a warning but
        // did not block save; the validator preserves that.
        assertThat(result.codeValid()).isTrue();
        assertThat(result.messages())
                .anySatisfy(m -> {
                    assertThat(m.severity())
                            .isEqualTo(BillingOnReviewValidator.Message.Severity.WARNING);
                    assertThat(m.text())
                            .contains("A003A")
                            .contains("past year");
                });
    }

    @Test
    @DisplayName("does NOT emit A003A warning when last bill was over a year ago")
    void shouldNotEmitWarning_whenA003AOlderThanYear() {
        request.setParameter("serviceCode0", "A003A");
        request.setParameter("xml_billtype", "ODP");
        request.setParameter("service_date", "2026-04-26");
        when(billingServiceDao.findBillingCodesByCodeAndTerminationDate(anyString(), any(Date.class)))
                .thenReturn(List.of(new Object()));
        // Last A003A bill 14 months ago — outside the guard window.
        BillingONCHeader1 lastBill = new BillingONCHeader1();
        Calendar c = Calendar.getInstance();
        c.set(2025, Calendar.FEBRUARY, 1);
        lastBill.setBillingDate(c.getTime());
        when(bCh1Dao.getLastOHIPBillingDateForServiceCode(anyInt(), eq("A003A")))
                .thenReturn(lastBill);

        BillingOnReviewValidator.Result result =
                newValidator().validate(request, "1", "2026-04-26");

        assertThat(result.messages())
                .noneMatch(m -> m.severity()
                        == BillingOnReviewValidator.Message.Severity.WARNING);
    }

    @Test
    @DisplayName("emits ERROR when A003A guard cannot parse service date")
    void shouldEmitError_whenA003AGuardServiceDateMalformed() {
        request.setParameter("serviceCode0", "A003A");
        request.setParameter("xml_billtype", "ODP");
        request.setParameter("service_date", "not-a-date");
        when(billingServiceDao.findBillingCodesByCodeAndTerminationDate(anyString(), any(Date.class)))
                .thenReturn(List.of(new Object()));
        BillingONCHeader1 lastBill = new BillingONCHeader1();
        Calendar c = Calendar.getInstance();
        c.set(2025, Calendar.OCTOBER, 26);
        lastBill.setBillingDate(c.getTime());
        when(bCh1Dao.getLastOHIPBillingDateForServiceCode(eq(1), eq("A003A")))
                .thenReturn(lastBill);

        BillingOnReviewValidator.Result result =
                newValidator().validate(request, "1", "2026-04-26");

        assertThat(result.codeValid()).isFalse();
        assertThat(result.messages())
                .anySatisfy(m -> {
                    assertThat(m.severity())
                            .isEqualTo(BillingOnReviewValidator.Message.Severity.ERROR);
                    assertThat(m.text())
                            .contains("service date")
                            .contains("A003A");
                });
    }

    @Test
    @DisplayName("does NOT run A003A guard when bill type is not ODP*")
    void shouldSkipA003AGuard_whenBillTypeIsNotODP() {
        request.setParameter("serviceCode0", "A003A");
        request.setParameter("xml_billtype", "WCB");  // not ODP*
        when(billingServiceDao.findBillingCodesByCodeAndTerminationDate(anyString(), any(Date.class)))
                .thenReturn(List.of(new Object()));

        newValidator().validate(request, "1", "2026-04-26");

        // The DAO is never consulted because the bill type filter rejects.
        Mockito.verify(bCh1Dao, Mockito.never())
                .getLastOHIPBillingDateForServiceCode(anyInt(), anyString());
    }

    @Test
    @DisplayName("emits ERROR when A003A guard demoNo is non-numeric")
    void shouldEmitError_whenA003AGuardDemoNoIsNonNumeric() {
        request.setParameter("serviceCode0", "A003A");
        request.setParameter("xml_billtype", "ODP");
        when(billingServiceDao.findBillingCodesByCodeAndTerminationDate(anyString(), any(Date.class)))
                .thenReturn(List.of(new Object()));

        BillingOnReviewValidator.Result result =
                newValidator().validate(request, "not-a-number", "2026-04-26");

        assertThat(result.codeValid()).isFalse();
        assertThat(result.messages())
                .anySatisfy(m -> {
                    assertThat(m.severity())
                            .isEqualTo(BillingOnReviewValidator.Message.Severity.ERROR);
                    assertThat(m.text())
                            .contains("demographic number")
                            .contains("A003A");
                });
        Mockito.verify(bCh1Dao, Mockito.never())
                .getLastOHIPBillingDateForServiceCode(anyInt(), anyString());
    }

    @Test
    @DisplayName("messages list is immutable (defensive copy)")
    void shouldReturnImmutableMessageList_forDefaultInput() {
        request.setParameter("dxCode", "BOGUS");
        when(diagnosticCodeDao.findByDiagnosticCode("BOGUS"))
                .thenReturn(Collections.emptyList());

        BillingOnReviewValidator.Result result =
                newValidator().validate(request, "1", "2026-04-26");

        // Result.messages() must not be mutable to callers.
        org.junit.jupiter.api.Assertions.assertThrows(
                UnsupportedOperationException.class,
                () -> result.messages().add(new BillingOnReviewValidator.Message(
                        BillingOnReviewValidator.Message.Severity.ERROR, "extra")));
    }
    @Test
    void shouldRejectMalformedMultipliers_beforeReviewCanOfferSave() {
        request.setParameter("serviceCode0", "A007A");
        when(billingServiceDao.findBillingCodesByCodeAndTerminationDate(anyString(), any(Date.class)))
                .thenReturn(List.of("A007A"));
        for (String field : List.of("serviceUnit0", "serviceAt0")) {
            for (String invalid : List.of("abc", "NaN", "Infinity", "1.2.3", "1E+600000000", "1E999999999", "12345", "0.001")) {
                request.setParameter(field, invalid);
                var result = newValidator().validate(request, "1", "2026-04-26");
                assertThat(result.codeValid()).as(field + "=" + invalid).isFalse();
                assertThat(result.messages()).anySatisfy(message -> assertThat(message.text()).contains("decimal numbers"));
            }
            request.removeParameter(field);
        }
        for (String valid : List.of("", " ", "1", "0.5", "-0.5", " 0.5 ", "9999", "1.00")) {
            request.setParameter("serviceAt0", valid);
            assertThat(newValidator().validate(request, "1", "2026-04-26").codeValid()).as(valid).isTrue();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "1", "01", "99", " 5 "})
    void shouldAcceptUnit_whenMinistryCountIsOneToNinetyNine(String unit) {
        request.setParameter("serviceCode0", "A007A");
        request.setParameter("serviceUnit0", unit);
        request.setParameter("xml_billtype", "ODP | Bill OHIP");
        when(billingServiceDao.findBillingCodesByCodeAndTerminationDate(anyString(), any(Date.class)))
                .thenReturn(List.of("A007A"));

        assertThat(newValidator().validate(request, "1", "2026-04-26").codeValid()).isTrue();
    }

    @ParameterizedTest
    @CsvSource({
        "ODP | Bill OHIP,0", "ODP | Bill OHIP,100", "ODP | Bill OHIP,00", "ODP | Bill OHIP,-1",
        "ODP | Bill OHIP,1.5", "ODP | Bill OHIP,9999",
        "WCB | WSIB,0", "WCB | WSIB,100", "WCB | WSIB,00", "WCB | WSIB,-1",
        "WCB | WSIB,1.5", "WCB | WSIB,9999",
        "BON | Bonus Codes,0", "BON | Bonus Codes,100", "BON | Bonus Codes,00", "BON | Bonus Codes,-1",
        "BON | Bonus Codes,1.5", "BON | Bonus Codes,9999"})
    void shouldRejectUnit_whenMinistryCountIsOutsideOneToNinetyNine(String billType, String unit) {
        request.setParameter("serviceCode0", "A007A");
        request.setParameter("serviceUnit0", unit);
        request.setParameter("xml_billtype", billType);
        when(billingServiceDao.findBillingCodesByCodeAndTerminationDate(anyString(), any(Date.class)))
                .thenReturn(List.of("A007A"));

        var result = newValidator().validate(request, "1", "2026-04-26");

        assertThat(result.codeValid()).isFalse();
        assertThat(result.messages()).filteredOn(m -> m.text().contains("whole number from 1 to 99")).hasSize(1);
    }

    @Test
    void shouldReportMinistryUnitOnce_whenSeveralRowsAreOutOfRange() {
        request.setParameter("serviceCode0", "A007A");
        request.setParameter("serviceUnit0", "0");
        request.setParameter("serviceCode1", "A001A");
        request.setParameter("serviceUnit1", "100");
        request.setParameter("xml_billtype", "ODP | Bill OHIP");
        when(billingServiceDao.findBillingCodesByCodeAndTerminationDate(anyString(), any(Date.class)))
                .thenReturn(List.of("A007A"));

        var result = newValidator().validate(request, "1", "2026-04-26");

        assertThat(result.messages()).filteredOn(m -> m.text().contains("whole number from 1 to 99")).hasSize(1);
    }

    @Test
    void shouldAcceptFractionalUnits_forThirdPartyBillTypes() {
        request.setParameter("serviceCode0", "A007A");
        request.setParameter("serviceUnit0", "1.5");
        request.setParameter("xml_billtype", "PAT | Bill Patient");
        when(billingServiceDao.findBillingCodesByCodeAndTerminationDate(anyString(), any(Date.class)))
                .thenReturn(List.of("A007A"));

        assertThat(newValidator().validate(request, "1", "2026-04-26").codeValid()).isTrue();
    }

}
