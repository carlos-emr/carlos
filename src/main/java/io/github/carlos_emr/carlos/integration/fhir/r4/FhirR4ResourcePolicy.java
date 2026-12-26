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
package io.github.carlos_emr.carlos.integration.fhir.r4;

import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import java.util.Optional;
import java.util.Set;
import org.springframework.transaction.annotation.Transactional;

/** Shared by discovery and authenticated routes. Never resolve Ontario configuration outside Ontario. */
public class FhirR4ResourcePolicy {

    public static final Set<String> COMMON = Set.of(
            "Patient", "Practitioner", "PractitionerRole", "Organization", "Location", "DocumentReference");
    public static final Set<String> REFERRAL = Set.of(
            "ServiceRequest", "Task", "Appointment", "Communication", "Questionnaire",
            "QuestionnaireResponse", "HealthcareService");

    private final SmartFeatureAvailability availability;
    private final EReferralConfigDao configDao;

    public FhirR4ResourcePolicy(SmartFeatureAvailability availability, EReferralConfigDao configDao) {
        this.availability = availability;
        this.configDao = configDao;
    }

    public boolean isOntario() {
        return availability.isOntarioBillingRegion();
    }

    @Transactional(readOnly = true)
    public Optional<EReferralConfig> activeReferralConfig() {
        return isOntario() ? configDao.findSingleton().filter(EReferralConfig::isEnabled) : Optional.empty();
    }

    @Transactional(readOnly = true)
    public boolean supports(String type) {
        return type != null && (COMMON.contains(type)
                || (REFERRAL.contains(type) && activeReferralConfig().isPresent()));
    }
}
