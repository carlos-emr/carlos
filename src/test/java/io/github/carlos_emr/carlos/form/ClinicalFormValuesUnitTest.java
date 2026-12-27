/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.form;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.form.model.clinical.FormBCHP;
import io.github.carlos_emr.carlos.form.model.clinical.FormConsult;
import io.github.carlos_emr.carlos.form.model.clinical.FormDischargeSummary;
import io.github.carlos_emr.carlos.form.model.clinical.FormMentalHealthForm1;
import io.github.carlos_emr.carlos.form.model.clinical.FormPositionHazard;
import java.util.Date;
import java.util.Properties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Unit tests for {@link ClinicalFormValues} covering all four header layouts, both date formats,
 * checkbox semantics, numeric blank-to-null handling, and display trimming (issue #5693).
 *
 * @since 2026-12-26
 */
@Tag("unit")
@Tag("form")
@DisplayName("ClinicalFormValues Properties mapping")
class ClinicalFormValuesUnitTest {

    @Test
    void shouldRoundTripStandardForm_withSlashAndIsoDatesAndTrimmedDisplayText() {
        Properties post = new Properties();
        post.setProperty("doc_name", "  Dr. FAKE  ");
        post.setProperty("billingreferral_no", "   ");
        post.setProperty("consultTime", "2026-03-14");
        post.setProperty("comments", "  clinical note  ");

        FormConsult entity = ClinicalFormValues.fromProperties(ClinicalForms.CONSULTANT, post);
        Date created = ClinicalFormValues.parseDate("2026/03/14", ClinicalForms.CONSULTANT.dateFormat());
        Date edited = new Date(1_742_000_000_000L);
        entity.bindHeader(42, 999998, created, edited);
        ReflectionTestUtils.setField(entity, "id", 7);

        Properties out = ClinicalFormValues.toProperties(ClinicalForms.CONSULTANT, entity);
        assertThat(out).containsEntry("ID", "7")
                .containsEntry("demographic_no", "42")
                .containsEntry("provider_no", "999998")
                .containsEntry("formCreated", "2026/03/14")
                .containsEntry("consultTime", "2026/03/14")
                .containsEntry("doc_name", "Dr. FAKE")
                .containsEntry("billingreferral_no", "")
                .containsEntry("comments", "clinical note");
        assertThat(out.getProperty("formEdited")).matches("\\d{4}/\\d{2}/\\d{2} \\d{2}:\\d{2}:\\d{2}");
    }

    @Test
    void shouldFormatDayFirstDates_forDayFirstClinicalForms() {
        Properties post = new Properties();
        post.setProperty("pg1_formDate", "28/02/2026");
        post.setProperty("pg1_patientName", "FAKE, Patient");

        FormBCHP entity = ClinicalFormValues.fromProperties(ClinicalForms.BCHP, post);
        Date created = ClinicalFormValues.parseDate("28/02/2026", ClinicalForms.BCHP.dateFormat());
        entity.bindHeader(55, 999998, created, new Date());
        ReflectionTestUtils.setField(entity, "id", 12);

        Properties out = ClinicalFormValues.toProperties(ClinicalForms.BCHP, entity);
        assertThat(out).containsEntry("formCreated", "28/02/2026")
                .containsEntry("pg1_formDate", "28/02/2026")
                .containsEntry("pg1_patientName", "FAKE, Patient");
    }

    @Test
    void shouldOmitProviderNo_forProviderlessAndStatutoryFormsAndUseLowercaseId() {
        Properties mhPost = new Properties();
        mhPost.setProperty("threatened", "ON");
        mhPost.setProperty("attempted", "checked='checked'");
        mhPost.setProperty("behaved", "off");
        mhPost.setProperty("clientName", "FAKE, Statutory");

        FormMentalHealthForm1 mh = ClinicalFormValues.fromProperties(ClinicalForms.MENTAL_HEALTH_FORM_1, mhPost);
        mh.bindHeader(88, 999998, null, new Date());
        ReflectionTestUtils.setField(mh, "id", 31);

        Properties mhOut = ClinicalFormValues.toProperties(ClinicalForms.MENTAL_HEALTH_FORM_1, mh);
        assertThat(mhOut).containsEntry("id", "31")
                .doesNotContainKey("ID")
                .doesNotContainKey("provider_no")
                .containsEntry("demographic_no", "88")
                .containsEntry("threatened", "checked='checked'")
                .containsEntry("attempted", "checked='checked'")
                .containsEntry("behaved", "")
                .containsEntry("caused", "");

        FormPositionHazard ph = ClinicalFormValues.fromProperties(ClinicalForms.POSITION_HAZARD, new Properties());
        ph.bindHeader(89, 999998, null, new Date());
        ReflectionTestUtils.setField(ph, "id", 32);

        Properties phOut = ClinicalFormValues.toProperties(ClinicalForms.POSITION_HAZARD, ph);
        assertThat(phOut).containsEntry("ID", "32").doesNotContainKey("provider_no");

        FormDischargeSummary ds = ClinicalFormValues.fromProperties(ClinicalForms.DISCHARGE_SUMMARY, new Properties());
        ds.bindHeader(90, 999998, null, new Date());
        ReflectionTestUtils.setField(ds, "id", 33L);

        Properties dsOut = ClinicalFormValues.toProperties(ClinicalForms.DISCHARGE_SUMMARY, ds);
        assertThat(dsOut).containsEntry("id", "33")
                .doesNotContainKey("ID")
                .containsEntry("provider_no", "999998");
    }
}
