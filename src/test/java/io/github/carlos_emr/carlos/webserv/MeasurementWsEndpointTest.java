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
 * Modifications made by CARLOS Contributors in 2026: enforce CDS maintenance and disclosure compatibility.
 */
package io.github.carlos_emr.carlos.webserv;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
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

import io.github.carlos_emr.carlos.commn.dao.CdsLegacyProjectionDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementMap;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.MeasurementManager;
import io.github.carlos_emr.carlos.managers.MeasurementManagerImpl;
import io.github.carlos_emr.carlos.test.base.CarlosSoapTestBase;
import io.github.carlos_emr.carlos.test.support.MeasurementReadHistory;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.transfer_objects.MeasurementMapTransfer;
import io.github.carlos_emr.carlos.webserv.transfer_objects.MeasurementTransfer;

/**
 * SOAP-level endpoint tests for {@link MeasurementWs} using CXF local transport.
 *
 * <p>These tests verify the full CXF JAX-WS pipeline for measurement operations:
 * SOAP envelope marshalling/unmarshalling and response serialization of
 * {@link MeasurementTransfer} and {@link MeasurementMapTransfer} arrays.</p>
 *
 * @since 2026-03-31
 * @see CarlosSoapTestBase
 */
@Tag("unit")
@Tag("endpoint")
@Tag("soap")
@DisplayName("MeasurementWs SOAP endpoint tests")
class MeasurementWsEndpointTest extends CarlosSoapTestBase {

    @Mock
    private MeasurementManager measurementManager;

    @Mock
    private CdsLegacyProjectionService projections;

    private MeasurementWs ws;

    @Override
    protected Object getServiceBean() {
        ws = new MeasurementWs();
        injectDependency(ws,"projections",projections);
        return ws;
    }

    @Test
    void shouldFaultInsteadOfReturningEmptySubset_whenStructuredSourceCannotBeProjected() {
        when(measurementManager.getMeasurementByDemographicIdAfter(any(LoggedInInfo.class),eq(123),any(java.util.Date.class))).thenReturn(java.util.List.of());
        org.mockito.Mockito.doThrow(new org.apache.cxf.binding.soap.SoapFault("Structured projection requires review",
                org.apache.cxf.binding.soap.SoapFault.FAULT_CODE_CLIENT))
                .when(projections).requireSoapSupported(123,java.util.Set.of("CareElements"));
        org.assertj.core.api.Assertions.assertThatThrownBy(()->createClient(MeasurementWs.class).getMeasurementsByDemographicIdAfter(java.util.Calendar.getInstance(),123))
                .hasMessageContaining("Structured projection requires review");
    }

    @Override
    protected Class<?> getServiceInterface() {
        return MeasurementWs.class;
    }

    @BeforeEach
    void setUpMocks() {
        registerMock(MeasurementManager.class, measurementManager);
        injectDependency(ws, "measurementManager", measurementManager);
    }

    /** Tests for the getMeasurement SOAP operation. */
    @Nested
    @DisplayName("getMeasurement operation")
    class GetMeasurement {

        @Test
        @DisplayName("should return measurement transfer when found")
        void shouldReturnMeasurementTransfer_whenFound() {
            Measurement measurement = new Measurement();
            measurement.setDemographicId(123);
            measurement.setType("BP");
            when(measurementManager.getMeasurement(any(LoggedInInfo.class), eq(25))).thenReturn(measurement);

            MeasurementWs proxy = createClient(MeasurementWs.class);
            MeasurementTransfer result = proxy.getMeasurement(25);

            assertThat(result).isNotNull();
            assertThat(result.getType()).isEqualTo("BP");
        }

        @Test
        @DisplayName("should return null when measurement not found")
        void shouldReturnNull_whenMeasurementNotFound() {
            when(measurementManager.getMeasurement(any(LoggedInInfo.class), eq(999))).thenReturn(null);

            MeasurementWs proxy = createClient(MeasurementWs.class);
            MeasurementTransfer result = proxy.getMeasurement(999);

            assertThat(result).isNull();
        }
    }

    /** Tests for the getMeasurementMaps SOAP operation. */
    @Nested
    @DisplayName("getMeasurementMaps operation")
    class GetMeasurementMaps {

        @Test
        @DisplayName("should return measurement maps via SOAP")
        void shouldReturnMeasurementMaps_viaSoap() {
            List<MeasurementMap> maps = new ArrayList<>();
            MeasurementMap map = new MeasurementMap();
            map.setId(1);
            maps.add(map);
            when(measurementManager.getMeasurementMaps()).thenReturn(maps);

            MeasurementWs proxy = createClient(MeasurementWs.class);
            MeasurementMapTransfer[] result = proxy.getMeasurementMaps();

            assertThat(result).hasSize(1);
            assertThat(result[0].getId()).isEqualTo(1);
        }

        @Test
        @DisplayName("should return null or empty array when no maps exist (JAXB empty array serialization)")
        void shouldReturnEmptyArray_whenNoMapsExist() {
            when(measurementManager.getMeasurementMaps()).thenReturn(Collections.emptyList());

            MeasurementWs proxy = createClient(MeasurementWs.class);
            MeasurementMapTransfer[] result = proxy.getMeasurementMaps();

            assertThat(result).isNullOrEmpty();
        }
    }

