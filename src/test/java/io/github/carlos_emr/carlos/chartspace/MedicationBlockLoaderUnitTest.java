/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.chartspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Unit tests for {@link MedicationBlockLoader}: the legacy Medications box's rows and colour rules
 * as ChartSpace JSON. No Spring context; the prescription list is a test seam.
 *
 * @since 2026-11-30
 */
@Tag("unit")
@DisplayName("MedicationBlockLoader")
class MedicationBlockLoaderUnitTest {

    private static final long DAY = 24L * 60L * 60L * 1000L;

    private SecurityInfoManager security;
    private LoggedInInfo info;
    private List<Prescription> stored;
    private AtomicInteger reads;
    private MedicationBlockLoader loader;

    @BeforeEach
    void setUp() {
        security = mock(SecurityInfoManager.class);
        info = mock(LoggedInInfo.class);
        stored = new ArrayList<>();
        reads = new AtomicInteger();
        loader = new MedicationBlockLoader(security, demographicNo -> {
            reads.incrementAndGet();
            assertThat(demographicNo).isEqualTo(2);
            return stored;
        });
    }

    private void allowRxRead() {
        when(security.hasPrivilege(any(), eq("_rx"), eq("r"), eq("2"))).thenReturn(true);
    }

    private static Date day(int year, int month, int dayOfMonth) {
        return new java.util.GregorianCalendar(year, month - 1, dayOfMonth).getTime();
    }

    private static Prescription drug(String special, long endOffsetDays) {
        Prescription p = new Prescription(1, "999998", 2);
        p.setSpecial(special);
        p.setBrandName("FAKE BRAND");
        p.setEndDate(new Date(System.currentTimeMillis() + endOffsetDays * DAY));
        return p;
    }

    @Test
    @DisplayName("should read an imported medication's dates through CDS in the provider's locale, and keep its quantity")
    void shouldUseCdsDatesAndLocale_forImportedMedication() {
        allowRxRead();
        when(info.getLocale()).thenReturn(java.util.Locale.CANADA_FRENCH);
        io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean prefs =
                mock(io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean.class);
        when(prefs.getMedicationStartDate()).thenReturn("on");
        io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsTemporalReadService cds =
                mock(io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsTemporalReadService.class,
                        org.mockito.Mockito.RETURNS_DEEP_STUBS);
        Prescription drug = drug("FAKE IMPORTED 10 MG Qty:30", 60);
        drug.setCustomName("");
        drug.setCdsCurrentness("Current");
        drug.setOutsideProviderName("");
        drug.setLongTerm(true);
        when(cds.medicationStart(any(), any(), org.mockito.ArgumentMatchers.anyBoolean()).display()).thenReturn("2026");
        stored.add(drug);

        MedicationBlockDto.Item item = new MedicationBlockLoader(security, demographicNo -> stored, cds,
                providerNo -> prefs).load(info, 2).items().get(0);

        assertThat(item.name()).as("empty custom name: the brand name").isEqualTo("FAKE BRAND");
        assertThat(item.dates()).isEqualTo("Start Date:2026");
        assertThat(item.instructions()).as("an imported medication keeps its quantity")
                .isEqualTo("FAKE IMPORTED 10 MG Qty:30");
        assertThat(item.external()).isFalse();
        assertThat(item.longTerm()).isTrue();
        assertThat(item.expiringSoon()).as("long-term never expires soon").isFalse();
    }

    @Test
    @DisplayName("should be created by Spring with the legacy preference reader, under the medications id")
    void shouldBuildWithLegacyPreferences_forSpring() {
        MedicationBlockLoader spring = new MedicationBlockLoader(security,
                mock(io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsTemporalReadService.class));

        assertThat(spring.blockId()).isEqualTo(MedicationBlockLoader.BLOCK_ID);
        assertThat(spring.load(info, 2).status()).as("no _rx read: nothing read").isEqualTo(BlockStatus.NO_ACCESS);
    }

