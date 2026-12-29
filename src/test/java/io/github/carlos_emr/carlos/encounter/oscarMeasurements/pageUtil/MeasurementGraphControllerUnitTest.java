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
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit tests for {@link MeasurementGraphController} logout redirect short-circuiting.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("MeasurementGraphController logout redirect")
@Tag("unit")
@Tag("clinical")
class MeasurementGraphControllerUnitTest extends CarlosUnitTestBase {

    private MockedStatic<CurrentRequest> servletActionContextMock;

    @Mock
    private SecurityInfoManager securityInfoManager;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @ParameterizedTest
    @ValueSource(strings = {"0.1", "100", "-5.25", "0"})
    void shouldPreserveExactNumericResults_forNumericInput(String result) {
        assertThat(MeasurementGraphController.numericResult(result)).isEqualTo(result);
    }

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest();
        request.setContextPath("/carlos");
        response = new MockHttpServletResponse();

        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

        registerMock(SecurityInfoManager.class, securityInfoManager);
    }

    @AfterEach
    void tearDown() {
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
    }

    @Test
    @DisplayName("should return NONE when graph session is unauthenticated")
    void shouldReturnNone_whenGraphSessionUnauthenticated() throws Exception {
        MeasurementGraphController action = newController(MeasurementGraphController.class);

        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/logoutPage");
        verify(securityInfoManager, never()).hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), anyString());
        assertThat(response.getContentType()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"actualLab", "lab", "ChartMeds", ""})
    @DisplayName("should refuse a locked patient's graph before drawing any of the patient's data")
    void shouldRefuseGraph_whenPatientRecordIsLocked(String method) {
        LoggedInInfo user = new LoggedInInfo();
        request.getSession().setAttribute("userrole", "doctor");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        request.setParameter("demographic_no", "42");
        if (!method.isEmpty()) request.setParameter("method", method);
        org.mockito.Mockito.lenient().when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), anyString()))
                .thenReturn(true);
        org.mockito.Mockito.when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), org.mockito.ArgumentMatchers.eq(42)))
                .thenReturn(false);
        try (MockedStatic<io.github.carlos_emr.carlos.demographic.data.DemographicNameAgeString> names =
                     mockStatic(io.github.carlos_emr.carlos.demographic.data.DemographicNameAgeString.class)) {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> newController(MeasurementGraphController.class).execute())
                    .isInstanceOf(SecurityException.class);
            names.verifyNoInteractions();
        }
        assertThat(response.getContentType()).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    /** A signed-in user who may read this patient's measurements and labs, and the prescriptions only when asked. */
    private void signInWithRx(boolean mayReadRx, String method, String... drugs) {
        LoggedInInfo user = new LoggedInInfo();
        request.getSession().setAttribute("userrole", "doctor");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        request.setParameter("demographic_no", "42");
        if (method != null) request.setParameter("method", method);
        if (drugs.length > 0) request.setParameter("drug", drugs);
        org.mockito.Mockito.lenient().when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), anyString()))
                .thenReturn(true);
        org.mockito.Mockito.lenient().when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class),
                org.mockito.ArgumentMatchers.eq("_rx"), anyString(), anyString())).thenReturn(mayReadRx);
        org.mockito.Mockito.lenient().when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class),
                org.mockito.ArgumentMatchers.eq(42))).thenReturn(true);
    }

    /** Runs the graph and returns what stopped it: the refusal, or the sentinel thrown by the first patient-data read. */
    private Throwable runGraph() {
        try (MockedStatic<io.github.carlos_emr.carlos.demographic.data.DemographicNameAgeString> names =
                     mockStatic(io.github.carlos_emr.carlos.demographic.data.DemographicNameAgeString.class)) {
            names.when(io.github.carlos_emr.carlos.demographic.data.DemographicNameAgeString::getInstance)
                    .thenThrow(new IllegalStateException("past the gate"));
            return org.assertj.core.api.Assertions.catchThrowable(() -> newController(MeasurementGraphController.class).execute());
        }
    }

    @ParameterizedTest
    @CsvSource({"ChartMeds,", "rxincl,", "rxincl,1234", "actualLab,1234"})
    @DisplayName("should refuse a medication graph without the prescription read right, before any patient data is read")
    void shouldRefuseMedicationGraph_whenRxReadIsMissing(String method, String drug) {
        if (drug == null) signInWithRx(false, method); else signInWithRx(false, method, drug);

        Throwable stopped = runGraph();

        assertThat(stopped).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_rx)");
        verify(securityInfoManager).hasPrivilege(any(LoggedInInfo.class), org.mockito.ArgumentMatchers.eq("_rx"),
                org.mockito.ArgumentMatchers.eq("r"), org.mockito.ArgumentMatchers.eq("42"));
        assertThat(response.getContentType()).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"ChartMeds,", "rxincl,", "rxincl,1234", "actualLab,1234"})
    @DisplayName("should go on to read the patient's data for a medication graph when the prescription read right is held")
    void shouldGoOnToDrawMedicationGraph_whenRxReadIsHeld(String method, String drug) {
        if (drug == null) signInWithRx(true, method); else signInWithRx(true, method, drug);

        Throwable stopped = runGraph();

        assertThat(stopped).isInstanceOf(IllegalStateException.class).hasMessage("past the gate");
        verify(securityInfoManager).hasPrivilege(any(LoggedInInfo.class), org.mockito.ArgumentMatchers.eq("_rx"),
                org.mockito.ArgumentMatchers.eq("r"), org.mockito.ArgumentMatchers.eq("42"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "inclRef", "lab", "labRef", "actualLab"})
    @DisplayName("should draw a graph without medications from the measurement right alone, never asking about prescriptions")
    void shouldNotAskForRx_whenTheGraphHasNoMedications(String method) {
        signInWithRx(false, method.isEmpty() ? null : method);

        Throwable stopped = runGraph();

        assertThat(stopped).isInstanceOf(IllegalStateException.class).hasMessage("past the gate");
        verify(securityInfoManager, never()).hasPrivilege(any(LoggedInInfo.class), org.mockito.ArgumentMatchers.eq("_rx"),
                anyString(), anyString());
    }

    @Test
    @DisplayName("should name exactly the medication graph methods as drawing prescriptions")
    void shouldNameTheMedicationGraphMethods_whenAskedWhichDrawPrescriptions() {
        assertThat(MeasurementGraphController.drawsMedications("ChartMeds", null)).isTrue();
        assertThat(MeasurementGraphController.drawsMedications("rxincl", null)).isTrue();
        assertThat(MeasurementGraphController.drawsMedications("actualLab", new String[] {"1234"})).isTrue();
        assertThat(MeasurementGraphController.drawsMedications("actualLab", null)).isFalse();
        for (String method : new String[] {null, "", "inclRef", "lab", "labRef", "other"}) {
            assertThat(MeasurementGraphController.drawsMedications(method, new String[] {"1234"})).as(String.valueOf(method)).isFalse();
        }
    }

    @ParameterizedTest
    @CsvSource({"<0.1,0.1", ">100,100", "<=5,5", ">=10,10", "≤5,5", "≥10,10",
            "5 mmol/L,5", "5%,5", "'1,234',1234", "+5.2,5.2", "H 7.4,7.4", "2+,2",
            "l  3.1,3.1", "< 5,5", "H >= 60 mL/min,60", "5 µmol/L,5", "'12,345,678',12345678",
            "'1,234.5 g/L',1234.5", "3 +,3", "-.5,-.5", "5.,5.", "5 𐐀/L,5"})
    @DisplayName("should plot the number in a qualified result, as OSCAR 19 does")
    void shouldPlotTheNumberOfAQualifiedResult_inNumericSeries(String value, String plotted) {
        assertThat(MeasurementGraphController.numericResult(value)).isEqualTo(plotted);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Negative", "Pending", "NaN", "Infinity", "+", "-", ".", "+.", "5..2", "3-5",
            "1:160", "1:40", "12abc34", "2026/10/09", "1e3", "1e-3", "120/80", "0,500", "01,234", "1,23",
            "h5", "H", "H <", "<<5", "= 5", "1,2345", "1234,567", "1,234,", "5 /L", "5++", "5 mg (repeat)",
            "4.5 (repeat)", "5 mg 2", "\u20035", "\u0661 mg", "5 mg\tL"})
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @DisplayName("should leave out a result that holds no single number")
    void shouldExcludeResultsWithoutOneNumber_fromNumericSeries(String value) {
        assertThat(MeasurementGraphController.numericResult(value)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-5.2", ".5", "137", "145", "5.7"})
    void shouldPreservePlainNumbers_inNumericSeries(String value) {
        assertThat(MeasurementGraphController.numericResult("  " + value + "  ")).isEqualTo(value);
    }

    @Test
    void shouldExcludeLongMalformedAndOverflowValues_fromNumericSeries() {
        assertThat(MeasurementGraphController.numericResult("1".repeat(1000000) + "x")).isNull();
        assertThat(MeasurementGraphController.numericResult("1".repeat(10000))).isNull();
        assertThat(MeasurementGraphController.numericResult("9".repeat(400))).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", ".0", "H", "5 mg"})
    @DisplayName("should read a value padded to the length limit in one pass")
    void shouldRejectPaddedValuesWithTrailingText_atTheLengthLimit(String prefix) {
        String padded = prefix + " ".repeat(1023 - prefix.length());

        assertThat(MeasurementGraphController.numericResult(padded + "!")).isNull();
        assertThat(MeasurementGraphController.numericResult(padded + " "))
                .isEqualTo(MeasurementGraphController.numericResult(prefix));
    }

    @Test
    void shouldHandleNearLimitWhitespace_withoutBacktrackingOrChangingQualifiedValues() {
        org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(java.time.Duration.ofSeconds(2), () -> {
            String spaces = " ".repeat(1000);
            assertThat(MeasurementGraphController.numericResult(spaces + "!")).isNull();
            assertThat(MeasurementGraphController.numericResult(".0" + spaces + "!")).isNull();
            assertThat(MeasurementGraphController.numericResult(".0 mmol" + spaces + "!")).isNull();
            assertThat(MeasurementGraphController.numericResult(spaces + "5")).isEqualTo("5");
            assertThat(MeasurementGraphController.numericResult("5 mmol" + spaces)).isEqualTo("5");
            assertThat(MeasurementGraphController.numericResult(" \tH \t<= \t+1,234.5 \tmmol/L \n"))
                    .isEqualTo("1234.5");
        });
    }
}
