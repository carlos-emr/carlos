/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.form.model;

import java.sql.SQLException;
import java.util.Properties;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBooleanValueDao;
import io.github.carlos_emr.carlos.commn.dao.forms.Rourke2020Dao;
import io.github.carlos_emr.carlos.form.RourkeVisitWriter;
import io.github.carlos_emr.carlos.form.OriginalFormTable;
import io.github.carlos_emr.carlos.form.StaleFormRevisionException;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("integration")
@Tag("dao")
class Rourke2020PersistenceIntegrationTest {
    private static Configuration schema(String name) {
        return new Configuration()
                .addAnnotatedClass(FormRourke2020.class).addAnnotatedClass(FormBooleanValue.class)
                .setProperty("hibernate.connection.driver_class", "org.h2.Driver")
                .setProperty("hibernate.connection.url", "jdbc:h2:mem:" + name + ";NON_KEYWORDS=VALUE")
                .setProperty("hibernate.hbm2ddl.auto", "create-drop")
                .setProperty("hibernate.generate_statistics", "true");
    }

    private static Rourke2020Dao registerDao(Session session, MockedStatic<SpringUtils> spring) {
        Rourke2020Dao dao = new Rourke2020Dao();
        FormBooleanValueDao booleans = new FormBooleanValueDao();
        ReflectionTestUtils.setField(dao, "entityManager", session);
        ReflectionTestUtils.setField(booleans, "entityManager", session);
        var originals = Mockito.mock(OriginalFormTable.class);
        ReflectionTestUtils.setField(dao, "formBooleanValueDao", booleans);
        ReflectionTestUtils.setField(dao, "originalFormTable", originals);
        spring.when(() -> SpringUtils.getBean(OriginalFormTable.class)).thenReturn(originals);
        spring.when(() -> SpringUtils.getBean(FormBooleanValueDao.class)).thenReturn(booleans);
        spring.when(() -> SpringUtils.getBean(Rourke2020Dao.class)).thenReturn(dao);
        return dao;
    }

    @Test
    void shouldBatchEveryCheckboxAndPreserveNotes_inOneTransaction() {
        try (SessionFactory factory = schema("rourke2020").buildSessionFactory();
             Session session = factory.openSession();
             MockedStatic<SpringUtils> spring = Mockito.mockStatic(SpringUtils.class)) {
            var dao = registerDao(session, spring);
            Properties values = new Properties();
            values.setProperty("provider_no", "999998");
            values.setProperty("demographic_no", "1");
            values.setProperty("formCreated", "14/10/2026");
            values.setProperty("p3_immunization", "Page III persisted note");
            values.setProperty("p4_immunization", "Page IV persisted note");
            for (String field : FormRourke2020Constants.BOOLEAN_FIELD_NAMES) {
                for (String suffix : FormRourke2020Constants.BOOLEAN_FIELD_SUFFIXES) {
                    values.setProperty(field + suffix, "on");
                }
            }
            FormRourke2020 form = new FormRourke2020(values);
            form.createBooleanValueMapFromFormProperties(values);
            int count = form.getBooleanValueMap().size();
            assertThat(count).isGreaterThan(1000);
            session.beginTransaction();
            session.setJdbcBatchSize(7);
            dao.saveEntity(form);
            assertThat(session.getJdbcBatchSize()).isEqualTo(7);
            session.getTransaction().commit();
            assertThat(factory.getStatistics().getPrepareStatementCount()).isLessThan(count / 10L);
            session.clear();
            FormRourke2020 stored = dao.find(form.getId().intValue());
            assertThat(stored.getP3Immunization()).isEqualTo("Page III persisted note");
            assertThat(stored.getP4Immunization()).isEqualTo("Page IV persisted note");
            assertThat(stored.getBooleanValueMap()).hasSize(count);
            assertThat(stored.getBooleanValueMap().values()).allMatch(value -> value.getValue());

            // A later failure rolls the whole save back, including already flushed batches.
            session.beginTransaction();
            FormRourke2020 rolledBack = new FormRourke2020(values);
            rolledBack.createBooleanValueMapFromFormProperties(values);
            dao.saveEntity(rolledBack);
            session.getTransaction().rollback();
            session.clear();
            assertThat(dao.find(rolledBack.getId().intValue())).isNull();
            assertThat(session.createQuery("select count(v) from FormBooleanValue v where v.id.formId = :id", Long.class)
                    .setParameter("id", rolledBack.getId()).getSingleResult()).isZero();
        }
    }

