/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.dao;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.integration.olis.model.OlisRequestNomenclature;
import io.github.carlos_emr.carlos.integration.olis.model.OlisResultNomenclature;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;

/**
 * Which codes the lookup of the OLIS search page lists when more match than it can show. The published
 * list holds hundreds of tolerance tests (category CHAL) for every common test, which are named after it.
 */
@Tag("integration")
@Tag("dao")
@Tag("olis")
@Tag("search")
@DisplayName("Lookup of OLIS codes in long code lists")
class OlisNomenclatureSearchIntegrationTest extends CarlosTestBase {

    private static final int MOST_LISTED = 200;

    private final OlisRequestNomenclatureDao requests = new OlisRequestNomenclatureDao();
    private final OlisResultNomenclatureDao results = new OlisResultNomenclatureDao();

    @BeforeEach
    void connectTheDaosToTheTestDatabase() {
        AutowireCapableBeanFactory factory = applicationContext.getAutowireCapableBeanFactory();
        factory.autowireBean(requests);
        factory.autowireBean(results);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Glucose", " glucose ", "gluc"})
    @DisplayName("should list the test itself before the many tests named after it")
    void shouldListTheTestItself_whenMoreResultCodesMatchThanAreListed(String typed) {
        for (int i = 0; i < MOST_LISTED + 10; i++) {
            result("1%03d-1".formatted(i), "Glucose 1H post %03d g glucose".formatted(i), "CHAL");
            result("2%03d-1".formatted(i), "Maximum glucose %03d".formatted(i), "CHAL");
        }
        result("9990-1", "Glucose", "CHEM");
        result("9991-1", "Glucose", "CHEM");
        results.flushAndClear();

        List<OlisResultNomenclature> listed = results.search(typed, MOST_LISTED);

        assertThat(listed).hasSize(MOST_LISTED).extracting(OlisResultNomenclature::getCode)
                .startsWith("9990-1", "9991-1", "1000-1", "1001-1");
        assertThat(listed).extracting(OlisResultNomenclature::getName).allMatch(name -> name.startsWith("Glucose"));
    }

    @Test
    @DisplayName("should list exact request names first, then names that begin with the text")
    void shouldListTheBestMatchesFirst_forRequestCodes() {
        request("TR1", "Urine FAKE-Test", "100");
        request("TR2", "FAKE-Test after 2 hours", "200");
        request("TR3", "FAKE-Test", "300");
        request("TR4", "FAKE-Test after 1 hour", "150");
        requests.flushAndClear();

        assertThat(requests.search("fake-test", MOST_LISTED)).extracting(OlisRequestNomenclature::getCode)
                .containsExactly("TR3", "TR4", "TR2", "TR1");
        assertThat(requests.search("fake-test", 1)).extracting(OlisRequestNomenclature::getCode).containsExactly("TR3");
    }

    @Test
    @DisplayName("should list the typed code before longer codes that contain it")
    void shouldListTheTypedCodeFirst_whenLongerCodesContainIt() {
        result("10718-7", "FAKE A", "A");
        result("718-70", "FAKE B", "B");
        result("718-7", "FAKE C", "C");
        request("TR10718-7", "FAKE A", "1");
        request("718-70", "FAKE B", "2");
        request("718-7", "FAKE C", "3");
        results.flushAndClear();

        assertThat(results.search("718-7", MOST_LISTED)).extracting(OlisResultNomenclature::getCode)
                .containsExactly("718-7", "718-70", "10718-7");
        assertThat(requests.search("718-7", MOST_LISTED)).extracting(OlisRequestNomenclature::getCode)
                .containsExactly("718-7", "718-70", "TR10718-7");
    }

    private void result(String code, String name, String category) {
        OlisResultNomenclature entry = new OlisResultNomenclature();
        entry.setCode(code);
        entry.setName(name);
        entry.setCategory(category);
        entry.setLastUpdateDate(Instant.EPOCH);
        results.upsert(entry);
    }

    private void request(String code, String name, String sortKey) {
        OlisRequestNomenclature entry = new OlisRequestNomenclature();
        entry.setCode(code);
        entry.setName(name);
        entry.setSortKey(sortKey);
        entry.setLastUpdateDate(Instant.EPOCH);
        requests.upsert(entry);
    }
}
