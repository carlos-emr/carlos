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
package io.github.carlos_emr.carlos.casemgmt.common;

import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.encounter.data.EctProgramManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.util.LabelValueBean;
import io.github.carlos_emr.carlos.utility.BoundedSessionAttributes;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
class ChartProgramContextUnitTest extends CarlosUnitTestBase {
    private org.mockito.MockedStatic<io.github.carlos_emr.CarlosProperties> configuration;

    @org.junit.jupiter.api.BeforeEach
    void exerciseDormantProgramSelection() {
        var properties = org.mockito.Mockito.spy(io.github.carlos_emr.CarlosProperties.getInstance());
        when(properties.isProgramsEnabled()).thenReturn(true);
        configuration = org.mockito.Mockito.mockStatic(io.github.carlos_emr.CarlosProperties.class);
        configuration.when(io.github.carlos_emr.CarlosProperties::getInstance).thenReturn(properties);
    }

    @org.junit.jupiter.api.AfterEach
    void releaseProgramFixture() {
        configuration.close();
    }

    @Test
    void programsOffDoesNotConsultTheProgramLookup() {
        configuration.when(io.github.carlos_emr.CarlosProperties::getInstance).thenCallRealMethod();
        EctProgram programs = mock(EctProgram.class);
        MockHttpServletRequest request = chart(new MockHttpSession(), "101");
        request.setParameter("programId", "17");
        ChartProgramContext.initialize(request, programs, "100");
        assertThat(ChartProgramContext.resolve(request)).isEqualTo("0");
        verifyNoInteractions(programs);
    }

    @Test
    void shouldIsolateClinicEditorsForTheSamePatientAndRetainTheWindowOnReload() {
        configuration.when(io.github.carlos_emr.CarlosProperties::getInstance).thenCallRealMethod();
        MockHttpSession session = new MockHttpSession();
        EctProgram programs = mock(EctProgram.class);
        var first = chart(session, "101");
        var second = chart(session, "101");
        second.setParameter("case_program_id", "99");
        ChartProgramContext.initialize(first, programs, "100");
        ChartProgramContext.initialize(second, programs, "100");
        String firstKey = ChartProgramContext.formKey(first, "101");
        String secondKey = ChartProgramContext.formKey(second, "101");
        assertThat(firstKey).isNotEqualTo(secondKey);
        assertThat(ChartProgramContext.resolve(second)).isEqualTo("0");
        var reopened = reload(session, "101", ChartProgramContext.token(first));
        ChartProgramContext.initialize(reopened, programs, "100");
        assertThat(ChartProgramContext.resolve(reopened)).isEqualTo("0");
        assertThat(ChartProgramContext.formKey(reopened, "101")).isEqualTo(firstKey);
        verifyNoInteractions(programs);
    }

    @Test
    void shouldReadTheTwoFieldContextOfAnAlreadyOpenClinicChart() throws Exception {
        var reopened = chartFixture("101:0");
        assertThat(ChartProgramContext.resolve(reopened)).isEqualTo("0");
    }

