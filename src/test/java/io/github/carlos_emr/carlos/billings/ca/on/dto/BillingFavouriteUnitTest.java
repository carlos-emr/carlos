/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.on.dto;

import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingFavourite.ServiceLine;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The stored text of a favourite, which the script of the billing form reads as well. */
@Tag("unit")
@Tag("billing")
class BillingFavouriteUnitTest {

    @Test
    void shouldReadWhatItHasWritten_forServicesAndDiagnoses() {
        BillingFavourite favourite = new BillingFavourite(
                List.of(new ServiceLine("A001A", "2", "1"), new ServiceLine("E400B", "12", "0.85")), List.of("250", "401"));

        assertThat(favourite.toStoredText()).isEqualTo("A001A|2|1|E400B|12|0.85|250|401|");
        assertThat(BillingFavourite.parse(favourite.toStoredText())).isEqualTo(favourite);
    }

    @Test
    void shouldTakeUnitsAndShareFromTheirPlaces_whenTheyAreAsLongAsACode() {
        assertThat(BillingFavourite.parse("A001A|100|.9999|250|").services())
                .containsExactly(new ServiceLine("A001A", "100", ".9999"));
    }

    @Test
    void shouldSkipWhatIsNeitherCodeNorDiagnosis_inAnImportedText() {
        assertThat(BillingFavourite.parse("|FAKE text|250||A001A"))
                .isEqualTo(new BillingFavourite(List.of(new ServiceLine("A001A", "", "")), List.of("250")));
        assertThat(BillingFavourite.parse("")).isEqualTo(new BillingFavourite(List.of(), List.of()));
    }
}