    @Test
    @DisplayName("should keep only an OK box's items, and give missing text as empty")
    void shouldNormaliseItems_inTheDto() {
        MedicationBlockDto.Item bare = new MedicationBlockDto.Item(null, null, false, true, false, false, false);
        assertThat(bare.name()).isEmpty();
        assertThat(bare.instructions()).isEmpty();
        assertThat(bare.dates()).isEmpty();
        assertThat(new MedicationBlockDto(BlockStatus.OK, null).items()).isEmpty();
        assertThat(new MedicationBlockDto(BlockStatus.ERROR, List.of(bare)).items()).isEmpty();
        assertThat(new MedicationBlockDto(BlockStatus.OK, List.of(bare)).items()).containsExactly(bare);
    }

    @Test
    @DisplayName("should add the start and end dates the provider's CPP preferences choose, as the legacy box does")
    void shouldAddPreferenceDates_whenPreferencesOn() {
        allowRxRead();
        io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean prefs =
                mock(io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean.class);
        when(prefs.getMedicationStartDate()).thenReturn("on");
        when(prefs.getMedicationEndDate()).thenReturn("on");
        when(info.getLocale()).thenReturn(java.util.Locale.CANADA);
        Prescription drug = drug("FAKE AMOXICILLIN 500 MG 1 TID", 60);
        drug.setRxDate(day(2026, 3, 4));
        drug.setEndDate(day(2026, 5, 6));
        stored.add(drug);
        MedicationBlockLoader withPrefs = new MedicationBlockLoader(security, demographicNo -> stored, null,
                providerNo -> prefs);

        String dates = withPrefs.load(info, 2).items().get(0).dates();

        assertThat(dates).isEqualTo("Start Date:2026-03-04 End Date:2026-05-06");
        assertThat(loader.load(info, 2).items().get(0).dates()).as("preferences off: none").isEmpty();
    }

    @Test
    @DisplayName("should format a stored medication's start and end dates in the provider's locale")
    void shouldFormatEndDateInProviderLocale_forStoredMedication() {
        allowRxRead();
        // Thai digits and the Buddhist year: output no other locale would give.
        when(info.getLocale()).thenReturn(java.util.Locale.forLanguageTag("th-TH-u-nu-thai"));
        io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean prefs =
                mock(io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean.class);
        when(prefs.getMedicationStartDate()).thenReturn("on");
        when(prefs.getMedicationEndDate()).thenReturn("on");
        Prescription drug = drug("FAKE AMOXICILLIN 500 MG 1 TID", 60);
        drug.setRxDate(day(2026, 3, 4));
        drug.setEndDate(day(2026, 5, 6));
        stored.add(drug);

        MedicationBlockDto.Item item = new MedicationBlockLoader(security, demographicNo -> stored, null,
                providerNo -> prefs).load(info, 2).items().get(0);

        assertThat(item.longTerm()).isFalse();
        assertThat(item.dates()).isEqualTo("Start Date:\u0E52\u0E55\u0E56\u0E59-\u0E50\u0E53-\u0E50\u0E54"
                + " End Date:\u0E52\u0E55\u0E56\u0E59-\u0E50\u0E55-\u0E50\u0E56");
    }

    @Test
    @DisplayName("should format the preference dates in the server's locale when the session carries none")
    void shouldFormatDatesInDefaultLocale_whenSessionHasNoLocale() {
        allowRxRead();
        // No locale on the session (the mock answers null): the JVM default decides, so make it
        // one whose digits no fallback to a fixed locale would give.
        java.util.Locale previous = java.util.Locale.getDefault();
        java.util.Locale.setDefault(java.util.Locale.forLanguageTag("th-TH-u-nu-thai"));
        try {
            io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean prefs =
                    mock(io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean.class);
            when(prefs.getMedicationStartDate()).thenReturn("on");
            Prescription drug = drug("FAKE AMOXICILLIN 500 MG 1 TID", 60);
            drug.setRxDate(day(2026, 3, 4));
            stored.add(drug);

            MedicationBlockDto.Item item = new MedicationBlockLoader(security, demographicNo -> stored, null,
                    providerNo -> prefs).load(info, 2).items().get(0);

            assertThat(item.dates()).isEqualTo("Start Date:\u0E52\u0E55\u0E56\u0E59-\u0E50\u0E53-\u0E50\u0E54");
        } finally {
            java.util.Locale.setDefault(previous);
        }
    }

