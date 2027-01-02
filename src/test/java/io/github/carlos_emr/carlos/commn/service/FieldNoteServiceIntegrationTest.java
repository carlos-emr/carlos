/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.service;

import java.util.Arrays;
import java.util.List;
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
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import static org.assertj.core.api.Assertions.assertThat;

/** The choice of the eForms that count as field notes, in the database. */
@Tag("integration")
@Tag("eform")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class FieldNoteServiceIntegrationTest extends CarlosTestBase {

    @Autowired
    private AutowireCapableBeanFactory beans;
    @Autowired
    private PropertyDao properties;
    @Autowired
    private PlatformTransactionManager transactions;
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;
    private FieldNoteService fieldNotes;

    @BeforeEach
    void create() {
        fieldNotes = beans.createBean(FieldNoteService.class);
        properties.removeByName(FieldNoteService.SELECTION);
    }

    @AfterEach
    void remove() {
        properties.removeByName(FieldNoteService.SELECTION);
    }

    private String stored() {
        Property row = properties.checkByName(FieldNoteService.SELECTION);
        return row == null ? null : row.getValue();
    }

    @Test
    void shouldAddAndRemove_whatIsChosen() {
        fieldNotes.select(List.of(9, 2));
        assertThat(stored()).isEqualTo("2,9");
        fieldNotes.select(List.of(5, 2));
        assertThat(stored()).isEqualTo("2,5,9");
        fieldNotes.unselect(5);
        fieldNotes.unselect(77);
        assertThat(stored()).isEqualTo("2,9");
        fieldNotes.unselect(2);
        fieldNotes.unselect(9);
        assertThat(stored()).isNullOrEmpty();
        assertThat(fieldNotes.report().getFieldNoteEforms()).isEmpty();
    }

    @Test
    void shouldKeepTheChoice_afterAChangeThatFails() {
        fieldNotes.select(List.of(2));
        new TransactionTemplate(transactions).executeWithoutResult(transaction -> {
            fieldNotes.select(List.of(5));
            entityManager.flush();
            transaction.setRollbackOnly();
        });
        assertThat(stored()).isEqualTo("2");
    }

    @Test
    void shouldLeaveOut_whatIsNoNumber() {
        Property row = new Property(FieldNoteService.SELECTION);
        for (String value : new String[]{null, "", " ", ",x,"}) {
            row.setValue(value);
            assertThat(FieldNoteService.selected(row)).isEmpty();
        }
        row.setValue("7,x,3,,7");
        assertThat(FieldNoteService.selected(row)).containsExactly(3, 7);
        assertThat(FieldNoteService.selected(null)).isEmpty();
    }

    @Test
    void shouldIgnoreNullAndEmptySelections_whenSelectingFieldNotes() {
        fieldNotes.select(null);
        fieldNotes.select(List.of());
        fieldNotes.select(Arrays.asList((Integer) null));
        assertThat(stored()).isNull();

        fieldNotes.select(Arrays.asList(null, 7, null));
        assertThat(stored()).isEqualTo("7");
    }
}
