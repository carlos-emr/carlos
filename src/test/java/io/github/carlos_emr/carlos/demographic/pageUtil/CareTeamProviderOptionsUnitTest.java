/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.demographic.pageUtil.CareTeamProviderOptions.Option;

/**
 * Pins the rule that keeps a patient's care team through a Master Record save (issue #7003): a
 * care-team list always carries the provider the patient is assigned to, whether or not that
 * provider can still be chosen.
 *
 * <p>All providers here are synthetic.</p>
 *
 * @since 2026-12-07
 */
@Tag("unit")
@Tag("demographic")
class CareTeamProviderOptionsUnitTest {

    private static final Provider ACTIVE_DOCTOR = provider("200", "Current", "Casey", "1");
    private static final Provider SECOND_DOCTOR = provider("300", "Second", "Sam", "1");
    private static final List<Provider> DOCTORS = List.of(ACTIVE_DOCTOR, SECOND_DOCTOR);

    /** The provider table: the two active doctors, a departed one and an active non-doctor. */
    private static final Map<String, Provider> PROVIDERS = Map.of(
            "200", ACTIVE_DOCTOR,
            "300", SECOND_DOCTOR,
            "100", provider("100", "Departed", "Dana", "0"),
            "400", provider("400", "Clerk", "Chris", "1"));

    @Test
    @DisplayName("should select the assigned provider when the list offers that provider")
    void shouldSelectAssignedProvider_whenTheListOffersIt() {
        List<Option> options = CareTeamProviderOptions.of(DOCTORS, "300", PROVIDERS::get);

        assertThat(options).containsExactly(
                new Option("200", "Current,Casey", false, false),
                new Option("300", "Second,Sam", true, false));
    }

    @Test
    @DisplayName("should keep an inactive assigned provider as the selected first option, marked inactive")
    void shouldKeepAssignedProviderAsSelectedOption_whenThatProviderIsInactive() {
        List<Option> options = CareTeamProviderOptions.of(DOCTORS, "100", PROVIDERS::get);

        assertThat(options).containsExactly(
                new Option("100", "Departed,Dana", true, true),
                new Option("200", "Current,Casey", false, false),
                new Option("300", "Second,Sam", false, false));
    }

    @Test
    @DisplayName("should keep an active assigned provider who does not hold the list's role, not marked inactive")
    void shouldKeepAssignedProviderAsSelectedOption_whenThatProviderLacksTheRole() {
        List<Option> options = CareTeamProviderOptions.of(DOCTORS, "400", PROVIDERS::get);

        assertThat(options).first().isEqualTo(new Option("400", "Clerk,Chris", true, false));
        assertThat(options).hasSize(3);
    }

    @Test
    @DisplayName("should keep an assigned number that no provider record holds, shown as the number")
    void shouldKeepAssignedNumberAsSelectedOption_whenNoProviderRecordHoldsIt() {
        List<Option> options = CareTeamProviderOptions.of(DOCTORS, "999", PROVIDERS::get);

        assertThat(options).first().isEqualTo(new Option("999", "999", true, false));
        assertThat(options).hasSize(3);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " "})
    @DisplayName("should offer the selectable providers alone, none selected, when no provider is assigned")
    void shouldOfferSelectableProvidersAlone_whenNoProviderIsAssigned(String assignedNo) {
        List<Option> options = CareTeamProviderOptions.of(DOCTORS, assignedNo, PROVIDERS::get);

        assertThat(options).containsExactly(
                new Option("200", "Current,Casey", false, false),
                new Option("300", "Second,Sam", false, false));
    }

    @Test
    @DisplayName("should hold exactly one selected option whichever provider is assigned")
    void shouldHoldExactlyOneSelectedOption_forEveryAssignedProvider() {
        // What the browser relies on: with one selected option the list posts the stored value,
        // so a save that touches another field leaves the care team as it was.
        for (String assignedNo : List.of("100", "200", "300", "400", "999")) {
            List<Option> options = CareTeamProviderOptions.of(DOCTORS, assignedNo, PROVIDERS::get);

            assertThat(options).filteredOn(Option::selected).extracting(Option::providerNo)
                    .as("assigned %s", assignedNo).containsExactly(assignedNo);
        }
    }

    @Test
    @DisplayName("should keep the assignment when the list offers no provider at all")
    void shouldKeepAssignedProvider_whenTheListOffersNoProvider() {
        assertThat(CareTeamProviderOptions.of(List.of(), "100", PROVIDERS::get))
                .containsExactly(new Option("100", "Departed,Dana", true, true));
        assertThat(CareTeamProviderOptions.of(List.of(), null, PROVIDERS::get)).isEmpty();
    }

    private static Provider provider(String providerNo, String lastName, String firstName, String status) {
        Provider provider = new Provider();
        provider.setProviderNo(providerNo);
        provider.setLastName(lastName);
        provider.setFirstName(firstName);
        provider.setStatus(status);
        return provider;
    }
}
