/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.service;

import java.util.Date;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EFormGroupDao;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.commn.model.EFormGroup;
import io.github.carlos_emr.carlos.eform.service.EFormLibraryService.Template;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import static org.assertj.core.api.Assertions.assertThat;

/** The library and its groups with a database, each change in a transaction of its own. */
@Tag("integration")
@Tag("eform")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class EFormLibraryIntegrationTest extends CarlosTestBase {

    private final String name = "FAKE library " + UUID.randomUUID();
    private final String group = "FAKE " + UUID.randomUUID().toString().substring(0, 12);

    @Autowired
    private AutowireCapableBeanFactory beans;
    @Autowired
    private EFormDao forms;
    @Autowired
    private EFormGroupDao groupRows;
    @Autowired
    private PlatformTransactionManager transactions;
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;
    private EFormLibraryService library;
    private EFormGroupService groups;

    @BeforeEach
    void create() {
        library = beans.createBean(EFormLibraryService.class);
        groups = beans.createBean(EFormGroupService.class);
    }

    @AfterEach
    void remove() {
        new TransactionTemplate(transactions).executeWithoutResult(_ -> {
            groupRows.deleteByName(group);
            entityManager.createQuery("DELETE FROM EForm form WHERE form.formName LIKE :name")
                    .setParameter("name", name + "%").executeUpdate();
        });
    }

    private Template template(String title, String html) {
        return new Template(title, "FAKE subject", "form.html", html, true, true, "doctor");
    }

    /** Does the change in a transaction that fails afterwards. */
    private void undone(Runnable change) {
        new TransactionTemplate(transactions).executeWithoutResult(transaction -> {
            change.run();
            entityManager.flush();
            transaction.setRollbackOnly();
        });
    }

    // The library

    @Test
    void shouldStoreTheWholeForm_asACurrentOne() {
        int id = library.add(template(name, "<p>FAKE</p>")).getId();

        EForm stored = forms.find(id);
        assertThat(stored.getFormName()).isEqualTo(name);
        assertThat(stored.getSubject()).isEqualTo("FAKE subject");
        assertThat(stored.getFileName()).isEqualTo("form.html");
        assertThat(stored.getFormHtml()).isEqualTo("<p>FAKE</p>");
        assertThat(stored.isShowLatestFormOnly()).isTrue();
        assertThat(stored.isPatientIndependent()).isTrue();
        assertThat(stored.getRoleType()).isEqualTo("doctor");
        assertThat(stored.isCurrent()).isTrue();
        assertThat(stored.getFormDate()).isNotNull();
        assertThat(stored.getFormTime()).isNotNull();
    }

    @Test
    void shouldRefuseAnUploadedForm_onlyWhileItsNameIsInTheLibrary() {
        assertThat(library.addUnderNewName(template(name, "one"))).isTrue();
        assertThat(library.addUnderNewName(template(name, "two"))).isFalse();

        library.setCurrent(forms.findMaxIdForActiveForm(name), false);

        assertThat(library.addUnderNewName(template(name, "three"))).isTrue();
        assertThat(forms.find(forms.findMaxIdForActiveForm(name)).getFormHtml()).isEqualTo("three");
    }

    @Test
    void shouldFindAnotherForm_withTheName() {
        int first = library.add(template(name, "one")).getId();
        assertThat(library.isNameUsedByAnother(name, first)).isFalse();
        int second = library.add(template(name + " 2", "two")).getId();
        assertThat(library.isNameUsedByAnother(name, second)).isTrue();
    }

    @Test
    void shouldChangeTheStoredForm_andItsDate() {
        int id = library.add(template(name, "one")).getId();
        new TransactionTemplate(transactions).executeWithoutResult(_ -> forms.find(id).setFormDate(new Date(0)));

        assertThat(library.update(id, template(name + " new", "two"))).isPresent();

        EForm stored = forms.find(id);
        assertThat(stored.getFormName()).isEqualTo(name + " new");
        assertThat(stored.getFormHtml()).isEqualTo("two");
        assertThat(stored.getFormDate()).isAfter(new Date(86_400_000));
        assertThat(library.update(Integer.MAX_VALUE, template(name, "two"))).isEmpty();
    }

    @Test
    void shouldKeepStoredFileName_whenUpdateSendsNoFileName() {
        int id = library.add(template(name, "one")).getId();

        assertThat(library.update(id, new Template(name, "FAKE subject", null, "two", true, true, "doctor"))).isPresent();
        assertThat(forms.find(id).getFileName()).isEqualTo("form.html");
        assertThat(forms.find(id).getFormHtml()).isEqualTo("two");

        assertThat(library.update(id, new Template(name, "FAKE subject", "", "three", true, true, "doctor"))).isPresent();
        assertThat(forms.find(id).getFileName()).isEqualTo("form.html");
        assertThat(forms.find(id).getFormHtml()).isEqualTo("three");
    }

    @Test
    void shouldDeleteRestoreAndMark_oneFormOnly() {
        int id = library.add(template(name, "one")).getId();
        int other = library.add(template(name + " 2", "two")).getId();

        library.setCurrent(id, false);
        library.markUnstable(id);
        assertThat(forms.find(id).isCurrent()).isFalse();
        assertThat(forms.find(id).isStable()).isFalse();
        assertThat(forms.find(other).isCurrent()).isTrue();
        assertThat(forms.find(other).isStable()).isTrue();

        library.setCurrent(id, true);
        assertThat(forms.find(id).isCurrent()).isTrue();
        assertThat(forms.find(id).getFormHtml()).isEqualTo("one");

        library.setCurrent(Integer.MAX_VALUE, false);
        library.markUnstable(Integer.MAX_VALUE);
    }

    @Test
    void shouldKeepNothing_ofAChangeThatFails() {
        int id = library.add(template(name, "one")).getId();

        undone(() -> library.add(template(name + " 2", "two")));
        undone(() -> library.update(id, template(name, "two")));
        undone(() -> library.setCurrent(id, false));
        undone(() -> library.markUnstable(id));

        assertThat(forms.findMaxIdForActiveForm(name + " 2")).isNull();
        EForm stored = forms.find(id);
        assertThat(stored.getFormHtml()).isEqualTo("one");
        assertThat(stored.isCurrent()).isTrue();
        assertThat(stored.isStable()).isTrue();
    }

    // Its groups

    private List<Integer> formsOfTheGroup() {
        return groupRows.getByGroupName(group).stream().map(EFormGroup::getFormId).sorted().toList();
    }

    @Test
    void shouldKeepTheEmptyGroup_untilItIsDeleted() {
        groups.create(group);
        int form = library.add(template(name, "one")).getId();
        groups.addForm(group, form);
        groups.addForm(group, form);
        assertThat(formsOfTheGroup()).containsExactly(0, form);

        groups.removeForm(group, form);
        assertThat(formsOfTheGroup()).containsExactly(0);

        groups.delete(group);
        assertThat(formsOfTheGroup()).isEmpty();
    }

    @Test
    void shouldKeepTheGroupAsItWas_afterAChangeThatFails() {
        undone(() -> groups.create(group));
        assertThat(formsOfTheGroup()).isEmpty();
        groups.create(group);
        groups.addForm(group, 42);

        undone(() -> groups.addForm(group, 43));
        undone(() -> groups.removeForm(group, 42));
        undone(() -> groups.delete(group));

        assertThat(formsOfTheGroup()).containsExactly(0, 42);
    }
}
