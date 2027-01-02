/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.sql.Date;
import java.util.Arrays;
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
import io.github.carlos_emr.carlos.managers.PrescriptionSignatureStampService;
import io.github.carlos_emr.carlos.managers.RxSourceVersionValidator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxPreviewSnapshot;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxReprintWorkspace;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.prescript.service.PrintedPrescriptionLoader;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * Which prescription the window with the printed prescription shows and signs, while other windows of the same user
 * prescribe and reprint. How a prescription is loaded is tested in {@code PrintedPrescriptionLoaderUnitTest}.
 */
@Tag("unit")
@Tag("prescript")
@Tag("security")
@DisplayName("Window of a printed prescription")
class PrintedPrescriptionControllerUnitTest extends CarlosUnitTestBase {

    private static final String PROVIDER = "999998";
    private static final int PATIENT = 42;
    /** Every address with the method by which the pages ask for it. */
    private static final String[][] ADDRESSES = {
            {"GET", "/rx/viewScript"}, {"GET", "/carlosrx/viewScript"},
            {"POST", "/rx/viewScript"}, {"POST", "/carlosrx/viewScript"},
            {"POST", "/rx/viewScriptWithStamp"}, {"POST", "/carlosrx/viewScriptWithStamp"},
            {"GET", "/rx/ViewPreview2"}, {"GET", "/carlosrx/ViewPreview2"}};

    private SecurityInfoManager rights;
    private PrintedPrescriptionLoader prescriptions;
    private PrescriptionSignatureStampService stamps;
    private PageServletFixture pages;
    /** What the prescriber has open on the prescribing page. */
    private RxSessionBean open;

    @BeforeEach
    void setUp() {
        rights = createAndRegisterMock(SecurityInfoManager.class);
        prescriptions = createAndRegisterMock(PrintedPrescriptionLoader.class);
        stamps = createAndRegisterMock(PrescriptionSignatureStampService.class);
        RxPreviewViewModelAssembler previewAssembler = createAndRegisterMock(RxPreviewViewModelAssembler.class);
        when(previewAssembler.assemble(any(), any(), any(), any(), anyBoolean()))
                .thenReturn(new RxPreviewViewModelAssembler.AssemblyResult(mock(RxPreviewViewModel.class), null, null));
        RxViewScriptViewModelAssembler viewScriptAssembler =
                createAndRegisterMock(RxViewScriptViewModelAssembler.class);
        when(viewScriptAssembler.assemble(any(), any(), any(), any(), anyBoolean(), anyBoolean()))
                .thenReturn(mock(RxViewScriptViewModel.class));
        for (String level : new String[] {"r", "w"}) {
            when(rights.hasPrivilege(any(), eq("_rx"), eq(level), isNull())).thenReturn(true);
            when(rights.hasPrivilege(any(), eq("_rx"), eq(level), eq(PATIENT))).thenReturn(true);
        }
        when(rights.isAllowedAccessToPatientRecord(any(), eq(PATIENT))).thenReturn(true);
        open = drugsOf(PATIENT);
        pages = PageServletFixture.withRegisteredMocks(PrintedPrescriptionController.class);
    }

    @AfterEach
    void closePages() {
        pages.close();
    }

    @ParameterizedTest
    @CsvSource({"GET, rx, true", "POST, rx, true", "GET, rx, false", "GET, carlosrx, true", "POST, carlosrx, false"})
    void shouldShowTheNamedPrescription_whateverIsOpenInOtherWindows(String method, String directory,
            boolean anotherReprint) throws Exception {
        denyWriting();
        RxPreviewSnapshot saved = store(123, "first comment", saved(11, "123"), saved(12, "123"));
        RxPrescriptionData.Prescription draft = copyOf("789");
        open.getStashList().add(draft);
        MockHttpServletRequest request = request(method, "/" + directory + "/viewScript", "000123");
        RxReprintWorkspace.Entry other = anotherReprint ? reprint(request, PATIENT, saved(22, "456")) : null;

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/" + directory + "/ViewScript2.jsp");

        assertThat(shown(request)).isSameAs(saved);
        RxReprintWorkspace.Entry pinned = RxReprintWorkspace.findForRequest(request, request.getSession(), PATIENT);
        assertThat(pinned.bean()).isSameAs(saved.bean());
        assertThat(pinned.comment()).isEqualTo("first comment");
        assertThat(RxReprintWorkspace.find(request.getSession(), PATIENT)).isSameAs(other);
        assertThat(open.getStash()).containsExactly(draft);
        assertThat(draft.getDrugId()).isZero();
        verifyNoInteractions(stamps);
    }

