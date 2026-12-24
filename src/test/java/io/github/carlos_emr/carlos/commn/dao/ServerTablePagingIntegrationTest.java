// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
package io.github.carlos_emr.carlos.commn.dao;

import static org.assertj.core.api.Assertions.*;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

@Tag("integration") @Tag("dao") @Transactional
class ServerTablePagingIntegrationTest extends CarlosTestBase {
    @Autowired private ProfessionalSpecialistDao specialists;
    @jakarta.persistence.PersistenceContext(unitName = "entityManagerFactory")
    private jakarta.persistence.EntityManager entityManager;

    @Test
    void shouldBoundRowsAndRetainEverySpecialist_whenTraversingDuplicateNames() {
        String prefix = "Page" + Long.toString(System.nanoTime(), 36);
        Set<Integer> expected = new HashSet<>();
        for (int i = 0; i < 37; i++) {
            var specialist = new ProfessionalSpecialist();
            specialist.setFirstName("Same");
            specialist.setLastName(prefix);
            specialist.setDeleted(false);
            specialists.persist(specialist);
            expected.add(specialist.getId());
        }
        Set<Integer> actual = new HashSet<>();
        for (int i = 0; i < 3; i++) {
            var page = specialists.findDirectoryPage(null, prefix, "", null, null, true, i);
            assertThat(page.total()).isEqualTo(37);
            assertThat(page.rows()).hasSizeLessThanOrEqualTo(15);
            for (var row : page.rows()) assertThat(actual.add(row.getId())).isTrue();
        }
        assertThat(actual).isEqualTo(expected);
        var last = specialists.findDirectoryPage(null, prefix, "", null, null, true, 999);
        assertThat(last.page()).isEqualTo(2);
        assertThat(last.rows()).hasSize(7);
    }

    @Test
    void shouldApplyDirectoryFiltersAndVisibility_whenSelectingReferralLabels() {
        String marker = "Lab" + Long.toString(System.nanoTime(), 36);
        var specialist = new ProfessionalSpecialist();
        specialist.setLastName(marker);
        specialist.setFirstName("Label");
        specialist.setReferralNo("5317");
        specialist.setSpecialtyType("Cardiology");
        specialist.setStreetAddress("123 Clinic Street");
        specialist.setDeleted(false);
        specialists.persist(specialist);
        entityManager.flush();

        assertThat(specialists.findDirectoryPage("5317", marker, "Lab", "Cardio", "Clinic", false, 0).rows())
                .extracting(ProfessionalSpecialist::getId).containsExactly(specialist.getId());
        assertThat(specialists.findDirectoryPage("5318", marker, "Lab", "Cardio", "Clinic", false, 0).rows()).isEmpty();
        assertThat(specialists.findDirectoryPage("5317", marker + "X", "Lab", "Cardio", "Clinic", false, 0).rows()).isEmpty();
        assertThat(specialists.findDirectoryPage("5317", marker, "Other", "Cardio", "Clinic", false, 0).rows()).isEmpty();
        assertThat(specialists.findDirectoryPage("5317", marker, "Lab", "Neurology", "Clinic", false, 0).rows()).isEmpty();
        assertThat(specialists.findDirectoryPage("5317", marker, "Lab", "Cardio", "Other Street", false, 0).rows()).isEmpty();
        assertThat(specialists.findDirectoryPage(" ", null, null, "", "", false, 0).rows()).isEmpty();
        specialist.setHideFromView(true);
        entityManager.flush();
        assertThat(specialists.findDirectoryPage(null, marker, null, null, null, false, 0).rows()).isEmpty();
        assertThat(specialists.findDirectoryPage(null, marker, null, null, null, true, 0).rows())
                .extracting(ProfessionalSpecialist::getId).containsExactly(specialist.getId());
    }

    @Test
    void shouldKeepSearchValuesBound_whenCriteriaContainSqlSyntax() {
        String prefix = "Sql" + java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        ProfessionalSpecialist specialist = new ProfessionalSpecialist();
        specialist.setFirstName("Same");
        specialist.setLastName(prefix);
        specialist.setDeleted(false);
        specialists.persist(specialist);
        entityManager.flush();

        assertThat(specialists.findDirectoryPage(null, prefix, "", null, null, true, 0).rows())
                .extracting(ProfessionalSpecialist::getId).containsExactly(specialist.getId());

        for (String payload : List.of("' OR '1'='1", "'; DROP TABLE professionalSpecialists; --", "%' UNION SELECT 1 --")) {
            assertThat(specialists.findDirectoryPage(payload, null, null, null, null, true, 0).rows()).isEmpty();
            assertThat(specialists.findDirectoryPage(null, payload, null, null, null, true, 0).rows()).isEmpty();
            assertThat(specialists.findDirectoryPage(null, null, payload, null, null, true, 0).rows()).isEmpty();
            assertThat(specialists.findDirectoryPage(null, null, null, payload, null, true, 0).rows()).isEmpty();
            assertThat(specialists.findDirectoryPage(null, null, null, null, payload, true, 0).rows()).isEmpty();
        }
    }
}
