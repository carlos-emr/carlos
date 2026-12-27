/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;

import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import io.github.carlos_emr.carlos.commn.dao.EFormValueDao;
import io.github.carlos_emr.carlos.eform.data.DatabaseAP;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.eform.data.EFormApConfig;
import io.github.carlos_emr.carlos.report.data.ParameterizedSql;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import jakarta.xml.bind.JAXBContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.NestedExceptionUtils;

/** The bundled AP queries on the database, and the physical driver's lookup of their columns. */
@Tag("integration")
@Tag("dao")
@Tag("eform")
class EFormApColumnLookupIntegrationTest extends CarlosTestBase {
    @Autowired private EFormValueDao values;

    private final ParameterizedSql query = new ParameterizedSql(
            "SELECT d.last_name, p.last_name, d.last_name AS display_name"
                    + " FROM (SELECT 'FAKE first' AS last_name UNION ALL SELECT 'FAKE last' AS last_name) d"
                    + " CROSS JOIN (SELECT 'FAKE provider' AS last_name) p ORDER BY d.last_name", List.of());

    @Test
    void shouldResolveQualifiedAndAliasedColumns_whenPatientAndProviderLabelsOverlap() {
        var names = List.of("d.last_name", "p.last_name", "DISPLAY_NAME", "last_name");
        try (var spring = mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(EFormValueDao.class)).thenReturn(values);
            assertThat(EFormUtil.getValuesOrNull(names, query))
                    .containsExactly("FAKE last", "FAKE provider", "FAKE last", "FAKE last");
            var json = EFormUtil.getJsonValuesOrNull(names, query);
            assertThat(json).hasSize(2);
            assertThat(json.get(0).get("d.last_name").asText()).isEqualTo("FAKE first");
            assertThat(json.get(1).get("d.last_name").asText()).isEqualTo("FAKE last");
            assertThat(json.get(0).get("p.last_name").asText()).isEqualTo("FAKE provider");
            assertThat(json.get(1).get("DISPLAY_NAME").asText()).isEqualTo("FAKE last");
            assertThat(json.get(0).get("last_name").asText()).isEqualTo("FAKE first");
        }
    }

    /**
     * A query the database refuses leaves its field on the form empty without a word, so every bundled
     * one runs on the installed schema. The lists name the tags that have nothing to read; they may
     * only become shorter.
     */
    @Test
    @Tag("flyway-schema")
    @EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_SCHEMA", matches = "flyway")
    void shouldRunEveryBundledQuery_onTheInstalledSchema() throws Exception {
        // No table or column of either province holds these: the number of a BC family doctor, and the
        // sources of a lab order.
        var unavailable = new TreeSet<>(Set.of("bc_family_doctor_name", "bc_family_doctor_address",
                "bc_family_doctor_phone", "bc_family_doctor_fax", "bc_family_doctor_no",
                "T_vaginal_rectal_group_b_source_names", "T_chlamydia_source_names", "T_gc_source_names",
                "T_wound_source_names", "T_other_swabs_pus_source_names", "T_therapeutic_drug_monitor_source_names"));
        // Read tables that only the other province has.
        unavailable.addAll("bc".equals(System.getenv("CARLOS_TEST_MARIADB_PROVINCE"))
                ? Set.of("OHIPdxCode", "service_date", "practitioner", "ref_doctor", "fee_total", "payment_total",
                        "refund_total", "balance_owing", "bill_item_number", "bill_item_description",
                        "bill_item_service_code", "bill_item_qty", "bill_item_dx", "bill_item_amount")
                : Set.of("bcGTPAL", "bcEDD"));

        var refused = new TreeMap<String, String>();
        int queries = 0;
        try (var catalogue = EFormLoader.class.getResourceAsStream("/oscar/eform/apconfig.xml")) {
            var config = (EFormApConfig) JAXBContext.newInstance(EFormApConfig.class).createUnmarshaller()
                    .unmarshal(XmlUtils.createSecureJaxbSource(catalogue));
            for (DatabaseAP ap : config.getDatabaseAPs()) {
                if (ap.getApSQL() == null || ap.getApSQL().isBlank()) continue;
                queries++;
                try {
                    values.findDatabaseApValues(new EForm().parameterizeAllFields(ap.getApSQL()));
                } catch (RuntimeException refusal) {
                    refused.put(ap.getApName(), NestedExceptionUtils.getMostSpecificCause(refusal).getMessage());
                }
            }
        }

        assertThat(queries).isGreaterThan(300);
        assertThat(refused).containsOnlyKeys(unavailable);
    }

    @Test
    void shouldRetainStrictFailureAndLegacyPlaceholder_whenRequestedColumnIsMissing() {
        var names = List.of("d.last_name", "missing");
        try (var spring = mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(EFormValueDao.class)).thenReturn(values);
            assertThat(EFormUtil.getValuesOrNull(names, query)).isNull();
            assertThat(EFormUtil.getJsonValuesOrNull(names, query)).isNull();
            assertThat(EFormUtil.getValues(names, query)).containsExactly("FAKE last", "<(missing)NotFound>");
            var json = EFormUtil.getJsonValues(names, query);
            assertThat(json).hasSize(2);
            assertThat(json.get(0).get("d.last_name").asText()).isEqualTo("FAKE first");
            assertThat(json.get(1).get("missing").asText()).isEqualTo("<(missing)NotFound>");
        }
    }
}
