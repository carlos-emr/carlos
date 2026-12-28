/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.forms.ClinicalFormDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.form.model.clinical.ClinicalFormColumn;
import io.github.carlos_emr.carlos.form.model.clinical.FormAlpha;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the ALPHA clinical form router entry ({@link ClinicalForms#ALPHA}) after
 * migrating {@code formAlpha} from JDBC to JPA (issue #5693).
 *
 * @since 2026-10-22
 */
@Tag("unit")
@Tag("form")
class FrmAlphaRecordUnitTest {
    private MockedStatic<SpringUtils> spring;
    private ClinicalFormDao forms;
    private DemographicManager demographics;
    private SecurityInfoManager security;
    private ClinicalFormService service;
    private LoggedInInfo actor;
    private ClinicalForm record;

    @BeforeEach
    void setUp() {
        spring = mockStatic(SpringUtils.class);
        forms = mock(ClinicalFormDao.class);
        demographics = mock(DemographicManager.class);
        security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        service = new ClinicalFormService(
                forms, demographics, security,
                mock(ClinicDAO.class), mock(ProviderDataDao.class), mock(ProfessionalSpecialistDao.class),
                mock(DemographicDao.class), mock(ProgramDao.class), mock(AdmissionDao.class),
                mock(AllergyDao.class), mock(CaseManagementIssueDAO.class), mock(DrugDao.class));
        spring.when(() -> SpringUtils.getBean(ClinicalFormService.class)).thenReturn(service);
        actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProviderNo()).thenReturn("17");
        record = new ClinicalForm(ClinicalForms.ALPHA, service);
    }

    @AfterEach
    void tearDown() {
        spring.close();
    }

    @Test
    void shouldOpenANewFormWithTheRequestedPatientNameAndCreationDate() throws Exception {
        Demographic patient = new Demographic();
        patient.setDemographicNo(123);
        patient.setLastName("FAKE");
        patient.setFirstName("Patient");
        when(demographics.getDemographic(actor, 123)).thenReturn(patient);

        Properties props = record.getFormRecord(actor, 123, 0);
        assertThat(props).containsEntry("demographic_no", "123").containsEntry("pName", "FAKE, Patient");
        assertThat(props.getProperty("formCreated")).matches("\\d{4}/\\d{2}/\\d{2}");
    }

    @Test
    void shouldReopenEveryPersistedColumnIncludingTextDatesAndCheckboxes() throws Exception {
        Map<String, String> schema = schema();
        Properties values = values(schema);
        FormAlpha saved = ClinicalFormValues.fromProperties(ClinicalForms.ALPHA, values);
        saved.bindHeader(123, 17, ClinicalFormValues.parseDate("2026/10/21", "yyyy/MM/dd"), new Date());
        ReflectionTestUtils.setField(saved, "id", 99);
        when(forms.findForPatient(FormAlpha.class, 123, 99)).thenReturn(saved);

        Properties reopened = record.getFormRecord(actor, 123, 99);
        assertThat(reopened).hasSize(schema.size());
        for (var col : schema.entrySet()) {
            String key = col.getKey();
            if ("formEdited".equals(key)) {
                assertThat(reopened.getProperty(key)).matches("\\d{4}/\\d{2}/\\d{2} \\d{2}:\\d{2}:\\d{2}");
                continue;
            }
            String expected = col.getValue().equals("BIT")
                    ? (values.getProperty(key).equals("on") ? "checked='checked'" : "")
                    : values.getProperty(key);
            assertThat(reopened.getProperty(key)).as(key).isEqualTo(expected);
        }
    }

    @Test
    void shouldRefuseToReopenARecordWhenTheRequestedPatientDoesNotOwnIt() {
        when(forms.findForPatient(FormAlpha.class, 124, 99)).thenReturn(null);
        assertThatThrownBy(() -> record.getFormRecord(actor, 124, 99))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_form)");
    }

    @Test
    void shouldSaveEverySchemaColumnThroughTheJpaMapperAndReturnTheGeneratedId() throws Exception {
        Map<String, String> schema = schema();
        Properties props = values(schema);
        props.setProperty("formId", "0");
        when(forms.lockAndFindEditsSince(eq(FormAlpha.class), eq(123), any(Date.class))).thenReturn(List.of());
        ArgumentCaptor<FormAlpha> persisted = ArgumentCaptor.forClass(FormAlpha.class);
        doAnswer(invocation -> {
            FormAlpha entity = invocation.getArgument(0);
            ReflectionTestUtils.setField(entity, "id", 812);
            return null;
        }).when(forms).persist(persisted.capture());

        assertThat(record.saveFormRecord(actor, props)).isEqualTo(812);
        FormAlpha entity = persisted.getValue();
        assertThat(entity.demographicNoValue()).isEqualTo(123);
        assertThat(entity.providerNoValue()).isEqualTo(17);
        for (ClinicalFormColumn<FormAlpha> col : FormAlpha.columns()) {
            switch (col) {
                case ClinicalFormColumn.Checkbox<FormAlpha> cb -> assertThat(cb.reader().apply(entity))
                        .as(cb.name()).isEqualTo(props.getProperty(cb.name()).equals("on") ? (byte) 1 : (byte) 0);
                case ClinicalFormColumn.Text<FormAlpha> t -> assertThat(t.reader().apply(entity))
                        .as(t.name()).isEqualTo(props.getProperty(t.name()));
                case ClinicalFormColumn.Day<FormAlpha> d -> assertThat(d.reader().apply(entity))
                        .as(d.name()).isNotNull();
            }
        }
    }

    @Test
    void shouldRestoreOnlyTheExplicitAlphaFactoryClassAndKeepUnknownClassesRejected() {
        FrmRecord alpha = new FrmRecordFactory().factory("Alpha");
        assertThat(alpha).isInstanceOf(ClinicalForm.class);
        assertThat(((ClinicalForm) alpha).getType()).isEqualTo(ClinicalForms.ALPHA);
        assertThat(new FrmRecordFactory().factory("UnsupportedLegacyRecord")).isNull();
        assertThat(new FrmRecordFactory().factory("Alpha../Other")).isNull();
    }

    @Test
    void shouldRetainTheExistingSavePrintAndExitActionContract() throws Exception {
        assertThat(record.findActionValue("SAVE")).isEqualTo("save");
        assertThat(record.findActionValue("PRINT")).isEqualTo("print");
        assertThat(record.findActionValue("exit")).isEqualTo("exit");
        assertThat(record.createActionURL("formalpha.jsp", "save", "123", "99"))
                .isEqualTo("formalpha.jsp?demographic_no=123&formId=99");
        assertThat(record.createActionURL("close", "exit", "123", "99")).isEqualTo("close");
    }

    private Map<String, String> schema() throws Exception {
        String source = Files.readString(Path.of("database/mysql/migration/common/V1__baseline_schema.sql"));
        String table = source.substring(source.indexOf("CREATE TABLE `formAlpha` ("));
        table = table.substring(0, table.indexOf("PRIMARY KEY"));
        Map<String, String> columns = new LinkedHashMap<>();
        var fields = Pattern.compile("`([^`]+)` (int|varchar|text|tinyint|date|timestamp)\\b").matcher(table);
        while (fields.find()) {
            columns.put(fields.group(1), fields.group(2).equals("tinyint") ? "BIT" : fields.group(2));
        }
        assertThat(columns.size()).isGreaterThan(45);
        return columns;
    }

    private Properties values(Map<String, String> schema) {
        Properties props = new Properties();
        int index = 0;
        for (var col : schema.entrySet()) {
            String value = switch (col.getValue()) {
                case "BIT" -> index % 2 == 0 ? "on" : "off";
                case "date" -> "2026/10/21";
                case "timestamp" -> "2026/10/21 12:00:00";
                default -> "FAKE " + col.getKey() + " clinical suffix </textarea>&";
            };
            props.setProperty(col.getKey(), value);
            index++;
        }
        props.setProperty("ID", "99");
        props.setProperty("demographic_no", "123");
        props.setProperty("provider_no", "17");
        return props;
    }
}
