/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.service;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.AdditionalAnswers;
import org.mockito.MockedStatic;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.admin.service.GroupAccessRestrictionService.GroupAccess;
import io.github.carlos_emr.carlos.commn.dao.MyGroupAccessRestrictionDao;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.model.MyGroupAccessRestriction;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** The service begins and ends its own transactions here, as it does in the application. */
@Tag("integration")
@Tag("admin")
@DisplayName("GroupAccessRestrictionService with a database")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class GroupAccessRestrictionServiceIntegrationTest extends CarlosTestBase {

    private static final String GROUP = "FAKE-ACL group";
    private static final String OTHER_GROUP = "FAKE-ACL other";
    private static final String ADMINISTRATOR = "999998";
    private static final LoggedInInfo USER = administrator();

    @Autowired
    private PlatformTransactionManager transactions;
    @Autowired
    private MyGroupAccessRestrictionDao stored;

    private final MyGroupDao groups = mock(MyGroupDao.class);
    private final ProviderDao providers = mock(ProviderDao.class);

    private MockedStatic<LogAction> audit;

    private static LoggedInInfo administrator() {
        Provider provider = new Provider();
        provider.setProviderNo(ADMINISTRATOR);
        LoggedInInfo user = new LoggedInInfo();
        user.setLoggedInProvider(provider);
        return user;
    }

    @BeforeEach
    void watchTheAuditLog() {
        audit = mockStatic(LogAction.class);
    }

    @AfterEach
    void releaseTheAuditLog() {
        audit.close();
    }

    @BeforeEach
    @AfterEach
    void removeRows() {
        for (String group : List.of(GROUP, OTHER_GROUP)) {
            stored.findByGroupId(group).forEach(row -> stored.remove(row.getId()));
        }
    }

    private GroupAccessRestrictionService service(MyGroupAccessRestrictionDao restrictions) {
        ProxyFactory proxy = new ProxyFactory(new GroupAccessRestrictionService(groups, providers, restrictions));
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return (GroupAccessRestrictionService) proxy.getProxy();
    }

    private void store(String group, String providerNo) {
        MyGroupAccessRestriction row = new MyGroupAccessRestriction();
        row.setMyGroupNo(group);
        row.setProviderNo(providerNo);
        row.setLastUpdateUser("999990");
        stored.persist(row);
    }

    /** The updater is the one who saves, not the provider whose access ends (#4813). */
    @Test
    void shouldReplaceTheRestrictions_ofOneSchedule() {
        store(GROUP, "991001");
        store(GROUP, "991002");
        store(OTHER_GROUP, "991001");

        service(stored).replace(GROUP, List.of("991002", "991003", "991003"), USER);

        assertThat(stored.findByGroupId(GROUP))
                .extracting(MyGroupAccessRestriction::getProviderNo, MyGroupAccessRestriction::getLastUpdateUser)
                .containsExactlyInAnyOrder(tuple("991002", ADMINISTRATOR), tuple("991003", ADMINISTRATOR));
        assertThat(stored.findByGroupId(OTHER_GROUP)).extracting(MyGroupAccessRestriction::getProviderNo).containsExactly("991001");

        service(stored).replace(GROUP, List.of(), USER);

        assertThat(stored.findByGroupId(GROUP)).isEmpty();
        assertThat(stored.findByGroupId(OTHER_GROUP)).hasSize(1);
    }

    @Test
    void shouldKeepAllRestrictions_whenANewOneCannotBeStored() {
        store(GROUP, "991001");
        store(GROUP, "991002");
        MyGroupAccessRestrictionDao failing = mock(MyGroupAccessRestrictionDao.class, AdditionalAnswers.delegatesTo(stored));
        doThrow(new IllegalStateException("FAKE failure")).when(failing)
                .persist(argThat((MyGroupAccessRestriction row) -> row != null && "991004".equals(row.getProviderNo())));

        assertThatThrownBy(() -> service(failing).replace(GROUP, List.of("991003", "991004"), USER))
                .isInstanceOf(IllegalStateException.class).hasMessage("FAKE failure");

        assertThat(stored.findByGroupId(GROUP)).extracting(MyGroupAccessRestriction::getProviderNo)
                .containsExactlyInAnyOrder("991001", "991002");
    }

    /** The row tells who was shut out before and after, so that a change can be undone by hand. */
    @Test
    void shouldAuditTheChange_withTheProvidersBeforeAndAfter() {
        store(GROUP, "991001");

        service(stored).replace(GROUP, List.of("991002", "991003", "991003"), USER);

        audit.verify(() -> LogAction.addLogStrict(USER, LogConst.UPDATE, "schedule access", GROUP, null,
                "closed to: 991002,991003; before: 991001"));
    }

    @Test
    void shouldKeepAllRestrictions_whenTheChangeCannotBeAudited() {
        store(GROUP, "991001");
        IllegalStateException failure = new IllegalStateException("FAKE audit failure");
        audit.when(() -> LogAction.addLogStrict(any(LoggedInInfo.class), any(), any(), any(), any(), any())).thenThrow(failure);

        assertThatThrownBy(() -> service(stored).replace(GROUP, List.of("991002"), USER)).isSameAs(failure);

        assertThat(stored.findByGroupId(GROUP)).extracting(MyGroupAccessRestriction::getProviderNo).containsExactly("991001");
    }

    @Test
    void shouldLoadTheRestrictions_ofTheChosenScheduleOnly() {
        store(GROUP, "991001");
        store(OTHER_GROUP, "991002");
        Provider colleague = new Provider();
        colleague.setProviderNo("991001");
        when(groups.getGroups()).thenReturn(List.of(GROUP, OTHER_GROUP));
        when(providers.getActiveProviders()).thenReturn(List.of(colleague));

        GroupAccess chosen = service(stored).load(GROUP);

        assertThat(chosen.groups()).containsExactly(GROUP, OTHER_GROUP);
        assertThat(chosen.providers()).containsExactly(colleague);
        assertThat(chosen.restricted()).containsExactly("991001");
        assertThat(service(stored).load("").restricted()).isEmpty();
    }
}
