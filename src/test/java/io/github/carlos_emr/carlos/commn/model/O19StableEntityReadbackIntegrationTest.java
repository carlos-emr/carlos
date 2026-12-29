/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.commn.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Path;
import java.util.UUID;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The MariaDB copy test verifies the CLI's NULL substitutions. Read the same
 * row shapes through Hibernate, including a medication loaded from its lot.
 */
@Tag("integration")
@Tag("dao")
class O19StableEntityReadbackIntegrationTest {

    private static final Path MANIFEST = Path.of("debian/assets/o19-manifest/o19map_schema.json");

    @ParameterizedTest
    @ValueSource(strings = {"on", "bc"})
    void shouldHydrateStableEntities_whenNullableSourceColumnsAreMissing(String province) throws Exception {
        JsonNode manifest = new ObjectMapper().readTree(MANIFEST.toFile());
        JsonNode profile = province.equals(manifest.path("O19_PROFILE").asText())
                ? manifest : manifest.path("PROFILES").path(province);
        JsonNode columns = profile.path("PRIMITIVE_COLUMNS");
        var configuration = new Configuration()
                .addAnnotatedClass(AppointmentSearch.class)
                .addAnnotatedClass(CVCImmunization.class)
                .addAnnotatedClass(CVCMedication.class)
                .addAnnotatedClass(CVCMedicationGTIN.class)
                .addAnnotatedClass(CVCMedicationLotNumber.class)
                .addAnnotatedClass(PreventionReport.class)
                .setProperty("hibernate.connection.url", "jdbc:h2:mem:stable_" + UUID.randomUUID() + ";MODE=MySQL")
                .setProperty("hibernate.hbm2ddl.auto", "create-drop");
        try (var factory = configuration.buildSessionFactory(); var session = factory.openSession()) {
            session.beginTransaction();
            session.doWork(connection -> {
                // Hibernate's generated schema makes primitive fields NOT NULL.
                // Match the nullable Flyway columns so a missing substitution
                // fails during entity hydration, as it would after a real import.
                try (var ddl = connection.createStatement()) {
                    ddl.execute("ALTER TABLE AppointmentSearch ALTER COLUMN active DROP NOT NULL");
                    ddl.execute("ALTER TABLE CVCImmunization ALTER COLUMN versionId DROP NOT NULL");
                    ddl.execute("ALTER TABLE CVCImmunization ALTER COLUMN ispa DROP NOT NULL");
                    ddl.execute("ALTER TABLE CVCMedication ALTER COLUMN versionId DROP NOT NULL");
                    ddl.execute("ALTER TABLE CVCMedication ALTER COLUMN isBrand DROP NOT NULL");
                    ddl.execute("ALTER TABLE PreventionReport ALTER COLUMN active DROP NOT NULL");
                    ddl.execute("ALTER TABLE PreventionReport ALTER COLUMN archived DROP NOT NULL");
                }
                try (var search = connection.prepareStatement("INSERT INTO AppointmentSearch(id, active) VALUES (1, ?)");
                     var vaccine = connection.prepareStatement(
                             "INSERT INTO CVCImmunization(id, versionId, ispa) VALUES (2, ?, ?)");
                     var drug = connection.prepareStatement(
                             "INSERT INTO CVCMedication(id, versionId, isBrand) VALUES (4, ?, ?)");
                     var lot = connection.prepareStatement(
                             "INSERT INTO CVCMedicationLotNumber(id, cvcMedicationId, lotNumber) VALUES (6, 4, 'LOT-7')");
                     var report = connection.prepareStatement(
                             "INSERT INTO PreventionReport(id, active, archived) VALUES (11, ?, ?)")) {
                    search.setObject(1, importedNull(columns, "AppointmentSearch", "active"));
                    search.executeUpdate();
                    vaccine.setObject(1, importedNull(columns, "CVCImmunization", "versionId"));
                    vaccine.setObject(2, importedNull(columns, "CVCImmunization", "ispa"));
                    vaccine.executeUpdate();
                    drug.setObject(1, importedNull(columns, "CVCMedication", "versionId"));
                    drug.setObject(2, importedNull(columns, "CVCMedication", "isBrand"));
                    drug.executeUpdate();
                    lot.executeUpdate();
                    report.setObject(1, importedNull(columns, "PreventionReport", "active"));
                    report.setObject(2, importedNull(columns, "PreventionReport", "archived"));
                    report.executeUpdate();
                }
            });

            assertThat(session.find(AppointmentSearch.class, 1).isActive()).isFalse();
            var vaccine = session.find(CVCImmunization.class, 2);
            assertThat(vaccine.getVersionId()).isZero();
            assertThat(vaccine.isIspa()).isFalse();
            // The nullable, boxed generic flag stays NULL in storage.
            assertThat(vaccine.isGeneric()).isFalse();
            var drug = session.find(CVCMedicationLotNumber.class, 6).getMedication();
            assertThat(drug.getId()).isEqualTo(4);
            assertThat(drug.getVersionId()).isZero();
            assertThat(drug.isBrand()).isFalse();
            var report = session.find(PreventionReport.class, 11);
            assertThat(report.isActive()).isFalse();
            assertThat(report.isArchived()).isFalse();
            session.getTransaction().rollback();
        }
    }

    /** The import substitutes zero for NULL only for declared numeric and boolean primitives. */
    private static Integer importedNull(JsonNode columns, String table, String name) {
        for (JsonNode column : columns.path(table)) {
            if (name.equals(column.asText())) {
                return 0;
            }
        }
        return null;
    }
}
