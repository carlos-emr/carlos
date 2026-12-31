/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 3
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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.dto.CaseManagementNoteSaveResult;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.StaleNoteRevisionException;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.CasemgmtNoteLockDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDefaultProgramDao;
import io.github.carlos_emr.carlos.commn.model.Admission;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.AlphaHandler;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Clean-room unit tests for Batch 8b1 {@code r2.2} delta methods:
 * {@link CaseManagementEntry2Action#issueNoteSaveJson()} and
 * {@link AlphaHandler#getOBXFinalResultCount()}.
 *
 * @since 2026-12-19
 */
@Isolated("Mutates global CarlosProperties 'program' flag during test")
@Tag("unit")
@Tag("cleanroom")
@DisplayName("Batch 8b1 issueNoteSaveJson and AlphaHandler final result count tests")
class Batch8b1IssueNoteSaveJsonAndAlphaHandlerCleanRoomUnitTest extends CarlosUnitTestBase {

    private static final ObjectMapper JSON = new ObjectMapper();

    private CaseManagementEntry2Action action;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private CaseManagementManager manager;
    private CasemgmtNoteLockDao lockDao;
    private CaseManagementNote existingNote;

    @BeforeEach
    void setUp() {
        action = mock(CaseManagementEntry2Action.class, CALLS_REAL_METHODS);
        request = new MockHttpServletRequest("POST", "/CaseManagementEntry");
        response = new MockHttpServletResponse();
        action.request = request;
        action.response = response;

        request.setParameter("demographicNo", "101");
        request.setParameter("noteId", "501");
        request.getSession().setAttribute("userrole", "doctor");
        ChartProgramContext.remember(request, "7");

        LoggedInInfo user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);

        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(user, "_eChart", "w", "101")).thenReturn(true);
        when(security.hasPrivilege(user, "_casemgmt.notes", "w", "101")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, 101)).thenReturn(true);
        injectDependency(action, "securityInfoManager", security);

        manager = mock(CaseManagementManager.class);
        when(manager.isClientInProgramDomain("999998", "101")).thenReturn(true);
        when(manager.filterNotes(any(), any(), anyCollection(), any())).thenAnswer(inv ->
                new ArrayList<>(inv.<java.util.Collection<CaseManagementNote>>getArgument(2)));
        action.caseManagementMgr = manager;

        lockDao = mock(CasemgmtNoteLockDao.class);
        OwnedNoteLockSaves.runWhileHeld(manager, lockDao);
        injectDependency(action, "casemgmtNoteLockDao", lockDao);
        CasemgmtNoteLock lock = new CasemgmtNoteLock();
        lock.setId(10L);
        lock.setNoteId(501L);
        lock.setDemographicNo(101);
        lock.setProviderNo("999998");
        lock.setSessionId(request.getSession().getId());
        lock.setLockAcquired(new Date());
        request.getSession().setAttribute("casemgmtNoteLock101", lock);
        when(lockDao.find(10L)).thenReturn(lock);

        existingNote = new CaseManagementNote();
        existingNote.setId(501L);
        existingNote.setDemographic_no("101");
        existingNote.setNote("FAKE Original Clinical Note");
        existingNote.setRevision("2");
        existingNote.setProgram_no("7");
        when(manager.getNote("501")).thenReturn(existingNote);
    }

    @Test
    void shouldReturnNullWithoutSaving_whenBlankTextOrUnchangedExistingNote() throws Exception {
        request.setParameter("value", "   ");
        assertThat(action.issueNoteSaveJson()).isNull();
        verify(manager, never()).saveNoteRevision(any(), any(), any(), any(), any(), any());

        request.setParameter("value", "fake original clinical note");
        assertThat(action.issueNoteSaveJson()).isNull();
        verify(manager, never()).saveNoteRevision(any(), any(), any(), any(), any(), any());
    }

    @Test
    void shouldAppendSignTextResolveProgramFallbackSignMatchingAppointmentAndReturnJsonId_whenSignedAndExiting()
            throws Exception {
        existingNote.setProgram_no(null);
        request.setParameter("value", "FAKE Updated Clinical Note");
        request.setParameter("appointment_no", "42");
        request.setParameter("sign", "true");
        request.setParameter("appendSignText", "true");
        request.setParameter("signAndExit", "true");

        ProviderDao providerDao = createAndRegisterMock(ProviderDao.class);
        when(providerDao.getProviderName("999998")).thenReturn("FAKE Doctor");

        ProgramProviderDAO programProviderDao = createAndRegisterMock(ProgramProviderDAO.class);
        ProviderDefaultProgramDao defaultProgramDao = createAndRegisterMock(ProviderDefaultProgramDao.class);
        AdmissionDao admissionDao = createAndRegisterMock(AdmissionDao.class);
        Program prog = new Program();
        prog.setId(100);
        Admission adm = new Admission();
        adm.setProgramId(100);
        adm.setProgram(prog);
        ProgramProvider pp = new ProgramProvider();
        pp.setProviderNo("999998");
        pp.setProgramId(100L);
        pp.setProgram(prog);
        pp.setRoleId(9L);
        when(admissionDao.getCurrentAdmissions(101)).thenReturn(List.of(adm));
        when(programProviderDao.getProgramProvidersByProvider("999998")).thenReturn(List.of(pp));
        when(programProviderDao.getProgramProvider("999998", 100L)).thenReturn(pp);
        when(defaultProgramDao.getProgramByProviderNo("999998")).thenReturn(List.of());

        OscarAppointmentDao appointmentDao = createAndRegisterMock(OscarAppointmentDao.class);
        AppointmentArchiveDao archiveDao = createAndRegisterMock(AppointmentArchiveDao.class);
        Appointment appt = new Appointment();
        appt.setDemographicNo(101);
        appt.setStatus("t");
        when(appointmentDao.find(42)).thenReturn(appt);

        List<String> statusAtArchive = new ArrayList<>();
        org.mockito.Mockito.doAnswer(inv -> {
            Appointment archived = inv.getArgument(0);
            statusAtArchive.add(archived.getStatus());
            return null;
        }).when(archiveDao).archiveAppointment(appt);

        CaseManagementNote persisted = existingNote.copyForRevision();
        persisted.setId(612L);
        when(manager.saveNoteRevision(any(), any(), any(), any(), any(), any()))
                .thenReturn(new CaseManagementNoteSaveResult(persisted, ""));

        CarlosProperties mockProps = mock(CarlosProperties.class);
        when(mockProps.isProgramsEnabled()).thenReturn(true);
        try (var propsMock = org.mockito.Mockito.mockStatic(CarlosProperties.class)) {
            propsMock.when(CarlosProperties::getInstance).thenReturn(mockProps);
            assertThat(action.issueNoteSaveJson()).isNull();
        }

        ArgumentCaptor<CaseManagementNote> noteCaptor = ArgumentCaptor.forClass(CaseManagementNote.class);
        verify(manager).saveNoteRevision(any(), noteCaptor.capture(), any(), any(), any(), any());
        CaseManagementNote submitted = noteCaptor.getValue();
        assertThat(submitted.getRevision()).isEqualTo("3");
        assertThat(submitted.isSigned()).isTrue();
        assertThat(submitted.getNote()).startsWith("FAKE Updated Clinical Note\n[");
        assertThat(submitted.getNote()).contains("FAKE Doctor]");
        assertThat(submitted.getProgram_no()).isEqualTo("100");
        assertThat(submitted.getReporter_caisi_role()).isEqualTo("9");
        assertThat(submitted.getReporter_program_team()).isEqualTo("0");

        org.mockito.InOrder apptOrder = org.mockito.Mockito.inOrder(archiveDao, appointmentDao);
        apptOrder.verify(archiveDao).archiveAppointment(appt);
        apptOrder.verify(appointmentDao).merge(appt);
        assertThat(statusAtArchive).containsExactly("t");
        assertThat(appt.getStatus()).isEqualTo("tS");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getCharacterEncoding()).isEqualTo("UTF-8");
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("id").asLong()).isEqualTo(612L);
    }

    @Test
    void shouldReturn409WithoutSigningAppointment_whenRevisionConflictOccurs() throws Exception {
        request.setParameter("value", "FAKE Conflict Edit");
        request.setParameter("appointment_no", "42");
        request.setParameter("sign", "true");
        request.setParameter("signAndExit", "true");

        createAndRegisterMock(ProgramProviderDAO.class);
        createAndRegisterMock(ProviderDefaultProgramDao.class);
        createAndRegisterMock(AdmissionDao.class);
        OscarAppointmentDao appointmentDao = createAndRegisterMock(OscarAppointmentDao.class);
        AppointmentArchiveDao archiveDao = createAndRegisterMock(AppointmentArchiveDao.class);
        when(manager.saveNoteRevision(any(), any(), any(), any(), any(), any()))
                .thenThrow(new StaleNoteRevisionException(new RuntimeException("concurrent edit")));

        assertThat(action.issueNoteSaveJson()).isNull();
        assertThat(response.getStatus()).isEqualTo(409);
        verifyNoInteractions(appointmentDao, archiveDao);
    }

    @Test
    void shouldCountFinalAndCorrectedObservationsWithOrderStatusOffset_inAlphaHandler() throws Exception {
        String finalOrderHl7 = String.join("\r",
                "MSH|^~\\&|ALPHA|CARLOSTEST|HTTPCLIENT|carlos|20261015103000||ORU^R01|FAKE1|P|2.3",
                "PID|1||FAKE-1||FAKE-DOE^FAKE-JANE||19850412|F",
                "OBR|1|PL1|ACC-1|CHEM^Chemistry||20261015090000|20261015093000|||||||||||||||||CHEM|F",
                "OBX|1|NM|GLU^Glucose||5.4|mmol/L|3.6-6.0|N|||F",
                "OBX|2|NM|K^Potassium||4.1|mmol/L|3.5-5.0|N|||c",
                "OBX|3|NM|NA^Sodium||140|mmol/L|135-145|N|||P") + "\r";

        AlphaHandler finalHandler = new AlphaHandler();
        finalHandler.init(finalOrderHl7);
        assertThat(finalHandler.getOrderStatus()).isEqualTo("F");
        assertThat(finalHandler.getOBXFinalResultCount()).isEqualTo(102);

        String partialOrderHl7 = String.join("\r",
                "MSH|^~\\&|ALPHA|CARLOSTEST|HTTPCLIENT|carlos|20261015103000||ORU^R01|FAKE2|P|2.3",
                "PID|1||FAKE-2||FAKE-DOE^FAKE-JANE||19850412|F",
                "OBR|1|PL2|ACC-2|CHEM^Chemistry||20261015090000|20261015093000|||||||||||||||||CHEM|P",
                "OBX|1|NM|GLU^Glucose||5.4|mmol/L|3.6-6.0|N|||F",
                "OBX|2|NM|NA^Sodium||140|mmol/L|135-145|N|||P") + "\r";

        AlphaHandler partialHandler = new AlphaHandler();
        partialHandler.init(partialOrderHl7);
        assertThat(partialHandler.getOrderStatus()).isEqualTo("P");
        assertThat(partialHandler.getOBXFinalResultCount()).isEqualTo(1);
    }
}
