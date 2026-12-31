/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.fax.admin;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import javax.crypto.spec.SecretKeySpec;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDaoImpl;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

/** The accounts of one form are stored together, or none of them is. */
@Tag("integration")
@Tag("fax")
@DisplayName("Storing the accounts of Configure Fax")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class FaxAccountPersisterIntegrationTest extends CarlosTestBase {

    private static final String FIRST = "FAKE first account";
    private static final String SECOND = "FAKE second account";

    @Autowired
    private PlatformTransactionManager transactions;
    @PersistenceContext
    private EntityManager entityManager;

    private Object originalKey;

    private static Field passwordKey() throws NoSuchFieldException {
        Field key = EncryptionUtils.class.getDeclaredField("SECRET_KEY_SPEC");
        key.setAccessible(true);
        return key;
    }

    @BeforeEach
    void setPasswordKey() throws Exception {
        originalKey = passwordKey().get(null);
        passwordKey().set(null, new SecretKeySpec(new byte[32], "AES"));
    }

    @AfterEach
    void removeRows() throws Exception {
        passwordKey().set(null, originalKey);
        new TransactionTemplate(transactions).executeWithoutResult(_ -> entityManager
                .createQuery("delete from FaxConfig where accountName like 'FAKE %'").executeUpdate());
    }

    private FaxConfigDao dao() {
        FaxConfigDaoImpl dao = new FaxConfigDaoImpl();
        ReflectionTestUtils.setField(dao, "entityManager", entityManager);
        return dao;
    }

    private FaxAccountPersister persisterWith(FaxConfigDao dao) {
        ProxyFactory proxy = new ProxyFactory(new FaxAccountPersister(dao));
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return (FaxAccountPersister) proxy.getProxy();
    }

    private static FaxAccountsForm form(List<String> ids, List<String> names, List<String> lines, String active) {
        int count = ids.size();
        return new FaxAccountsForm(ids, Collections.nCopies(count, "123456"), Collections.nCopies(count, "FAKE-password"),
                Collections.nCopies(count, "1"), Collections.nCopies(count, active), lines,
                Collections.nCopies(count, "fake@example.invalid"), names, Collections.nCopies(count, "false"),
                List.of("SRFAX"), null, null, null);
    }

    private static FaxAccountsForm twoNewAccounts() {
        return form(List.of("-1", "-1"), List.of(FIRST, SECOND), List.of("4165550101", "4165550102"), "false");
    }

    private List<FaxConfig> stored() {
        return new TransactionTemplate(transactions).execute(_ -> entityManager
                .createQuery("select f from FaxConfig f where f.accountName like 'FAKE %' order by f.id", FaxConfig.class)
                .getResultList());
    }

    @Test
    void shouldStoreEveryAccount_ofOneForm() {
        FaxAccountPersister.Stored result = persisterWith(dao()).store(twoNewAccounts(), Locale.ENGLISH);

        assertThat(stored()).extracting(FaxConfig::getAccountName).containsExactly(FIRST, SECOND);
        assertThat(result.accountIds()).containsExactlyElementsOf(stored().stream().map(FaxConfig::getId).toList());
        assertThat(result.anyActive()).isFalse();
    }

    @Test
    void shouldStoreNoAccount_whenOneOfThemCannotBeStored() {
        FaxConfigDao real = dao();
        FaxConfigDao failing = mock(FaxConfigDao.class, delegatesTo(real));
        doAnswer(call -> {
            throw new IllegalStateException("FAKE database failure");
        }).when(failing).saveEntity(argThat(account -> account != null && SECOND.equals(account.getAccountName())));
        FaxAccountPersister persister = persisterWith(failing);
        FaxAccountsForm form = twoNewAccounts();

        assertThatThrownBy(() -> persister.store(form, Locale.ENGLISH)).isInstanceOf(IllegalStateException.class);

        assertThat(stored()).isEmpty();
    }

    @Test
    void shouldLeaveAStoredAccountAsItWas_whenAnotherOneOfTheFormIsRefused() {
        FaxAccountPersister persister = persisterWith(dao());
        int id = persister.store(form(List.of("-1"), List.of(FIRST), List.of("4165550101"), "false"), Locale.ENGLISH)
                .accountIds().getFirst();
        FaxAccountsForm form = form(List.of(Integer.toString(id), "-1"), List.of("FAKE renamed", SECOND),
                List.of("4165550103", "FAKE no number"), "true");

        assertThatThrownBy(() -> persister.store(form, Locale.ENGLISH)).isInstanceOf(FaxAccountRefusedException.class);

        assertThat(stored()).singleElement().satisfies(account -> {
            assertThat(account.getAccountName()).isEqualTo(FIRST);
            assertThat(account.getFaxNumber()).isEqualTo("4165550101");
            assertThat(account.isActive()).isFalse();
        });
    }

    @Test
    void shouldReportAnActiveAccount_whichTheFormDoesNotName() {
        FaxAccountPersister persister = persisterWith(dao());
        persister.store(form(List.of("-1"), List.of(FIRST), List.of("4165550101"), "true"), Locale.ENGLISH);

        assertThat(persister.store(form(List.of("-1"), List.of(SECOND), List.of("4165550102"), "false"), Locale.ENGLISH)
                .anyActive()).isTrue();
        assertThat(stored()).extracting(FaxConfig::isActive).containsExactly(true, false);
    }
}
