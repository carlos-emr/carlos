/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.service;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference.QuickLink;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("provider")
@DisplayName("AppointmentQuickLinkService")
class AppointmentQuickLinkServiceUnitTest extends CarlosUnitTestBase {

    private static final String OWNER = "999998";
    private static final String ADDRESS = "https://example.invalid/?hin=${demographicHin}";

    private final ProviderPreferenceDao preferences = mock(ProviderPreferenceDao.class);
    private final AppointmentQuickLinkService links = new AppointmentQuickLinkService(preferences);

    private ProviderPreference stored(String... names) {
        ProviderPreference preference = new ProviderPreference();
        preference.setProviderNo(OWNER);
        for (String name : names) {
            preference.getAppointmentScreenQuickLinks().add(new QuickLink(name, ADDRESS));
        }
        when(preferences.findForUpdate(OWNER)).thenReturn(preference);
        return preference;
    }

    @Test
    void shouldAddALink_toTheLockedPreferences() {
        ProviderPreference preference = stored("FAKE first");

        links.add(OWNER, "FAKE second", ADDRESS);

        assertThat(preference.getAppointmentScreenQuickLinks()).extracting(QuickLink::getName)
                .containsExactlyInAnyOrder("FAKE first", "FAKE second");
        verify(preferences).merge(preference);
        verify(preferences, never()).find(any());
    }

    @Test
    void shouldCreateThePreferences_forAProviderWithoutAny() {
        links.add(OWNER, "FAKE link", ADDRESS);

        ArgumentCaptor<ProviderPreference> created = ArgumentCaptor.forClass(ProviderPreference.class);
        verify(preferences).persist(created.capture());
        assertThat(created.getValue().getProviderNo()).isEqualTo(OWNER);
        assertThat(created.getValue().getAppointmentScreenQuickLinks()).extracting(QuickLink::getUrl).containsExactly(ADDRESS);
    }

    @Test
    void shouldStoreNothing_ofALinkThatIsNotAllowedOrTooLong() {
        String longest = "https://example.invalid/" + "a".repeat(231);
        for (List<String> link : List.of(List.of("FAKE link", "data:,text"),
                List.of("FAKE link", "http://example.invalid/?hin=${demographicHin}"),
                List.of("n".repeat(65), longest), List.of("n".repeat(64), longest + "a"))) {
            assertThatThrownBy(() -> links.add(OWNER, link.get(0), link.get(1))).isInstanceOf(IllegalArgumentException.class);
        }
        verifyNoInteractions(preferences);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NONE", value = {"FAKE twice, FAKE twice", "NONE, ''", "'', ''"})
    void shouldRemoveOneLink_byTheNameOnThePage(String name, String named) {
        ProviderPreference preference = stored("FAKE first", name, name);

        links.remove(OWNER, named);

        assertThat(preference.getAppointmentScreenQuickLinks()).extracting(QuickLink::getName)
                .containsExactlyInAnyOrder("FAKE first", name);
        verify(preferences).merge(preference);
    }

    @Test
    void shouldLeaveThePreferencesAlone_whenNoLinkHasTheName() {
        links.remove(OWNER, "FAKE link");
        stored("FAKE first");
        links.remove(OWNER, "FAKE link");

        verify(preferences, never()).merge(any());
        verify(preferences, never()).persist(any());
    }
}
