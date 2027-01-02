/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.encounter.oceanEReferal.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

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
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.EReferAttachment;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.enumerator.CppCode;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.managers.NoteManager;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.model.NoteExtTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.NoteTo1;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Clean-room unit tests for {@link OceanEReferralAttachment2Action} and {@link NoteManager}.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("cleanroom")
@DisplayName("Batch 8b2 OceanEReferralAttachment2Action and NoteManager clean-room tests")
class OceanEReferralAndNoteManagerCleanRoomUnitTest extends CarlosUnitTestBase {

    @Nested
    @DisplayName("OceanEReferralAttachment2Action")
    class OceanEReferralAttachmentTests {

        @Test
        void shouldPersistVerifiedNonFormAttachmentsAndReturnPlainTextId_onAttach() throws Exception {
            SecurityInfoManager sec = mock(SecurityInfoManager.class);
            DocumentAttachmentManager docMgr = mock(DocumentAttachmentManager.class);
            EReferAttachmentDao dao = mock(EReferAttachmentDao.class);
            AttachmentOwnershipService ownership = mock(AttachmentOwnershipService.class);

            LoggedInInfo actor = mock(LoggedInInfo.class);
            when(actor.getLoggedInProviderNo()).thenReturn("999998");
            when(sec.hasPrivilege(eq(actor), eq("_con"), eq(SecurityInfoManager.WRITE), isNull())).thenReturn(true);
            when(sec.hasPrivilege(eq(actor), eq("_con"), eq(SecurityInfoManager.WRITE), eq(1001))).thenReturn(true);
            when(sec.isAllowedAccessToPatientRecord(eq(actor), eq(1001))).thenReturn(true);
            when(ownership.allBelongToDemographic(anyMap(), eq(1001))).thenReturn(true);
            when(dao.saveEntity(any(EReferAttachment.class))).thenAnswer(inv -> {
                EReferAttachment entity = inv.getArgument(0);
                entity.setId(901);
                return entity;
            });

            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/encounter/eRefer");
            req.setParameter("method", "attachOceanEReferralConsult");
            req.setParameter("demographicNo", "1001");
            req.setParameter("documents", "D10|L20|e30|H40|F55|");
            LoggedInInfo.setLoggedInInfoIntoSession(req.getSession(), actor);
            MockHttpServletResponse resp = new MockHttpServletResponse();

            OceanEReferralAttachment2Action action =
                    new OceanEReferralAttachment2Action(sec, docMgr, dao, ownership, mock(PlatformTransactionManager.class));

            try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
                struts.when(ServletActionContext::getRequest).thenReturn(req);
                struts.when(ServletActionContext::getResponse).thenReturn(resp);
                assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            }

            assertThat(resp.getStatus()).isEqualTo(200);
            assertThat(resp.getContentType()).isEqualTo("text/plain; charset=UTF-8");
            assertThat(resp.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
            assertThat(resp.getContentAsString()).isEqualTo("901");

            ArgumentCaptor<EReferAttachment> savedCaptor = ArgumentCaptor.forClass(EReferAttachment.class);
            verify(dao).saveEntity(savedCaptor.capture());
            assertThat(savedCaptor.getValue().getDemographicNo()).isEqualTo(1001);
            assertThat(savedCaptor.getValue().getAttachments()).hasSize(4);
        }

        /** What the consultation form sends before Refer opens Ocean, while an earlier batch of the patient waits. */
        @ParameterizedTest
        @CsvSource({
            "ask, D10|, 409, 0, 0",
            "ask, |, 409, 0, 0",
            "remove, D10|, 200, 1, 1",
            "remove, |, 200, 1, 0",
            ", D10|, 200, 0, 1"})
        void shouldAskOrRemoveTheWaitingBatches_whenANewReferralIsPrepared(
                String waitingBatches, String documents, int status, int archived, int saved) throws Exception {
            SecurityInfoManager sec = mock(SecurityInfoManager.class);
            EReferAttachmentDao dao = mock(EReferAttachmentDao.class);
            AttachmentOwnershipService ownership = mock(AttachmentOwnershipService.class);
            LoggedInInfo actor = mock(LoggedInInfo.class);
            when(sec.hasPrivilege(eq(actor), eq("_con"), eq(SecurityInfoManager.WRITE), isNull())).thenReturn(true);
            when(sec.hasPrivilege(eq(actor), eq("_con"), eq(SecurityInfoManager.WRITE), eq(1001))).thenReturn(true);
            when(sec.isAllowedAccessToPatientRecord(eq(actor), eq(1001))).thenReturn(true);
            when(ownership.allBelongToDemographic(anyMap(), eq(1001))).thenReturn(true);
            when(dao.getRecentByDemographic(eq(1001), any())).thenReturn(new EReferAttachment(1001));

            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/encounter/eRefer");
            req.setParameter("method", "attachOceanEReferralConsult");
            req.setParameter("demographicNo", "1001");
            req.setParameter("documents", documents);
            if (waitingBatches != null) {
                req.setParameter("waitingBatches", waitingBatches);
            }
            LoggedInInfo.setLoggedInInfoIntoSession(req.getSession(), actor);
            MockHttpServletResponse resp = new MockHttpServletResponse();

            try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
                struts.when(ServletActionContext::getRequest).thenReturn(req);
                struts.when(ServletActionContext::getResponse).thenReturn(resp);
                assertThat(new OceanEReferralAttachment2Action(
                        sec, mock(DocumentAttachmentManager.class), dao, ownership,
                        mock(PlatformTransactionManager.class)).execute())
                        .isEqualTo(ActionSupport.NONE);
            }

