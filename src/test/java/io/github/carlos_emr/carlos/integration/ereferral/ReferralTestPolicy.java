// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (c) 2026 CARLOS Contributors
package io.github.carlos_emr.carlos.integration.ereferral;

import static org.mockito.ArgumentMatchers.anyInt;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.integration.fhir.r4.FhirR4ResourcePolicy;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import java.util.Optional;

/** An enabled Ontario configuration for tests that exercise the referral resource types. */
final class ReferralTestPolicy {
    private ReferralTestPolicy() {}

    static FhirR4ResourcePolicy enabled(SmartFeatureAvailability availability) {
        EReferralConfigDao dao = mock(EReferralConfigDao.class);
        EReferralConfig config = new EReferralConfig();
        config.setEnabled(true);
        when(dao.findSingleton()).thenReturn(Optional.of(config));
        return new FhirR4ResourcePolicy(availability, dao);
    }

    /** Minimal current charts for tests that exercise referral data rather than demographics. */
    static DemographicDao charts() {
        var charts = mock(DemographicDao.class);
        when(charts.getDemographicById(anyInt())).thenAnswer(call -> {
            var chart = new Demographic();
            chart.setDemographicNo(call.getArgument(0, Integer.class));
            return chart;
        });
        return charts;
    }
}
