/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.operation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("unit")
@DisplayName("Clinician in whose name a new order is made")
class OrderingPractitionerOperationTest {
    private static final String USER = OperationFixture.USER;
    private static final String DOCTOR = "202";

    private final OperationFixture fixture = new OperationFixture();
    private final ProviderDao providers = mock(ProviderDao.class);
    private final Map<String, String> site = new HashMap<>();
    private final Demographic chart = new Demographic();
    private final OrderingPractitionerOperation operation;

    OrderingPractitionerOperationTest() {
        var charts = mock(DemographicManager.class);
        when(charts.getDemographic(any(), anyInt())).thenReturn(chart);
        operation = new OrderingPractitionerOperation(fixture.security, charts, providers,
                new PublishedSettings(site::get, mock(PropertyDao.class), mock(UserPropertyDAO.class)));
        chart.setProviderNo(DOCTOR);
    }

    private Provider clinician(String number, String last, String first, String ohip, String comments) {
        var provider = OperationFixture.provider(number, last, first, ohip);
        provider.setComments(comments);
        when(providers.getProvider(number)).thenReturn(provider);
        return provider;
    }

    private static String specialty(String code) {
        return "<xml_p_specialty_code>" + code + "</xml_p_specialty_code>";
    }

    private Map<String, Object> order(String siteOverride, String unnumbered) throws OperationFailure {
        var result = operation.execute(fixture.reading(), Map.of("siteOverride", siteOverride, "unnumbered", unnumbered));
        assertThat(result.state()).isEqualTo(OperationResult.State.OK);
        assertThat(result.rows()).hasSize(1);
        return result.rows().getFirst();
    }

