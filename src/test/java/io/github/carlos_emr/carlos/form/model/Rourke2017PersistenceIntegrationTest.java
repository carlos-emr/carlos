/* Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.form.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.forms.FormBooleanValueDao;
import io.github.carlos_emr.carlos.commn.dao.forms.Rourke2017Dao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.form.FrmRourke2017Record;
import io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.util.UUID;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

@Tag("integration")
@Tag("dao")
class Rourke2017PersistenceIntegrationTest {

    @Test
    void shouldRenderImportedAnswers_whenOpeningAnExistingFormInTheChart() {
        var configuration = new Configuration()
                .addAnnotatedClass(FormRourke2017.class)
                .addAnnotatedClass(FormBooleanValue.class)
                .setProperty("hibernate.connection.url", "jdbc:h2:mem:rourke2017_" + UUID.randomUUID()
                        + ";NON_KEYWORDS=VALUE")
                .setProperty("hibernate.hbm2ddl.auto", "create-drop");
        try (var factory = configuration.buildSessionFactory();
             var session = factory.openSession();
             var spring = mockStatic(SpringUtils.class)) {
            var forms = new Rourke2017Dao();
            var answers = new FormBooleanValueDao();
            ReflectionTestUtils.setField(forms, "entityManager", session);
            ReflectionTestUtils.setField(answers, "entityManager", session);
            spring.when(() -> SpringUtils.getBean(Rourke2017Dao.class)).thenReturn(forms);
            spring.when(() -> SpringUtils.getBean(FormBooleanValueDao.class)).thenReturn(answers);

            var user = new LoggedInInfo();
            var patients = mock(DemographicManager.class);
            var patient = mock(Demographic.class);
            spring.when(() -> SpringUtils.getBean(DemographicManager.class)).thenReturn(patients);
            when(patients.getDemographic(user, 999901)).thenReturn(patient);
            when(patient.getDemographicNo()).thenReturn(999901);
            // No form of the engine is installed, and none ever wrote for this patient.
            var ledger = mock(NativeFormLedger.class);
            spring.when(() -> SpringUtils.getBean(NativeFormLedger.class)).thenReturn(ledger);
            when(patient.getFormattedName()).thenReturn("Example, Patient");
            when(patient.getYearOfBirth()).thenReturn("2025");
            when(patient.getMonthOfBirth()).thenReturn("01");
            when(patient.getDateOfBirth()).thenReturn("15");

            // An imported row starts with no in-memory map. Another form and a
            // different edition share field names but must not supply its answers.
            session.beginTransaction();
            session.createNativeMutationQuery("""
                    INSERT INTO formRourke2017 (ID, demographic_no, c_birthRemarks, formEdited)
                    VALUES (15, 999901, 'Example', CURRENT_TIMESTAMP)
                    """).executeUpdate();
            session.createNativeMutationQuery("""
                    INSERT INTO form_boolean_value (form_name, form_id, field_name, value) VALUES
                      ('formRourke2017', 15, 'p1_alcohol', 1),
                      ('formRourke2017', 15, 'p1_drugs', 0),
                      ('formRourke2017', 15, 'p1_2ndhandsmoke', NULL),
                      ('formRourke2017', 16, 'p1_birthRemarksr1', 1),
                      ('formRourke2020', 15, 'p1_birthRemarksr2', 1)
                    """).executeUpdate();
            session.getTransaction().commit();
            session.clear();

            var properties = new FrmRourke2017Record().getFormRecord(user, 999901, 15);
            assertThat(properties).containsEntry("c_birthRemarks", "Example")
                    .containsEntry("p1_alcohol", "checked='checked'")
                    .containsEntry("p1_drugs", "")
                    .containsEntry("p1_2ndhandsmoke", "")
                    .doesNotContainKeys("p1_birthRemarksr1", "p1_birthRemarksr2");

            session.clear();
            var stored = forms.find((Object) 15);
            assertThat(stored.getBooleanValueMap()).hasSize(3);
            assertThat(stored.getBooleanValue("p1_2ndhandsmoke")).isNull();
            assertThat(forms.find(99)).isNull();
        }
    }
}
