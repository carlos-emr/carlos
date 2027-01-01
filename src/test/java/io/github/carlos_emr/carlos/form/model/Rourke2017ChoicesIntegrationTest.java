/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.model;

import io.github.carlos_emr.carlos.commn.dao.forms.FormBooleanValueDao;
import io.github.carlos_emr.carlos.commn.dao.forms.Rourke2017Dao;
import io.github.carlos_emr.carlos.form.RourkeVisitWriter;
import io.github.carlos_emr.carlos.form.OriginalFormTable;
import io.github.carlos_emr.carlos.form.StaleFormRevisionException;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import java.sql.SQLException;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("integration")
@Tag("dao")
class Rourke2017ChoicesIntegrationTest {
    private static final String GROUP = "p1_breastFeeding1w";
    private static final String NO = GROUP + "No";
    private static final String OK = "p1_formulaFeeding1wOk";
    private static final String CHECKED = "checked='checked'";

    @Test
    void bothOverloadsReadTrueFalseAndNullAndAppendOnlyToTheSamePatient() throws SQLException {
        var config = new Configuration().addAnnotatedClass(FormRourke2017.class).addAnnotatedClass(FormBooleanValue.class)
                .setProperty("hibernate.connection.driver_class", "org.h2.Driver")
                .setProperty("hibernate.connection.url", "jdbc:h2:mem:rourke17flags;NON_KEYWORDS=VALUE")
                .setProperty("hibernate.hbm2ddl.auto", "create-drop");
        try (var factory = config.buildSessionFactory(); var session = factory.openSession();
             var spring = Mockito.mockStatic(SpringUtils.class)) {
            var originals = Mockito.mock(OriginalFormTable.class);
            var dao = new Rourke2017Dao();
            var booleans = new FormBooleanValueDao();
            ReflectionTestUtils.setField(dao, "entityManager", session);
            ReflectionTestUtils.setField(booleans, "entityManager", session);
            ReflectionTestUtils.setField(dao, "formBooleanValueDao", booleans);
            ReflectionTestUtils.setField(dao, "originalFormTable", originals);
            spring.when(() -> SpringUtils.getBean(OriginalFormTable.class)).thenReturn(originals);
            spring.when(() -> SpringUtils.getBean(FormBooleanValueDao.class)).thenReturn(booleans);
            spring.when(() -> SpringUtils.getBean(Rourke2017Dao.class)).thenReturn(dao);
            var editor = RourkeVisitWriter.edition(2017);
            var source = new FormRourke2017();
            source.setDemographicNo(7);
            add(source, NO, null);
            add(source, OK, true);
            add(source, GROUP + "Ok", false);
            add(source, "c_pName", true);
            session.beginTransaction();
            session.createNativeMutationQuery("CREATE TABLE demographic (demographic_no INT PRIMARY KEY)").executeUpdate();
            session.createNativeMutationQuery("INSERT INTO demographic VALUES (7), (8)").executeUpdate();
            dao.saveEntity(source);
            session.getTransaction().commit();
            session.clear();

            int id = source.getId();
            assertThat(dao.find(id).toProperties()).containsEntry(OK, CHECKED)
                    .containsEntry(NO, "").containsEntry(GROUP + "Ok", "")
                    .containsEntry("__emptyChoices", GROUP).doesNotContainKey("__unavailableChoices");
            session.clear();
            assertThat(dao.find((Object) id).toProperties()).containsEntry(OK, CHECKED);
            assertThat(dao.find(-1)).isNull();
            var props = new Properties();
            props.setProperty("formId", Integer.toString(id));
            props.setProperty("demographic_no", "7");
            props.setProperty("c_pName", "Example, Sam");
            props.setProperty("__clearedChoices", "");
            props.setProperty(OK, "on");
            String hint = "p1_breastFeeding2wNotDiscussed";
            props.setProperty("p1_immunization1w", "Updated note");
            props.setProperty(hint, "on");
            session.beginTransaction();
            assertThatThrownBy(() -> editor.saveFormRecord(props)).isInstanceOf(StaleFormRevisionException.class);
            session.getTransaction().commit();
            session.clear();
            assertThat(session.createQuery("select count(f) from FormRourke2017 f", Long.class)
                    .getSingleResult()).isEqualTo(1L);
            assertThat(dao.find(id).getBooleanValueMap()).doesNotContainKey(hint);

            // Reopening with the current handler omits the untouched hint from a note-only save.
            props.setProperty("__choiceHistoryVersion", "2");
            props.remove(hint);
            session.beginTransaction();
            int copy = editor.saveFormRecord(props);
            session.getTransaction().commit();
            session.clear();
            var unchanged = dao.find(copy);
            assertThat(unchanged.getP1Immunization1w()).isEqualTo("Updated note");
            assertThat(unchanged.getBooleanValueMap()).containsKey(NO).doesNotContainKey(hint);
            assertThat(unchanged.getBooleanValue(NO)).isNull();
            assertThat(unchanged.getBooleanValue(GROUP + "Ok")).isFalse();
            assertThat(unchanged.getBooleanValue("c_pName")).isTrue();
            assertThat(unchanged.toProperties()).containsEntry("c_pName", "Example, Sam");
            props.setProperty("formId", Integer.toString(copy));
            props.setProperty(NO, "on");
            props.setProperty(hint, "on");
            props.remove(OK);
            props.setProperty("__clearedChoices", OK);
            session.beginTransaction();
            int changed = editor.saveFormRecord(props);
            session.getTransaction().commit();
            session.clear();
            var edited = dao.find(changed);
            assertThat(edited.getBooleanValue(NO)).isTrue();
            assertThat(edited.getBooleanValue(hint)).isTrue();
            assertThat(edited.getBooleanValueMap()).doesNotContainKey(OK);
            assertThat(dao.find(id).getBooleanValue(NO)).isNull();
            assertThat(dao.find(id).getBooleanValue(OK)).isTrue();
            props.setProperty("demographic_no", "8");
            session.beginTransaction();
            assertThatThrownBy(() -> editor.saveFormRecord(props)).isInstanceOf(SecurityException.class);
            session.getTransaction().rollback();
        }
    }

    private static void add(FormRourke2017 form, String key, Boolean value) {
        form.getBooleanValueMap().put(key, new FormBooleanValue(form.getFormTable(), null, key, value));
    }

}