            assertThat(resp.getStatus()).isEqualTo(status);
            verify(dao, times(archived)).archiveWaiting(eq(1001), any());
            verify(dao, times(saved)).saveEntity(any(EReferAttachment.class));
        }

        /** The consultation form names the source of a lab, because labs of several sources can share a number. */
        @ParameterizedTest
        @CsvSource({
            "D10|LHL7:20|, 200, 1",
            "LHL7:20|L20|LHL7:20|, 200, 1",
            "D10|LMDS:20|, 403, 0",
            "LHL7:20|LCML:20|, 403, 0",
            "LUNRESOLVED:20|, 403, 0"})
        void shouldQueueOnlyHl7Labs_whenTheirSourceIsNamed(String documents, int status, int saved) throws Exception {
            SecurityInfoManager sec = mock(SecurityInfoManager.class);
            EReferAttachmentDao dao = mock(EReferAttachmentDao.class);
            AttachmentOwnershipService ownership = mock(AttachmentOwnershipService.class);
            LoggedInInfo actor = mock(LoggedInInfo.class);
            when(sec.hasPrivilege(eq(actor), eq("_con"), eq(SecurityInfoManager.WRITE), isNull())).thenReturn(true);
            when(sec.hasPrivilege(eq(actor), eq("_con"), eq(SecurityInfoManager.WRITE), eq(1001))).thenReturn(true);
            when(sec.isAllowedAccessToPatientRecord(eq(actor), eq(1001))).thenReturn(true);
            when(ownership.allBelongToDemographic(anyMap(), eq(1001))).thenReturn(true);
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/encounter/eRefer");
            req.addPreferredLocale(java.util.Locale.FRENCH);
            req.setParameter("method", "attachOceanEReferralConsult");
            req.setParameter("demographicNo", "1001");
            req.setParameter("documents", documents);
            req.setParameter("waitingBatches", "remove");
            LoggedInInfo.setLoggedInInfoIntoSession(req.getSession(), actor);
            MockHttpServletResponse resp = new MockHttpServletResponse();

            try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
                struts.when(ServletActionContext::getRequest).thenReturn(req);
                struts.when(ServletActionContext::getResponse).thenReturn(resp);
                new OceanEReferralAttachment2Action(sec, mock(DocumentAttachmentManager.class), dao, ownership,
                        mock(PlatformTransactionManager.class)).execute();
            }

