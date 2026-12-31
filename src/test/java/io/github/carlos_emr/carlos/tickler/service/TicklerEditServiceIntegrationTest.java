/*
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
package io.github.carlos_emr.carlos.tickler.service;

import java.util.Date;
import java.util.List;
import java.util.Map;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.TicklerCommentDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerUpdateDao;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.TicklerComment;
import io.github.carlos_emr.carlos.commn.model.TicklerUpdate;
import io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManagerImpl;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.test.support.IntegrationTestSeedService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** One form of a tickler is stored wholly or not at all. */
@DisplayName("Storing the form of a tickler")
@Tag("integration")
@Tag("tickler")
@Tag("update")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class TicklerEditServiceIntegrationTest extends CarlosTestBase {

    /** Both are stored for this test alone: a tickler refers to its patient and to the provider that it is assigned to. */
    private static final int PATIENT = 990_142;
    private static final String PROVIDER = "990142";

    @Autowired
    private TicklerDao ticklers;
    @Autowired
    private TicklerCommentDao comments;
    @Autowired
    private TicklerUpdateDao history;
    @Autowired
    private PlatformTransactionManager transactions;
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entities;

    private final TicklerAttachmentService attachments = mock(TicklerAttachmentService.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private MockedStatic<LogAction> audit;
    private Integer id;

    @BeforeEach
    void storeATickler() {
        audit = mockStatic(LogAction.class);
        when(user.getLoggedInProviderNo()).thenReturn(PROVIDER);
        // What the attachments write belongs to the same change; a row of the history stands for it.
        doAnswer(call -> {
            TicklerUpdate written = new TicklerUpdate();
            written.setTicklerNo(id);
            written.setProviderNo(PROVIDER);
            written.setUpdateDate(new Date());
            history.persist(written);
            return null;
        }).when(attachments).syncAttachments(any(), any(), any(), any());
        Tickler tickler = new Tickler();
        tickler.setDemographicNo(PATIENT);
        tickler.setCreator(PROVIDER);
        tickler.setTaskAssignedTo(PROVIDER);
        tickler.setMessage("FAKE tickler");
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            IntegrationTestSeedService.ensureProviderExists(entities, PROVIDER);
            IntegrationTestSeedService.ensureDemographicExists(entities, PATIENT);
            ticklers.persist(tickler);
        });
        id = tickler.getId();
    }

    @AfterEach
    void removeTheTickler() {
        audit.close();
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            entities.createQuery("delete from TicklerComment c where c.ticklerNo = :id").setParameter("id", id).executeUpdate();
            entities.createQuery("delete from TicklerUpdate u where u.ticklerNo = :id").setParameter("id", id).executeUpdate();
            entities.createQuery("delete from Tickler t where t.id = :id").setParameter("id", id).executeUpdate();
            entities.createQuery("delete from Demographic d where d.demographicNo = :number").setParameter("number", PATIENT)
                    .executeUpdate();
            entities.createQuery("delete from Provider p where p.providerNo = :number").setParameter("number", PROVIDER)
                    .executeUpdate();
        });
    }

    @Test
    void shouldStoreEverything_whenNothingFails() {
        service(comments).edit(user, completeWithComment());

        assertThat(storedStatus()).isEqualTo(Tickler.STATUS.C);
        assertThat(storedComments()).extracting(TicklerComment::getMessage).containsExactly("FAKE comment");
        // The attachments, the original state and the change.
        assertThat(rowsOfHistory()).isEqualTo(3);
    }

    @Test
    void shouldStoreNothing_whenTheCommentCannotBeStored() {
        TicklerCommentDao failing = mock(TicklerCommentDao.class);
        doThrow(new DataAccessResourceFailureException("Unavailable")).when(failing).persist(any());

        assertThatThrownBy(() -> service(failing).edit(user, completeWithComment()))
                .isInstanceOf(DataAccessResourceFailureException.class);

        assertNothingStored();
    }

    /** The attachments are written first. A tickler that nobody is to do is refused only after them. */
    @Test
    void shouldTakeTheAttachmentsBack_whenTheTicklerIsRefusedAfterThem() {
        var assignedToNobody = new TicklerEditCommand(id, Tickler.STATUS.C, Tickler.PRIORITY.Normal, "", new Date(),
                "FAKE comment", null, Map.of(), null);

        assertThatThrownBy(() -> service(comments).edit(user, assignedToNobody))
                .isInstanceOfSatisfying(TicklerEditRefusedException.class, refused -> assertThat(refused.getReason())
                        .isEqualTo(TicklerEditRefusedException.Reason.UNUSABLE));

        verify(attachments).syncAttachments(any(), any(), any(), any());
        assertNothingStored();
    }

    @Test
    void shouldStoreNothing_whenTheAttachmentsAreRefusedHalfway() {
        doAnswer(call -> {
            TicklerUpdate written = new TicklerUpdate();
            written.setTicklerNo(id);
            written.setProviderNo(PROVIDER);
            written.setUpdateDate(new Date());
            history.persist(written);
            throw new SecurityException("doc attachment does not belong to the patient");
        }).when(attachments).syncAttachments(any(), any(), any(), any());

        assertThatThrownBy(() -> service(comments).edit(user, completeWithComment()))
                .isInstanceOfSatisfying(TicklerEditRefusedException.class, refused -> assertThat(refused.getReason())
                        .isEqualTo(TicklerEditRefusedException.Reason.ATTACHMENTS));

        assertNothingStored();
    }

    private void assertNothingStored() {
        assertThat(storedStatus()).isEqualTo(Tickler.STATUS.A);
        assertThat(storedComments()).isEmpty();
        assertThat(rowsOfHistory()).isZero();
    }

    private TicklerEditCommand completeWithComment() {
        return new TicklerEditCommand(id, Tickler.STATUS.C, Tickler.PRIORITY.Normal, PROVIDER, new Date(), "FAKE comment", null,
                Map.of(), null);
    }

    private Tickler.STATUS storedStatus() {
        return new TransactionTemplate(transactions).execute(status -> entities.find(Tickler.class, id).getStatus());
    }

    private List<TicklerComment> storedComments() {
        return new TransactionTemplate(transactions).execute(status -> entities
                .createQuery("select c from TicklerComment c where c.ticklerNo = :id", TicklerComment.class)
                .setParameter("id", id).getResultList());
    }

    private long rowsOfHistory() {
        return new TransactionTemplate(transactions).execute(status -> entities
                .createQuery("select count(u) from TicklerUpdate u where u.ticklerNo = :id", Long.class)
                .setParameter("id", id).getSingleResult());
    }

    /** The service with the transaction that its annotation asks for. */
    private TicklerEditService service(TicklerCommentDao commentDao) {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        when(rights.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        TicklerManagerImpl manager = new TicklerManagerImpl();
        ReflectionTestUtils.setField(manager, "ticklerDao", ticklers);
        ReflectionTestUtils.setField(manager, "ticklerUpdateDao", history);
        ReflectionTestUtils.setField(manager, "ticklerCommentDao", commentDao);
        ReflectionTestUtils.setField(manager, "securityInfoManager", rights);
        ProxyFactory proxy = new ProxyFactory(new TicklerEditService(manager, rights, attachments));
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return (TicklerEditService) proxy.getProxy();
    }
}
