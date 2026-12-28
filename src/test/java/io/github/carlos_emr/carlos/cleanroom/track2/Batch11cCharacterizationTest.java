/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.cleanroom.track2;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.context.support.DefaultProfileValidationSupport;
import ca.uhn.fhir.validation.FhirValidator;
import ca.uhn.fhir.validation.SchemaBaseValidator;
import ca.uhn.fhir.validation.ValidationResult;
import io.github.carlos_emr.carlos.report.data.QueryByExampleSqlValidator;
import io.github.carlos_emr.carlos.report.data.QueryByExampleValidationException;
import java.util.Properties;
import org.hl7.fhir.r4.model.Bundle;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Pure black-box characterization tests for Track 2 Batch 11c verifying test-scoped HAPI FHIR R4
 * structural validator readiness and CARLOS Query-By-Example denylist governance prerequisites.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@DisplayName("Track 2 Batch 11c — FHIR R4 Validation & Schema Governance Prerequisites")
class Batch11cCharacterizationTest {

    @Test
    void shouldValidateSyntheticFhirR4SearchsetBundle_viaTestScopedHapiValidator() {
        FhirContext r4 = FhirContext.forR4();
        DefaultProfileValidationSupport defaultSupport = new DefaultProfileValidationSupport(r4);
        assertThat(defaultSupport.fetchStructureDefinition("http://hl7.org/fhir/StructureDefinition/Bundle"))
                .isNotNull();
        assertThat(defaultSupport.fetchStructureDefinition("http://hl7.org/fhir/StructureDefinition/ServiceRequest"))
                .isNotNull();

        FhirValidator validator = r4.newValidator();
        validator.registerValidatorModule(new SchemaBaseValidator(r4));

        Bundle searchset = new Bundle();
        searchset.setType(Bundle.BundleType.SEARCHSET);
        searchset.setTotal(0);

        ValidationResult result = validator.validateWithResult(searchset);
        assertThat(result.isSuccessful()).as(result.toString()).isTrue();
    }

    @Test
    void shouldBlockSensitiveIntegrationTables_inQueryByExampleSqlValidator() {
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validate("SELECT * FROM oceansetting", new Properties()))
                .isInstanceOf(QueryByExampleValidationException.class);
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validate(
                "SELECT * FROM mobile_authorization", new Properties()))
                .isInstanceOf(QueryByExampleValidationException.class);
    }
}
