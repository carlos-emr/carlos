/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.demographic.cdsimport.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionExtDao;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsImportException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

/**
 * Pins how the immunization persister reports a prevention configuration it cannot parse.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Isolated("Clinical temporal projections use the actual default reader timezone")
class CdsImmunizationPreventionConfigUnitTest {
    @TempDir Path directory;

    private final CdsClinicalNormalizationService normalization =
            new CdsClinicalNormalizationService(new CdsFieldParser());

    private CdsImmunizationPersister writerFor(Path configured) {
        return new CdsImmunizationPersister(
                mock(PreventionDao.class),
                mock(PreventionExtDao.class),
                mock(PartialDateDao.class),
                normalization,
                "America/Toronto",
                configured.toString());
    }

    private void assertUnavailable(String configuration) throws Exception {
        Path configured = directory.resolve("preventions.xml");
        Files.writeString(configured, configuration);
        var source =
                normalization.immunization(
                        CdsClinicalFixture.record(
                                directory,
                                "Immunizations",
                                Map.of(
                                        "ImmunizationName", "FAKE vaccine",
                                        "ImmunizationType", "Tdap",
                                        "RefusedFlag/ynIndicatorsimple", "N")));
        var writer = writerFor(configured);
        assertThatThrownBy(() -> writer.validate(source))
                .isInstanceOfSatisfying(
                        CdsImportException.class,
                        e ->
                                assertThat(e.getCode())
                                        .isEqualTo("IMMUNIZATION_PREVENTION_CONFIG_UNAVAILABLE"));
    }

    @Test
    void shouldRefuseImport_whenPreventionConfigurationIsMalformed() throws Exception {
        assertUnavailable("<preventions><item name='OtherA' healthCanadaType=''");
    }

    @Test
    void shouldRefuseImport_whenPreventionConfigurationDeclaresDoctype() throws Exception {
        assertUnavailable(
                "<!DOCTYPE preventions [<!ENTITY fake 'FAKE'>]>"
                        + "<preventions><item name='OtherA' healthCanadaType='' layout='injection'/>"
                        + "</preventions>");
    }
}
