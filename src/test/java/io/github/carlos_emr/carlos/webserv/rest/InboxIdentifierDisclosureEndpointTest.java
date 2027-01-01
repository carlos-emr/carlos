/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv.rest;

import io.github.carlos_emr.carlos.inbox.InboxManagerQuery;
import io.github.carlos_emr.carlos.inbox.InboxManagerResponse;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.InboxManager;
import io.github.carlos_emr.carlos.test.base.CarlosRestTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.test.base.RestTestResponse;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Tag("integration")
@Tag("rest")
@Tag("security")
class InboxIdentifierDisclosureEndpointTest extends CarlosRestTestBase {
    @Mock private InboxManager inbox;
    @Mock private io.github.carlos_emr.carlos.lab.service.InboxReportAccessService access;

    @Override protected Object getServiceBean() {
        return new InboxService(inbox, access, mock(io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao.class)) {
            @Override public int getMyUnacknowlegedReportsCount() { return 7; }
        };
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldReturnTheHealthCardNumber_withInboxSelectionMetadata(boolean document) {
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("41");
        var item = mock(LabResultData.class);
        when(item.getSegmentID()).thenReturn("17");
        when(item.getLabPatientId()).thenReturn("42");
        when(item.getPatientName()).thenReturn("Synthetic Patient");
        when(item.isDocument()).thenReturn(document);
        if (!document) when(item.getLabType()).thenReturn("HL7");
        if (document) {
            when(access.readableDisplayedDocuments(mockLoggedInInfo, java.util.Map.of(17, 42))).thenReturn(java.util.Set.of(17));
        } else {
            when(access.canRead(mockLoggedInInfo, 17, "HL7", 42)).thenReturn(true);
        }
        if (document) when(item.getDiscipline()).thenReturn("Synthetic document type");
        else when(item.getDisciplineDisplayString()).thenReturn("Synthetic laboratory type");
        when(item.getPriority()).thenReturn("U");
        when(item.isFinal()).thenReturn(true);
        when(item.getDateTime()).thenReturn("2026-08-01 12:00:00");
        when(item.getHealthNumber()).thenReturn("FAKE-HIN");
        var page = new InboxManagerResponse(); page.setLabdocs(List.of(item));
        var requested = new java.util.ArrayList<Integer>();
        when(inbox.getInboxResults(eq(mockLoggedInInfo), any(InboxManagerQuery.class))).thenAnswer(call -> {
            var query = call.<InboxManagerQuery>getArgument(1);
            assertThat(query.getProviderNo()).isEqualTo("41");
            assertThat(query.getSearchProviderNo()).isEqualTo("41");
            assertThat(query.getPageSize()).isEqualTo(20);
            requested.add(query.getPage());
            return page;
        });
        try (RestTestResponse response = request().path("/inbox/mine").query("limit", 5).get()) {
            assertThat(response.getStatus()).isEqualTo(200);
            var payload = responseJson(response);
            assertThat(payload.path("total").asInt()).isEqualTo(7);
            assertThat(payload.path("limit").asInt()).isEqualTo(5);
            assertThat(payload.path("offset").asInt()).isZero();
            assertThat(payload.path("inbox")).as("Inbox wire payload: %s", payload).hasSize(1);
            var record = payload.path("inbox").get(0);
            assertThat(record.path("id").asInt()).isEqualTo(17);
            assertThat(record.path("demographicNo").asInt()).isEqualTo(42);
            assertThat(record.path("demographicName").asText()).isEqualTo("Synthetic Patient");
            assertThat(record.path("status").asText()).isEqualTo("Final");
            assertThat(record.path("priority").asText()).isEqualTo("U");
            assertThat(record.path("discipline").asText()).isEqualTo(document ? "Synthetic document type" : "Synthetic laboratory type");
            // Inbox clients match a result to its patient by health card number; the published item carries it.
            assertThat(record.path("hin").asText()).isEqualTo("FAKE-HIN");
        }
        assertThat(requested).containsExactly(0, 2);
    }

    @ParameterizedTest
    @ValueSource(ints = {19, 20})
    void shouldFillOnlyTheRequestedLimit_whenTheFirstPageIsRestrictedOrCollapsed(int size) {
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("41");
        var rows = new java.util.ArrayList<LabResultData>();
        for (int i = 1; i <= 22; i++) {
            var item = mock(LabResultData.class);
            when(item.getSegmentID()).thenReturn(String.valueOf(i));
            when(item.getLabType()).thenReturn("HL7");
            when(item.getLabPatientId()).thenReturn("42");
            rows.add(item);
        }
        when(access.canRead(mockLoggedInInfo, 21, "HL7", 42)).thenReturn(true);
        when(inbox.getInboxResults(eq(mockLoggedInInfo), any(InboxManagerQuery.class))).thenAnswer(call -> {
            int pageNumber = call.<InboxManagerQuery>getArgument(1).getPage();
            assertThat(pageNumber).isIn(0, 2);
            var page = new InboxManagerResponse();
            page.setLabdocs(pageNumber == 0 ? rows.subList(0, size) : rows.subList(20, 22));
            return page;
        });
        try (RestTestResponse response = request().path("/inbox/mine").query("limit", 1).get()) {
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(responseJson(response).path("inbox")).hasSize(1);
        }
        verify(access).requireInbox(mockLoggedInInfo);
        org.mockito.Mockito.verify(access, org.mockito.Mockito.never()).canRead(mockLoggedInInfo, 22, "HL7", 42);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void shouldReturnTheNewestReadableRows_whenLabsAndDocumentsAdvanceIndependently(int limit) {
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("41");
        var first = new java.util.ArrayList<LabResultData>();
        for (int id = 1; id <= 20; id++) first.add(report(id, "HL7", 5));
        first.add(report(23, "DOC", 1));
        var next = report(21, "HL7", 4);
        when(access.readableDisplayedDocuments(mockLoggedInInfo, java.util.Map.of(23, 42))).thenReturn(java.util.Set.of(23));
        when(access.canRead(mockLoggedInInfo, 21, "HL7", 42)).thenReturn(true);
        when(inbox.getInboxResults(eq(mockLoggedInInfo), any(InboxManagerQuery.class))).thenAnswer(call -> {
            var page = new InboxManagerResponse();
            int number = call.<InboxManagerQuery>getArgument(1).getPage();
            page.setLabdocs(switch (number) {
                case 0 -> first;
                case 2 -> List.of(next);
                case 3 -> List.of();
                default -> throw new AssertionError("Unexpected inbox page " + number);
            });
            return page;
        });
        try (RestTestResponse response = request().path("/inbox/mine").query("limit", limit).get()) {
            assertThat(response.getStatus()).isEqualTo(200);
            var items = responseJson(response).path("inbox");
            assertThat(items).hasSize(limit);
            assertThat(items.get(0).path("id").asInt()).isEqualTo(21);
            if (limit == 2) assertThat(items.get(1).path("id").asInt()).isEqualTo(23);
        }
    }

    @org.junit.jupiter.api.Test
    void shouldPreserveCancellationAndDefaultLimit_whenTheClientDoesNotSupplyAPageSize() {
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("41");
        var cancelled = report(17, "DOC", 5);
        when(cancelled.isReportCancelled()).thenReturn(true);
        var page = new InboxManagerResponse();
        page.setLabdocs(List.of(cancelled));
        when(inbox.getInboxResults(eq(mockLoggedInInfo), any(InboxManagerQuery.class))).thenReturn(page);
        when(access.readableDisplayedDocuments(mockLoggedInInfo, java.util.Map.of(17, 42)))
                .thenReturn(java.util.Set.of(17));
        try (RestTestResponse response = request().path("/inbox/mine").get()) {
            assertThat(response.getStatus()).isEqualTo(200);
            var payload = responseJson(response);
            assertThat(payload.path("limit").asInt()).isEqualTo(20);
            assertThat(payload.path("inbox").get(0).path("status").asText()).isEqualTo("Cancelled");
        }
    }

    @org.junit.jupiter.api.Test
    void shouldPagePastUnreadableRepeatedAndInvalidDocuments() {
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("41");
        var hidden = report(11, "DOC", 4);
        var invalid = report(12, "DOC", 2);
        when(invalid.getSegmentID()).thenReturn("n/a");
        var next = report(13, "DOC", 1);
        when(access.readableDisplayedDocuments(mockLoggedInInfo, java.util.Map.of(11, 42))).thenReturn(java.util.Set.of());
        when(access.readableDisplayedDocuments(mockLoggedInInfo, java.util.Map.of(13, 42))).thenReturn(java.util.Set.of(13));
        when(inbox.getInboxResults(eq(mockLoggedInInfo), any(InboxManagerQuery.class))).thenAnswer(call -> {
            int number = call.<InboxManagerQuery>getArgument(1).getPage();
            var page = new InboxManagerResponse();
            page.setLabdocs(switch (number) {
                case 0 -> List.of(hidden, invalid, hidden);
                case 2 -> List.of(hidden, next);
                default -> throw new AssertionError("Unexpected inbox page " + number);
            });
            return page;
        });
        try (RestTestResponse response = request().path("/inbox/mine").query("limit", 1).get()) {
            assertThat(response.getStatus()).isEqualTo(200);
            var items = responseJson(response).path("inbox");
            assertThat(items).hasSize(1);
            assertThat(items.get(0).path("id").asInt()).isEqualTo(13);
        }
    }

    @org.junit.jupiter.api.Test
    void shouldMergeHospitalReportsIndependently_whenLabsHaveAlreadyFilledTheLimit() {
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("41");
        var lab = report(11, "HL7", 2);
        var filtered = report(12, "HRM", 5);
        var newer = report(13, "HRM", 4);
        when(access.canRead(mockLoggedInInfo, 11, "HL7", 42)).thenReturn(true);
        when(access.canRead(mockLoggedInInfo, 13, "HRM", 42)).thenReturn(true);
        when(inbox.getInboxResults(eq(mockLoggedInInfo), any(InboxManagerQuery.class))).thenAnswer(call -> {
            int number = call.<InboxManagerQuery>getArgument(1).getPage();
            var page = new InboxManagerResponse();
            page.setLabdocs(number == 0 ? List.of(filtered, lab) : List.of(newer));
            return page;
        });
        try (RestTestResponse response = request().path("/inbox/mine").query("limit", 1).get()) {
            assertThat(response.getStatus()).isEqualTo(200);
            var items = responseJson(response).path("inbox");
            assertThat(items).hasSize(1);
            assertThat(items.get(0).path("id").asInt()).isEqualTo(13);
        }
    }

    private LabResultData report(int id, String type, int day) {
        boolean document = "DOC".equals(type);
        var item = mock(LabResultData.class);
        when(item.getSegmentID()).thenReturn(Integer.toString(id));
        when(item.getLabPatientId()).thenReturn("42");
        when(item.isDocument()).thenReturn(document);
        if (!document) when(item.getLabType()).thenReturn(type);
        lenient().when(item.getDateObj()).thenReturn(java.sql.Date.valueOf(java.time.LocalDate.of(2026, 11, day)));
        lenient().when(item.compareTo(any(LabResultData.class))).thenCallRealMethod();
        return item;
    }
}
