/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.form.service;

import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.AdditionalAnswers;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Comparator;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

/** The menu of forms in the database. Every change is committed, as it is when an administrator presses the button. */
@Tag("integration")
@Tag("form")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class EncounterFormMenuPersisterIntegrationTest extends CarlosTestBase {

    private static final String PREFIX = "FAKE menu ";

    @Autowired
    private EncounterFormDao forms;
    @Autowired
    private PlatformTransactionManager transactions;
    private TransactionTemplate committed;
    private EncounterFormMenuPersister menu;

    @BeforeEach
    void storeForms() {
        committed = new TransactionTemplate(transactions);
        menu = inTransactions(forms);
        committed.executeWithoutResult(status -> {
            store("one", 1);
            store("two", 1);
            store("three", 7);
            store("hidden", 0);
        });
    }

    @AfterEach
    void removeForms() {
        committed.executeWithoutResult(status -> ours().forEach(forms::remove));
    }

    /** With the transactions that the class declares, as the application makes it. */
    private EncounterFormMenuPersister inTransactions(EncounterFormDao dao) {
        ProxyFactory proxy = new ProxyFactory(new EncounterFormMenuPersister(dao));
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return (EncounterFormMenuPersister) proxy.getProxy();
    }

    private void store(String name, int place) {
        EncounterForm form = new EncounterForm();
        form.setFormName(PREFIX + name);
        form.setFormValue("../form/fakemenu" + name + ".jsp?demographic_no=");
        form.setFormTable("formFakeMenu" + name);
        form.setDisplayOrder(place);
        forms.persist(form);
    }

    private List<EncounterForm> ours() {
        return forms.findAll().stream().filter(form -> form.getFormName().startsWith(PREFIX)).toList();
    }

    private List<String> shown() {
        return committed.execute(status -> ours().stream().filter(form -> !form.isHidden())
                .sorted(Comparator.comparingInt(EncounterForm::getDisplayOrder))
                .map(form -> form.getFormName().substring(PREFIX.length())).toList());
    }

    @Test
    void shouldKeepWhatEachButtonChanged_afterTheCommit() {
        menu.show(List.of(PREFIX + "hidden"));
        assertThat(shown()).containsExactly("one", "two", "three", "hidden");

        menu.moveUp(List.of(PREFIX + "hidden"));
        assertThat(shown()).containsExactly("one", "two", "hidden", "three");

        menu.moveDown(List.of(PREFIX + "one"));
        assertThat(shown()).containsExactly("two", "one", "hidden", "three");

        menu.hide(List.of(PREFIX + "two", PREFIX + "hidden"));
        assertThat(shown()).containsExactly("one", "three");
    }

    @Test
    void shouldChangeNoForm_whenOneOfThemCannotBeStored() {
        EncounterFormDao failing = mock(EncounterFormDao.class, AdditionalAnswers.delegatesTo(forms));
        doAnswer(AdditionalAnswers.delegatesTo(forms)).doThrow(new IllegalStateException("FAKE failure"))
                .when(failing).merge(any());

        assertThatThrownBy(() -> inTransactions(failing).hide(List.of(PREFIX + "one")))
                .isInstanceOf(IllegalStateException.class);

        List<EncounterForm> stored = committed.execute(status -> ours());
        assertThat(stored).extracting(EncounterForm::getDisplayOrder)
                .containsExactlyInAnyOrder(1, 1, 7, 0);
    }

    @Test
    void shouldLockTheFormsOnly_inATransactionOfTheCaller() {
        assertThatThrownBy(() -> forms.findAllForUpdate()).isInstanceOf(IllegalTransactionStateException.class);
    }
}
