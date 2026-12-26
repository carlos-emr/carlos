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
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/**
 * Shared FHIR R4 resource availability policy used by discovery and authenticated REST routes.
 * Never resolves or queries Ontario eReferral configuration outside Ontario billing regions.
 *
 * @since 2026-12-21
 */
public class FhirR4ResourcePolicy {

    /** Common FHIR R4 resource types enabled across all provinces when SMART is enabled. */
    public static final Set<String> COMMON = Set.of(
            "Patient", "Practitioner", "PractitionerRole", "Organization", "Location", "DocumentReference");

    /** Ontario-only eReferral/eConsult FHIR R4 resource types gated on Ontario billing region and enabled eReferral config. */
    public static final Set<String> REFERRAL = Set.of(
            "ServiceRequest", "Task", "Appointment", "Communication", "Questionnaire",
            "QuestionnaireResponse", "HealthcareService");

    private final SmartFeatureAvailability availability;
    private final EReferralConfigDao directConfigDao;
    private ObjectProvider<EReferralConfigDao> configDaoProvider;

    /**
     * Constructs the policy with lazy Ontario DAO resolution via {@link #setConfigDaoProvider(ObjectProvider)}.
     *
     * @param availability SmartFeatureAvailability provincial billing-region guard
     */
    public FhirR4ResourcePolicy(SmartFeatureAvailability availability) {
        this(availability, null);
    }

    /**
     * Constructs the policy with an explicit {@link EReferralConfigDao} (for tests or Ontario wiring).
     *
     * @param availability SmartFeatureAvailability provincial billing-region guard
     * @param configDao    EReferralConfigDao optional Ontario eReferral configuration DAO
     */
    public FhirR4ResourcePolicy(SmartFeatureAvailability availability, EReferralConfigDao configDao) {
        this.availability = Objects.requireNonNull(availability, "availability");
        this.directConfigDao = configDao;
    }

    /**
     * Injects a lazy Spring {@link ObjectProvider} for {@link EReferralConfigDao} so non-Ontario
     * deployments never instantiate Ontario eReferral beans during filter initialization.
     *
     * @param configDaoProvider ObjectProvider lazy provider for {@code EReferralConfigDao}
     */
    @Autowired(required = false)
    public void setConfigDaoProvider(ObjectProvider<EReferralConfigDao> configDaoProvider) {
        this.configDaoProvider = configDaoProvider;
    }

    /**
     * Reports whether this deployment runs in an Ontario billing region.
     *
     * @return boolean {@code true} only when {@code billregion=ON}
     */
    public boolean isOntario() {
        return availability.isOntarioBillingRegion();
    }

    /**
     * Loads the active Ontario {@link EReferralConfig} singleton when running in Ontario and
     * eReferral is enabled; always returns empty outside Ontario without touching Ontario tables or beans.
     *
     * @return Optional&lt;EReferralConfig&gt; enabled Ontario configuration, or empty
     */
    @Transactional(readOnly = true)
    public Optional<EReferralConfig> activeReferralConfig() {
        if (!isOntario()) {
            return Optional.empty();
        }
        EReferralConfigDao dao = directConfigDao != null
                ? directConfigDao
                : (configDaoProvider != null ? configDaoProvider.getIfAvailable() : null);
        return dao != null ? dao.findSingleton().filter(EReferralConfig::isEnabled) : Optional.empty();
    }

    /**
     * Determines whether the given FHIR R4 resource type is enabled for this deployment.
     *
     * @param type String FHIR R4 resource type name
     * @return boolean {@code true} when permitted for the clinic's region and configuration
     */
    @Transactional(readOnly = true)
    public boolean supports(String type) {
        return type != null && (COMMON.contains(type)
                || (REFERRAL.contains(type) && activeReferralConfig().isPresent()));
    }
}