    @Test
    void shouldPreserveExplicitlyUnansweredChoicesUntilEditedAndRejectUnsupportedCodes() throws SQLException {
        try (var factory = schema("rourke2020choices").buildSessionFactory();
             var session = factory.openSession();
             var spring = Mockito.mockStatic(SpringUtils.class)) {
            var dao = registerDao(session, spring);
            var editor = RourkeVisitWriter.edition(2020);
            session.beginTransaction();
            session.createNativeMutationQuery("CREATE TABLE demographic (demographic_no INT PRIMARY KEY)").executeUpdate();
            session.createNativeMutationQuery("INSERT INTO demographic VALUES (7), (8)").executeUpdate();
            session.createNativeMutationQuery("ALTER TABLE formRourke2020 ADD archived TINYINT DEFAULT 0").executeUpdate();
            session.createNativeMutationQuery("ALTER TABLE formRourke2020 ALTER COLUMN ID RESTART WITH 44").executeUpdate();
            // Match the nullable numeric column in CARLOS rather than the Boolean inferred by Hibernate.
            session.createNativeMutationQuery("ALTER TABLE form_boolean_value ALTER COLUMN value TINYINT").executeUpdate();
            session.createNativeMutationQuery("""
                    INSERT INTO formRourke2020 (ID, demographic_no, c_pName) VALUES (42, 7, 'Recorded'), (43, 8, 'Review')
                    """).executeUpdate();
            session.createNativeMutationQuery("""
                    INSERT INTO form_boolean_value (form_name, form_id, field_name, value) VALUES
                      ('formRourke2020', 42, 'p1_breastFeeding1wNo', NULL),
                      ('formRourke2020', 42, 'p1_alcohol', 1),
                      ('formRourke2020', 42, 'p1_alcoholNotDiscussed', 1),
                      ('formRourke2020', 42, 'p1_drugs', 0),
                      ('formRourke2020', 43, 'p1_breastFeeding1wNo', 7),
                      ('formRourke2020', 43, 'c_pName', 1)
                    """).executeUpdate();
            var initial = dao.find(42).toProperties();
            session.clear();
            assertThat(dao.find(Integer.valueOf(42)).toProperties()).isEqualTo(initial);
            String choice = "p1_breastFeeding1wNo";
            assertThat(initial).containsEntry(choice, "").containsEntry("p1_alcohol", "checked='checked'")
                    .containsEntry("p1_drugs", "").containsEntry("__emptyChoices", "p1_breastFeeding1w")
                    .doesNotContainKey("__unavailableChoices");
            var post = new Properties();
            post.setProperty("demographic_no", "7");
            post.setProperty("formId", "42");
            post.setProperty("__clearedChoices", "");
            post.setProperty("c_pName", "Recorded");
            post.setProperty("p1_alcohol", "on");
            post.setProperty("p3_immunization", "Unrelated edit");
            String hint = "p1_breastFeeding1wNotDiscussed";
            post.setProperty(hint, "on");
            long inserts = factory.getStatistics().getEntityInsertCount();
            assertThatThrownBy(() -> editor.saveFormRecord(post)).isInstanceOf(StaleFormRevisionException.class);
            session.flush();
            assertThat(factory.getStatistics().getEntityInsertCount()).isEqualTo(inserts);
            post.remove(hint);
            int unchanged = editor.saveFormRecord(post);
            session.clear();
            var retained = dao.find(unchanged);
            assertThat(retained.getP3Immunization()).isEqualTo("Unrelated edit");
            assertThat(retained.getBooleanValueMap()).doesNotContainKey(hint);
            assertThat(retained.getBooleanValueMap().get(choice).getValue()).isNull();
            assertThat(retained.getBooleanValueMap().get("p1_drugs").getValue()).isFalse();
            // Known suffix, but there is no such button for this single checkbox.
            String hidden = "p1_alcoholNotDiscussed";
            assertThat(retained.getBooleanValueMap().get(hidden).getValue()).isTrue();

            post.setProperty("formId", Integer.toString(unchanged));
            post.setProperty(choice, "on");
            post.remove("p1_alcohol");
            post.setProperty("__clearedChoices", "p1_alcohol");
            int edited = editor.saveFormRecord(post);
            session.clear();
            var revised = dao.find(edited).toProperties();
            assertThat(revised).containsEntry(choice, "checked='checked'")
                    .containsEntry(hidden, "checked='checked'").doesNotContainKey("__emptyChoices");
            assertThat(revised.getProperty("p1_alcohol", "")).isEmpty();
            assertThat(dao.find(42).getBooleanValueMap().get(choice).getValue()).isNull();

            assertThat(dao.find(43).toProperties()).containsEntry("c_pName", "Review")
                    .containsEntry(choice, "").containsEntry("__unavailableChoices", "true")
                    .containsEntry("__unavailableFields", choice);
            // Keep the unsupported row current on its own chart so it reaches the raw-choice check.
            post.setProperty("demographic_no", "8");
            post.setProperty("formId", "43");
            assertThatThrownBy(() -> editor.saveFormRecord(post)).isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Review the original recorded choices");
            session.getTransaction().rollback();
        }
    }

    @Test
    void shouldOnlyRefreshTheLatestUnarchivedPatientRevision() {
        var configuration = new Configuration()
                .setProperty("hibernate.connection.driver_class", "org.h2.Driver")
                .setProperty("hibernate.connection.url", "jdbc:h2:mem:rourke2020revisions");
        try (var factory = configuration.buildSessionFactory(); var session = factory.openSession()) {
            // The legacy entity does not map the archive column in the installed schema.
            session.beginTransaction();
            session.doWork(connection -> {
                try (var sql = connection.createStatement()) {
                    sql.executeUpdate("""
                            CREATE TABLE formRourke2020 (
                                ID INT PRIMARY KEY, demographic_no INT NOT NULL, archived TINYINT NOT NULL DEFAULT 0
                            )
                            """);
                    sql.executeUpdate("""
                            INSERT INTO formRourke2020 (ID, demographic_no, archived)
                            VALUES (41, 7, 0), (42, 7, 0), (43, 8, 0), (44, 9, 0), (45, 9, 1)
                            """);
                }
            });
            var dao = new Rourke2020Dao();
            ReflectionTestUtils.setField(dao, "entityManager", session);
            assertThat(dao.isLatestActiveRevision(7, 42)).isTrue();
            assertThat(dao.isLatestActiveRevision(7, 41)).isFalse();
            assertThat(dao.isLatestActiveRevision(7, 43)).isFalse();
            assertThat(dao.isLatestActiveRevision(8, 43)).isTrue();
            assertThat(dao.isLatestActiveRevision(9, 44)).isFalse();
            assertThat(dao.isLatestActiveRevision(9, 45)).isFalse();
            session.getTransaction().rollback();
        }
    }
}