    @Test
    @DisplayName("should list the medications without dates, logging no drug text, when the preferences cannot be read")
    void shouldListMedicationsWithoutDates_whenPreferencesFail() {
        allowRxRead();
        stored.add(drug("FAKE AMOXICILLIN 500 MG 1 TID", 60));
        MedicationBlockLoader failing = new MedicationBlockLoader(security, demographicNo -> stored, null,
                providerNo -> {
                    throw new IllegalStateException("FAKE AMOXICILLIN preference row");
                });

        try (io.github.carlos_emr.carlos.test.logging.LogCapture log =
                     io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(MedicationBlockLoader.class)) {
            MedicationBlockDto dto = failing.load(info, 2);

            assertThat(dto.status()).isEqualTo(BlockStatus.OK);
            assertThat(dto.items()).extracting(MedicationBlockDto.Item::instructions)
                    .containsExactly("FAKE AMOXICILLIN 500 MG 1 TID");
            assertThat(dto.items().get(0).dates()).isEmpty();
            assertThat(log.messages()).singleElement().asString()
                    .contains("medications").contains("IllegalStateException").doesNotContain("FAKE");
        }
    }

    @Test
    @DisplayName("should list every medication without dates when an imported medication's dates cannot be read")
    void shouldListMedicationsWithoutDates_whenImportedDatesFail() {
        allowRxRead();
        when(info.getLocale()).thenReturn(java.util.Locale.CANADA);
        io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean prefs =
                mock(io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean.class);
        when(prefs.getMedicationStartDate()).thenReturn("on");
        io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsTemporalReadService cds =
                mock(io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsTemporalReadService.class);
        when(cds.medicationStart(any(), any(), org.mockito.ArgumentMatchers.anyBoolean()))
                .thenThrow(new IllegalStateException("FAKE database failure"));
        Prescription local = drug("FAKE LOCAL", 60);
        local.setRxDate(day(2026, 3, 4));
        Prescription imported = drug("FAKE IMPORTED", 60);
        imported.setCdsCurrentness("Current");
        stored.addAll(List.of(local, imported));

        try (io.github.carlos_emr.carlos.test.logging.LogCapture log =
                     io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(MedicationBlockLoader.class)) {
            MedicationBlockDto dto = new MedicationBlockLoader(security, demographicNo -> stored, cds,
                    providerNo -> prefs).load(info, 2);

            assertThat(dto.status()).isEqualTo(BlockStatus.OK);
            assertThat(dto.items()).extracting(MedicationBlockDto.Item::instructions)
                    .containsExactly("FAKE LOCAL", "FAKE IMPORTED");
            assertThat(dto.items()).extracting(MedicationBlockDto.Item::dates).containsExactly("", "");
            assertThat(log.messages()).singleElement().asString().doesNotContain("FAKE");
        }
    }

    @Test
    @DisplayName("should answer NO_ACCESS without reading prescriptions when _rx read is missing")
    void shouldReturnNoAccess_whenRxReadMissing() {
        stored.add(drug("FAKE AMOXICILLIN 500 MG 1 TID", 60));

        MedicationBlockDto dto = loader.load(info, 2);

        assertThat(dto.status()).isEqualTo(BlockStatus.NO_ACCESS);
        assertThat(dto.items()).isEmpty();
        assertThat(reads).hasValue(0);
    }

    @Test
    @DisplayName("should answer EMPTY when only archived or chart-hidden medications are on file")
    void shouldReturnEmpty_whenEveryMedicationIsArchivedOrHidden() {
        allowRxRead();
        Prescription archived = drug("FAKE ARCHIVED", 60);
        archived.setArchived("true");
        Prescription hidden = drug("FAKE HIDDEN", 60);
        hidden.setHideCpp(true);
        stored.addAll(List.of(archived, hidden));

        assertThat(loader.load(info, 2).status()).isEqualTo(BlockStatus.EMPTY);
    }

    @Test
    @DisplayName("should list active medications first, keeping the list order within each group")
    void shouldListActiveFirst_inStoredOrder() {
        allowRxRead();
        stored.add(drug("FAKE EXPIRED ONE", -60));
        stored.add(drug("FAKE CURRENT ONE", 60));
        stored.add(drug("FAKE EXPIRED TWO", -90));
        Prescription longTerm = drug("FAKE LONG TERM", -400);
        longTerm.setLongTerm(true);
        stored.add(longTerm);

        MedicationBlockDto dto = loader.load(info, 2);

        assertThat(dto.status()).isEqualTo(BlockStatus.OK);
        assertThat(dto.items()).extracting(MedicationBlockDto.Item::instructions)
                .containsExactly("FAKE CURRENT ONE", "FAKE LONG TERM", "FAKE EXPIRED ONE", "FAKE EXPIRED TWO");
    }

