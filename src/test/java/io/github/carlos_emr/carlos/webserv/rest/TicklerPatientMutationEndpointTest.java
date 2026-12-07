/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.webserv.rest;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.test.base.CarlosRestTestBase;
import jakarta.ws.rs.client.Entity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
@Tag("unit")
class TicklerPatientMutationEndpointTest extends CarlosRestTestBase {
    @Mock SecurityInfoManager security;
    @Mock TicklerManager ticklers;
    @Override protected Object getServiceBean() {
        var service=new TicklerWebService(); injectDependency(service,"securityInfoManager",security);
        injectDependency(service,"ticklerManager",ticklers); return service;
    }
    @BeforeEach void grantFirstPatient() {
        when(security.hasPrivilege(eq(mockLoggedInInfo),eq("_tickler"),anyString(),isNull())).thenReturn(true);
        when(security.hasPrivilege(eq(mockLoggedInInfo),eq("_tickler"),anyString(),eq("42"))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(mockLoggedInInfo,42)).thenReturn(true);
        when(ticklers.getTicklerDemographicNoForUpdate(mockLoggedInInfo,7)).thenReturn(42);
        when(ticklers.getTicklerDemographicNoForUpdate(mockLoggedInInfo,8)).thenReturn(43);
    }
    private int post(String path,String json) {try(var response=request().path("/tickler/"+path).post(Entity.json(json))) {return response.getStatus();}}
    @Test void shouldValidateEveryPatient_beforeCompletingAnyTickler() {
        assertThat(post("complete","{\"ticklers\":[7,8]}")).isEqualTo(403);
        verify(ticklers,never()).completeTickler(any(),any(),any());
    }
    @Test void shouldValidateEveryPatient_beforeDeletingAnyTickler() {
        assertThat(post("delete","{\"ticklers\":[7,8]}")).isEqualTo(403);
        verify(ticklers,never()).deleteTickler(any(),any(),any());
    }
    @Test void shouldRetainAuthorizedBulkWrites() {
        assertThat(post("complete","{\"ticklers\":[7]}")).isEqualTo(200);
        verify(ticklers).completeTickler(eq(mockLoggedInInfo),eq(7),any());
    }
    @Test void shouldDenyBlockedCharts_beforeAnyMutation() {
        when(security.isAllowedAccessToPatientRecord(mockLoggedInInfo,42)).thenReturn(false);
        assertThat(post("delete","{\"ticklers\":[7]}")).isEqualTo(403);
        verify(ticklers,never()).deleteTickler(any(),any(),any());
    }
    @Test void shouldDenyUpdate_beforeLoadingOrMutatingClinicalData() {
        assertThat(post("update","{\"id\":8}")).isEqualTo(403);
        verify(ticklers,never()).getTickler(any(),anyInt()); verify(ticklers,never()).updateTickler(any(),any());
    }
    @Test void shouldRejectMissingTicklers_beforeAnyMutation() {
        when(ticklers.getTicklerDemographicNoForUpdate(mockLoggedInInfo,9)).thenReturn(null);
        assertThat(post("complete","{\"ticklers\":[7,9]}")).isEqualTo(404);
        verify(ticklers,never()).completeTickler(any(),any(),any());
    }
    @Test void shouldDenyCreationBeforeProgramLookupOrWrites() {
        assertThat(post("add","{\"demographicNo\":43,\"message\":\"retained private content\"}")).isEqualTo(403);
        verify(ticklers,never()).addTickler(any(),any());
    }
    @Test void shouldPropagatePolicyFailure_insteadOfCompletingAPartialBatch() {
        when(security.hasPrivilege(mockLoggedInInfo,"_tickler","u","43")).thenThrow(new IllegalStateException("Synthetic policy failure"));
        assertThatThrownBy(() -> post("complete","{\"ticklers\":[7,8]}"))
                .hasRootCauseInstanceOf(IllegalStateException.class);
        verify(ticklers,never()).completeTickler(any(),any(),any());
    }

    @Test void shouldIgnoreInjectedMetadataAndNestedCollections_whenAddingTickler() {
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(ticklers.addTickler(eq(mockLoggedInInfo), any())).thenReturn(true);
        String maliciousJson = """
                {
                  "id": 999,
                  "demographicNo": 42,
                  "message": "Legitimate follow-up",
                  "taskAssignedTo": "999997",
                  "priority": "High",
                  "status": "D",
                  "creator": "SPOOFED_ADMIN",
                  "programId": 777,
                  "updates": [{"status": "C", "providerNo": "SPOOFED_ADMIN"}],
                  "comments": [{"message": "Forged audit comment", "providerNo": "SPOOFED_ADMIN"}]
                }
                """;

        assertThat(post("add", maliciousJson)).isEqualTo(200);

        var captor = org.mockito.ArgumentCaptor.forClass(io.github.carlos_emr.carlos.commn.model.Tickler.class);
        verify(ticklers).addTickler(eq(mockLoggedInInfo), captor.capture());
        var created = captor.getValue();
        assertThat(created.getId()).isNull();
        assertThat(created.getDemographicNo()).isEqualTo(42);
        assertThat(created.getMessage()).isEqualTo("Legitimate follow-up");
        assertThat(created.getTaskAssignedTo()).isEqualTo("999997");
        assertThat(created.getPriority()).isEqualTo(io.github.carlos_emr.carlos.commn.model.Tickler.PRIORITY.High);
        assertThat(created.getStatus()).isEqualTo(io.github.carlos_emr.carlos.commn.model.Tickler.STATUS.A);
        assertThat(created.getCreator()).isEqualTo("999998");
        assertThat(created.getProgramId()).isNull();
        assertThat(created.getUpdates()).isEmpty();
        assertThat(created.getComments()).isEmpty();
    }

    @Test void shouldDeriveCommentAuthorFromSession_andIgnoreClientProviderNoOnUpdate() {
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        var stored = new io.github.carlos_emr.carlos.commn.model.Tickler();
        stored.setId(7);
        stored.setDemographicNo(42);
        when(ticklers.getTickler(mockLoggedInInfo, 7)).thenReturn(stored);
        when(ticklers.updateTickler(mockLoggedInInfo, stored)).thenReturn(true);
        String updateJson = """
                {
                  "id": 7,
                  "taskAssignedTo": "999998",
                  "status": "A",
                  "priority": "Normal",
                  "message": "Updated reminder",
                  "serviceDate": "2026-10-15T10:00:00Z",
                  "ticklerComments": [
                    {"newComment": true, "providerNo": "SPOOFED_DIRECTOR", "message": "Clinician note"}
                  ]
                }
                """;

        assertThat(post("update", updateJson)).isEqualTo(200);

        verify(ticklers).addComment(eq(mockLoggedInInfo), eq(7), eq("999998"), eq("Clinician note"));
        verify(ticklers, never()).addComment(any(), any(), eq("SPOOFED_DIRECTOR"), any());
    }
}