    @Test
    void shouldRefuseThePage_whenTheNumberIsUnreadable() throws Exception {
        open.getStashList().add(saved(33, "789"));
        for (String[] address : ADDRESSES) {
            for (String number : new String[] {"abc", "1x", "null", "2147483648", "12345678901"}) {
                MockHttpServletRequest request = request(address[0], address[1], number);
                assertThat(pages.send(request).getStatus()).as("%s %s", address[1], number).isEqualTo(400);
                assertThat(shown(request)).isNull();
            }
        }
        verifyNoInteractions(prescriptions, stamps);
    }

    @Test
    void shouldRefuseThePage_whenThePatientHasNoSuchPrescription() throws Exception {
        open.getStashList().add(saved(33, "789"));
        for (String[] address : ADDRESSES) {
            for (String number : new String[] {"123", "0", "-1"}) {
                MockHttpServletRequest request = request(address[0], address[1], number);
                RxReprintWorkspace.Entry reprint = reprint(request, PATIENT, saved(22, "456"));

                MockHttpServletResponse response = pages.send(request);

                assertThat(response.getStatus()).as("%s %s", address[1], number).isEqualTo(404);
                assertThat(response.getForwardedUrl()).isNull();
                assertThat(shown(request)).isNull();
                assertThat(RxReprintWorkspace.find(request.getSession(), PATIENT)).isSameAs(reprint);
            }
        }
        verifyNoInteractions(stamps);
    }

    @ParameterizedTest
    @ValueSource(strings = {"rx", "carlosrx"})
    void shouldStampThePrescriptionJustSaved_beforeTheWindowOpens(String directory) throws Exception {
        RxPrescriptionData.Prescription drug = saved(11, "123");
        RxPreviewSnapshot saved = store(123, "", drug);
        open.getStashList().add(saved(33, "789"));
        when(stamps.applyStampToScript(any(), any(), eq("123"))).thenAnswer(call -> {
            drug.setDigitalSignatureId(99);
            return 99;
        });
        MockHttpServletRequest request = request("POST", "/" + directory + "/viewScriptWithStamp", "123");
        RxReprintWorkspace.Entry other = reprint(request, PATIENT, saved(22, "456"));

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/" + directory + "/ViewScript2.jsp");

        verify(stamps).applyStampToScript(any(), eq(saved.bean()), eq("123"));
        assertThat(shown(request).bean().getStashItem(0).getDigitalSignatureId()).isEqualTo(99);
        assertThat(request.getAttribute(PrescriptionSignatureStampService.RX_STAMP_SIGNATURE_APPLIED)).isEqualTo(true);
        // This window signs a new prescription, so it is not a reprint, whatever another window has loaded.
        assertThat(RxReprintWorkspace.findForRequest(request, request.getSession(), PATIENT)).isNull();
        assertThat(RxReprintWorkspace.find(request.getSession(), PATIENT)).isSameAs(other);
        assertThat(open.getStashItem(0).getScript_no()).isEqualTo("789");
    }

    @Test
    void shouldOpenTheWindow_whenThePrescriberHasNoStamp() throws Exception {
        RxPreviewSnapshot saved = store(123, "", saved(11, "123"));
        when(stamps.applyStampToScript(any(), any(), any())).thenReturn(null);     // a mock answers 0 otherwise
        MockHttpServletRequest request = request("POST", "/rx/viewScriptWithStamp", "123");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/rx/ViewScript2.jsp");

        assertThat(shown(request)).isSameAs(saved);
        assertThat(request.getAttribute(PrescriptionSignatureStampService.RX_STAMP_SIGNATURE_APPLIED)).isNull();
    }

