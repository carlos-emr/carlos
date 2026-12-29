/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.prescript.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.ResourceStorageDao;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A configured formulary location that cannot be read must not leave prescribers without prices.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("prescription")
@Isolated("DrugPriceLookup and CarlosProperties hold static state")
class DrugPriceLookupIoFailureUnitTest extends CarlosUnitTestBase {

    private static final String PROPERTY = "odb_formulary_file";

    @TempDir Path directory;

    private Map<String, String> originalPrices;
    private boolean originalLoaded;
    private String originalProperty;

    @BeforeEach
    void setUp() {
        originalPrices = DrugPriceLookup.costLookup.get();
        originalLoaded = DrugPriceLookup.loaded;
        originalProperty = CarlosProperties.getInstance().getProperty(PROPERTY);
        DrugPriceLookup.loaded = false;
        DrugPriceLookup.costLookup.set(Collections.singletonMap("90000001", "1.25"));
        registerMock(ResourceStorageDao.class, mock(ResourceStorageDao.class));
    }

    @AfterEach
    void tearDown() {
        DrugPriceLookup.costLookup.set(originalPrices);
        DrugPriceLookup.loaded = originalLoaded;
        if (originalProperty == null) {
            CarlosProperties.getInstance().remove(PROPERTY);
        } else {
            CarlosProperties.getInstance().setProperty(PROPERTY, originalProperty);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing.xml", "missing/formulary.xml", ""})
    void shouldUseBundledPrices_whenConfiguredFormularyCannotBeOpened(String name) {
        // The empty name is the directory itself: it exists but is not a file.
        CarlosProperties.getInstance().setProperty(PROPERTY, directory.resolve(name).toString());

        // DIN 02536269 is priced in the bundled oscar/oscarRx/data_extract_20250730.xml.
        assertThat(DrugPriceLookup.getPriceInfoForDin("02536269")).isNotBlank();
        assertThat(DrugPriceLookup.loaded).as("the failed file is not tried again at every lookup").isTrue();
    }

    @Test
    void shouldRetainTheLastKnownPrices_whenConfiguredFormularyIsMalformed() throws Exception {
        Path file = directory.resolve("malformed.xml");
        Files.writeString(file, "<extract><formulary>");
        CarlosProperties.getInstance().setProperty(PROPERTY, file.toString());

        DrugPriceLookup.reLoadLookupInformation();

        assertThat(DrugPriceLookup.costLookup.get()).containsExactly(Map.entry("90000001", "1.25"));
        assertThat(DrugPriceLookup.loaded).isFalse();
    }
}
