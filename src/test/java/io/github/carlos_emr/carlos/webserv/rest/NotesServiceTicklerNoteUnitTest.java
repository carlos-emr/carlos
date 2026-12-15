/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.webserv.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import io.github.carlos_emr.carlos.PMmodule.service.ProviderManager;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.TicklerDao;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.TicklerNoteResponse;

/**
 * Unit tests for {@link NotesService#ticklerGetNote(Integer)} and
 * {@link NotesService#ticklerSaveNote(com.fasterxml.jackson.databind.node.ObjectNode)}.
 *
 * <p>Regression coverage for issue #2839's IDOR class: both endpoints only
 * checked generic role privileges, with no check that the linked note (or
 * caller-supplied demographicNo) belonged to a patient the caller may access.</p>
 *
 * @since 2026-07-06
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("NotesService tickler note unit tests")
@Tag("unit")
@Tag("fast")
class NotesServiceTicklerNoteUnitTest extends CarlosUnitTestBase {

    private static final Integer TICKLER_NO = 7;
    private static final Long NOTE_ID = 42L;
    private static final Integer OWNING_DEMOGRAPHIC_ID = 100;
    private static final String OWNING_DEMOGRAPHIC_NO = String.valueOf(OWNING_DEMOGRAPHIC_ID);
    private static final Integer SAVE_TICKLER_ID = 1;
    private static final String PROVIDER_NO = "provider1";

    @Mock
    private CaseManagementManager caseManagementMgr;

    @Mock
    private SecurityInfoManager securityInfoManager;

    @Mock
    private ProviderManager providerMgr;

    @Mock
    private TicklerDao ticklerDao;

    @Mock
    private CaseManagementNote note;

    private NotesService service;
    private LoggedInInfo loggedInInfo;

    @BeforeEach
    void setUp() {
        Provider provider = new Provider();
        provider.setProviderNo(PROVIDER_NO);
        loggedInInfo = new LoggedInInfo();
        loggedInInfo.setLoggedInProvider(provider);

        service = new NotesService() {
            @Override
            protected LoggedInInfo getLoggedInInfo() {
                return loggedInInfo;
            }
        };
        injectDependency(service, "caseManagementMgr", caseManagementMgr);
        injectDependency(service, "securityInfoManager", securityInfoManager);
        injectDependency(service, "providerMgr", providerMgr);
        injectDependency(service, "ticklerDao", ticklerDao);
        var ticklerManager = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.managers.TicklerManager.class);
        injectDependency(service, "noteTicklerManager", ticklerManager);
        lenient().when(ticklerManager.getTicklerDemographicNo(any(), org.mockito.ArgumentMatchers.anyInt())).thenReturn(OWNING_DEMOGRAPHIC_ID);

        lenient().when(securityInfoManager.hasPrivilege(any(), eq("_tickler"), any(), any())).thenReturn(true);
        lenient().when(securityInfoManager.hasPrivilege(any(), eq("_casemgmt.notes"), any(), any())).thenReturn(true);
        lenient().when(securityInfoManager.hasPrivilege(any(), eq("_eChart"), any(), any())).thenReturn(true);
        lenient().when(caseManagementMgr.isClientInProgramDomain(any(List.class), any(List.class))).thenReturn(true);
        lenient().when(securityInfoManager.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
    }

    private CaseManagementNoteLink linkTo(Long noteId) {
        CaseManagementNoteLink link = new CaseManagementNoteLink();
        link.setNoteId(noteId);
        return link;
    }

    @Test
    @DisplayName("ticklerGetNote should return the note when caller is in the patient's program domain")
    void shouldReturnTicklerNote_whenCallerInProgramDomain() {
        when(caseManagementMgr.getLatestLinkByTableId(CaseManagementNoteLink.TICKLER, Long.valueOf(TICKLER_NO))).thenReturn(linkTo(NOTE_ID));
        when(caseManagementMgr.getNote(NOTE_ID.toString())).thenReturn(note);
        when(note.getDemographic_no()).thenReturn(OWNING_DEMOGRAPHIC_NO);
        when(note.getId()).thenReturn(NOTE_ID);
        when(note.getProviderNo()).thenReturn(PROVIDER_NO);
        when(providerMgr.getProvider(PROVIDER_NO)).thenReturn(new Provider());

        when(caseManagementMgr.filterNotes(loggedInInfo, PROVIDER_NO, List.of(note), "0")).thenReturn(List.of(note));
        TicklerNoteResponse response = service.ticklerGetNote(TICKLER_NO);

        assertThat(response.getTicklerNote()).isNotNull();
    }

    @Test
    @DisplayName("ticklerGetNote should not return the note when it is outside the caller's program domain")
    void shouldNotReturnTicklerNote_whenNoteOutsideCallerProgramDomain() {
        when(caseManagementMgr.getLatestLinkByTableId(CaseManagementNoteLink.TICKLER, Long.valueOf(TICKLER_NO))).thenReturn(linkTo(NOTE_ID));
        when(caseManagementMgr.getNote(NOTE_ID.toString())).thenReturn(note);
        when(note.getDemographic_no()).thenReturn(OWNING_DEMOGRAPHIC_NO);
        when(caseManagementMgr.filterNotes(loggedInInfo, PROVIDER_NO, List.of(note), "0")).thenReturn(List.of());
        assertThatThrownBy(() -> service.ticklerGetNote(TICKLER_NO))
                .isInstanceOfSatisfying(jakarta.ws.rs.WebApplicationException.class, error ->
                        assertThat(error.getResponse().getStatus()).isEqualTo(403));
    }

    @Test
    @DisplayName("ticklerGetNote should deny access when caller lacks _tickler privilege")
    void shouldDenyTicklerGetNote_whenCallerLacksTicklerPrivilege() {
        when(securityInfoManager.hasPrivilege(any(), eq("_tickler"), any(), any())).thenReturn(false);

        assertThatThrownBy(() -> service.ticklerGetNote(TICKLER_NO)).isInstanceOf(RuntimeException.class);
    }

    private ObjectNode ticklerSaveNoteJson() {
        ObjectMapper mapper = new ObjectMapper();
        ObjectNode json = mapper.createObjectNode();
        json.put("note", "note text");
        ObjectNode tickler = mapper.createObjectNode();
        tickler.put("id", SAVE_TICKLER_ID);
        tickler.put("demographicNo", OWNING_DEMOGRAPHIC_ID);
        json.set("tickler", tickler);
        return json;
    }

    @Test
    @DisplayName("ticklerSaveNote should deny access when demographicNo is outside the caller's program domain")
    void shouldDenyTicklerSaveNote_whenDemographicNoOutsideCallerProgramDomain() {
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), any())).thenReturn(false);
        ObjectNode json = ticklerSaveNoteJson();

        assertThatThrownBy(() -> service.ticklerSaveNote(json))
                .isInstanceOfSatisfying(jakarta.ws.rs.WebApplicationException.class, error ->
                        org.assertj.core.api.Assertions.assertThat(error.getResponse().getStatus()).isEqualTo(403));
    }

    @Test
    @DisplayName("ticklerSaveNote should deny access when caller lacks _eChart write privilege")
    void shouldDenyTicklerSaveNote_whenCallerLacksEChartPrivilege() {
        when(securityInfoManager.hasPrivilege(any(), eq("_eChart"), any(), any())).thenReturn(false);
        ObjectNode json = ticklerSaveNoteJson();

        assertThatThrownBy(() -> service.ticklerSaveNote(json))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    @DisplayName("ticklerSaveNote should deny access when the tickler belongs to a different patient")
    void shouldDenyTicklerSaveNote_whenTicklerBelongsToAnotherPatient() {
        // The caller is authorized for OWNING_DEMOGRAPHIC_ID, but the tickler id they supplied
        // resolves to no tickler for that patient -- it is another patient's tickler.
        when(ticklerDao.findForUpdate(SAVE_TICKLER_ID)).thenReturn(null);
        ObjectNode json = ticklerSaveNoteJson();

        assertThatThrownBy(() -> service.ticklerSaveNote(json))
                .isInstanceOf(jakarta.ws.rs.NotFoundException.class);
    }

    @Test
    @DisplayName("ticklerSaveNote should deny access when the payload carries no tickler id")
    void shouldRejectTicklerSaveNote_whenTicklerIdMissing() {
        ObjectNode json = ticklerSaveNoteJson();
        ((ObjectNode) json.get("tickler")).remove("id");

        assertThatThrownBy(() -> service.ticklerSaveNote(json))
                .isInstanceOf(jakarta.ws.rs.BadRequestException.class);
    }

    @Test
    @DisplayName("ticklerSaveNote should deny access when noteId references another patient's note")
    void shouldDenyTicklerSaveNote_whenNoteIdBelongsToAnotherPatient() {
        Tickler tickler = new Tickler();
        tickler.setId(SAVE_TICKLER_ID);
        tickler.setDemographicNo(OWNING_DEMOGRAPHIC_ID);
        when(ticklerDao.findForUpdate(SAVE_TICKLER_ID)).thenReturn(tickler);
        when(caseManagementMgr.getNote(NOTE_ID.toString())).thenReturn(note);
        when(note.getDemographic_no()).thenReturn("999");

        ObjectNode json = ticklerSaveNoteJson();
        json.put("noteId", NOTE_ID.intValue());

        assertThatThrownBy(() -> service.ticklerSaveNote(json))
                .isInstanceOf(jakarta.ws.rs.BadRequestException.class);
    }
}
