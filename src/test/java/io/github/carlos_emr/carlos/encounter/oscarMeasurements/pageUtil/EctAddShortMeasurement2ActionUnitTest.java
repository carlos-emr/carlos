/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prevention.reports.FollowupManagement;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Pins the short follow-up measurement action ({@code oscarMeasurement/AddShortMeasurement}): the
 * {@code _measurement} write check that opens both of its methods, what each method hands to
 * {@code FollowupManagement.markFollowupProcedure}, and the plain-text answer of the default method.
 *
 * <p>The action has no request-method rule of its own. Whether a GET reaches it is decided by
 * {@code HttpMethodGuardFilter}, which refuses a GET or HEAD for any route whose action name starts
 * with {@code add}; {@code AddShortMeasurementRouteGuardUnitTest} drives the real filter for this route,
 * and no case here sends a GET to the action itself.</p>
 *
 * <p>Pinned as it is, not endorsed: after writing, both methods return {@code null} and not
 * {@code NONE}; an {@code nsp} entry such as {@code ",P1"} (an empty demographic number) is accepted.</p>
 */
@Tag("unit")
@Tag("security")
@Tag("measurement")
@DisplayName("Short follow-up measurement action: privilege, dispatch and follow-up writes")
class EctAddShortMeasurement2ActionUnitTest {

    private static final String PROVIDER_NO = "FAKE-PROV";

    /** One request, the mocked collaborators and the static and construction mocks the action reads. */
    private static final class Scenario implements AutoCloseable {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        final LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        final MockedStatic<ServletActionContext> servletContext = mockStatic(ServletActionContext.class);
        final MockedStatic<SpringUtils> springUtils = mockStatic(SpringUtils.class);
        final MockedStatic<LoggedInInfo> loggedInInfoStatic = mockStatic(LoggedInInfo.class);
        final MockedConstruction<FollowupManagement> followups = mockConstruction(FollowupManagement.class);

        Scenario() {
            servletContext.when(ServletActionContext::getRequest).thenReturn(request);
            servletContext.when(ServletActionContext::getResponse).thenReturn(response);
            springUtils.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(securityInfoManager);
            loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            request.getSession().setAttribute("user", PROVIDER_NO);
        }

        /** Grants only the given object at the given right. */
        void grantOnly(String object, String right) {
            when(securityInfoManager.hasPrivilege(any(), anyString(), anyString(), isNull()))
                    .thenAnswer(call -> object.equals(call.getArgument(1)) && right.equals(call.getArgument(2)));
        }

        /** Grants everything except the given object at the given right. */
        void grantEverythingBut(String object, String right) {
            when(securityInfoManager.hasPrivilege(any(), anyString(), anyString(), isNull()))
                    .thenAnswer(call -> !(object.equals(call.getArgument(1)) && right.equals(call.getArgument(2))));
        }

        Scenario with(String name, String... values) {
            request.setParameter(name, values);
            return this;
        }

        EctAddShortMeasurement2Action action() {
            return new EctAddShortMeasurement2Action();
        }

        /** Every markFollowupProcedure call made on any FollowupManagement the action built, as its argument arrays. */
        List<Object[]> marks() {
            return followups.constructed().stream()
                    .flatMap(f -> mockingDetails(f).getInvocations().stream())
                    .filter(i -> i.getMethod().getName().equals("markFollowupProcedure"))
                    .map(i -> i.getArguments())
                    .toList();
        }

        @Override
        public void close() {
            followups.close();
            loggedInInfoStatic.close();
            springUtils.close();
            servletContext.close();
        }
    }

    private static Scenario forMethod(String method) {
        Scenario scenario = new Scenario();
        if (method != null) {
            scenario.with("method", method);
        }
        return scenario;
    }

    /** The two methods, the way a request names them: no method value, and the exact word. */
    static Stream<Arguments> methods() {
        return Stream.of(Arguments.of((String) null), Arguments.of("addMeasurements"));
    }

    // ------------------------------------------------------------------ the privilege

