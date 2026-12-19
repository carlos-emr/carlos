/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oceanEReferal.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramAccessDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.RoleProgramAccessDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteExt;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDao;
import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDataDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.JpaEReferAttachmentDao;
import io.github.carlos_emr.carlos.commn.model.EReferAttachment;
import io.github.carlos_emr.carlos.commn.model.EReferAttachmentData;
import io.github.carlos_emr.carlos.commn.model.EReferAttachmentDataCompositeKey;
import io.github.carlos_emr.carlos.commn.model.enumerator.CppCode;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.managers.NoteManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.model.NoteTo1;

/**
 * Clean-room unit and Hibernate 7 H2 persistence tests for Batch 8b2 Cluster 3:
 * {@link OceanEReferralAttachment2Action}, {@link OceanEReferralAttachmentUtil},
 * {@link EReferAttachment}, {@link EReferAttachmentData}, {@link EReferAttachmentDataCompositeKey},
 * {@link JpaEReferAttachmentDao}, and {@link NoteManager}.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("cleanroom")
@DisplayName("Batch 8b2 Ocean eReferral Attachment Cluster and NoteManager Clean-Room Tests")
class OceanEReferralAndNoteManagerCleanRoomUnitTest extends CarlosUnitTestBase {

    @ParameterizedTest
    @ValueSource(strings = {"GET", "PUT", "DELETE"})
    void shouldRejectNonPostWith405AndAllowPostBeforeAuthz(String httpMethod) throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        OceanEReferralAttachment2Action action = new OceanEReferralAttachment2Action(
                security, mock(DocumentAttachmentManager.class),
                mock(EReferAttachmentDao.class), mock(AttachmentOwnershipService.class));

        MockHttpServletRequest req = new MockHttpServletRequest(httpMethod, "/encounter/eRefer");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(req);
            struts.when(ServletActionContext::getResponse).thenReturn(resp);
            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(resp.getStatus()).isEqualTo(405);
            assertThat(resp.getHeader("Allow")).isEqualTo("POST");
            verifyNoInteractions(security);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"X12", "D", "D-5", "D2147483648", "F2147483648", "D12abc", "123"})
    void shouldRejectMalformedOrOverflowingTokensWithBare400(String badDocs) throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        EReferAttachmentDao dao = mock(EReferAttachmentDao.class);
        AttachmentOwnershipService ownership = mock(AttachmentOwnershipService.class);
        OceanEReferralAttachment2Action action = new OceanEReferralAttachment2Action(
                security, mock(DocumentAttachmentManager.class), dao, ownership);

        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/encounter/eRefer");
        req.setParameter("method", "attachOceanEReferralConsult");
        req.setParameter("demographicNo", "1001");
        req.setParameter("documents", badDocs);
        MockHttpServletResponse resp = new MockHttpServletResponse();
        LoggedInInfo actor = mock(LoggedInInfo.class);
        LoggedInInfo.setLoggedInInfoIntoSession(req.getSession(), actor);
        when(security.hasPrivilege(eq(actor), eq("_con"), eq(SecurityInfoManager.WRITE), isNull())).thenReturn(true);

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(req);
            struts.when(ServletActionContext::getResponse).thenReturn(resp);
            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(resp.getStatus()).isEqualTo(400);
            assertThat(resp.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
            assertThat(resp.getContentLength()).isZero();
            assertThat(resp.getContentAsString()).isEmpty();
            verifyNoInteractions(dao, ownership);
        }
    }

    @Test
    void shouldSkipFormOnlyTokensAndPersistOwnedAttachmentsWithTextPlainId() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        EReferAttachmentDao dao = mock(EReferAttachmentDao.class);
        AttachmentOwnershipService ownership = mock(AttachmentOwnershipService.class);
        OceanEReferralAttachment2Action action = new OceanEReferralAttachment2Action(
                security, mock(DocumentAttachmentManager.class), dao, ownership);

        LoggedInInfo actor = mock(LoggedInInfo.class);
        when(security.hasPrivilege(eq(actor), eq("_con"), eq(SecurityInfoManager.WRITE), isNull())).thenReturn(true);
        when(security.hasPrivilege(eq(actor), eq("_con"), eq(SecurityInfoManager.WRITE), eq(1001))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, 1001)).thenReturn(true);

        // 1. Form-only tokens succeed as 200 no-op without DB writes
        MockHttpServletRequest formOnlyReq = new MockHttpServletRequest("POST", "/encounter/eRefer");
        formOnlyReq.setParameter("method", "attachOceanEReferralConsult");
        formOnlyReq.setParameter("demographicNo", "1001");
        formOnlyReq.setParameter("documents", "|F12|f99|");
        LoggedInInfo.setLoggedInInfoIntoSession(formOnlyReq.getSession(), actor);
        MockHttpServletResponse formOnlyResp = new MockHttpServletResponse();

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(formOnlyReq);
            struts.when(ServletActionContext::getResponse).thenReturn(formOnlyResp);
            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(formOnlyResp.getStatus()).isEqualTo(200);
            verifyNoInteractions(dao, ownership);
        }

        // 2. Ownership failure returns bare 403 with zero DB writes
        MockHttpServletRequest unownedReq = new MockHttpServletRequest("POST", "/encounter/eRefer");
        unownedReq.setParameter("method", "attachOceanEReferralConsult");
        unownedReq.setParameter("demographicNo", "1001");
        unownedReq.setParameter("documents", "D10|L20");
        LoggedInInfo.setLoggedInInfoIntoSession(unownedReq.getSession(), actor);
        MockHttpServletResponse unownedResp = new MockHttpServletResponse();
        when(ownership.allBelongToDemographic(any(Map.class), eq(1001))).thenReturn(false);

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(unownedReq);
            struts.when(ServletActionContext::getResponse).thenReturn(unownedResp);
            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(unownedResp.getStatus()).isEqualTo(403);
            assertThat(unownedResp.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
            assertThat(unownedResp.getContentLength()).isZero();
            assertThat(unownedResp.getContentAsString()).isEmpty();
            verify(dao, never()).persist(any());
        }

        // 3. Owned attachments persist batch and return text/plain batch ID
        MockHttpServletRequest attachReq = new MockHttpServletRequest("POST", "/encounter/eRefer");
        attachReq.setParameter("method", "attachOceanEReferralConsult");
        attachReq.setParameter("demographicNo", "1001");
        attachReq.setParameter("documents", "D10|l20|E30|H40|F50");
        LoggedInInfo.setLoggedInInfoIntoSession(attachReq.getSession(), actor);
        MockHttpServletResponse attachResp = new MockHttpServletResponse();
        when(ownership.allBelongToDemographic(any(Map.class), eq(1001))).thenReturn(true);
        doAnswer(inv -> {
            EReferAttachment saved = inv.getArgument(0);
            saved.setId(777);
            return null;
        }).when(dao).persist(any(EReferAttachment.class));

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(attachReq);
            struts.when(ServletActionContext::getResponse).thenReturn(attachResp);
            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(attachResp.getStatus()).isEqualTo(200);
            assertThat(attachResp.getContentType()).startsWith("text/plain");
            assertThat(attachResp.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
            assertThat(attachResp.getContentAsString()).isEqualTo("777");
        }

        ArgumentCaptor<EReferAttachment> captor = ArgumentCaptor.forClass(EReferAttachment.class);
        verify(dao).persist(captor.capture());
        assertThat(captor.getValue().getAttachments()).hasSize(4);
        assertThat(captor.getValue().getAttachments())
                .extracting(EReferAttachmentData::getLabType)
                .containsExactlyInAnyOrder("D", "L", "E", "H");
    }

    @Test
    void shouldVerifyOwnershipUpFrontBeforeAttaching_inEditOceanEReferralConsult() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        DocumentAttachmentManager docManager = mock(DocumentAttachmentManager.class);
        AttachmentOwnershipService ownership = mock(AttachmentOwnershipService.class);
        OceanEReferralAttachment2Action action = new OceanEReferralAttachment2Action(
                security, docManager, mock(EReferAttachmentDao.class), ownership);

        LoggedInInfo actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProviderNo()).thenReturn("999998");
        when(security.hasPrivilege(eq(actor), eq("_con"), eq(SecurityInfoManager.WRITE), isNull())).thenReturn(true);
        when(security.hasPrivilege(eq(actor), eq("_con"), eq(SecurityInfoManager.WRITE), eq(1001))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, 1001)).thenReturn(true);

        // 1. Consultation request owned by another patient -> bare 403
        MockHttpServletRequest wrongReq = new MockHttpServletRequest("POST", "/encounter/eRefer");
        wrongReq.setParameter("method", "editOceanEReferralConsult");
        wrongReq.setParameter("demographicNo", "1001");
        wrongReq.setParameter("requestId", "55");
        wrongReq.setParameter("documents", "D10");
        LoggedInInfo.setLoggedInInfoIntoSession(wrongReq.getSession(), actor);
        MockHttpServletResponse wrongResp = new MockHttpServletResponse();
        when(ownership.consultationRequestBelongsToDemographic(55, 1001)).thenReturn(false);

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(wrongReq);
            struts.when(ServletActionContext::getResponse).thenReturn(wrongResp);
            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(wrongResp.getStatus()).isEqualTo(403);
            verifyNoInteractions(docManager);
        }

        // 2. verifyConsultAttachments throws SecurityException -> bare 403 and zero attachToConsult calls
        when(ownership.consultationRequestBelongsToDemographic(55, 1001)).thenReturn(true);
        doThrow(new SecurityException("denied"))
                .when(docManager).verifyConsultAttachments(eq(actor), eq(55), eq(1001), any());
        MockHttpServletResponse verifyFailResp = new MockHttpServletResponse();
        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(wrongReq);
            struts.when(ServletActionContext::getResponse).thenReturn(verifyFailResp);
            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(verifyFailResp.getStatus()).isEqualTo(403);
            verify(docManager, never()).attachToConsult(any(), any(), any(), any(), any(), any(), any());
        }

        // 3. Valid edit invokes verifyConsultAttachments then attachToConsult for DOC, LAB, EFORM, HRM
        DocumentAttachmentManager docManagerOk = mock(DocumentAttachmentManager.class);
        OceanEReferralAttachment2Action actionOk = new OceanEReferralAttachment2Action(
                security, docManagerOk, mock(EReferAttachmentDao.class), ownership);
        MockHttpServletRequest okReq = new MockHttpServletRequest("POST", "/encounter/eRefer");
        okReq.setParameter("method", "editOceanEReferralConsult");
        okReq.setParameter("demographicNo", "1001");
        okReq.setParameter("requestId", "55");
        okReq.setParameter("documents", "D10|L20|H40|F99");
        LoggedInInfo.setLoggedInInfoIntoSession(okReq.getSession(), actor);
        MockHttpServletResponse okResp = new MockHttpServletResponse();

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(okReq);
            struts.when(ServletActionContext::getResponse).thenReturn(okResp);
            assertThat(actionOk.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(okResp.getStatus()).isEqualTo(200);
        }

        verify(docManagerOk).verifyConsultAttachments(eq(actor), eq(55), eq(1001), any());
        verify(docManagerOk).attachToConsult(actor, DocumentType.DOC, new String[] {"10"}, "999998", 55, 1001, Boolean.TRUE);
        verify(docManagerOk).attachToConsult(actor, DocumentType.LAB, new String[] {"20"}, "999998", 55, 1001, Boolean.TRUE);
        verify(docManagerOk).attachToConsult(actor, DocumentType.EFORM, new String[0], "999998", 55, 1001, Boolean.TRUE);
        verify(docManagerOk).attachToConsult(actor, DocumentType.HRM, new String[] {"40"}, "999998", 55, 1001, Boolean.TRUE);
    }

    @Test
    void shouldPersistLockAppendAndRemoveEReferAttachments_onRealHibernate7H2() {
        Configuration cfg = new Configuration()
                .addAnnotatedClass(EReferAttachment.class)
                .addAnnotatedClass(EReferAttachmentData.class)
                .setProperty("hibernate.connection.driver_class", "org.h2.Driver")
                .setProperty("hibernate.connection.url", "jdbc:h2:mem:erefer_cleanroom;DB_CLOSE_DELAY=-1")
                .setProperty("hibernate.hbm2ddl.auto", "create-drop");

        try (SessionFactory factory = cfg.buildSessionFactory();
             Session session = factory.openSession()) {
            JpaEReferAttachmentDao attachmentDao = new JpaEReferAttachmentDao();
            EReferAttachmentDataDaoImpl dataDao = new EReferAttachmentDataDaoImpl();
            ReflectionTestUtils.setField(attachmentDao, "entityManager", session);
            ReflectionTestUtils.setField(dataDao, "entityManager", session);

            Date expiry = new Date(System.currentTimeMillis() - 3600_000L);

            session.beginTransaction();
            attachmentDao.appendRecent(1001, expiry, 501, "D");
            attachmentDao.appendRecent(1001, expiry, 501, "D"); // duplicate suppressed
            attachmentDao.appendRecent(1001, expiry, 502, "L");
            session.getTransaction().commit();
            session.clear();

            EReferAttachment recent = attachmentDao.getRecentByDemographic(1001, expiry);
            assertThat(recent).isNotNull();
            assertThat(recent.getAttachments()).hasSize(2);

            session.beginTransaction();
            EReferAttachment locked = attachmentDao.lockRecentByDemographic(1001, expiry);
            assertThat(locked).isNotNull();
            assertThat(locked.getId()).isEqualTo(recent.getId());
            EReferAttachmentData match = dataDao.getRecentByDocumentId(501, "D", 1001, expiry);
            assertThat(match).isNotNull();
            dataDao.removeFromPendingQueue(match);
            session.getTransaction().commit();
            session.clear();

            EReferAttachment remaining = attachmentDao.getRecentByDemographic(1001, expiry);
            assertThat(remaining).isNotNull();
            assertThat(remaining.getAttachments()).hasSize(1);
            assertThat(remaining.getAttachments().get(0).getLabId()).isEqualTo(502);

            EReferAttachmentDataCompositeKey k1 = new EReferAttachmentDataCompositeKey(remaining, 502, "L");
            EReferAttachmentDataCompositeKey k2 = new EReferAttachmentDataCompositeKey(remaining, 502, "L");
            assertThat(k1).isEqualTo(k2).hasSameHashCodeAs(k2);
        }
    }

    @Test
    void shouldMapAll18FieldsAndAll11ExtensionsAndCppFlags_inNoteManager() {
        registerMock(CaseManagementNoteLinkDAO.class, mock(CaseManagementNoteLinkDAO.class));
        registerMock(ProgramProviderDAO.class, mock(ProgramProviderDAO.class));
        registerMock(ProgramAccessDAO.class, mock(ProgramAccessDAO.class));
        registerMock(RoleProgramAccessDAO.class, mock(RoleProgramAccessDAO.class));

        CaseManagementManager cmManager = mock(CaseManagementManager.class);
        CaseManagementNoteDAO noteDao = mock(CaseManagementNoteDAO.class);
        IssueDAO issueDao = mock(IssueDAO.class);

        Issue issue = new Issue();
        issue.setId(7L);
        issue.setCode("MedHistory");
        issue.setDescription("Medical History");
        issue.setRole("doctor");
        issue.setType(Issue.SYSTEM);

        CaseManagementIssue cmIssue = new CaseManagementIssue();
        cmIssue.setId(7L);
        cmIssue.setDemographic_no(1001);
        cmIssue.setIssue(issue);
        cmIssue.setIssue_id(7L);
        cmIssue.setType("doctor");

        Date obsDate = new Date(1_700_000_000_000L);
        Date updDate = new Date(1_700_000_100_000L);
        CaseManagementNote note = new CaseManagementNote();
        note.setId(200L);
        note.setSigned(true);
        note.setRevision("3");
        note.setObservation_date(obsDate);
        note.setUpdate_date(updDate);
        note.setProviderNo("999998");
        note.setProgramName("FAKE Program");
        note.setRoleName("doctor");
        note.setUuid("uuid-200");
        note.setHistory("FAKE prior revision\n----------------History Record----------------\nInitial");
        note.setLocked(true);
        note.setNote("FAKE clinical CPP note body");
        note.setEncounter_type("face to face");
        note.setPosition(2);
        note.setAppointmentNo(88);
        note.setIssues(Set.of(cmIssue));

        List<CaseManagementNoteExt> exts = List.of(
                dateExt(CaseManagementNoteExt.STARTDATE, "2020-01-15"),
                dateExt(CaseManagementNoteExt.RESOLUTIONDATE, "2024-06-30"),
                dateExt(CaseManagementNoteExt.PROCEDUREDATE, "2022-03-10"),
                valExt(CaseManagementNoteExt.AGEATONSET, "40"),
                valExt(CaseManagementNoteExt.TREATMENT, "FAKE treatment"),
                valExt(CaseManagementNoteExt.PROBLEMSTATUS, "Active"),
                valExt(CaseManagementNoteExt.EXPOSUREDETAIL, "FAKE exposure"),
                valExt(CaseManagementNoteExt.RELATIONSHIP, "Sibling"),
                valExt(CaseManagementNoteExt.LIFESTAGE, "A"),
                valExt(CaseManagementNoteExt.HIDECPP, "0"),
                valExt(CaseManagementNoteExt.PROBLEMDESC, "FAKE problem"));

        when(issueDao.findIssueByCode(any(String[].class))).thenReturn(List.of(issue));
        when(noteDao.findNotesByDemographicAndIssueCode(eq(1001), eq(CppCode.toArray())))
                .thenReturn(List.of(note));
        when(noteDao.getActiveNotesByDemographic(eq("1001"), eq(new String[] {"7"})))
                .thenReturn(List.of(note));
        when(cmManager.getExtByNote(200L)).thenReturn(exts);

        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        try (AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext()) {
            ctx.registerBean(CaseManagementManager.class, () -> cmManager);
            ctx.registerBean(CaseManagementNoteDAO.class, () -> noteDao);
            ctx.registerBean(IssueDAO.class, () -> issueDao);
            ctx.register(NoteManager.class);
            ctx.refresh();

            NoteManager manager = ctx.getBean(NoteManager.class);
            List<NoteTo1> allCpp = manager.getCppNotes(loggedInInfo, 1001);
            List<NoteTo1> activeDefault = manager.getActiveCppNotes(loggedInInfo, 1001);
            assertThat(allCpp).hasSize(1);
            assertThat(activeDefault).hasSize(1);

            NoteTo1 dto = allCpp.get(0);
            assertThat(dto.getNoteId()).isEqualTo(200);
            assertThat(dto.getIsSigned()).isTrue();
            assertThat(dto.getRevision()).isEqualTo("3");
            assertThat(dto.getObservationDate()).isEqualTo(obsDate);
            assertThat(dto.getUpdateDate()).isEqualTo(updDate);
            assertThat(dto.getProviderNo()).isEqualTo("999998");
            assertThat(dto.getStatus()).isEqualTo(note.getStatus());
            assertThat(dto.getProgramName()).isEqualTo("FAKE Program");
            assertThat(dto.getRoleName()).isEqualTo("doctor");
            assertThat(dto.getUuid()).isEqualTo("uuid-200");
            assertThat(dto.getHasHistory()).isTrue();
            assertThat(dto.getLocked()).isTrue();
            assertThat(dto.getNote()).isEqualTo("FAKE clinical CPP note body");
            assertThat(dto.getEncounterType()).isEqualTo("face to face");
            assertThat(dto.getPosition()).isEqualTo(2);
            assertThat(dto.getAppointmentNo()).isEqualTo(88);
            assertThat(dto.isCpp()).isTrue();
            assertThat(dto.getSummaryCode()).isEqualTo("MedHistory");
            assertThat(dto.getAssignedIssues()).hasSize(1);

            assertThat(dto.getNoteExt().getStartDate()).isEqualTo("2020-01-15");
            assertThat(dto.getNoteExt().getResolutionDate()).isEqualTo("2024-06-30");
            assertThat(dto.getNoteExt().getProcedureDate()).isEqualTo("2022-03-10");
            assertThat(dto.getNoteExt().getAgeAtOnset()).isEqualTo("40");
            assertThat(dto.getNoteExt().getTreatment()).isEqualTo("FAKE treatment");
            assertThat(dto.getNoteExt().getProblemStatus()).isEqualTo("Active");
            assertThat(dto.getNoteExt().getExposureDetail()).isEqualTo("FAKE exposure");
            assertThat(dto.getNoteExt().getRelationship()).isEqualTo("Sibling");
            assertThat(dto.getNoteExt().getLifeStage()).isEqualTo("A");
            assertThat(dto.getNoteExt().getHideCpp()).isEqualTo("0");
            assertThat(dto.getNoteExt().getProblemDesc()).isEqualTo("FAKE problem");

            assertThat(manager.isCppCode(cmIssue)).isTrue();
            assertThat(manager.isCppCode(null)).isFalse();
            Issue wrongCase = new Issue();
            wrongCase.setCode("medhistory");
            CaseManagementIssue wrongCaseCme = new CaseManagementIssue();
            wrongCaseCme.setIssue(wrongCase);
            assertThat(manager.isCppCode(wrongCaseCme)).isFalse();
        }
    }

    private static CaseManagementNoteExt dateExt(String key, String isoDate) {
        CaseManagementNoteExt ext = new CaseManagementNoteExt();
        ext.setKeyVal(key);
        ext.setDateValue(isoDate);
        return ext;
    }

    private static CaseManagementNoteExt valExt(String key, String value) {
        CaseManagementNoteExt ext = new CaseManagementNoteExt();
        ext.setKeyVal(key);
        ext.setValue(value);
        return ext;
    }
}
