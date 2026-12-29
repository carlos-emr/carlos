/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.nio.charset.StandardCharsets;
import java.util.Date;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.model.FormBPMH;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration tests for {@link FormBPMHDao} verifying the widened {@code formBPMH.drugs}
 * ({@code MEDIUMBLOB}, {@code V1.0.59.57}) and {@code formBPMH.note} ({@code MEDIUMTEXT},
 * {@code V1.0.59.60}) columns beyond the legacy 65,535-byte limit (#6424).
 *
 * @since 2026-12-03
 */
@Tag("integration")
@Tag("dao")
@Tag("form")
@Transactional
class FormBPMHDaoPersistenceIntegrationTest extends CarlosTestBase {

    @Autowired
    private FormBPMHDao formBPMHDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Test
    void shouldPersistAndReloadWideMedicationHistoryAndNote_beyondLegacyBlobLimit() {
        String wideDrugs = "<drugs>" + "<drug><name>Metformin 500mg</name><instruction>Take 1 tablet twice daily with meals; patient reported adherence verified</instruction></drug>".repeat(520) + "</drugs>";
        String wideNote = ("Reconciliation note line with UTF-8 café — reviewed PRN directions and non-prescription supplements.\n").repeat(750);
        assertThat(wideDrugs.getBytes(StandardCharsets.UTF_8).length).isGreaterThan(70_000);
        assertThat(wideNote.getBytes(StandardCharsets.UTF_8).length).isGreaterThan(70_000);

        FormBPMH form = new FormBPMH();
        form.setDemographicNo(980571);
        form.setProviderNo(999998);
        form.setFormCreated(new Date());
        form.setFormEdited(new Date());
        form.setOtcReviewed(Boolean.TRUE);
        form.setFamilyDrName("Dr. Synthetic");
        form.setFamilyDrPhone("416-555-0100");
        form.setFamilyDrFax("416-555-0101");
        form.setAllergies("<allergies/>");
        form.setDrugs(wideDrugs);
        form.setNote(wideNote);

        formBPMHDao.persist(form);
        entityManager.flush();
        Integer savedId = form.getId();
        assertThat(savedId).isNotNull().isPositive();

        entityManager.clear();

        FormBPMH reloaded = formBPMHDao.find(savedId);
        assertThat(reloaded).isNotNull();
        assertThat(reloaded.getDemographicNo()).isEqualTo(980571);
        assertThat(reloaded.getDrugs()).isEqualTo(wideDrugs);
        assertThat(reloaded.getNote()).isEqualTo(wideNote);
        assertThat(reloaded.getOtcReviewed()).isTrue();
    }

    @Test
    void shouldPreserveBlankAndNullableFields_whenSavingMinimalBpmhRecord() {
        FormBPMH form = new FormBPMH();
        form.setDemographicNo(980572);
        form.setProviderNo(999998);
        form.setFormCreated(new Date());
        form.setFormEdited(new Date());
        form.setNote("");
        form.setDrugs("");

        formBPMHDao.persist(form);
        entityManager.flush();
        Integer savedId = form.getId();
        entityManager.clear();

        FormBPMH reloaded = formBPMHDao.find(savedId);
        assertThat(reloaded).isNotNull();
        assertThat(reloaded.getNote()).isEmpty();
        assertThat(reloaded.getDrugs()).isEmpty();
    }
}