    @Test
    void shouldUseUserWithOwnSpecialty_whenBothHaveNumber() throws Exception {
        clinician(USER, "FAKE-Userson", "Una", "111111", specialty("26"));
        clinician(DOCTOR, "FAKE-Doctor", "Dee", "222222", specialty("13"));

        assertThat(order("none", "user")).isEqualTo(Map.of("name", "FAKE-Userson, Una", "number", "0000-111111-26",
                "billingNumber", "111111", "specialty", "26", "source", "user"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void shouldNameChartProviderWithOwnSpecialty_whenUserHasNoNumber(String missing) throws Exception {
        clinician(USER, "FAKE-Userson", "Una", missing, specialty("26"));
        clinician(DOCTOR, "FAKE-Doctor", "Dee", "222222", specialty("13"));

        assertThat(order("none", "user")).isEqualTo(Map.of("name", "FAKE-Doctor, Dee", "number", "0000-222222-13",
                "billingNumber", "222222", "specialty", "13", "source", "chartProvider", "warning", "chartProviderNumber"));
    }

    @ParameterizedTest
    @CsvSource({"user, 'FAKE-Userson, Una'", "blank, "})
    void shouldLeaveNumberBlankAndWarn_whenNobodyHasNumber(String unnumbered, String name) throws Exception {
        clinician(USER, "FAKE-Userson", "Una", null, specialty("26"));
        clinician(DOCTOR, "FAKE-Doctor", "Dee", null, specialty("13"));

        var row = order("pair", unnumbered);

        assertThat(row).doesNotContainKeys("number", "billingNumber", "specialty").containsEntry("warning", "noNumber").containsEntry("source", "none");
        assertThat(row.get("name")).isEqualTo(name);
    }

    @Test
    void shouldNotBorrowNumber_whenUserIsChartProviderWithoutNumber() throws Exception {
        clinician(USER, "FAKE-Userson", "Una", null, null);
        chart.setProviderNo(USER);

        assertThat(order("none", "user")).isEqualTo(Map.of("name", "FAKE-Userson, Una", "source", "none", "warning", "noNumber"));
    }

    @Test
    void shouldNotWarn_whenUserIsChartProviderWithNumber() throws Exception {
        clinician(USER, "FAKE-Userson", "Una", "111111", null);
        chart.setProviderNo(USER);

        assertThat(order("none", "user")).containsEntry("number", "0000-111111-00").containsEntry("source", "user").doesNotContainKey("warning");
    }

    @Test
    void shouldUseSitePair_whenBothSettingsAreFilledIn() throws Exception {
        clinician(USER, "FAKE-Userson", "Una", "111111", null);
        site.putAll(Map.of("lab_req_provider", " FAKE-Site, Sid ", "lab_req_billing_no", "0000-999999-00"));

        assertThat(order("pair", "user")).isEqualTo(Map.of("name", "FAKE-Site, Sid", "number", "0000-999999-00", "source", "site"));
        assertThat(order("none", "user")).containsEntry("name", "FAKE-Userson, Una").containsEntry("number", "0000-111111-00");
    }

    @ParameterizedTest
    @CsvSource({"lab_req_provider, 'FAKE-Site, Sid'", "lab_req_billing_no, 0000-999999-00"})
    void shouldIgnoreBothSettingsAndWarn_whenOnlyOneIsFilledIn(String filled, String value) throws Exception {
        clinician(USER, "FAKE-Userson", "Una", "111111", null);
        site.putAll(Map.of("lab_req_provider", "", "lab_req_billing_no", " "));
        site.put(filled, value);

        assertThat(order("pair", "user")).containsEntry("name", "FAKE-Userson, Una").containsEntry("number", "0000-111111-00")
                .containsEntry("siteWarning", "siteSettingIncomplete").doesNotContainKey("warning");
        assertThat(order("none", "user")).doesNotContainKey("siteWarning");
    }

    @Test
    void shouldReportBothWarnings_whenSiteIsIncompleteAndUserHasNoNumber() throws Exception {
        clinician(USER, "FAKE-Userson", "Una", null, null);
        clinician(DOCTOR, "FAKE-Doctor", "Dee", "222222", null);
        site.put("lab_req_provider", "FAKE-Site, Sid");

        assertThat(order("pair", "user")).containsEntry("name", "FAKE-Doctor, Dee").containsEntry("warning", "chartProviderNumber")
                .containsEntry("siteWarning", "siteSettingIncomplete");
    }

    @ParameterizedTest
    @ValueSource(strings = {"<xml_p_specialty_code>26", "26</xml_p_specialty_code>", "</xml_p_specialty_code>26<xml_p_specialty_code>",
            "<xml_p_specialty_code> </xml_p_specialty_code>", "<xml_p_specialty_code><b>26</b></xml_p_specialty_code>",
            "<xml_p_specialty_code>26</xml_p_fax>", "plain comment", ""})
    void shouldUseGeneralSpecialty_whenSpecialtyIsMalformed(String comments) throws Exception {
        clinician(USER, "FAKE-Userson", "Una", "111111", comments);

        assertThat(order("none", "user")).containsEntry("number", "0000-111111-00").containsEntry("specialty", "00");
    }

    @Test
    void shouldSetNothing_whenChartProviderIsRequiredAndMissing() throws Exception {
        clinician(USER, "FAKE-Userson", "Una", "111111", null);
        chart.setProviderNo(" ");

        var result = operation.execute(fixture.reading(), Map.of("siteOverride", "none", "unnumbered", "user", "requireChartProvider", true));

        assertThat(result.rows()).containsExactly(Map.of("warning", "noChartProvider"));
        assertThat(order("none", "user")).containsEntry("name", "FAKE-Userson, Una").doesNotContainKey("warning");
    }

    @Test
    void shouldRefuseSavedOrder_withoutLookingAnyoneUp() {
        assertThatThrownBy(() -> operation.execute(fixture.saved(), Map.of("siteOverride", "pair", "unnumbered", "user")))
                .isInstanceOf(OperationFailure.class).hasMessageContaining("saved order keeps the clinician");
        verifyNoInteractions(providers);
    }

    @Test
    void shouldHideEverything_whenChartIsNotReadable() throws Exception {
        fixture.deny("_demographic", "r");

        var result = operation.execute(fixture.reading(), Map.of("siteOverride", "pair", "unnumbered", "user"));

        assertThat(result.state()).isEqualTo(OperationResult.State.DENIED);
        assertThat(result.rows()).isEmpty();
        verifyNoInteractions(providers);
    }

    @Test
    void shouldOfferNoParameter_forMixedPair() {
        assertThat(operation.input().keySet()).containsExactlyInAnyOrder("siteOverride", "unnumbered", "requireChartProvider");
        for (var mixed : List.of("independent", "numberOnly", "together")) {
            assertThat(operation.input().get("siteOverride").fixed()).isTrue();
            clinician(USER, "FAKE-Userson", "Una", "111111", null);
            assertThat(invalid(mixed)).isTrue();
        }
    }

    private boolean invalid(String siteOverride) {
        try {
            return operation.execute(fixture.reading(), Map.of("siteOverride", siteOverride, "unnumbered", "user")).state() == OperationResult.State.FAILED;
        } catch (OperationFailure refused) {
            return true;
        }
    }

    /** Every combination of who has which number and which specialty, of the site settings and of the parameters. */
    @Test
    void shouldReturnNumberOfNamedPerson_inEveryCombination() throws Exception {
        record Person(String name, String number, String specialty) { }
        var values = new ArrayList<String>();
        values.add(null);
        values.addAll(List.of("", " "));
        int checked = 0;
        for (var userNumber : with(values, "111111")) for (var doctorNumber : with(values, "222222"))
            for (var siteName : with(values, "FAKE-Site, Sid")) for (var siteNumber : with(values, "0000-999999-77"))
                for (var chartProvider : with(values, DOCTOR, USER, "gone")) for (var override : List.of("pair", "none"))
                    for (var unnumbered : List.of("user", "blank")) {
                        clinician(USER, "FAKE-Userson", "Una", userNumber, specialty("26"));
                        clinician(DOCTOR, "FAKE-Doctor", "Dee", doctorNumber, specialty("13"));
                        chart.setProviderNo(chartProvider);
                        site.put("lab_req_provider", siteName);
                        site.put("lab_req_billing_no", siteNumber);
                        var people = List.of(new Person("FAKE-Userson, Una", "0000-111111-26", "26"),
                                new Person("FAKE-Doctor, Dee", "0000-222222-13", "13"), new Person("FAKE-Site, Sid", "0000-999999-77", null));

                        var row = order(override, unnumbered);

                        if (row.get("number") == null) {
                            assertThat(row).containsEntry("warning", "noNumber").doesNotContainKeys("specialty", "billingNumber");
                            assertThat(row.get("name")).isIn(null, "FAKE-Userson, Una");
                        } else {
                            assertThat(people).contains(new Person((String) row.get("name"), (String) row.get("number"), (String) row.get("specialty")));
                        }
                        checked++;
                    }
        assertThat(checked).isEqualTo(4 * 4 * 4 * 4 * 6 * 2 * 2);
    }

    private static List<String> with(List<String> blanks, String... more) {
        var all = new ArrayList<>(blanks);
        all.addAll(List.of(more));
        return all;
    }
}