            assertThat(resp.getStatus()).isEqualTo(status);
            ArgumentCaptor<EReferAttachment> batch = ArgumentCaptor.forClass(EReferAttachment.class);
            verify(dao, times(saved)).saveEntity(batch.capture());
            if (saved == 1) {
                assertThat(batch.getValue().getAttachments())
                        .filteredOn(item -> "L".equals(item.getLabType()))
                        .extracting(io.github.carlos_emr.carlos.commn.model.EReferAttachmentData::getLabId)
                        .containsExactly(20);
            } else {
                verifyNoInteractions(dao);
                assertThat(resp.getContentType()).isEqualTo("text/plain; charset=UTF-8");
                assertThat(resp.getContentAsString()).contains("sans la mention HL7");
            }
        }

        @ParameterizedTest
        @CsvSource({"false", "true"})
        void shouldRecordTheBatches_inTheTransactionThatQueuesThem(boolean auditFails) throws Exception {
            SecurityInfoManager sec = mock(SecurityInfoManager.class);
            EReferAttachmentDao dao = mock(EReferAttachmentDao.class);
            AttachmentOwnershipService ownership = mock(AttachmentOwnershipService.class);
            PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
            LoggedInInfo actor = mock(LoggedInInfo.class);
            when(sec.hasPrivilege(eq(actor), eq("_con"), eq(SecurityInfoManager.WRITE), any())).thenReturn(true);
            when(sec.hasPrivilege(eq(actor), eq("_con"), eq(SecurityInfoManager.WRITE), eq(1001))).thenReturn(true);
            when(sec.isAllowedAccessToPatientRecord(actor, 1001)).thenReturn(true);
            when(ownership.allBelongToDemographic(anyMap(), eq(1001))).thenReturn(true);
            when(dao.archiveWaiting(eq(1001), any())).thenReturn(2);
            when(dao.saveEntity(any(EReferAttachment.class))).thenAnswer(inv -> {
                EReferAttachment entity = inv.getArgument(0);
                entity.setId(903);
                return entity;
            });
            MockedStatic.Verification queued = () -> LogAction.addLogStrict(
                    actor, "add", "eReferral attachments", "903", "1001", "queued for Ocean: D10, L20, H40");
            if (auditFails) {
                logActionMock.when(queued).thenThrow(new IllegalStateException("audit unavailable"));
            }
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/encounter/eRefer");
            req.setParameter("method", "attachOceanEReferralConsult");
            req.setParameter("demographicNo", "1001");
            req.setParameter("documents", "D10|L20|H40|");
            req.setParameter("waitingBatches", "remove");
            LoggedInInfo.setLoggedInInfoIntoSession(req.getSession(), actor);
            MockHttpServletResponse resp = new MockHttpServletResponse();

            try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
                struts.when(ServletActionContext::getRequest).thenReturn(req);
                struts.when(ServletActionContext::getResponse).thenReturn(resp);
                var action = new OceanEReferralAttachment2Action(
                        sec, mock(DocumentAttachmentManager.class), dao, ownership, transactions);
                if (auditFails) {
                    assertThatThrownBy(action::execute).hasMessage("audit unavailable");
                } else {
                    action.execute();
                }
            }

            logActionMock.verify(queued);
            logActionMock.verify(() -> LogAction.addLogStrict(
                    actor, "archive", "eReferral attachments", null, "1001", "waiting batches removed: 2"));
            var order = inOrder(transactions, dao);
            order.verify(transactions).getTransaction(any());
            order.verify(dao).archiveWaiting(eq(1001), any());
            order.verify(dao).saveEntity(any(EReferAttachment.class));
            if (auditFails) {
                order.verify(transactions).rollback(any());
                assertThat(resp.getContentAsString()).isEmpty();
            } else {
                order.verify(transactions).commit(any());
                assertThat(resp.getContentAsString()).isEqualTo("903");
            }
        }

        @Test
        void shouldDeduplicateRepeatedAttachmentTokensPreservingFirstSeenOrder_onAttach() throws Exception {
            SecurityInfoManager sec = mock(SecurityInfoManager.class);
            DocumentAttachmentManager docMgr = mock(DocumentAttachmentManager.class);
            EReferAttachmentDao dao = mock(EReferAttachmentDao.class);
            AttachmentOwnershipService ownership = mock(AttachmentOwnershipService.class);

            LoggedInInfo actor = mock(LoggedInInfo.class);
            when(actor.getLoggedInProviderNo()).thenReturn("999998");
            when(sec.hasPrivilege(eq(actor), eq("_con"), eq(SecurityInfoManager.WRITE), isNull())).thenReturn(true);
            when(sec.hasPrivilege(eq(actor), eq("_con"), eq(SecurityInfoManager.WRITE), eq(1001))).thenReturn(true);
            when(sec.isAllowedAccessToPatientRecord(eq(actor), eq(1001))).thenReturn(true);
            when(ownership.allBelongToDemographic(anyMap(), eq(1001))).thenReturn(true);
            when(dao.saveEntity(any(EReferAttachment.class))).thenAnswer(inv -> {
                EReferAttachment entity = inv.getArgument(0);
                entity.setId(902);
                return entity;
            });

            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/encounter/eRefer");
            req.setParameter("method", "attachOceanEReferralConsult");
            req.setParameter("demographicNo", "1001");
            req.setParameter("documents", "D10|D10|L20|D11|L20");
            LoggedInInfo.setLoggedInInfoIntoSession(req.getSession(), actor);
            MockHttpServletResponse resp = new MockHttpServletResponse();

            OceanEReferralAttachment2Action action =
                    new OceanEReferralAttachment2Action(sec, docMgr, dao, ownership, mock(PlatformTransactionManager.class));

            try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
                struts.when(ServletActionContext::getRequest).thenReturn(req);
                struts.when(ServletActionContext::getResponse).thenReturn(resp);
                assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            }

            assertThat(resp.getStatus()).isEqualTo(200);
            ArgumentCaptor<EReferAttachment> savedCaptor = ArgumentCaptor.forClass(EReferAttachment.class);
            verify(dao).saveEntity(savedCaptor.capture());
            assertThat(savedCaptor.getValue().getAttachments()).hasSize(3);
            assertThat(savedCaptor.getValue().getAttachments())
                    .extracting(io.github.carlos_emr.carlos.commn.model.EReferAttachmentData::getLabId)
                    .containsExactly(10, 20, 11);
        }

        @Test
        void shouldRejectMalformedAndOverflowingFormTokensWithBare400_onAttach() throws Exception {
            SecurityInfoManager sec = mock(SecurityInfoManager.class);
            DocumentAttachmentManager docMgr = mock(DocumentAttachmentManager.class);
            EReferAttachmentDao dao = mock(EReferAttachmentDao.class);
            AttachmentOwnershipService ownership = mock(AttachmentOwnershipService.class);

            LoggedInInfo actor = mock(LoggedInInfo.class);
            when(sec.hasPrivilege(eq(actor), eq("_con"), eq(SecurityInfoManager.WRITE), isNull())).thenReturn(true);

            for (String badDocs : List.of("X12", "D-1", "F9999999999", "D12|badtoken",
                    "DHL7:12", "LHL7:", "L:12", "LHL7:12:13", "LHL7:9999999999")) {
                MockHttpServletRequest req = new MockHttpServletRequest("POST", "/encounter/eRefer");
                req.setParameter("method", "attachOceanEReferralConsult");
                req.setParameter("demographicNo", "1001");
                req.setParameter("documents", badDocs);
                LoggedInInfo.setLoggedInInfoIntoSession(req.getSession(), actor);
                MockHttpServletResponse resp = new MockHttpServletResponse();

                OceanEReferralAttachment2Action action =
                        new OceanEReferralAttachment2Action(sec, docMgr, dao, ownership, mock(PlatformTransactionManager.class));

                try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
                    struts.when(ServletActionContext::getRequest).thenReturn(req);
                    struts.when(ServletActionContext::getResponse).thenReturn(resp);
                    assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
                }

                assertThat(resp.getStatus()).as("documents=%s", badDocs).isEqualTo(400);
                assertThat(resp.getContentLength()).isZero();
                assertThat(resp.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
            }

            verifyNoInteractions(dao, ownership, docMgr);
        }

        @Test
        void shouldReturnBare403AndWriteNothing_whenOwnershipCheckFailsOnAttach() throws Exception {
            SecurityInfoManager sec = mock(SecurityInfoManager.class);
            DocumentAttachmentManager docMgr = mock(DocumentAttachmentManager.class);
            EReferAttachmentDao dao = mock(EReferAttachmentDao.class);
            AttachmentOwnershipService ownership = mock(AttachmentOwnershipService.class);

            LoggedInInfo actor = mock(LoggedInInfo.class);
            when(sec.hasPrivilege(eq(actor), eq("_con"), eq(SecurityInfoManager.WRITE), isNull())).thenReturn(true);
            when(sec.hasPrivilege(eq(actor), eq("_con"), eq(SecurityInfoManager.WRITE), eq(1001))).thenReturn(true);
            when(sec.isAllowedAccessToPatientRecord(eq(actor), eq(1001))).thenReturn(true);
            when(ownership.allBelongToDemographic(anyMap(), eq(1001))).thenReturn(false);

            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/encounter/eRefer");
            req.setParameter("method", "attachOceanEReferralConsult");
            req.setParameter("demographicNo", "1001");
            req.setParameter("documents", "D99");
            LoggedInInfo.setLoggedInInfoIntoSession(req.getSession(), actor);
            MockHttpServletResponse resp = new MockHttpServletResponse();

            OceanEReferralAttachment2Action action =
                    new OceanEReferralAttachment2Action(sec, docMgr, dao, ownership, mock(PlatformTransactionManager.class));

            try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
                struts.when(ServletActionContext::getRequest).thenReturn(req);
                struts.when(ServletActionContext::getResponse).thenReturn(resp);
                assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            }

            assertThat(resp.getStatus()).isEqualTo(403);
            assertThat(resp.getContentLength()).isZero();
            assertThat(resp.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
            verifyNoInteractions(dao);
        }

        @Test
        void shouldVerifyUpFrontAndAttachAllFourTypes_onEdit() throws Exception {
            SecurityInfoManager sec = mock(SecurityInfoManager.class);
            DocumentAttachmentManager docMgr = mock(DocumentAttachmentManager.class);
            EReferAttachmentDao dao = mock(EReferAttachmentDao.class);
            AttachmentOwnershipService ownership = mock(AttachmentOwnershipService.class);
            PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);

            LoggedInInfo actor = mock(LoggedInInfo.class);
            when(actor.getLoggedInProviderNo()).thenReturn("999998");
            when(sec.hasPrivilege(eq(actor), eq("_con"), eq(SecurityInfoManager.WRITE), isNull())).thenReturn(true);
            when(sec.hasPrivilege(eq(actor), eq("_con"), eq(SecurityInfoManager.WRITE), eq(1001))).thenReturn(true);
            when(sec.isAllowedAccessToPatientRecord(eq(actor), eq(1001))).thenReturn(true);
            when(ownership.consultationRequestBelongsToDemographic(77, 1001)).thenReturn(true);

            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/encounter/eRefer");
            req.setParameter("method", "editOceanEReferralConsult");
            req.setParameter("demographicNo", "1001");
            req.setParameter("requestId", "77");
            req.setParameter("documents", "D11|L22|LHL7:23|H33|F44");
            LoggedInInfo.setLoggedInInfoIntoSession(req.getSession(), actor);
            MockHttpServletResponse resp = new MockHttpServletResponse();

            OceanEReferralAttachment2Action action =
                    new OceanEReferralAttachment2Action(sec, docMgr, dao, ownership, transactions);

            try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
                struts.when(ServletActionContext::getRequest).thenReturn(req);
                struts.when(ServletActionContext::getResponse).thenReturn(resp);
                assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            }

            @SuppressWarnings("unchecked")
            ArgumentCaptor<Map<DocumentType, String[]>> mapCaptor = ArgumentCaptor.forClass(Map.class);
            verify(docMgr).verifyConsultAttachments(eq(actor), eq(77), eq(1001), mapCaptor.capture(), eq(Boolean.TRUE));
            Map<DocumentType, String[]> verified = mapCaptor.getValue();
            assertThat(verified.keySet())
                    .containsExactlyInAnyOrder(DocumentType.DOC, DocumentType.LAB, DocumentType.EFORM, DocumentType.HRM);
            assertThat(verified.get(DocumentType.DOC)).containsExactly("11");
            assertThat(verified.get(DocumentType.LAB)).containsExactly("22", "HL7:23");
            assertThat(verified.get(DocumentType.EFORM)).isEmpty();
            assertThat(verified.get(DocumentType.HRM)).containsExactly("33");

            // eForms first: attaching them locks the patient, which every writer locks before a consultation.
            var writes = inOrder(docMgr, transactions);
            writes.verify(transactions).getTransaction(any());
            writes.verify(docMgr).attachToConsult(eq(actor), eq(DocumentType.EFORM), eq(new String[0]), eq("999998"), eq(77), eq(1001), eq(Boolean.TRUE));
            writes.verify(docMgr).attachToConsult(eq(actor), eq(DocumentType.DOC), eq(new String[] {"11"}), eq("999998"), eq(77), eq(1001), eq(Boolean.TRUE));
            writes.verify(docMgr).attachToConsult(eq(actor), eq(DocumentType.LAB), eq(new String[] {"22", "HL7:23"}), eq("999998"), eq(77), eq(1001), eq(Boolean.TRUE));
            writes.verify(docMgr).attachToConsult(eq(actor), eq(DocumentType.HRM), eq(new String[] {"33"}), eq("999998"), eq(77), eq(1001), eq(Boolean.TRUE));
            writes.verify(transactions).commit(any());
        }

        @Test
        void shouldAnswer403WithTheReasonAndWriteNothing_whenVerifyConsultAttachmentsThrowsSecurityException() throws Exception {
            SecurityInfoManager sec = mock(SecurityInfoManager.class);
            DocumentAttachmentManager docMgr = mock(DocumentAttachmentManager.class);
            EReferAttachmentDao dao = mock(EReferAttachmentDao.class);
            AttachmentOwnershipService ownership = mock(AttachmentOwnershipService.class);

            LoggedInInfo actor = mock(LoggedInInfo.class);
            when(sec.hasPrivilege(eq(actor), eq("_con"), eq(SecurityInfoManager.WRITE), isNull())).thenReturn(true);
            when(sec.hasPrivilege(eq(actor), eq("_con"), eq(SecurityInfoManager.WRITE), eq(1001))).thenReturn(true);
            when(sec.isAllowedAccessToPatientRecord(eq(actor), eq(1001))).thenReturn(true);
            when(ownership.consultationRequestBelongsToDemographic(77, 1001)).thenReturn(true);
            doThrow(new SecurityException("foreign attachment"))
                    .when(docMgr).verifyConsultAttachments(eq(actor), eq(77), eq(1001), anyMap(), eq(Boolean.TRUE));

            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/encounter/eRefer");
            req.setParameter("method", "editOceanEReferralConsult");
            req.setParameter("demographicNo", "1001");
            req.setParameter("requestId", "77");
            req.setParameter("documents", "D11");
            LoggedInInfo.setLoggedInInfoIntoSession(req.getSession(), actor);
            MockHttpServletResponse resp = new MockHttpServletResponse();

            OceanEReferralAttachment2Action action =
                    new OceanEReferralAttachment2Action(sec, docMgr, dao, ownership, mock(PlatformTransactionManager.class));

            try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
                struts.when(ServletActionContext::getRequest).thenReturn(req);
                struts.when(ServletActionContext::getResponse).thenReturn(resp);
                assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            }

            assertThat(resp.getStatus()).isEqualTo(403);
            assertThat(resp.getContentType()).isEqualTo("text/plain; charset=UTF-8");
            assertThat(resp.getContentAsString()).startsWith("Nothing was saved or sent to Ocean.")
                    .doesNotContain("foreign attachment");
            assertThat(resp.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
            verify(docMgr, never()).attachToConsult(any(), any(), any(), any(), any(), any(), any());
        }

        @Test
        void shouldThrowSecurityException_whenPatientAccessDeniedOnAttach() {
            SecurityInfoManager sec = mock(SecurityInfoManager.class);
            DocumentAttachmentManager docMgr = mock(DocumentAttachmentManager.class);
            EReferAttachmentDao dao = mock(EReferAttachmentDao.class);
            AttachmentOwnershipService ownership = mock(AttachmentOwnershipService.class);

            LoggedInInfo actor = mock(LoggedInInfo.class);
            when(sec.hasPrivilege(eq(actor), eq("_con"), eq(SecurityInfoManager.WRITE), isNull())).thenReturn(true);
            when(sec.hasPrivilege(eq(actor), eq("_con"), eq(SecurityInfoManager.WRITE), eq(1001))).thenReturn(true);
            when(sec.isAllowedAccessToPatientRecord(eq(actor), eq(1001))).thenReturn(false);

            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/encounter/eRefer");
            req.setParameter("method", "attachOceanEReferralConsult");
            req.setParameter("demographicNo", "1001");
            req.setParameter("documents", "D10");
            LoggedInInfo.setLoggedInInfoIntoSession(req.getSession(), actor);
            MockHttpServletResponse resp = new MockHttpServletResponse();

            OceanEReferralAttachment2Action action =
                    new OceanEReferralAttachment2Action(sec, docMgr, dao, ownership, mock(PlatformTransactionManager.class));

            try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
                struts.when(ServletActionContext::getRequest).thenReturn(req);
                struts.when(ServletActionContext::getResponse).thenReturn(resp);
                assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
            }
            verifyNoInteractions(dao, ownership);
        }
    }

    @Nested
    @DisplayName("NoteManager")
    class NoteManagerTests {

        @Test
        void shouldConvertAll18CoreFieldsAndAll11Extensions_inNoteManager() {
            registerMock(CaseManagementNoteLinkDAO.class, mock(CaseManagementNoteLinkDAO.class));
            registerMock(ProgramProviderDAO.class, mock(ProgramProviderDAO.class));
            registerMock(ProgramAccessDAO.class, mock(ProgramAccessDAO.class));
            registerMock(RoleProgramAccessDAO.class, mock(RoleProgramAccessDAO.class));
            registerMock(PartialDateDao.class, mock(PartialDateDao.class));

            CaseManagementManager cmMgr = mock(CaseManagementManager.class);
            CaseManagementNoteDAO noteDao = mock(CaseManagementNoteDAO.class);
            IssueDAO issueDao = mock(IssueDAO.class);

            Provider provider = new Provider();
            provider.setProviderNo("999998");
            provider.setFirstName("FAKE");
            provider.setLastName("Clinician");

            Issue cppIssue = new Issue();
            cppIssue.setId(10L);
            cppIssue.setCode("MedHistory");
            cppIssue.setDescription("Medical History");
            cppIssue.setRole("doctor");
            cppIssue.setType(Issue.SYSTEM);

            Issue nonCppIssue = new Issue();
            nonCppIssue.setId(11L);
            nonCppIssue.setCode("CustomCode");
            nonCppIssue.setDescription("Custom");
            nonCppIssue.setRole("doctor");
            nonCppIssue.setType("user");

            CaseManagementIssue cmCpp = new CaseManagementIssue();
            cmCpp.setId(10L);
            cmCpp.setDemographic_no(1001);
            cmCpp.setIssue(cppIssue);
            cmCpp.setIssue_id(10L);
            cmCpp.setType("doctor");

            CaseManagementIssue cmCustom = new CaseManagementIssue();
            cmCustom.setId(11L);
            cmCustom.setDemographic_no(1001);
            cmCustom.setIssue(nonCppIssue);
            cmCustom.setIssue_id(11L);
            cmCustom.setType("doctor");

            Set<CaseManagementIssue> orderedIssues = new LinkedHashSet<>();
            orderedIssues.add(cmCpp);
            orderedIssues.add(cmCustom);

            Date obsDate = new Date(1700000000000L);
            Date updDate = new Date(1700003600000L);

            CaseManagementNote note = new CaseManagementNote();
            note.setId(501L);
            note.setAppointmentNo(12);
            note.setEncounter_type("face to face encounter with client");
            note.setHistory("prior\n----------------History Record----------------\nnext");
            note.setSigned(true);
            note.setLocked(true);
            note.setNote("FAKE clinical CPP summary");
            note.setObservation_date(obsDate);
            note.setPosition(3);
            note.setProgramName("OSCAR");
            note.setProvider(provider);
            note.setProviderNo("999998");
            note.setRevision("2");
            note.setRoleName("doctor");
            note.setUpdate_date(updDate);
            note.setUuid("uuid-501");
            note.setIssues(orderedIssues);

            List<CaseManagementNoteExt> exts = List.of(
                    valExt(CaseManagementNoteExt.AGEATONSET, "45"),
                    valExt(CaseManagementNoteExt.EXPOSUREDETAIL, "FAKE exposure"),
                    valExt(CaseManagementNoteExt.HIDECPP, "0"),
                    valExt(CaseManagementNoteExt.LIFESTAGE, "A"),
                    valExt(CaseManagementNoteExt.PROBLEMDESC, "FAKE condition"),
                    valExt(CaseManagementNoteExt.PROBLEMSTATUS, "Active"),
                    dateExt(CaseManagementNoteExt.PROCEDUREDATE, "2026-01-15"),
                    valExt(CaseManagementNoteExt.RELATIONSHIP, "Sibling"),
                    dateExt(CaseManagementNoteExt.RESOLUTIONDATE, "2026-06-30"),
                    dateExt(CaseManagementNoteExt.STARTDATE, "2025-03-01"),
                    valExt(CaseManagementNoteExt.TREATMENT, "FAKE therapy"));

            when(cmMgr.getExtByNote(501L)).thenReturn(exts);
            when(noteDao.findNotesByDemographicAndIssueCode(eq(1001), eq(CppCode.toArray())))
                    .thenReturn(List.of(note));
            when(issueDao.findIssueByCode(eq(CppCode.toArray()))).thenReturn(List.of(cppIssue));
            when(noteDao.getActiveNotesByDemographic(eq("1001"), eq(new String[] {"10"})))
                    .thenReturn(List.of(note));

            LoggedInInfo actor = mock(LoggedInInfo.class);
            try (AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext()) {
                ctx.registerBean(CaseManagementManager.class, () -> cmMgr);
                ctx.registerBean(CaseManagementNoteDAO.class, () -> noteDao);
                ctx.registerBean(IssueDAO.class, () -> issueDao);
                ctx.register(NoteManager.class);
                ctx.refresh();

                NoteManager manager = ctx.getBean(NoteManager.class);
                assertThat(manager.isCppCode(cmCpp)).isTrue();
                assertThat(manager.isCppCode(cmCustom)).isFalse();
                assertThat(manager.isCppCode(null)).isFalse();

                assertThat(manager.getCppNotes(actor, 1001)).isEmpty();
                assertThat(manager.getActiveCppNotes(actor, 1001)).isEmpty();
                note.setLocked(false);
                List<NoteTo1> allCpp = manager.getCppNotes(actor, 1001);
                assertThat(allCpp).hasSize(1);

                List<NoteTo1> activeDefault = manager.getActiveCppNotes(actor, 1001);
                assertThat(activeDefault).hasSize(1);

                NoteTo1 dto = activeDefault.get(0);
                assertThat(dto.getAppointmentNo()).isEqualTo(12);
                assertThat(dto.getEncounterType()).isEqualTo("face to face encounter with client");
                assertThat(dto.getHasHistory()).isTrue();
                assertThat(dto.getIsSigned()).isTrue();
                assertThat(dto.getLocked()).isFalse();
                assertThat(dto.getNote()).isEqualTo("FAKE clinical CPP summary");
                assertThat(dto.getNoteId()).isEqualTo(501);
                assertThat(dto.getObservationDate()).isEqualTo(obsDate);
                assertThat(dto.getPosition()).isEqualTo(3);
                assertThat(dto.getProgramName()).isEqualTo("OSCAR");
                assertThat(dto.getProviderName()).isEqualTo("Clinician, FAKE");
                assertThat(dto.getProviderNo()).isEqualTo("999998");
                assertThat(dto.getRevision()).isEqualTo("2");
                assertThat(dto.getRoleName()).isEqualTo("doctor");
                assertThat(dto.isRxAnnotation()).isFalse();
                assertThat(dto.getStatus()).isEqualTo("Signed");
                assertThat(dto.getUpdateDate()).isEqualTo(updDate);
                assertThat(dto.getUuid()).isEqualTo("uuid-501");
                assertThat(dto.isCpp()).isTrue();
                assertThat(dto.getSummaryCode()).isEqualTo("MedHistory, CustomCode");
                assertThat(dto.getAssignedIssues()).hasSize(2);

                NoteExtTo1 extDto = dto.getNoteExt();
                assertThat(extDto).isNotNull();
                assertThat(extDto.getNoteId()).isEqualTo(501L);
                assertThat(extDto.getAgeAtOnset()).isEqualTo("45");
                assertThat(extDto.getExposureDetail()).isEqualTo("FAKE exposure");
                assertThat(extDto.getHideCpp()).isEqualTo("0");
                assertThat(extDto.getLifeStage()).isEqualTo("A");
                assertThat(extDto.getProblemDesc()).isEqualTo("FAKE condition");
                assertThat(extDto.getProblemStatus()).isEqualTo("Active");
                assertThat(extDto.getProcedureDate()).isEqualTo("2026-01-15");
                assertThat(extDto.getRelationship()).isEqualTo("Sibling");
                assertThat(extDto.getResolutionDate()).isEqualTo("2026-06-30");
                assertThat(extDto.getStartDate()).isEqualTo("2025-03-01");
                assertThat(extDto.getTreatment()).isEqualTo("FAKE therapy");

                CaseManagementNote noIssueNote = new CaseManagementNote();
                noIssueNote.setId(502L);
                noIssueNote.setNote("FAKE Note without issues");
                noIssueNote.setIssues(null);
                when(cmMgr.getExtByNote(502L)).thenReturn(List.of());
                NoteTo1 noIssueDto = manager.convertNote(actor, noIssueNote);
                assertThat(noIssueDto.getSummaryCode()).isEqualTo("");

                noIssueNote.setIssues(Set.of());
                NoteTo1 emptyIssueDto = manager.convertNote(actor, noIssueNote);
                assertThat(emptyIssueDto.getSummaryCode()).isEqualTo("");
            }
        }

        private CaseManagementNoteExt valExt(String key, String value) {
            CaseManagementNoteExt ext = new CaseManagementNoteExt();
            ext.setNoteId(501L);
            ext.setKeyVal(key);
            ext.setValue(value);
            return ext;
        }

        private CaseManagementNoteExt dateExt(String key, String dateStr) {
            CaseManagementNoteExt ext = new CaseManagementNoteExt();
            ext.setNoteId(501L);
            ext.setKeyVal(key);
            ext.setDateValue(dateStr);
            return ext;
        }
    }
}