    @ParameterizedTest(name = "method={0}: a caller with no right is refused naming _measurement")
    @MethodSource("methods")
    @DisplayName("should refuse naming _measurement and build no follow-up when no privilege is granted")
    void shouldRefuseNamingMeasurement_whenNothingIsGranted(String method) {
        try (Scenario scenario = forMethod(method)) {
            scenario.grantOnly("_nothing", "w");
            scenario.with("followupType", "FLUF").with("followupValue", "L1").with("followUpType", "FLUF")
                    .with("nsp", "12,L1");

            assertThatThrownBy(() -> scenario.action().execute())
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_measurement)");
            assertThat(scenario.followups.constructed()).isEmpty();
        }
    }

    @ParameterizedTest(name = "method={0}: a caller granted every object but _measurement write is refused")
    @MethodSource("methods")
    @DisplayName("should refuse when the caller has every privilege except the _measurement write right")
    void shouldRefuse_whenOnlyTheMeasurementWriteRightIsMissing(String method) {
        try (Scenario scenario = forMethod(method)) {
            scenario.grantEverythingBut("_measurement", "w");
            scenario.with("followupType", "FLUF").with("followupValue", "L1").with("followUpType", "FLUF")
                    .with("nsp", "12,L1");

            assertThatThrownBy(() -> scenario.action().execute())
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_measurement)");
            assertThat(scenario.followups.constructed()).isEmpty();
        }
    }

    @ParameterizedTest(name = "method={0}: _measurement read alone is not enough")
    @MethodSource("methods")
    @DisplayName("should refuse a caller who has only the _measurement read right")
    void shouldRefuse_whenOnlyTheMeasurementReadRightIsGranted(String method) {
        try (Scenario scenario = forMethod(method)) {
            scenario.grantOnly("_measurement", "r");
            scenario.with("followupType", "FLUF").with("followupValue", "L1").with("followUpType", "FLUF")
                    .with("nsp", "12,L1");

            assertThatThrownBy(() -> scenario.action().execute()).isInstanceOf(SecurityException.class);
            assertThat(scenario.followups.constructed()).isEmpty();
        }
    }

    @ParameterizedTest(name = "method={0}: _measurement write alone is enough and is asked with a null patient")
    @MethodSource("methods")
    @DisplayName("should admit a caller granted only the _measurement write right and ask for exactly that")
    void shouldAdmit_whenOnlyTheMeasurementWriteRightIsGranted(String method) throws Exception {
        try (Scenario scenario = forMethod(method)) {
            scenario.grantOnly("_measurement", "w");

            scenario.action().execute();

            verify(scenario.securityInfoManager).hasPrivilege(scenario.loggedInInfo, "_measurement", "w", null);
        }
    }

    // ------------------------------------------------------------------ the dispatch

    @ParameterizedTest(name = "method={0} is not addMeasurements: the default method answers")
    @ValueSource(strings = {"AddMeasurements", "addmeasurements", " addMeasurements", "addMeasurements ", "add", "unspecified", ""})
    @DisplayName("should run the default method when the method value is not exactly addMeasurements")
    void shouldRunTheDefaultMethod_whenTheMethodValueIsNotExactlyAddMeasurements(String method) throws Exception {
        try (Scenario scenario = forMethod(method)) {
            scenario.grantOnly("_measurement", "w");
            scenario.with("followupType", "FLUF").with("followupValue", "L1").with("followUpType", "FLUF")
                    .with("nsp", "12,L1").with("id", "7");

            scenario.action().execute();

            assertThat(scenario.response.getContentAsString()).startsWith("id=7&followupValue=L1&Date=");
            assertThat(scenario.marks()).hasSize(1);
            assertThat(scenario.marks().get(0)[0]).isEqualTo("FLUF");
            assertThat(scenario.marks().get(0)[1]).isEqualTo("L1");
        }
    }

    @Test
    @DisplayName("should run the addMeasurements method, and write nothing to the response, when the method is addMeasurements")
    void shouldRunAddMeasurements_whenTheMethodIsAddMeasurements() throws Exception {
        try (Scenario scenario = forMethod("addMeasurements")) {
            scenario.grantOnly("_measurement", "w");
            scenario.with("followupType", "FLUF").with("followupValue", "L1").with("followUpType", "FLUF")
                    .with("nsp", "12,P1");

            String result = scenario.action().execute();

            assertThat(result).isNull();
            assertThat(scenario.response.getContentAsString()).isEmpty();
            assertThat(scenario.marks()).hasSize(1);
            assertThat(scenario.marks().get(0)[0]).isEqualTo("FLUF");
            assertThat(scenario.marks().get(0)[1]).isEqualTo("P1");
            assertThat((String[]) scenario.marks().get(0)[2]).containsExactly("12");
        }
    }

    // ------------------------------------------------------------------ the default method

    @Test
    @DisplayName("should mark the follow-up with the type, value, patients, signed-in provider, a date and the comment")
    void shouldMarkTheFollowup_whenTypeAndValueAreGiven() throws Exception {
        try (Scenario scenario = forMethod(null)) {
            scenario.grantOnly("_measurement", "w");
            scenario.with("followupType", "FLUF").with("followupValue", "L1")
                    .with("demos", "11", "12", "13").with("message", "left a message");
            Date before = new Date();

            String result = scenario.action().execute();

            Date after = new Date();
            assertThat(result).isNull();
            assertThat(scenario.followups.constructed()).hasSize(1);
            assertThat(scenario.marks()).hasSize(1);
            Object[] call = scenario.marks().get(0);
            assertThat(call[0]).isEqualTo("FLUF");
            assertThat(call[1]).isEqualTo("L1");
            assertThat((String[]) call[2]).containsExactly("11", "12", "13");
            assertThat(call[3]).isEqualTo(PROVIDER_NO);
            assertThat((Date) call[4]).isBetween(before, after, true, true);
            assertThat(call[5]).isEqualTo("left a message");
        }
    }

    @Test
    @DisplayName("should hand over no patients, no comment and no provider when the request has none")
    void shouldHandOverNulls_whenTheRequestHasNoPatientsCommentOrUser() throws Exception {
        try (Scenario scenario = forMethod(null)) {
            scenario.grantOnly("_measurement", "w");
            scenario.request.getSession().removeAttribute("user");
            scenario.with("followupType", "FLUF").with("followupValue", "L1");

            scenario.action().execute();

            assertThat(scenario.marks()).hasSize(1);
            Object[] call = scenario.marks().get(0);
            assertThat(call[2]).isNull();
            assertThat(call[3]).isNull();
            assertThat(call[5]).isNull();
        }
    }

    @ParameterizedTest(name = "{0} missing: nothing is marked and nothing is written")
    @ValueSource(strings = {"followupType", "followupValue"})
    @DisplayName("should mark nothing and write nothing when the follow-up type or value is missing")
    void shouldMarkNothing_whenTheTypeOrTheValueIsMissing(String missing) throws Exception {
        try (Scenario scenario = forMethod(null)) {
            scenario.grantOnly("_measurement", "w");
            if (!missing.equals("followupType")) {
                scenario.with("followupType", "FLUF");
            }
            if (!missing.equals("followupValue")) {
                scenario.with("followupValue", "L1");
            }

            String result = scenario.action().execute();

            assertThat(result).isNull();
            assertThat(scenario.followups.constructed()).isEmpty();
            assertThat(scenario.response.getContentAsString()).isEmpty();
        }
    }

    @Test
    @DisplayName("should answer plain text with the encoded id, follow-up value and today's date")
    void shouldAnswerWithTheEncodedValues_whenTheFollowupIsMarked() throws Exception {
        try (Scenario scenario = forMethod(null)) {
            scenario.grantOnly("_measurement", "w");
            scenario.with("followupType", "FLUF").with("followupValue", "L 1&x=<y>").with("id", "a b&c");
            String before = UtilDateUtilities.DateToString(new Date());

            scenario.action().execute();

            String after = UtilDateUtilities.DateToString(new Date());
            String encodedValue = URLEncoder.encode("L 1&x=<y>", StandardCharsets.UTF_8);
            String body = scenario.response.getContentAsString();
            assertThat(body).startsWith("id=a+b%26c&followupValue=" + encodedValue + "&Date=");
            assertThat(body).isIn(
                    "id=a+b%26c&followupValue=" + encodedValue + "&Date=" + URLEncoder.encode(before, StandardCharsets.UTF_8),
                    "id=a+b%26c&followupValue=" + encodedValue + "&Date=" + URLEncoder.encode(after, StandardCharsets.UTF_8));
            assertThat(scenario.response.getContentType()).isEqualTo("text/plain; charset=UTF-8");
        }
    }

    @Test
    @DisplayName("should answer with an empty id when no id is posted")
    void shouldAnswerWithAnEmptyId_whenNoIdIsPosted() throws Exception {
        try (Scenario scenario = forMethod(null)) {
            scenario.grantOnly("_measurement", "w");
            scenario.with("followupType", "FLUF").with("followupValue", "L1");

            scenario.action().execute();

            assertThat(scenario.response.getContentAsString()).startsWith("id=&followupValue=L1&Date=");
        }
    }

    @Test
    @DisplayName("should encode a non-ASCII id and follow-up value as UTF-8")
    void shouldEncodeNonAsciiValuesAsUtf8_whenTheFollowupIsMarked() throws Exception {
        try (Scenario scenario = forMethod(null)) {
            scenario.grantOnly("_measurement", "w");
            // e-acute and micro sign: two bytes each in UTF-8 (%C3%A9, %C2%B5), one byte in ISO-8859-1.
            scenario.with("followupType", "FLUF").with("followupValue", "\u00b5g/L").with("id", "\u00e91");

            scenario.action().execute();

            assertThat(scenario.response.getContentAsString())
                    .startsWith("id=%C3%A91&followupValue=%C2%B5g%2FL&Date=");
        }
    }

    // ------------------------------------------------------------------ addMeasurements

    @ParameterizedTest(name = "addMeasurements with {0} marks nothing")
    @ValueSource(strings = {"no follow-up type", "no nsp values", "only malformed nsp values"})
    @DisplayName("should mark nothing when the type is missing, no nsp value is posted or none is well formed")
    void shouldMarkNothing_whenTheAddMeasurementsInputIsIncomplete(String what) throws Exception {
        try (Scenario scenario = forMethod("addMeasurements")) {
            scenario.grantOnly("_measurement", "w");
            switch (what) {
                case "no follow-up type" -> scenario.with("nsp", "12,P1");
                case "no nsp values" -> scenario.with("followUpType", "FLUF");
                default -> scenario.with("followUpType", "FLUF").with("nsp", "12", "1,2,3", "", ",", "12,");
            }

            String result = scenario.action().execute();

            assertThat(result).isNull();
            assertThat(scenario.followups.constructed()).isEmpty();
        }
    }

    @Test
    @DisplayName("should group the patients by contact method and mark each group once, as one batch")
    void shouldGroupThePatientsByContactMethod_whenSeveralNspValuesArePosted() throws Exception {
        try (Scenario scenario = forMethod("addMeasurements")) {
            scenario.grantOnly("_measurement", "w");
            scenario.with("followUpType", "FLUF").with("nsp", "12,P1", "13,P1", "14,L1", "15,P1");
            Date before = new Date();

            scenario.action().execute();

            Date after = new Date();
            assertThat(scenario.followups.constructed()).hasSize(1);
            assertThat(scenario.marks()).hasSize(2);
            Map<String, List<String>> byMethod = new TreeMap<>();
            for (Object[] call : scenario.marks()) {
                assertThat(call[0]).isEqualTo("FLUF");
                assertThat(call[3]).isEqualTo(PROVIDER_NO);
                assertThat((Date) call[4]).isBetween(before, after, true, true);
                assertThat(call[5]).isNull();
                byMethod.put((String) call[1], Arrays.asList((String[]) call[2]));
            }
            assertThat(byMethod).containsOnlyKeys("L1", "P1");
            assertThat(byMethod.get("L1")).containsExactly("14");
            assertThat(byMethod.get("P1")).containsExactly("12", "13", "15");
        }
    }

    @Test
    @DisplayName("should skip the malformed nsp values and still mark the well formed ones")
    void shouldSkipMalformedValues_whenSomeNspValuesAreWellFormed() throws Exception {
        try (Scenario scenario = forMethod("addMeasurements")) {
            scenario.grantOnly("_measurement", "w");
            scenario.with("followUpType", "FLUF").with("nsp", "12", "1,2,3", "13,L1", "", "14,L1", "15,");

            scenario.action().execute();

            assertThat(scenario.marks()).hasSize(1);
            assertThat(scenario.marks().get(0)[1]).isEqualTo("L1");
            assertThat((String[]) scenario.marks().get(0)[2]).containsExactly("13", "14");
        }
    }

    @Test
    @DisplayName("should accept an nsp value with an empty patient number, as it does today")
    void shouldAcceptAnEmptyPatientNumber_whenTheNspValueStartsWithAComma() throws Exception {
        // Pinned as it is: ",P1" splits into two fields, so it is not skipped and marks patient "".
        try (Scenario scenario = forMethod("addMeasurements")) {
            scenario.grantOnly("_measurement", "w");
            scenario.with("followUpType", "FLUF").with("nsp", ",P1");

            scenario.action().execute();

            assertThat(scenario.marks()).hasSize(1);
            assertThat((String[]) scenario.marks().get(0)[2]).containsExactly("");
        }
    }

    @Test
    @DisplayName("should use the signed-in provider for addMeasurements")
    void shouldUseTheSignedInProvider_whenAddMeasurementsMarks() throws Exception {
        try (Scenario scenario = forMethod("addMeasurements")) {
            scenario.grantOnly("_measurement", "w");
            scenario.request.getSession().setAttribute("user", "FAKE-OTHER");
            scenario.with("followUpType", "FLUF").with("nsp", "12,P1");

            scenario.action().execute();

            assertThat(scenario.marks().get(0)[3]).isEqualTo("FAKE-OTHER");
        }
    }
}
