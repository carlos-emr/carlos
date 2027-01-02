/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.managers;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.AdditionalAnswers;
import org.mockito.ArgumentMatcher;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import io.github.carlos_emr.carlos.commn.dao.RBTGroupDao;
import io.github.carlos_emr.carlos.commn.model.RBTGroup;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The changes of a template group in the database, each in its own transaction as in the application. */
@Tag("integration")
@Tag("manager")
@Tag("update")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class RBTGroupManagerIntegrationTest extends CarlosTestBase {

    private static final String GROUP = "FAKE group of two";

    @Autowired
    private RBTGroupDao rows;
    @Autowired
    private PlatformTransactionManager transactions;

    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private RBTGroupDao failing;
    private RBTGroupManager groups;

    @BeforeEach
    void createTheGroup() {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        failing = mock(RBTGroupDao.class, AdditionalAnswers.delegatesTo(rows));
        ProxyFactory proxy = new ProxyFactory(new RBTGroupManager(failing, rights));
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        groups = (RBTGroupManager) proxy.getProxy();
        groups.createGroup(user, GROUP);
    }

    @AfterEach
    void removeTheGroup() {
        rows.deleteByName(GROUP);
    }

    @Test
    void shouldAddAllMarkedTemplates_toTheGroup() {
        groups.addTemplatesToGroup(user, GROUP, List.of(11, 12));

        assertThat(members()).containsExactlyInAnyOrder(0, 11, 12);
    }

    @Test
    void shouldAddNoTemplate_whenOneCannotBeStored() {
        ArgumentMatcher<RBTGroup> second = row -> row != null && row.getTemplateId() == 12;
        doThrow(new IllegalStateException("FAKE failure")).when(failing).persist(argThat(second));

        assertThatThrownBy(() -> groups.addTemplatesToGroup(user, GROUP, List.of(11, 12))).hasMessage("FAKE failure");

        assertThat(members()).containsExactly(0);
    }

    @Test
    void shouldKeepOneRowForEachTemplate_whenItIsAddedOnceMore() {
        groups.addTemplatesToGroup(user, GROUP, List.of(11));

        groups.addTemplatesToGroup(user, GROUP, List.of(11, 12, 12));

        assertThat(members()).containsExactlyInAnyOrder(0, 11, 12);
    }

    @Test
    void shouldNotBringAGroupBack_whenAColleagueHasDeletedIt() {
        groups.delTemplateGroup(user, GROUP);

        assertThatThrownBy(() -> groups.addTemplatesToGroup(user, GROUP, List.of(11)))
                .isInstanceOf(RBTGroupManager.GroupValidationException.class);

        assertThat(members()).isEmpty();
    }

    private List<Integer> members() {
        return rows.getByGroupName(GROUP).stream().map(RBTGroup::getTemplateId).toList();
    }
}
