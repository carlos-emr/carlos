/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription;
import io.github.carlos_emr.carlos.prescript.sig.NoQuantityReason;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What a prescribing card does with its quantity when its directions give none: a number CARLOS filled in goes
 * away with a reason, a number the prescriber gave stays (#7327).
 *
 * @since 2026-12-22
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("RxCardQuantityResolver")
class RxCardQuantityResolverUnitTest {

    private static final String COUNTED = "Take 1 tablet BID x 7 days";
    private static final String NO_LENGTH = "Take 1 tablet BID";
    private static final String UNREADABLE = "Use as discussed";

    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private Prescription card;

    @BeforeEach
    void drawANewCardWithTheDefaultQuantity() {
        card = new Prescription(0, "999998", 1001);
        card.setSpecial("");
        card.suggestDefaultQuantity("30");
    }

    /** Reads new directions the way the card does. */
    private void read(String directions) {
        Prescription before = card.copyForCalculation();
        card.setSpecial(directions);
        RxUtil.instrucParser(card);
        RxCardQuantityResolver.settle(before, card);
    }

    private String notice() {
        return RxCardQuantityResolver.notice(card, request);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Take 1 tablet BID x 7 days | 14 | ''",
            "Take 1 tablet BID          | 30 | Default quantity: no length of treatment.",
            "''                         | 30 | ''",
            "Use as discussed           | '' | Quantity not calculated: no clear dose.",
            "Take 1 tablet for 7 days   | '' | Quantity not calculated: no clear frequency.",
            "Take 1 tablet BID x 7 days. Do not take more than 1 tablet per day. | '' | Quantity not calculated: doses exceed the written maximum."})
    void shouldReplaceTheDefaultQuantity_whenDirectionsAreWritten(String directions, String quantity, String notice) {
        read(directions);

        assertThat(card.getDispenseQuantityText()).isEqualTo(quantity);
        assertThat(notice()).isEqualTo(notice);
    }

    @Test
    void shouldShowAReviewNoticeForAnEnteredAmount_whenTheProductWasChanged() {
        read(COUNTED);
        card.claimQuantity();
        card.recordProductChange(false);
        assertThat(notice()).contains("Check the dose and quantity");
        card.acceptParsedDirections();
        assertThat(notice()).isEmpty();
    }

    @Test
    void shouldGiveTheSameAnswer_forAnyOrderOfEdits() {
        read(COUNTED);
        read(UNREADABLE);
        assertThat(card.getDispenseQuantityText()).isEmpty();

        read(NO_LENGTH);
        assertThat(card.getDispenseQuantityText()).isEqualTo("30");

        read(UNREADABLE);
        read(COUNTED);
        assertThat(card.getDispenseQuantityText()).isEqualTo("14");
        assertThat(notice()).isEmpty();
    }

    @Test
    void shouldStoreNoQuantity_whenTheFieldIsLeftBlank() {
        read(UNREADABLE);

        assertThat(card.getRecordedQuantity()).isNull();
        assertThat(card.getRecordedUnitName()).isNull();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Use as discussed           | 45 | Check the quantity, not calculated: no clear dose.",
            "Take 1 tablet BID          | 45 | ''",
            "''                         | 45 | ''",
            "Take 1 tablet BID x 7 days | 14 | ''"})
    void shouldKeepATypedQuantity_whenDirectionsGiveNone(String directions, String quantity, String notice) {
        RxUtil.applyQuantityText(card, "45");

        read(directions);

        assertThat(card.getDispenseQuantityText()).isEqualTo(quantity);
        assertThat(notice()).isEqualTo(notice);
    }

    @Test
    void shouldKeepTheDefaultNumber_whenThePrescriberTypedItAgain() {
        card.claimQuantity();

        read(UNREADABLE);

        assertThat(card.getDispenseQuantityText()).isEqualTo("30");
        assertThat(notice()).startsWith("Check the quantity");
    }

    @ParameterizedTest
    @ValueSource(strings = {"30 g", "1 month", "2 bottles"})
    void shouldLeaveAQuantityWithAUnitAlone_whenDirectionsGiveNone(String quantity) {
        card.suggestDefaultQuantity(quantity);
        RxUtil.applyQuantityText(card, quantity);
        card.suggestQuantity(card.getQuantity());

        read(UNREADABLE);

        assertThat(card.getDispenseQuantityText()).isEqualTo(quantity);
        assertThat(notice()).isEmpty();
    }

    @Test
    void shouldNotRestoreAQuantity_whenTheCardStartedWithARecordedOne() {
        card = new Prescription(0, "999998", 1001);
        card.setQuantity("60");
        read(COUNTED);

        read(NO_LENGTH);

        assertThat(card.getDispenseQuantityText()).isEmpty();
        assertThat(notice()).isEqualTo("Quantity not calculated: no length of treatment.");
    }

    @Test
    void shouldLeaveTheFieldBlank_whenThePrescriberHasNoDefaultQuantity() {
        card.suggestDefaultQuantity("");

        read(NO_LENGTH);

        assertThat(card.getDispenseQuantityText()).isEmpty();
    }

    @Test
    void shouldSayNothing_forACustomNote() {
        card.setCustomNote(true);

        read(UNREADABLE);

        assertThat(notice()).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(NoQuantityReason.class)
    void shouldFitEveryReasonOnOneLine_inEveryLanguage(NoQuantityReason reason) {
        card.leaveQuantityBlank();
        card.setNoQuantityReason(reason, "");

        for (String language : new String[] {"en", "es", "fr", "pl", "pt-BR"}) {
            request.removeHeader("Accept-Language");
            request.addHeader("Accept-Language", language);
            assertThat(notice()).as("%s in %s", reason, language)
                    .doesNotContain("{0}", "WriteScript.").endsWith(".").hasSizeBetween(20, 90);
        }
    }
}