    @Test
    void shouldStampNothing_whenNoPrescriptionIsNamed() throws Exception {
        open.getStashList().add(saved(33, "789"));
        for (String directory : new String[] {"rx", "carlosrx"}) {
            for (String number : new String[] {null, ""}) {
                MockHttpServletRequest request = request("POST", "/" + directory + "/viewScriptWithStamp", number);
                assertThat(pages.send(request).getStatus()).isEqualTo(400);
            }
        }
        verifyNoInteractions(prescriptions, stamps);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT"})
    void shouldStampNothing_whenTheRequestIsNoPost(String method) throws Exception {
        for (String directory : new String[] {"rx", "carlosrx"}) {
            MockHttpServletResponse response = pages.send(request(method, "/" + directory + "/viewScriptWithStamp", "123"));
            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
        }
        verifyNoInteractions(prescriptions, stamps);
    }

    /** What a prescribing page sends that was open during the update. */
    @ParameterizedTest
    @CsvSource({"GET, rx", "POST, rx", "GET, carlosrx", "POST, carlosrx"})
    void shouldRefuseTheWindow_whenItIsAskedToSign(String method, String directory) throws Exception {
        MockHttpServletRequest request = request(method, "/" + directory + "/viewScript", "123");
        request.setParameter("saveAndPrint", "true");

        assertThat(pages.send(request).getStatus()).isEqualTo(400);

        verifyNoInteractions(prescriptions, stamps);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldStampNothing_withoutTheRightToWrite(boolean onlyForThisPatient) throws Exception {
        if (onlyForThisPatient) {
            when(rights.hasPrivilege(any(), eq("_rx"), eq("w"), eq(PATIENT))).thenReturn(false);
        } else {
            when(rights.hasPrivilege(any(), eq("_rx"), eq("w"), isNull())).thenReturn(false);
        }
        for (String directory : new String[] {"rx", "carlosrx"}) {
            assertThat(pages.send(request("POST", "/" + directory + "/viewScriptWithStamp", "123")).getStatus()).isEqualTo(403);
        }
        verifyNoInteractions(prescriptions, stamps);
    }

    @ParameterizedTest
    @ValueSource(strings = {"right", "right to the patient", "record of the patient"})
    void shouldRefuseThePage_withoutTheRightToRead(String missing) throws Exception {
        when(rights.hasPrivilege(any(), eq("_rx"), eq("r"), isNull())).thenReturn(!"right".equals(missing));
        when(rights.hasPrivilege(any(), eq("_rx"), eq("r"), eq(PATIENT))).thenReturn(!"right to the patient".equals(missing));
        when(rights.isAllowedAccessToPatientRecord(any(), eq(PATIENT))).thenReturn(!"record of the patient".equals(missing));
        open.getStashList().add(saved(5, "789"));
        for (String[] address : ADDRESSES) {
            if (address[1].endsWith("viewScriptWithStamp")) {
                continue;
            }
            for (String number : new String[] {null, "123"}) {
                MockHttpServletRequest request = request(address[0], address[1], number);
                MockHttpServletResponse response = pages.send(request);
                assertThat(response.getStatus()).as(address[1]).isEqualTo(403);
                assertThat(response.getForwardedUrl()).as(address[1]).isEqualTo("/WEB-INF/jsp/error/securityError.jsp");
            }
        }
        verifyNoInteractions(prescriptions, stamps);
    }

    /** The patient of another window must never stand in for the one that is missing. */
    @Test
    void shouldRefuseTheWindow_whenTheRequestNamesNoPatient() throws Exception {
        open.getStashList().add(saved(5, "789"));
        for (String[] address : ADDRESSES) {
            MockHttpServletRequest request = request(address[0], address[1], "123");
            request.removeParameter("demographicNo");
            assertThat(pages.send(request).getStatus()).as(address[1])
                    .isEqualTo(address[1].endsWith("ViewPreview2") ? 403 : 409);
        }
        verifyNoInteractions(prescriptions, stamps);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldSaySo_whenThePrescriptionsOfThePatientAreNotOpen(boolean anotherPatientIsOpen) throws Exception {
        when(rights.hasPrivilege(any(), eq("_rx"), eq("r"), eq(43))).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), eq(43))).thenReturn(true);
        open.getStashList().add(saved(5, "789"));
        for (String[] address : ADDRESSES) {
            MockHttpServletRequest request = request(address[0], address[1], "123");
            request.setParameter("demographicNo", "43");
            if (!anotherPatientIsOpen) {
                request.getSession().removeAttribute(RxSessionBeanResolver.BEANS_ATTRIBUTE);
            }

            MockHttpServletResponse response = pages.send(request);

            if (address[1].endsWith("ViewPreview2")) {
                assertThat(response.getStatus()).isEqualTo(404);
            } else {
                String directory = address[1].substring(0, address[1].lastIndexOf('/'));
                assertThat(response.getRedirectedUrl()).isEqualTo("/carlos" + directory + "/error.html");
            }
        }
        verifyNoInteractions(prescriptions, stamps);
    }