    /** Tests for the getMeasurementsCreatedAfterDate SOAP operation. */
    @Nested
    @DisplayName("getMeasurementsCreatedAfterDate operation")
    class GetMeasurementsCreatedAfterDate {

        @Test
        void shouldFaultBeforeSendingANativePage_whenTheFeedCannotRepresentStructuredCare() {
            var history = new MeasurementReadHistory();
            var sources = createAndRegisterMock(CdsLegacyProjectionDao.class);
            ws.setCdsLegacyProjectionService(new CdsLegacyProjectionService(sources));
            when(sources.hasAnySourceFields(java.util.Set.of("CareElements"))).thenReturn(true);
            when(measurementManager.getCreatedAfterDateForSync(eq(mockLoggedInInfo), eq(history.first.getCreateDate()),
                    eq(1), any())).thenReturn(List.of(history.historical));

            var client = createClient(MeasurementWs.class);
            assertThatThrownBy(() -> client.getMeasurementsCreatedAfterDate(history.first.getCreateDate(), 1))
                    .hasMessageContaining("cannot represent the imported structured record completely");
            verify(sources).hasAnySourceFields(java.util.Set.of("CareElements"));
        }

        @Test
        void shouldKeepTheWholeVisibleEntrySecond_whenOneRowWasRequestedAcrossAChartDenial() {
            var history = new MeasurementReadHistory();
            var policy = authorizeEndpoint("r", "_measurement");
            when(policy.hasPrivilegeReadOnlyOrThrow(mockLoggedInInfo, "_measurement", "r", "42")).thenReturn(true);
            when(policy.hasPrivilegeReadOnlyOrThrow(mockLoggedInInfo, "_measurement", "r", "43")).thenReturn(true);
            when(policy.isAllowedAccessToPatientRecord(mockLoggedInInfo, 42)).thenReturn(true);
            var dao = createAndRegisterMock(MeasurementDao.class);
            var manager = new MeasurementManagerImpl();
            injectDependency(manager, "measurementDao", dao);
            injectDependency(ws, "measurementManager", manager);
            // The raw query returns rows in (createDate, id) order. The real manager
            // applies the endpoint's chart policy and completes the last visible second.
            List<Measurement> raw = List.of(history.second, history.first, history.denied,
                    history.undated, history.historical);
            when(dao.findByCreateDateAndId(any(Date.class), anyInt(), anyInt())).thenAnswer(call -> {
                Date after = call.getArgument(0);
                int id = call.getArgument(1);
                int limit = call.getArgument(2);
                return raw.stream().filter(m -> m.getCreateDate().after(after)
                        || (m.getCreateDate().equals(after) && m.getId() > id)).limit(limit).toList();
            });

            var client = createClient(MeasurementWs.class);
            var firstPage = client.getMeasurementsCreatedAfterDate(
                    new Date(history.second.getCreateDate().getTime() - 1000), 1);
            assertThat(firstPage).extracting(MeasurementTransfer::getId).containsExactly(801);
            assertThat(firstPage[0].getDateObserved()).isEqualTo(history.second.getDateObserved());

            var tied = client.getMeasurementsCreatedAfterDate(firstPage[0].getCreateDate(), 1);
            assertThat(tied).extracting(MeasurementTransfer::getId).containsExactly(802, 804);
            assertThat(tied).extracting(MeasurementTransfer::getDemographicId).containsOnly(42);
            assertThat(tied).extracting(MeasurementTransfer::getCreateDate).containsOnly(history.first.getCreateDate());
            assertThat(tied[0].getDateObserved()).isEqualTo(history.first.getDateObserved());
            assertThat(tied[1].getDateObserved()).isNull();
            verify(policy, org.mockito.Mockito.atLeastOnce()).isAllowedAccessToPatientRecord(mockLoggedInInfo, 43);

            var lastPage = client.getMeasurementsCreatedAfterDate(tied[1].getCreateDate(), 1);
            assertThat(lastPage).extracting(MeasurementTransfer::getId).containsExactly(805);
            assertThat(lastPage[0].getDateObserved()).isEqualTo(new Date(-1000L));
            verify(projections, org.mockito.Mockito.times(3)).requireSoapFeedSupported(java.util.Set.of("CareElements"));
            logActionMock.verify(() -> LogAction.addLogSynchronous(mockLoggedInInfo,
                    "MeasurementManager.getCreatedAfterDate", "updatedAfterThisDateExclusive=" + history.second.getCreateDate()));
        }

        @Test
        @DisplayName("should return measurements created after date")
        void shouldReturnMeasurements_createdAfterDate() {
            List<Measurement> measurements = new ArrayList<>();
            Measurement m = new Measurement();
            m.setDemographicId(123);
            m.setType("BP");
            measurements.add(m);
            when(measurementManager.getCreatedAfterDateForSync(any(LoggedInInfo.class), any(Date.class), anyInt(), any()))
                .thenAnswer(call -> call.<Function<List<Measurement>, List<Measurement>>>getArgument(3).apply(measurements));

            MeasurementWs proxy = createClient(MeasurementWs.class);
            MeasurementTransfer[] result = proxy.getMeasurementsCreatedAfterDate(new Date(), 10);

            assertThat(result).hasSize(1);
            assertThat(result[0].getType()).isEqualTo("BP");
        }
    }
}
