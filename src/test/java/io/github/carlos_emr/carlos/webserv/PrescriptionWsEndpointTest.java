/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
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
package io.github.carlos_emr.carlos.webserv;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.function.Function;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;

import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.managers.PrescriptionManager;
import io.github.carlos_emr.carlos.test.base.CarlosSoapTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.transfer_objects.PrescriptionTransfer;

/**
 * SOAP-level endpoint tests for {@link PrescriptionWs} using CXF local transport.
 *
 * <p>These tests verify the full CXF JAX-WS pipeline for prescription operations:
 * SOAP envelope marshalling/unmarshalling and response serialization of
 * {@link PrescriptionTransfer} arrays.</p>
 *
 * @since 2026-03-31
 * @see CarlosSoapTestBase
 */
@Tag("unit")
@Tag("endpoint")
@Tag("soap")
@DisplayName("PrescriptionWs SOAP endpoint tests")
class PrescriptionWsEndpointTest extends CarlosSoapTestBase {

    @Mock
    private PrescriptionManager prescriptionManager;

    private PrescriptionWs ws;

    @Override
    protected Object getServiceBean() {
        ws = new PrescriptionWs();
        injectDependency(ws, "securityInfoManager", authorizeEndpoint("r", "_rx"));
        return ws;
    }

    @Override
    protected Class<?> getServiceInterface() {
        return PrescriptionWs.class;
    }

    @BeforeEach
    void setUpMocks() {
        registerMock(PrescriptionManager.class, prescriptionManager);
        injectDependency(ws, "prescriptionManager", prescriptionManager);
    }

    /** Tests for the getPrescription SOAP operation. */
    @Nested
    @DisplayName("getPrescription operation")
    class GetPrescription {

        @Test
        @DisplayName("should return prescription transfer when found")
        void shouldReturnPrescriptionTransfer_whenFound() {
            Prescription prescription = new Prescription();
            prescription.setDemographicId(123);
            prescription.setComments("Synthetic prescription");
            when(prescriptionManager.getPrescription(any(LoggedInInfo.class), eq(15))).thenReturn(prescription);
            when(prescriptionManager.getDrugsByScriptNo(any(LoggedInInfo.class), eq(15), eq(false)))
                .thenReturn(Collections.emptyList());

            PrescriptionWs proxy = createClient(PrescriptionWs.class);
            PrescriptionTransfer result = proxy.getPrescription(15);

            assertThat(result).isNotNull();
            assertThat(result.getComments()).isEqualTo("Synthetic prescription");
        }

        @Test
        @DisplayName("should return null when prescription not found")
        void shouldReturnNull_whenPrescriptionNotFound() {
            when(prescriptionManager.getPrescription(any(LoggedInInfo.class), eq(999))).thenReturn(null);

            PrescriptionWs proxy = createClient(PrescriptionWs.class);
            PrescriptionTransfer result = proxy.getPrescription(999);

            assertThat(result).isNull();
        }
    }

    /** Tests for the getPrescriptionUpdatedAfterDate SOAP operation. */
    @Nested
    @DisplayName("getPrescriptionUpdatedAfterDate operation")
    class GetPrescriptionUpdatedAfterDate {

        @Test

        @DisplayName("should return prescription array when results exist")
        void shouldReturnPrescriptionArray_whenResultsExist() {
            List<Prescription> prescriptions = new ArrayList<>();
            Prescription p = new Prescription();
            p.setDemographicId(123);
            p.setComments("Synthetic prescription");
            prescriptions.add(p);
            when(prescriptionManager.getPrescriptionUpdatedAfterDateForSync(any(LoggedInInfo.class), any(Date.class), anyInt(), any()))
                .thenAnswer(call -> call.<Function<List<Prescription>, List<Prescription>>>getArgument(3).apply(prescriptions));

            PrescriptionWs proxy = createClient(PrescriptionWs.class);
            PrescriptionTransfer[] result = proxy.getPrescriptionUpdatedAfterDate(new Date(), 10);

            assertThat(result).hasSize(1);
            assertThat(result[0].getComments()).isEqualTo("Synthetic prescription");
        }

        @Test

        @DisplayName("should contain no SOAP entries when no results")
        void shouldContainNoSoapEntries_whenNoResults() {
            when(prescriptionManager.getPrescriptionUpdatedAfterDateForSync(any(LoggedInInfo.class), any(Date.class), anyInt(), any()))
                .thenAnswer(call -> call.<Function<List<Prescription>, List<Prescription>>>getArgument(3).apply(new ArrayList<>()));

            PrescriptionWs proxy = createClient(PrescriptionWs.class);
            PrescriptionTransfer[] result = proxy.getPrescriptionUpdatedAfterDate(new Date(), 10);

            // SOAP omits an empty return array, which JAXB may deserialize as null.
            assertThat(result).isNullOrEmpty();
        }
    }

    /** Tests for the getPrescriptionsByDemographicIdAfter SOAP operation. */
    @Nested
    @DisplayName("getPrescriptionsByDemographicIdAfter operation")
    class GetPrescriptionsByDemographicIdAfter {

        @Test

        @DisplayName("should return prescriptions for demographic after date")
        void shouldReturnPrescriptions_forDemographicAfterDate() {
            List<Prescription> prescriptions = new ArrayList<>();
            Prescription p = new Prescription();
            p.setComments("Synthetic prescription");
            prescriptions.add(p);
            when(prescriptionManager.getPrescriptionByDemographicIdUpdatedAfterDate(
                any(LoggedInInfo.class), eq(300), any(Date.class)))
                .thenReturn(prescriptions);

            PrescriptionWs proxy = createClient(PrescriptionWs.class);
            Calendar cal = Calendar.getInstance();
            PrescriptionTransfer[] result = proxy.getPrescriptionsByDemographicIdAfter(cal, 300);

            assertThat(result).hasSize(1);
            assertThat(result[0].getComments()).isEqualTo("Synthetic prescription");
        }
    }
}
