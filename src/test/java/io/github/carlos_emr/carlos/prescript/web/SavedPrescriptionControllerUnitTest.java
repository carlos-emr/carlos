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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.carlosrx.CarlosRxFilter;
import io.github.carlos_emr.carlos.commn.dao.PrescriptionDao;
import io.github.carlos_emr.carlos.commn.model.DigitalSignature;
import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManager;
import io.github.carlos_emr.carlos.managers.PrescriptionManager;
import io.github.carlos_emr.carlos.managers.RxSourceVersionValidator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxPreviewSnapshot;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxReprintWorkspace;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.prescript.service.PrescriptionReprintService;
import io.github.carlos_emr.carlos.prescript.service.PrintedPrescriptionLoader;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/** Printing a saved prescription again, and signing it. Its notes are tested in {@code SavedPrescriptionNotesUnitTest}. */
@Tag("unit")
@Tag("prescript")
@Tag("security")
@DisplayName("Reprinting and signing a saved prescription")
class SavedPrescriptionControllerUnitTest extends CarlosUnitTestBase {

    private static final String PROVIDER = "999998";
    /** The patient whose window sends the request. */
    private static final int PATIENT = 4242;
    /** A patient whom the user has open in another window. */
    private static final int OTHER_PATIENT = 1;
    private static final int SCRIPT = 1234;
    private static final int SIGNATURE = 5678;
    private static final List<String> REPRINT = List.of("/rx/reprintPrescription", "/carlosrx/reprintPrescription");
    private static final List<String> SIGN = List.of("/rx/saveDigitalSignature", "/carlosrx/saveDigitalSignature");
    private static final List<String> BOTH = Stream.of(REPRINT, SIGN).flatMap(List::stream).toList();