    @Test
    void shouldShowAnEmptyWindow_whenNoCardIsOpen() throws Exception {
        denyWriting();
        MockHttpServletRequest request = request("GET", "/rx/viewScript", null);

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/rx/ViewScript2.jsp");

        assertThat(shown(request)).isNull();
        verifyNoInteractions(prescriptions, stamps);
    }

    @ParameterizedTest
    @CsvSource({"GET, rx", "HEAD, rx", "POST, rx", "GET, carlosrx", "POST, carlosrx"})
    void shouldShowTheSavedCards_whenNoNumberIsSent(String method, String directory) throws Exception {
        denyWriting();
        RxPreviewSnapshot saved = store(2_000_000_000, "", saved(5, "2000000000"));
        open.getStashList().addAll(List.of(saved(5, "2000000000"), saved(6, "2000000000")));
        MockHttpServletRequest request = request(method, "/" + directory + "/viewScript", null);

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/" + directory + "/ViewScript2.jsp");

        assertThat(shown(request)).isSameAs(saved);
        verifyNoInteractions(stamps);
    }

    static Stream<Arguments> unsavedCards() {
        return Stream.of(
                // Prescribed again: the cards carry the number of the old prescription, but no row of their own.
                Arguments.of("copies of a prescription", List.of(copyOf("123"), copyOf("123"))),
                Arguments.of("one card not saved", List.of(saved(5, "789"), copyOf("789"))),
                Arguments.of("two prescriptions", List.of(saved(5, "789"), saved(6, "790"))),
                Arguments.of("no number", List.of(saved(5, null))),
                Arguments.of("no number in the second card", List.of(saved(5, "789"), saved(6, null))),
                Arguments.of("empty number", List.of(saved(5, ""))),
                Arguments.of("zero", List.of(saved(5, "0"))),
                Arguments.of("negative number", List.of(saved(5, "-1"))),
                Arguments.of("no digits", List.of(saved(5, "abc"))),
                Arguments.of("too large", List.of(saved(5, "4294967296"))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unsavedCards")
    void shouldRefuseTheWindow_whileACardIsNotSaved(String scenario, List<RxPrescriptionData.Prescription> cards)
            throws Exception {
        for (String method : new String[] {"GET", "POST"}) {
            for (String directory : new String[] {"rx", "carlosrx"}) {
                open.getStashList().clear();
                open.getStashList().addAll(cards);
                MockHttpServletRequest request = request(method, "/" + directory + "/viewScript", null);

                assertThat(pages.send(request).getStatus()).as(scenario).isEqualTo(409);

                assertThat(shown(request)).isNull();
                assertThat(open.getStash()).containsExactlyElementsOf(cards);
            }
        }
        verifyNoInteractions(prescriptions, stamps);
    }

    @Test
    void shouldShowTheReprint_andLeaveTheOpenCards() throws Exception {
        RxPreviewSnapshot saved = store(456, "", saved(9, "456"));
        RxPrescriptionData.Prescription draft = copyOf("123");
        open.getStashList().add(draft);
        MockHttpServletRequest request = request("GET", "/rx/viewScript", null);
        RxReprintWorkspace.Entry reprint = reprint(request, PATIENT, saved(9, "456"));

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/rx/ViewScript2.jsp");

        assertThat(shown(request)).isSameAs(saved);
        assertThat(RxReprintWorkspace.findForRequest(request, request.getSession(), PATIENT)).isSameAs(reprint);
        assertThat(open.getStash()).containsExactly(draft);
        assertThat(draft.getDrugId()).isZero();
        verifyNoInteractions(stamps);
    }

    @Test
    void shouldShowTheCardsOfThePatient_whileAnotherPatientIsReprinted() throws Exception {
        RxPreviewSnapshot saved = store(789, "", saved(5, "789"));
        open.getStashList().add(saved(5, "789"));
        MockHttpServletRequest request = request("POST", "/rx/viewScript", null);
        RxSessionBeanResolver.register(request.getSession(), drugsOf(43));
        RxReprintWorkspace.Entry other = reprint(request, 43, saved(9, "456"));

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/rx/ViewScript2.jsp");

        assertThat(shown(request)).isSameAs(saved);
        assertThat(RxReprintWorkspace.findForRequest(request, request.getSession(), PATIENT)).isNull();
        assertThat(RxReprintWorkspace.find(request.getSession(), 43)).isSameAs(other);
    }

    /** The cards are looked at once: what another window closes meanwhile stays part of this answer. */
    @Test
    void shouldShowTheSavedCards_whenAnotherWindowClosesTheLastOne() throws Exception {
        RxPreviewSnapshot saved = store(77, "", saved(11, "77"));
        open = new RxSessionBean() {
            @Override
            public synchronized RxPrescriptionData.Prescription[] getStash() {
                RxPrescriptionData.Prescription[] cards = super.getStash();
                getStashList().clear();
                return cards;
            }
        };
        open.setDemographicNo(PATIENT);
        open.setProviderNo(PROVIDER);
        open.getStashList().add(saved(11, "77"));
        MockHttpServletRequest request = request("GET", "/rx/viewScript", null);

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/rx/ViewScript2.jsp");

        assertThat(shown(request)).isSameAs(saved);
        assertThat(open.getStashSize()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"rx", "carlosrx"})
    void shouldShowTheNamedPrescription_inTheFrame(String directory) throws Exception {
        denyWriting();
        RxPreviewSnapshot saved = store(7, "notes", saved(4, "7"));
        open.getStashList().add(copyOf("789"));
        MockHttpServletRequest request = request("GET", "/" + directory + "/ViewPreview2", "7");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/" + directory + "/Preview2.jsp");

        assertThat(shown(request)).isSameAs(saved);
    }

    @ParameterizedTest
    @ValueSource(strings = {"rx", "carlosrx"})
    void shouldLeaveTheChoiceToTheFrame_whenNoNumberIsSent(String directory) throws Exception {
        MockHttpServletRequest request = request("GET", "/" + directory + "/ViewPreview2", null);

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/" + directory + "/Preview2.jsp");

        assertThat(shown(request)).isNull();
        verifyNoInteractions(prescriptions);
    }

    @Test
    void shouldRefuseTheFrame_whenItsNumberIsEmpty() throws Exception {
        open.getStashList().add(saved(5, "789"));

        assertThat(pages.send(request("GET", "/rx/ViewPreview2", "")).getStatus()).isEqualTo(400);
        assertThat(pages.send(request("GET", "/carlosrx/ViewPreview2", " ")).getStatus()).isEqualTo(400);

        verifyNoInteractions(prescriptions);
    }

    @ParameterizedTest
    @CsvSource({"unchanged, 204", "unsigned, 204", "voided, 409", "row updated, 409", "signature changed, 409",
            "notes changed, 409", "line removed, 409", "no lines, 409", "reprinted, 409", "original date changed, 409"})
    void shouldLetTheBrowserPrint_onlyWhatIsStoredNow(String scenario, int status) throws Exception {
        RxPrescriptionData.Prescription first = new RxPrescriptionData.Prescription(4, PROVIDER, PATIENT);
        first.setSourceRowVersion(2L);
        if (!"unsigned".equals(scenario)) {
            first.setDigitalSignatureId(8);
        }
        RxPrescriptionData.Prescription second = mock(RxPrescriptionData.Prescription.class);
        when(second.getDrugId()).thenReturn(9);
        RxSessionBean printed = drugsOf(PATIENT, first, second);
        printed.setProviderNo(PROVIDER);
        MockHttpServletRequest request = request("GET", "/rx/ViewPreview2", "7");
        request.addHeader("X-Carlos-Rx-Print-Review", new RxPreviewSnapshot(printed, "7", "notes").printReview());
        request.addHeader("X-Carlos-Rx-Signature", "unsigned".equals(scenario) ? "unsigned" : "8");
        request.addHeader("X-Carlos-Rx-Comment-Hash", RxSourceVersionValidator.commentDigest("notes"));
        switch (scenario) {
            case "voided" -> when(second.isVoidedOrSuperseded()).thenReturn(true);
            case "row updated" -> first.setSourceRowVersion(3L);
            case "reprinted" -> first.setNumPrints(first.getNumPrints() + 1);
            case "original date changed" -> first.setPrintDate(Date.valueOf("2026-02-14"));
            case "signature changed" -> first.setDigitalSignatureId(11);
            case "line removed" -> printed.getStashList().remove(second);
            case "no lines" -> printed.getStashList().clear();
            default -> { /* the prescription stays, or only its notes change */ }
        }
        when(prescriptions.load(PATIENT, 7)).thenReturn(Optional.of(
                new RxPreviewSnapshot(printed, "7", "notes changed".equals(scenario) ? "edited" : "notes")));

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(response.getForwardedUrl()).isNull();
    }

    private void denyWriting() {
        when(rights.hasPrivilege(any(), eq("_rx"), eq("w"), isNull())).thenReturn(false);
        when(rights.hasPrivilege(any(), eq("_rx"), eq("w"), anyInt())).thenReturn(false);
    }

    /** Lets the database hold this prescription of the patient. */
    private RxPreviewSnapshot store(int number, String comment, RxPrescriptionData.Prescription... drugs) {
        RxPreviewSnapshot prescription = new RxPreviewSnapshot(drugsOf(PATIENT, drugs), Integer.toString(number), comment);
        when(prescriptions.load(PATIENT, number)).thenReturn(Optional.of(prescription));
        return prescription;
    }

    private static RxReprintWorkspace.Entry reprint(MockHttpServletRequest request, int patient,
            RxPrescriptionData.Prescription drug) {
        return RxReprintWorkspace.store(request.getSession(), drugsOf(patient, drug), "other comment");
    }

    private static RxPreviewSnapshot shown(MockHttpServletRequest request) {
        return (RxPreviewSnapshot) request.getAttribute(RxPreviewSnapshot.REQUEST_ATTRIBUTE);
    }

    private static RxSessionBean drugsOf(int patient, RxPrescriptionData.Prescription... drugs) {
        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(patient);
        bean.setProviderNo(PROVIDER);
        bean.getStashList().addAll(Arrays.asList(drugs));
        return bean;
    }

    /** A card after it was saved: it has a row of its own and the number of its prescription. */
    private static RxPrescriptionData.Prescription saved(int drugId, String number) {
        RxPrescriptionData.Prescription drug = new RxPrescriptionData.Prescription(drugId, PROVIDER, PATIENT);
        drug.setScript_no(number);
        return drug;
    }

    /** A card that is prescribed again: no row of its own yet, but the number of the old prescription. */
    private static RxPrescriptionData.Prescription copyOf(String number) {
        return saved(0, number);
    }

    /** A request of a prescriber who has the prescriptions of the patient open. */
    private MockHttpServletRequest request(String method, String address, String scriptId) {
        MockHttpServletRequest request = pages.signedIn(method, address);
        RxSessionBeanResolver.register(request.getSession(), open);
        request.setParameter("demographicNo", Integer.toString(PATIENT));
        if (scriptId != null) {
            request.setParameter("scriptId", scriptId);
        }
        return request;
    }
}