    /**
     * The packaged web firewall reads every chart address. Random letters now and then spell a file name
     * or a command it refuses (".nsr", "mSDB"), and that chart then answers 403. Hexadecimal digits cannot.
     */
    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {"1, 0", "101, 11", "2147483647, 2147483647", "101, none"})
    void shouldIssueOnlyHexadecimalCharacters_forTheWebFirewall(String patient, String program) {
        MockHttpSession session = new MockHttpSession();
        MockHttpServletRequest entered = chart(session, patient);
        ChartProgramContext.remember(entered, program);
        String token = ChartProgramContext.token(entered);

        assertThat(token).startsWith(patient + "_" + (program == null ? "" : program) + "_")
                .matches("[0-9]+_[0-9]*_[0-9a-f]{32}_[0-9a-f]{64}").hasSizeLessThanOrEqualTo(128);
        assertThat(ChartProgramContext.resolve(reload(session, patient, token))).isEqualTo(program);
    }

    @Test
    void shouldKeepTheChartOpen_whenItsTokenHasTheFormerForm() throws Exception {
        assertThat(ChartProgramContext.resolve(chartFixture("101:11:AAAAAAAAAAAAAAAAAAAA-_"))).isEqualTo("11");
    }

    @Test
    void shouldRefuseEveryChangedCharacter_ofAnIssuedToken() {
        MockHttpSession session = new MockHttpSession();
        MockHttpServletRequest entered = chart(session, "101");
        ChartProgramContext.remember(entered, "11");
        String token = ChartProgramContext.token(entered);

        for (int at = 0; at < token.length(); at++) {
            for (char other : new char[]{'0', '1', 'a', 'A', '_', '.'}) {
                if (token.charAt(at) == other) continue;
                String changed = token.substring(0, at) + other + token.substring(at + 1);
                assertThatThrownBy(() -> ChartProgramContext.resolve(reload(session, "101", changed)))
                        .as("character %d as %s", at, other).isInstanceOf(SecurityException.class);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"101", "101:0:", "101:0:short", "101:0:nonce:extra", "invalid:0", "101:invalid"})
    void shouldRefuseMalformedWindowDataEvenFromAnOlderIssuer(String payload) throws Exception {
        var reopened = chartFixture(payload);
        assertThatThrownBy(() -> ChartProgramContext.resolve(reopened)).isInstanceOf(SecurityException.class);
    }

    // Use an independent test-only issuer so changing the current writer cannot
    // silently change the fixture for a chart opened by the previous release.
    private MockHttpServletRequest chartFixture(String payload) throws Exception {
        var session = new MockHttpSession();
        var key = javax.crypto.KeyGenerator.getInstance("HmacSHA256").generateKey();
        session.setAttribute(ChartProgramContext.class.getName() + ".signingKey", key.getEncoded());
        var mac = javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(key);
        var encoder = Base64.getUrlEncoder().withoutPadding();
        byte[] data = payload.getBytes(StandardCharsets.US_ASCII);
        return reload(session, "101", encoder.encodeToString(data) + "." + encoder.encodeToString(mac.doFinal(data)));
    }

    @Test
    void shouldKeepEveryIssuedWindowContext_whenTheFirstChartsOpenConcurrently() throws Exception {
        MockHttpSession session = new MockHttpSession();
        int windows = 8;
        CountDownLatch ready = new CountDownLatch(windows);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<MockHttpServletRequest>> issued = new ArrayList<>();
        try (var workers = Executors.newFixedThreadPool(windows)) {
            try {
                for (int i = 0; i < windows; i++) {
                    String program = Integer.toString(11 + i);
                    issued.add(workers.submit(() -> {
                        MockHttpServletRequest request = chart(session, "101");
                        ready.countDown();
                        if (!start.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Chart start timed out");
                        ChartProgramContext.remember(request, program);
                        return request;
                    }));
                }
                assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            } finally {
                start.countDown();
            }
            List<String> tokens = new ArrayList<>();
            List<String> formKeys = new ArrayList<>();
            for (int i = 0; i < windows; i++) {
                MockHttpServletRequest request = issued.get(i).get(10, TimeUnit.SECONDS);
                String token = ChartProgramContext.token(request);
                tokens.add(token);
                MockHttpServletRequest reopened = reload(session, "101", token);
                assertThat(ChartProgramContext.resolve(reopened)).isEqualTo(Integer.toString(11 + i));
                formKeys.add(ChartProgramContext.formKey(reopened, "101"));
            }
            assertThat(tokens).doesNotHaveDuplicates();
            assertThat(formKeys).doesNotHaveDuplicates();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"101_22", "202_11"})
    void shouldPreserveTheExistingWindowAndLegacyProgram_whenTheSignedPayloadIsReplaced(String payload) {
        MockHttpSession session = new MockHttpSession();
        MockHttpServletRequest initial = chart(session, "101");
        ChartProgramContext.remember(initial, "11");
        String token = ChartProgramContext.token(initial);
        String forged = payload + token.substring("101_11".length());
        MockHttpServletRequest attempt = reload(session, "101", forged);

        assertThatThrownBy(() -> ChartProgramContext.remember(attempt, "33")).isInstanceOf(SecurityException.class);

        assertThat(ChartProgramContext.resolve(reload(session, "101", token))).isEqualTo("11");
        assertThat(ChartProgramContext.resolve(chart(session, "101"))).isEqualTo("11");
        assertThat(ChartProgramContext.resolve(chart(session, "202"))).isNull();
    }

    @Test
    void shouldKeepEachChartsProgram_whenAnotherWindowChangesPmmSelection() {
        MockHttpSession session = new MockHttpSession();
        MockHttpServletRequest first = chart(session, "101");
        EctProgram programs = mock(EctProgram.class);
        EctProgramManager manager = mock(EctProgramManager.class);
        when(programs.getProgram("999998")).thenReturn("11", "22");
        when(programs.getEctProgramManager()).thenReturn(manager);
        when(manager.getProgramBeans("999998", null)).thenReturn(List.of(
                new LabelValueBean("First program", "11"), new LabelValueBean("Second program", "22")));
        session.setAttribute("case_program_id", "11");
        ChartProgramContext.initialize(first, programs, "999998");
        MockHttpServletRequest second = chart(session, "202");
        session.setAttribute("case_program_id", "22");
        ChartProgramContext.initialize(second, programs, "999998");
        session.setAttribute("case_program_id", "33");
        assertThat(ChartProgramContext.resolve(first)).isEqualTo("11");
        assertThat(ChartProgramContext.resolve(second)).isEqualTo("22");
        assertThat(ChartProgramContext.resolve(chart(session, "303"))).isNull();
    }

    @Test
    void shouldResolveNoProgram_whenPatientIsMissingOrSelectionInvalid() {
        MockHttpSession session = new MockHttpSession();
        MockHttpServletRequest request = chart(session, "101");
        ChartProgramContext.remember(request, "");
        assertThat(ChartProgramContext.resolve(request)).isNull();
        MockHttpServletRequest legacy = new MockHttpServletRequest();
        legacy.setSession(session);
        assertThat(ChartProgramContext.resolve(legacy)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "1000000000", "2147483647"})
    void shouldCaptureProgram_whenIdentifierFitsTheChartDaoRange(String program) {
        MockHttpServletRequest request = chart(new MockHttpSession(), "101");
        ChartProgramContext.remember(request, program);
        assertThat(ChartProgramContext.resolve(request)).isEqualTo(program);
        assertThat(request.getAttribute("case_program_id")).isEqualTo(program);
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "2147483648", "9223372036854775808"})
    void shouldClearCapturedProgram_whenIdentifierIsOutsideTheChartDaoRange(String program) {
        MockHttpServletRequest request = chart(new MockHttpSession(), "101");
        ChartProgramContext.remember(request, "11");
        ChartProgramContext.remember(request, program);
        assertThat(ChartProgramContext.resolve(request)).isNull();
        assertThat(request.getAttribute("case_program_id")).isNull();
    }

    @Test
    void shouldKeepIndependentPrograms_whenTwoWindowsOpenTheSamePatient() {
        MockHttpSession session = new MockHttpSession();
        MockHttpServletRequest first = chart(session, "101");
        MockHttpServletRequest second = chart(session, "101");
        ChartProgramContext.remember(first, "11");
        ChartProgramContext.remember(second, "22");
        String firstToken = ChartProgramContext.token(first);
        String secondToken = ChartProgramContext.token(second);

        assertThat(firstToken).isNotBlank().isNotEqualTo(secondToken);
        assertThat(ChartProgramContext.resolve(reload(session, "101", firstToken))).isEqualTo("11");
        assertThat(ChartProgramContext.resolve(reload(session, "101", secondToken))).isEqualTo("22");
        assertThat(ChartProgramContext.resolve(first)).isEqualTo("11");
        assertThat(ChartProgramContext.resolve(second)).isEqualTo("22");
        assertThat(ChartProgramContext.resolve(chart(session, "101"))).isEqualTo("22");
    }

    @Test
    void shouldRetainAnOpenWindowsProgram_whenOldLegacyPatientMetadataIsEvicted() {
        MockHttpSession session = new MockHttpSession();
        MockHttpServletRequest first = chart(session, "101");
        ChartProgramContext.remember(first, "11");
        String firstToken = ChartProgramContext.token(first);
        String contextPrefix = ChartProgramContext.class.getName() + ".";
        Object signingKey = session.getAttribute(contextPrefix + "signingKey");
        assertThat(signingKey).isInstanceOf(byte[].class);

        for (int i = 0; i <= BoundedSessionAttributes.MAX_ENTRIES; i++) {
            MockHttpServletRequest later = chart(session, Integer.toString(1000 + i));
            ChartProgramContext.remember(later, "22");
        }

        assertThat(ChartProgramContext.resolve(reload(session, "101", firstToken))).isEqualTo("11");
        assertThat(ChartProgramContext.resolve(chart(session, "101"))).isNull();
        assertThat(ChartProgramContext.resolve(chart(session,
                Integer.toString(1000 + BoundedSessionAttributes.MAX_ENTRIES)))).isEqualTo("22");
        assertThat(session.getAttribute(contextPrefix + "signingKey")).isSameAs(signingKey);
        assertThat(Collections.list(session.getAttributeNames()).stream()
                .filter(name -> name.matches(java.util.regex.Pattern.quote(contextPrefix) + "[0-9]+")))
                .hasSize(BoundedSessionAttributes.MAX_ENTRIES);
    }

    @Test
    void shouldRetainTheWindowProgram_whenPmmSelectionChangesBeforeReload() {
        MockHttpSession session = new MockHttpSession();
        MockHttpServletRequest first = chart(session, "101");
        ChartProgramContext.remember(first, "11");
        String token = ChartProgramContext.token(first);
        session.setAttribute("case_program_id", "22");
        MockHttpServletRequest reload = reload(session, "101", token);

        EctProgram programs = mock(EctProgram.class);
        ChartProgramContext.initialize(reload, programs, "999998");

        verifyNoInteractions(programs);
        assertThat(ChartProgramContext.token(reload)).isEqualTo(token);
        assertThat(ChartProgramContext.resolve(reload)).isEqualTo("11");
        assertThat(session.getAttribute("case_program_id")).isEqualTo("22");
    }

    @Test
    void shouldAcceptEquivalentPatientAliases_whenReloadCarriesAValidToken() {
        MockHttpSession session = new MockHttpSession();
        MockHttpServletRequest initial = chart(session, "101");
        ChartProgramContext.remember(initial, "11");
        String token = ChartProgramContext.token(initial);
        MockHttpServletRequest reload = reload(session, "000101", token);
        reload.setParameter("demographicNo", new String[]{"101", "000101"});
        reload.setParameter("demographic_no", "00101");
        reload.setParameter(ChartProgramContext.PARAMETER, new String[]{token, token});

        assertThat(ChartProgramContext.token(reload)).isEqualTo(token);
        assertThat(ChartProgramContext.resolve(reload)).isEqualTo("11");
    }

    @Test
    void shouldRejectAWindowToken_whenAnotherLoginReusesIt() {
        MockHttpServletRequest initial = chart(new MockHttpSession(), "101");
        ChartProgramContext.remember(initial, "11");
        MockHttpServletRequest otherLogin = reload(new MockHttpSession(), "101", ChartProgramContext.token(initial));

        assertThatThrownBy(() -> ChartProgramContext.resolve(otherLogin)).isInstanceOf(SecurityException.class);
    }

    @Test
    void shouldRejectAWindowToken_whenTheExplicitPatientIsDifferent() {
        MockHttpSession session = new MockHttpSession();
        MockHttpServletRequest initial = chart(session, "101");
        ChartProgramContext.remember(initial, "11");
        MockHttpServletRequest otherPatient = reload(session, "202", ChartProgramContext.token(initial));

        assertThatThrownBy(() -> ChartProgramContext.resolve(otherPatient)).isInstanceOf(SecurityException.class);
    }

    @Test
    void shouldRejectResolution_whenTheWindowPatientIsMissing() {
        MockHttpServletRequest initial = chart(new MockHttpSession(), "101");
        ChartProgramContext.remember(initial, "11");
        initial.removeParameter("demographicNo");

        assertThatThrownBy(() -> ChartProgramContext.resolve(initial)).isInstanceOf(SecurityException.class);
    }

    @Test
    void shouldUseTheAuthenticatedProvidersDefault_whenNoProgramWasExplicitlySelected() {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("case_program_id", "22");
        MockHttpServletRequest request = chart(session, "101");
        EctProgram programs = mock(EctProgram.class);
        EctProgramManager manager = mock(EctProgramManager.class);
        when(programs.getProgram("999998")).thenReturn("11");
        when(programs.getEctProgramManager()).thenReturn(manager);
        when(manager.getProgramBeans("999998", null)).thenReturn(List.of(new LabelValueBean("Default", "11")));

        ChartProgramContext.initialize(request, programs, "999998");

        assertThat(ChartProgramContext.resolve(request)).isEqualTo("11");
        assertThat(ChartProgramContext.token(request)).isNotBlank();
        assertThat(session.getAttribute("case_program_id")).isEqualTo("22");
        verify(programs).getProgram("999998");
        verify(manager).getProgramBeans("999998", null);
    }

    @Test
    void shouldPreserveTheChartOwnersDefault_whenTheAuthenticatedCallerBelongsToThatProgram() {
        MockHttpServletRequest request = chart(new MockHttpSession(), "101");
        EctProgram programs = mock(EctProgram.class);
        EctProgramManager manager = mock(EctProgramManager.class);
        when(programs.getProgram("doctor")).thenReturn("22");
        when(programs.getEctProgramManager()).thenReturn(manager);
        when(manager.getProgramBeans("nurse", null)).thenReturn(List.of(
                new LabelValueBean("Nurse default", "11"), new LabelValueBean("Doctor default", "22")));

        ChartProgramContext.initialize(request, programs, "nurse", "doctor");

        assertThat(ChartProgramContext.resolve(request)).isEqualTo("22");
        verify(programs).getProgram("doctor");
        verify(programs, never()).getProgram("nurse");
        verify(manager).getProgramBeans("nurse", null);
    }

    @Test
    void shouldRefuseTheChartOwnersDefault_whenTheAuthenticatedCallerLacksMembership() {
        MockHttpServletRequest request = chart(new MockHttpSession(), "101");
        EctProgram programs = mock(EctProgram.class);
        EctProgramManager manager = mock(EctProgramManager.class);
        when(programs.getProgram("doctor")).thenReturn("22");
        when(programs.getEctProgramManager()).thenReturn(manager);
        when(manager.getProgramBeans("nurse", null)).thenReturn(List.of(new LabelValueBean("Nurse default", "11")));

        assertThatThrownBy(() -> ChartProgramContext.initialize(request, programs, "nurse", "doctor"))
                .isInstanceOf(SecurityException.class);

        assertThat(ChartProgramContext.token(request)).isNull();
        assertThat(ChartProgramContext.resolve(request)).isNull();
        verify(programs, never()).getProgram("nurse");
    }

    @Test
    void shouldUseIndependentEntryFormKeys_whenTheSamePatientHasTwoProgramContexts() {
        MockHttpSession session = new MockHttpSession();
        MockHttpServletRequest first = chart(session, "101");
        MockHttpServletRequest second = chart(session, "101");
        ChartProgramContext.remember(first, "11");
        ChartProgramContext.remember(second, "22");
        String firstKey = ChartProgramContext.formKey(first, "101");
        String secondKey = ChartProgramContext.formKey(second, "101");

        assertThat(firstKey).isNotBlank().isNotEqualTo(secondKey).isNotEqualTo("caseManagementEntryForm101");
        assertThat(ChartProgramContext.formKey(reload(session, "101", ChartProgramContext.token(first)), "101"))
                .isEqualTo(firstKey);
        assertThat(ChartProgramContext.formKey(reload(session, "101", ChartProgramContext.token(second)), "101"))
                .isEqualTo(secondKey);
        assertThat(ChartProgramContext.formKey(chart(session, "101"), "101")).isEqualTo("caseManagementEntryForm101");
    }

    @Test
    void shouldRefuseEntryFormLookup_whenTheContextIsForgedOrBelongsToAnotherPatient() {
        MockHttpSession session = new MockHttpSession();
        MockHttpServletRequest initial = chart(session, "101");
        ChartProgramContext.remember(initial, "11");
        String token = ChartProgramContext.token(initial);
        MockHttpServletRequest mismatch = reload(session, "202", token);
        MockHttpServletRequest forged = reload(session, "101", "not-a-context");

        assertThatThrownBy(() -> ChartProgramContext.formKey(mismatch, "202")).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> ChartProgramContext.formKey(forged, "101")).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> ChartProgramContext.formKey(initial, "202")).isInstanceOf(SecurityException.class);
    }

    @Test
    void shouldRetainTheSelectedProgram_whenAnExistingWindowReloads() {
        MockHttpSession session = new MockHttpSession();
        MockHttpServletRequest initial = chart(session, "101");
        ChartProgramContext.remember(initial, "11");
        String token = ChartProgramContext.token(initial);
        MockHttpServletRequest reload = reload(session, "101", token);
        reload.setParameter("programId", "22");
        EctProgram programs = mock(EctProgram.class);

        ChartProgramContext.initialize(reload, programs, "999998");

        assertThat(ChartProgramContext.resolve(reload)).isEqualTo("11");
        assertThat(ChartProgramContext.token(reload)).isEqualTo(token);
        verifyNoInteractions(programs);
    }

    @ParameterizedTest
    @ValueSource(strings = {"programId", "case_program_id"})
    void shouldUseAnExplicitProgram_whenItIsAvailableToTheAuthenticatedProvider(String alias) {
        MockHttpServletRequest request = chart(new MockHttpSession(), "101");
        request.setParameter(alias, "22");
        EctProgram programs = mock(EctProgram.class);
        EctProgramManager manager = mock(EctProgramManager.class);
        when(programs.getEctProgramManager()).thenReturn(manager);
        when(manager.getProgramBeans("999998", null)).thenReturn(List.of(
                new LabelValueBean("Default", "11"), new LabelValueBean("Chosen", "22")));

        ChartProgramContext.initialize(request, programs, "999998");

        assertThat(ChartProgramContext.resolve(request)).isEqualTo("22");
        verify(manager).getProgramBeans("999998", null);
        verify(programs, never()).getProgram("999998");
    }

    @Test
    void shouldRejectAnExplicitProgram_whenItIsUnavailableToTheAuthenticatedProvider() {
        MockHttpServletRequest request = chart(new MockHttpSession(), "101");
        request.setParameter("programId", "22");
        EctProgram programs = mock(EctProgram.class);
        EctProgramManager manager = mock(EctProgramManager.class);
        when(programs.getEctProgramManager()).thenReturn(manager);
        when(manager.getProgramBeans("999998", null)).thenReturn(List.of(new LabelValueBean("Default", "11")));

        assertThatThrownBy(() -> ChartProgramContext.initialize(request, programs, "999998"))
                .isInstanceOf(SecurityException.class);

        assertThat(ChartProgramContext.token(request)).isNull();
        assertThat(ChartProgramContext.resolve(request)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"programId", "case_program_id", "chart-owner-default"})
    void shouldRefuseNoProgramEntry_whenTheAuthenticatedProviderHasConfiguredPrograms(String selection) {
        MockHttpSession session = new MockHttpSession();
        MockHttpServletRequest previous = chart(session, "101");
        ChartProgramContext.remember(previous, "11");
        String existingToken = ChartProgramContext.token(previous);
        Object unsaved = new Object();
        String draftKey = ChartProgramContext.formKey(previous, "101");
        session.setAttribute(draftKey, unsaved);
        MockHttpServletRequest request = chart(session, "101");
        EctProgram programs = mock(EctProgram.class);
        EctProgramManager manager = mock(EctProgramManager.class);
        when(programs.getEctProgramManager()).thenReturn(manager);
        when(manager.getProgramBeans("reader", null)).thenReturn(List.of(new LabelValueBean("Restricted", "11")));
        if ("chart-owner-default".equals(selection)) when(programs.getProgram("owner")).thenReturn("0");
        else request.setParameter(selection, "0");

        assertThatThrownBy(() -> ChartProgramContext.initialize(request, programs, "reader", "owner"))
                .isInstanceOf(SecurityException.class);

        assertThat(ChartProgramContext.token(request)).isNull();
        assertThat(ChartProgramContext.resolve(request)).isEqualTo("11");
        assertThat(session.getAttribute(draftKey)).isSameAs(unsaved);
        assertThat(ChartProgramContext.resolve(reload(session, "101", existingToken))).isEqualTo("11");
    }

    @ParameterizedTest
    @ValueSource(strings = {"programId", "case_program_id", "default"})
    void shouldPreserveNoProgramEntry_whenTheAuthenticatedProviderHasNoConfiguredPrograms(String selection) {
        MockHttpServletRequest request = chart(new MockHttpSession(), "101");
        EctProgram programs = mock(EctProgram.class);
        EctProgramManager manager = mock(EctProgramManager.class);
        when(programs.getEctProgramManager()).thenReturn(manager);
        when(manager.getProgramBeans("reader", null)).thenReturn(List.of());
        if ("default".equals(selection)) when(programs.getProgram("reader")).thenReturn("0");
        else request.setParameter(selection, "0");

        ChartProgramContext.initialize(request, programs, "reader");

        assertThat(ChartProgramContext.resolve(request)).isEqualTo("0");
        assertThat(ChartProgramContext.token(request)).isNotBlank();
    }

    @Test
    void shouldRestoreALegitimateNoProgramWindow_whenTheProviderStillHasNoConfiguredPrograms() {
        MockHttpSession session = new MockHttpSession();
        MockHttpServletRequest original = chart(session, "101");
        EctProgram programs = mock(EctProgram.class);
        EctProgramManager manager = mock(EctProgramManager.class);
        when(programs.getProgram("reader")).thenReturn("0");
        when(programs.getEctProgramManager()).thenReturn(manager);
        when(manager.getProgramBeans("reader", null)).thenReturn(List.of());
        ChartProgramContext.initialize(original, programs, "reader");
        String issued = ChartProgramContext.token(original);
        MockHttpServletRequest restored = reload(session, "101", issued);
        restored.setParameter("programId", "22");

        ChartProgramContext.initialize(restored, programs, "reader");

        assertThat(ChartProgramContext.resolve(restored)).isEqualTo("0");
        assertThat(ChartProgramContext.token(restored)).isEqualTo(issued);
        verify(programs).getProgram("reader");
    }

    @Test
    void shouldRejectAmbiguousProgramAliases_beforeLookingUpAvailablePrograms() {
        MockHttpServletRequest request = chart(new MockHttpSession(), "101");
        request.setParameter("programId", "11");
        request.setParameter("case_program_id", "22");
        EctProgram programs = mock(EctProgram.class);

        assertThatThrownBy(() -> ChartProgramContext.initialize(request, programs, "999998"))
                .isInstanceOf(SecurityException.class);

        verifyNoInteractions(programs);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "-1", "abc", "2147483648"})
    void shouldRejectInvalidExplicitPrograms_beforeLookingUpAvailablePrograms(String selected) {
        MockHttpServletRequest request = chart(new MockHttpSession(), "101");
        request.setParameter("programId", selected);
        EctProgram programs = mock(EctProgram.class);

        assertThatThrownBy(() -> ChartProgramContext.initialize(request, programs, "999998"))
                .isInstanceOf(SecurityException.class);

        verifyNoInteractions(programs);
    }

    private MockHttpServletRequest reload(MockHttpSession session, String patient, String token) {
        MockHttpServletRequest request = chart(session, patient);
        request.setParameter(ChartProgramContext.PARAMETER, token);
        return request;
    }

    private MockHttpServletRequest chart(MockHttpSession session, String patient) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(session);
        request.setParameter("demographicNo", patient);
        return request;
    }
}