    private SecurityInfoManager rights;
    private PrintedPrescriptionLoader printed;
    private PrescriptionReprintService reprints;
    private PrescriptionManager prescriptions;
    private DigitalSignatureManager signatures;
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        rights = createAndRegisterMock(SecurityInfoManager.class);
        printed = createAndRegisterMock(PrintedPrescriptionLoader.class);
        reprints = createAndRegisterMock(PrescriptionReprintService.class);
        prescriptions = createAndRegisterMock(PrescriptionManager.class);
        signatures = createAndRegisterMock(DigitalSignatureManager.class);
        createAndRegisterMock(PrescriptionDao.class);
        createAndRegisterMock(RxSourceVersionValidator.class);
        when(rights.hasPrivilege(any(), eq("_rx"), eq("w"), isNull())).thenReturn(true);
        when(rights.hasPrivilege(any(), eq("_rx"), eq("w"), eq(PATIENT))).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), eq(PATIENT))).thenReturn(true);
        when(prescriptions.getPrescription(any(), eq(SCRIPT))).thenReturn(prescription(PATIENT, PROVIDER));
        when(prescriptions.setPrescriptionSignature(any(), anyInt(), any())).thenReturn(true);
        when(signatures.getDigitalSignatureMetadata(SIGNATURE))
                .thenReturn(signature(ModuleType.PRESCRIPTION, PATIENT, PROVIDER));
        pages = PageServletFixture.withRegisteredMocks(SavedPrescriptionController.class);
    }

    @AfterEach
    void close() {
        pages.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"rx", "carlosrx"})
    void shouldRecordTheReprint_andKeepItForTheWindow(String directory) throws Exception {
        RxPrescriptionData.Prescription first = drug(5, 3, false);
        RxPrescriptionData.Prescription second = drug(6, 3, false);
        RxPreviewSnapshot stored = store(first, second);
        MockHttpServletRequest request = reprint(directory);

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(204);
        verify(reprints).recordReprint(SCRIPT, PROVIDER);
        RxReprintWorkspace.Entry kept = RxReprintWorkspace.find(request.getSession(), PATIENT);
        assertThat(kept.bean()).isSameAs(stored.bean());
        assertThat(kept.comment()).isEqualTo("notes");
        assertThat(kept.bean().getStash()).containsExactly(first, second);
        // The footer of the page counts this print as well.
        assertThat(first.getNumPrints()).isEqualTo(4);
        assertLogged(LogConst.REPRINT);
    }

    /** CARLOS Rx shows a corrected prescription, but does not print it. */
    @ParameterizedTest
    @CsvSource({"carlosrx, true, false", "carlosrx, false, true", "rx, true, true", "rx, false, true"})
    void shouldRecordNoPrint_whenCarlosRxShowsAVoidedDrug(String directory, boolean voided, boolean recorded)
            throws Exception {
        RxPrescriptionData.Prescription first = drug(5, 3, false);
        store(first, drug(6, 3, voided));
        MockHttpServletRequest request = reprint(directory);
        if ("carlosrx".equals(directory)) {
            request.setAttribute(CarlosRxFilter.class.getName(), Boolean.TRUE);
        }

        assertThat(pages.send(request).getStatus()).isEqualTo(204);

        if (recorded) {
            verify(reprints).recordReprint(SCRIPT, PROVIDER);
        } else {
            verifyNoInteractions(reprints);
        }
        assertThat(first.getNumPrints()).isEqualTo(recorded ? 4 : 3);
        assertThat(RxReprintWorkspace.isReprinting(request.getSession(), PATIENT)).isTrue();
        assertLogged(recorded ? LogConst.REPRINT : LogConst.READ);
    }

    @ParameterizedTest
    @ValueSource(strings = {"rx", "carlosrx"})
    void shouldRefuseTheReprint_whenThePatientHasNoSuchPrescription(String directory) throws Exception {
        MockHttpServletRequest request = reprint(directory);
        RxReprintWorkspace.Entry earlier = earlierReprint(request);

        assertThat(pages.send(request).getStatus()).isEqualTo(404);

        verify(printed).load(PATIENT, SCRIPT);
        assertThat(RxReprintWorkspace.find(request.getSession(), PATIENT)).isSameAs(earlier);
        verifyNoInteractions(reprints);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldLeaveTheWindow_whenTheReprintIsNotRecorded() throws Exception {
        store(drug(5, 3, false));
        doThrow(new IllegalStateException("FAKE")).when(reprints).recordReprint(SCRIPT, PROVIDER);
        MockHttpServletRequest request = reprint("rx");
        RxReprintWorkspace.Entry earlier = earlierReprint(request);

        assertThat(pages.send(request).getStatus()).isEqualTo(500);

        assertThat(RxReprintWorkspace.find(request.getSession(), PATIENT)).isSameAs(earlier);
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "", "unreadable", "9999", "4242 and 1"})
    void shouldRefuseTheWrite_whenTheRequestNamesNoOpenPatient(String patient) throws Exception {
        for (String address : BOTH) {
            MockHttpServletRequest request = request("POST", address);
            RxReprintWorkspace.Entry earlier = earlierReprint(request);
            switch (patient) {
                case "missing" -> request.removeParameter("demographicNo");
                case "4242 and 1" -> request.setParameter("demographic_no", Integer.toString(OTHER_PATIENT));
                default -> request.setParameter("demographicNo", patient);
            }

            assertThat(pages.send(request).getStatus()).as(address).isEqualTo(409);

            assertThat(RxReprintWorkspace.find(request.getSession(), PATIENT)).isSameAs(earlier);
            assertThat(RxReprintWorkspace.isReprinting(request.getSession(), OTHER_PATIENT)).isFalse();
        }
        assertNothingDone();
    }

    @ParameterizedTest
    @ValueSource(strings = {"right", "right to the patient", "record of the patient"})
    void shouldRefuseTheWrite_withoutTheRightToWrite(String missing) throws Exception {
        when(rights.hasPrivilege(any(), eq("_rx"), eq("r"), isNull())).thenReturn(true);
        when(rights.hasPrivilege(any(), eq("_rx"), eq("w"), isNull())).thenReturn(!"right".equals(missing));
        when(rights.hasPrivilege(any(), eq("_rx"), eq("w"), eq(PATIENT))).thenReturn(!"right to the patient".equals(missing));
        when(rights.isAllowedAccessToPatientRecord(any(), eq(PATIENT))).thenReturn(!"record of the patient".equals(missing));
        for (String address : BOTH) {
            MockHttpServletRequest request = request("POST", address);
            RxReprintWorkspace.Entry earlier = earlierReprint(request);

            assertThat(pages.send(request).getStatus()).as(address).isEqualTo(403);

            assertThat(RxReprintWorkspace.find(request.getSession(), PATIENT)).isSameAs(earlier);
        }
        assertNothingDone();
    }

    /** The patient in the other window may well be one whose prescriptions the user cannot change. */
    @Test
    void shouldAskOnlyForTheNamedPatient_whenAnotherOneIsOpen() throws Exception {
        store(drug(5, 0, false));
        for (String address : BOTH) {
            assertThat(pages.send(request("POST", address)).getStatus()).as(address).isEqualTo(204);
        }
        verify(rights, never()).hasPrivilege(any(), any(), any(), eq(OTHER_PATIENT));
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT"})
    void shouldRefuseAWrite_whichIsNotAPost(String method) throws Exception {
        for (String address : BOTH) {
            MockHttpServletRequest request = request(method, address);

            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).as(address).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
            assertThat(RxReprintWorkspace.isReprinting(request.getSession(), PATIENT)).isFalse();
        }
        verifyNoInteractions(rights);
        assertNothingDone();
    }

    static Stream<Arguments> unreadableNumbers() {
        return Stream.of(null, "", "abc", "../1234", "1234;drop", "9999999999")
                .flatMap(number -> BOTH.stream().map(address -> Arguments.of(address, number)));
    }

    @ParameterizedTest
    @MethodSource("unreadableNumbers")
    void shouldRefuseTheWrite_whenItNamesNoPrescription(String address, String number) throws Exception {
        MockHttpServletRequest request = request("POST", address);
        String name = REPRINT.contains(address) ? "scriptNo" : "scriptId";
        request.removeParameter(name);
        if (number != null) {
            request.setParameter(name, number);
        }

        assertThat(pages.send(request).getStatus()).isEqualTo(400);

        assertNothingDone();
    }

    @ParameterizedTest
    @CsvSource({"/rx/saveDigitalSignature, 1234, 5678", "/carlosrx/saveDigitalSignature, 1234, 5678",
            "/rx/saveDigitalSignature, 1234567890, 2147483647"})
    void shouldSignThePrescription_withTheStoredSignature(String address, int script, int signature) throws Exception {
        when(prescriptions.getPrescription(any(), eq(script))).thenReturn(prescription(PATIENT, PROVIDER));
        when(signatures.getDigitalSignatureMetadata(signature))
                .thenReturn(signature(ModuleType.PRESCRIPTION, PATIENT, PROVIDER));
        MockHttpServletRequest request = request("POST", address);
        request.setParameter("scriptId", Integer.toString(script));
        request.setParameter("digitalSignatureId", Integer.toString(signature));

        assertWritten(pages.send(request));

        verify(prescriptions).setPrescriptionSignature(any(), eq(script), eq(signature));
        logActionMock.verify(() -> LogAction.addLog(PROVIDER, LogConst.REPRINT, LogConst.CON_PRESCRIPTION,
                Integer.toString(script), "127.0.0.1", Integer.toString(PATIENT)));
    }

    @Test
    void shouldUnsignThePrescription_whenNoSignatureIsSent() throws Exception {
        MockHttpServletRequest request = request("POST", "/rx/saveDigitalSignature");
        request.removeParameter("digitalSignatureId");

        assertWritten(pages.send(request));

        verify(prescriptions).setPrescriptionSignature(any(), eq(SCRIPT), isNull());
    }

    static Stream<Arguments> foreignSignatures() {
        return Stream.of(Arguments.of("missing", null),
                Arguments.of("of a consultation", signature(ModuleType.CONSULTATION, PATIENT, PROVIDER)),
                Arguments.of("for nothing", signature(null, PATIENT, PROVIDER)),
                Arguments.of("for another patient", signature(ModuleType.PRESCRIPTION, PATIENT + 1, PROVIDER)),
                Arguments.of("for no patient", signature(ModuleType.PRESCRIPTION, null, PROVIDER)),
                Arguments.of("by another provider", signature(ModuleType.PRESCRIPTION, PATIENT, "888888")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("foreignSignatures")
    void shouldRefuseTheSignature_whenItIsNotForThisPrescription(String scenario, DigitalSignature signature)
            throws Exception {
        when(signatures.getDigitalSignatureMetadata(SIGNATURE)).thenReturn(signature);

        assertNotSigned(request("POST", "/rx/saveDigitalSignature"), 400);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "7<script>", "2147483648"})
    void shouldRefuseTheSignature_whenItsNumberIsUnreadable(String number) throws Exception {
        MockHttpServletRequest request = request("POST", "/rx/saveDigitalSignature");
        request.setParameter("digitalSignatureId", number);

        assertNotSigned(request, 400);

        verifyNoInteractions(signatures);
    }

    @Test
    void shouldRefuseTheSignature_whenThePrescriptionIsOfAnotherPatient() throws Exception {
        when(prescriptions.getPrescription(any(), eq(SCRIPT))).thenReturn(prescription(OTHER_PATIENT, PROVIDER));

        assertNotSigned(request("POST", "/rx/saveDigitalSignature"), 409);
    }

    /** Also the prescriber's own signature can be taken off by nobody else. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRefuseTheSignature_whenTheUserIsNotThePrescriber(boolean withSignature) throws Exception {
        when(prescriptions.getPrescription(any(), eq(SCRIPT))).thenReturn(prescription(PATIENT, "111111"));
        MockHttpServletRequest request = request("POST", "/rx/saveDigitalSignature");
        if (!withSignature) {
            request.removeParameter("digitalSignatureId");
        }

        assertNotSigned(request, 403);

        verifyNoInteractions(signatures);
    }

    @Test
    void shouldRefuseTheSignature_whenThereIsNoSuchPrescription() throws Exception {
        when(prescriptions.getPrescription(any(), eq(SCRIPT))).thenReturn(null, new Prescription());

        assertNotSigned(request("POST", "/rx/saveDigitalSignature"), 404);
        assertNotSigned(request("POST", "/rx/saveDigitalSignature"), 404);
    }

    @Test
    void shouldNotReportASignature_whenThePrescriptionWentAwayMeanwhile() throws Exception {
        when(prescriptions.setPrescriptionSignature(any(), eq(SCRIPT), eq(SIGNATURE))).thenReturn(false);

        MockHttpServletResponse response = pages.send(request("POST", "/rx/saveDigitalSignature"));

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getHeader("X-Carlos-Signature-Write")).isNull();
        logActionMock.verifyNoInteractions();
    }

    /** The page enables the fax only after exactly this answer. */
    private static void assertWritten(MockHttpServletResponse response) {
        assertThat(response.getStatus()).isEqualTo(204);
        assertThat(response.getHeader("X-Carlos-Signature-Write")).isEqualTo("written");
    }

    private void assertNotSigned(MockHttpServletRequest request, int status) throws Exception {
        MockHttpServletResponse response = pages.send(request);
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getHeader("X-Carlos-Signature-Write")).isNull();
        verify(prescriptions, never()).setPrescriptionSignature(any(), anyInt(), any());
        logActionMock.verifyNoInteractions();
    }

    private void assertNothingDone() {
        verifyNoInteractions(printed, reprints, prescriptions, signatures);
        logActionMock.verifyNoInteractions();
    }

    /** The log names the drugs by number only. */
    private void assertLogged(String action) {
        logActionMock.verify(() -> LogAction.addLog(PROVIDER, action, LogConst.CON_PRESCRIPTION, Integer.toString(SCRIPT),
                "127.0.0.1", Integer.toString(PATIENT), "drugIds=5,6"));
        logActionMock.verifyNoMoreInteractions();
    }

    private RxPreviewSnapshot store(RxPrescriptionData.Prescription... drugs) {
        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(PATIENT);
        bean.getStashList().addAll(List.of(drugs));
        RxPreviewSnapshot prescription = new RxPreviewSnapshot(bean, Integer.toString(SCRIPT), "notes");
        when(printed.load(PATIENT, SCRIPT)).thenReturn(Optional.of(prescription));
        return prescription;
    }

    private static RxPrescriptionData.Prescription drug(int id, int prints, boolean voided) {
        RxPrescriptionData.Prescription drug = new RxPrescriptionData.Prescription(id, PROVIDER, PATIENT) {
            @Override
            public boolean isVoidedOrSuperseded() {
                return voided;
            }
        };
        drug.setNumPrints(prints);
        return drug;
    }

    private static Prescription prescription(int patient, String provider) {
        Prescription prescription = new Prescription();
        prescription.setDemographicId(patient);
        prescription.setProviderNo(provider);
        return prescription;
    }

    private static DigitalSignature signature(ModuleType module, Integer patient, String provider) {
        DigitalSignature signature = new DigitalSignature();
        signature.setModuleType(module);
        signature.setDemographicId(patient);
        signature.setProviderNo(provider);
        return signature;
    }

    private static RxReprintWorkspace.Entry earlierReprint(MockHttpServletRequest request) {
        RxSessionBean earlier = new RxSessionBean();
        earlier.setDemographicNo(PATIENT);
        return RxReprintWorkspace.store(request.getSession(), earlier, "earlier");
    }

    private MockHttpServletRequest reprint(String directory) {
        return request("POST", "/" + directory + "/reprintPrescription");
    }

    /** A complete request for one of the addresses, from a user with two patients open. */
    private MockHttpServletRequest request(String method, String address) {
        MockHttpServletRequest request = pages.signedIn(method, address);
        for (int patient : new int[] {PATIENT, OTHER_PATIENT}) {
            RxSessionBeanResolver.activate(request, patient, PROVIDER);
        }
        request.setParameter("demographicNo", Integer.toString(PATIENT));
        if (REPRINT.contains(address)) {
            request.setParameter("scriptNo", Integer.toString(SCRIPT));
        } else {
            request.setParameter("scriptId", Integer.toString(SCRIPT));
            request.setParameter("digitalSignatureId", Integer.toString(SIGNATURE));
        }
        return request;
    }
}