    @Test
    @DisplayName("should carry the legacy colour rules as flags")
    void shouldFlagLegacyColourRules_onEachItem() {
        long now = System.currentTimeMillis();
        Prescription endingSoon = drug("FAKE ENDING SOON", 10);
        Prescription expired = drug("FAKE EXPIRED", -10);
        Prescription longTerm = drug("FAKE LONG TERM", 10);
        longTerm.setLongTerm(true);
        Prescription external = drug("FAKE EXTERNAL", 60);
        external.setOutsideProviderName("FAKE-Outside");
        Prescription discontinued = drug("FAKE DISCONTINUED", 60);
        discontinued.setDiscontinued(true);

        MedicationBlockDto.Item soon = MedicationBlockLoader.toItem(endingSoon, now);
        assertThat(soon.current()).isTrue();
        assertThat(soon.expiringSoon()).isTrue();
        assertThat(soon.longTerm()).isFalse();

        MedicationBlockDto.Item old = MedicationBlockLoader.toItem(expired, now);
        assertThat(old.current()).isFalse();
        assertThat(old.expiringSoon()).isFalse();

        MedicationBlockDto.Item lt = MedicationBlockLoader.toItem(longTerm, now);
        assertThat(lt.longTerm()).isTrue();
        assertThat(lt.expiringSoon()).as("a long-term medication never shows as ending soon").isFalse();

        assertThat(MedicationBlockLoader.toItem(external, now).external()).isTrue();
        assertThat(MedicationBlockLoader.toItem(discontinued, now).discontinued()).isTrue();
    }

    @Test
    @DisplayName("should use the custom name, else the brand name, and drop the refill quantity from the line")
    void shouldBuildNameAndLine_asTheLegacyBox() {
        Prescription p = drug("FAKE AMOXICILLIN 500 MG\n1 TID; x 10 days", 60);
        p.setRefillQuantity(2);
        p.setRefillDuration(30);
        MedicationBlockDto.Item branded = MedicationBlockLoader.toItem(p, System.currentTimeMillis());
        assertThat(branded.name()).isEqualTo("FAKE BRAND");
        assertThat(branded.instructions())
                .startsWith("FAKE AMOXICILLIN 500 MG")
                .doesNotContain("Refill:")
                .doesNotContain("Qty:")
                .doesNotContain(";");

        p.setCustomName("FAKE CUSTOM");
        assertThat(MedicationBlockLoader.toItem(p, System.currentTimeMillis()).name()).isEqualTo("FAKE CUSTOM");
    }

    @Test
    @DisplayName("should keep stored markup as text in the JSON item, never interpret it")
    void shouldKeepMarkupAsText_inItems() {
        allowRxRead();
        stored.add(drug("<img src=x onerror=alert(1)>", 60));

        assertThat(loader.load(info, 2).items().get(0).instructions()).isEqualTo("<img src=x onerror=alert(1)>");
    }

    @Test
    @DisplayName("should drop bare Repeats and localized footers when quantity is blank")
    void shouldDropBareRepeatsFooter_whenQuantityIsBlank() {
        Prescription p = drug("FAKE CREAM 1%\nApply thinly BID\nRepeats:0", 60);
        MedicationBlockDto.Item item = MedicationBlockLoader.toItem(p, System.currentTimeMillis());

        assertThat(item.instructions())
                .isEqualTo("FAKE CREAM 1%  Apply thinly BID")
                .doesNotContain("Repeats:");

        Prescription fr = drug("FAKE CREME 1%\nAppliquer BID\nQt\u00e9/Mitte:30 R\u00e9p\u00e9titions:1", 60);
        assertThat(MedicationBlockLoader.toItem(fr, System.currentTimeMillis()).instructions())
                .isEqualTo("FAKE CREME 1%  Appliquer BID");
    }
}
