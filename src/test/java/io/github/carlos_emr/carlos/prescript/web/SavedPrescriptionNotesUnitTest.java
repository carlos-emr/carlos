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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.PrescriptionDao;
import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManager;
import io.github.carlos_emr.carlos.managers.PrescriptionManager;
import io.github.carlos_emr.carlos.managers.RxSourceVersionValidator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.service.PrescriptionReprintService;
import io.github.carlos_emr.carlos.prescript.service.PrintedPrescriptionLoader;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/** The notes for the pharmacy on a saved prescription. */
@Tag("unit")
@Tag("prescript")
@Tag("security")
@DisplayName("Notes on a saved prescription")
class SavedPrescriptionNotesUnitTest extends CarlosUnitTestBase {

    private static final int SCRIPT = 123;
    private static final int PATIENT = 42;
    private static final String PROVIDER = "999998";
    private static final String DIGEST = RxSourceVersionValidator.commentDigest("FAKE notes before");
    private static final List<String> ADDRESSES = List.of("/rx/ViewAddRxComment", "/carlosrx/ViewAddRxComment");

    private SecurityInfoManager rights;
    private PrescriptionDao prescriptions;
    private RxSourceVersionValidator versions;
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        rights = createAndRegisterMock(SecurityInfoManager.class);
        prescriptions = createAndRegisterMock(PrescriptionDao.class);
        versions = createAndRegisterMock(RxSourceVersionValidator.class);
        for (Class<?> other : new Class<?>[] {PrintedPrescriptionLoader.class, PrescriptionReprintService.class,
                PrescriptionManager.class, DigitalSignatureManager.class}) {
            createAndRegisterMock(other);
        }
        when(rights.hasPrivilege(any(), eq("_rx"), eq("w"), isNull())).thenReturn(true);
        when(rights.hasPrivilege(any(), eq("_rx"), eq("w"), eq(String.valueOf(PATIENT)))).thenReturn(true);
        when(prescriptions.find(SCRIPT)).thenReturn(prescriptionBy(PROVIDER));
        pages = PageServletFixture.withRegisteredMocks(SavedPrescriptionController.class);
    }

    @AfterEach
    void closePages() {
        pages.close();
    }

    /** A note may consist of anything, and an empty one removes what was there. */
    @ParameterizedTest
    @ValueSource(strings = {"Take with food", "null", "NULL", "", "  "})
    void shouldStoreTheNotes_asTheyAreSent(String notes) throws Exception {
        for (String address : ADDRESSES) {
            MockHttpServletRequest request = request("POST", address);
            request.setParameter("comment", notes);

            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(204);
            assertThat(response.getHeader("X-Carlos-Rx-Comment")).isEqualTo("written");
            assertThat(response.getHeader("X-Carlos-Rx-Comment-Hash")).isEqualTo(RxSourceVersionValidator.commentDigest(notes));
        }
        verify(versions, times(ADDRESSES.size())).updateComment(PROVIDER, PATIENT, SCRIPT, DIGEST, notes);
    }

    @Test
    void shouldRefuseTheNotes_whenOthersWereStoredMeanwhile() throws Exception {
        when(versions.updateComment(PROVIDER, PATIENT, SCRIPT, DIGEST, "Take with food"))
                .thenThrow(new RxSourceVersionValidator.Conflict());

        assertNotWritten(pages.send(request("POST", "/rx/ViewAddRxComment")), 409);
    }

    @Test
    void shouldRefuseTheNotes_whenTheDigestIsNone() throws Exception {
        when(versions.updateComment(PROVIDER, PATIENT, SCRIPT, "FAKE", "Take with food"))
                .thenThrow(new IllegalArgumentException());
        MockHttpServletRequest request = request("POST", "/rx/ViewAddRxComment");
        request.setParameter("originalCommentHash", "FAKE");

        assertNotWritten(pages.send(request), 400);
    }

    @ParameterizedTest
    @ValueSource(strings = {"scriptNo", "comment", "originalCommentHash"})
    void shouldRefuseTheNotes_whenAFieldIsMissing(String field) throws Exception {
        for (String address : ADDRESSES) {
            MockHttpServletRequest request = request("POST", address);
            request.removeParameter(field);
            assertNotWritten(pages.send(request), 400);
        }
        verifyNoInteractions(prescriptions, versions);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "not-an-id", "99999999999"})
    void shouldRefuseTheNotes_whenTheNumberIsUnreadable(String number) throws Exception {
        MockHttpServletRequest request = request("POST", "/rx/ViewAddRxComment");
        request.setParameter("scriptNo", number);

        assertNotWritten(pages.send(request), 400);

        verify(rights).hasPrivilege(any(), eq("_rx"), eq("w"), isNull());
        verifyNoInteractions(prescriptions, versions);
    }

    @Test
    void shouldRefuseTheNotes_whenThereIsNoSuchPrescription() throws Exception {
        when(prescriptions.find(SCRIPT)).thenReturn(null, new Prescription());

        assertNotWritten(pages.send(request("POST", "/rx/ViewAddRxComment")), 404);
        assertNotWritten(pages.send(request("POST", "/rx/ViewAddRxComment")), 404);

        verifyNoInteractions(versions);
    }

    /** The notes stand above the signature of the prescriber. */
    @Test
    void shouldRefuseTheNotes_whenTheUserIsNotThePrescriber() throws Exception {
        when(prescriptions.find(SCRIPT)).thenReturn(prescriptionBy("999998-other"));

        assertNotWritten(pages.send(request("POST", "/rx/ViewAddRxComment")), 403);

        verifyNoInteractions(versions);
    }

    @Test
    void shouldRefuseTheNotes_withoutTheRightToThePatient() throws Exception {
        when(rights.hasPrivilege(any(), eq("_rx"), eq("w"), eq(String.valueOf(PATIENT)))).thenReturn(false);

        assertNotWritten(pages.send(request("POST", "/rx/ViewAddRxComment")), 403);

        verifyNoInteractions(versions);
    }

    /** Somebody without the right learns nothing about what the address expects. */
    @ParameterizedTest
    @ValueSource(strings = {"123", "not-an-id"})
    void shouldRefuseTheNotes_withoutTheRightToWrite(String number) throws Exception {
        when(rights.hasPrivilege(any(), eq("_rx"), eq("w"), isNull())).thenReturn(false);
        for (String address : ADDRESSES) {
            MockHttpServletRequest request = request("POST", address);
            request.setParameter("scriptNo", number);
            assertNotWritten(pages.send(request), 403);
        }
        verifyNoInteractions(prescriptions, versions);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT", "PATCH", "DELETE"})
    void shouldRefuseTheNotes_whenTheRequestIsNoPost(String method) throws Exception {
        for (String address : ADDRESSES) {
            MockHttpServletResponse response = pages.send(request(method, address));
            assertNotWritten(response, 405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
        }
        verifyNoInteractions(prescriptions, versions);
    }

    private static void assertNotWritten(MockHttpServletResponse response, int status) {
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getHeader("X-Carlos-Rx-Comment")).isNull();
        assertThat(response.getHeader("X-Carlos-Rx-Comment-Hash")).isNull();
    }

    private static Prescription prescriptionBy(String provider) {
        Prescription prescription = new Prescription();
        prescription.setProviderNo(provider);
        prescription.setDemographicId(PATIENT);
        return prescription;
    }

    private MockHttpServletRequest request(String method, String address) {
        MockHttpServletRequest request = pages.signedIn(method, address);
        request.setParameter("scriptNo", Integer.toString(SCRIPT));
        request.setParameter("comment", "Take with food");
        request.setParameter("originalCommentHash", DIGEST);
        return request;
    }
}
