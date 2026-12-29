/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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
package io.github.carlos_emr.carlos.form.engine.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.form.engine.history.FakeForms;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;

@Tag("unit")
class FormAddressUnitTest {
    private static FormAddress address(String... parameters) throws RequestRefused {
        var request = new MockHttpServletRequest();
        for (int i = 0; i < parameters.length; i += 2) request.addParameter(parameters[i], parameters[i + 1]);
        return FormAddress.of(request);
    }

    @Test
    void shouldReadTheNamedParts_ofAnAddress() throws RequestRefused {
        assertThat(address("form", "fake-visit", "source", "fakeSource", "demographic_no", "12", "formId", "41", "other", "x"))
                .isEqualTo(new FormAddress("fake-visit", "fakeSource", 12, "41"));
        assertThat(address("form", "", "formId", "")).isEqualTo(FormAddress.NONE);
        assertThat(address("formId", "0").record()).isNull();
        assertThat(address("formId", "new").namesRecord()).isFalse();
        assertThat(address("formId", "latest").namesRecord()).isFalse();
        assertThat(address("formId", "latestOrNew")).isEqualTo(new FormAddress(null, null, 0, "latestOrNew"));
        assertThat(address("formId", "latestOrNew").namesRecord()).isFalse();
        assertThat(address("formId", "2147483647").namesRecord()).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"form,../x", "form,a/b", "form,a b", "form,-a", "form,a%2fb", "source,x'y", "demographic_no,0", "demographic_no,-1", "demographic_no,1x", "demographic_no,''",
            "demographic_no,99999999999", "formId,-1", "formId,2147483648", "formId,99999999999", "formId,1.0", "formId,Latest", "formId,٣",
            "formId,+1", "formId,001", "formId,-0", "formId,'1 '", "formId,' 1'", "formId,１", "formId,1٣", "demographic_no,+1", "demographic_no,001", "demographic_no,'1 '"})
    void shouldRefuseAPart_thatCannotBeOne(String name, String value) {
        assertThatThrownBy(() -> address(name, value)).isInstanceOf(RequestRefused.class);
    }

    @Test
    void shouldRefuseTwoValues_forAnyParameter() {
        assertThatThrownBy(() -> address("demographic_no", "12", "demographic_no", "13")).isInstanceOf(RequestRefused.class);
        assertThatThrownBy(() -> address("anything", "1", "anything", "1")).isInstanceOf(RequestRefused.class);
    }

    /** Installed forms are found by their id and by the old records that they open. Everything else has the usual right. */
    @ParameterizedTest
    @CsvSource(value = {"fake-claim,NONE,_billing", "claims,NONE,_billing", "NONE,claims,_billing", "one,claims,_form", "removed,NONE,_form", "NONE,NONE,_form"}, nullValues = "NONE")
    void shouldTellTheRight_ofTheFormThatIsInstalled(String form, String source, String right) {
        var site = new FakeForms();
        site.install("one");
        site.describe("claims");
        FormPlan plan = site.install("fake-claim", "claims", FakeForms.FREE, FakeForms.entry("fake-claim", "FAKE claim", true, 1));
        site.active.put(plan.id(), WebFixture.withRight(plan, "_billing"));

        assertThat(new FormAddress(form, source, 7, null).right(site)).isEqualTo(right);
    }

    @Test
    void shouldEncodeEveryPart_ofAComposedAddress() {
        assertThat(FormUrls.address("/x", "a&b", "s=t", 12, "é +")).isEqualTo("/x?form=a%26b&source=s%3Dt&demographic_no=12&formId=%C3%A9%20%2B");
        assertThat(FormUrls.address("/x", null, null, 0, null)).isEqualTo("/x");
    }
}
