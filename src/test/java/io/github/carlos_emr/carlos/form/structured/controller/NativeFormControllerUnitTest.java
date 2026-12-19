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
package io.github.carlos_emr.carlos.form.structured.controller;

import static io.github.carlos_emr.carlos.form.structured.WalkFixture.blank;
import static io.github.carlos_emr.carlos.form.structured.WalkFixture.definition;
import static io.github.carlos_emr.carlos.form.structured.WalkFixture.post;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;

@Tag("unit")
@Tag("form")
class NativeFormControllerUnitTest {
    private static MockHttpServletRequest request() {
        var request = new MockHttpServletRequest("POST", "/form/formname");
        post(blank()).forEach(request::addParameter);
        request.addParameter("CSRF-TOKEN", "filtered");
        return request;
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "exit"})
    void nativeSavesKeepTheirOperation(String action) {
        var request = request();
        request.setParameter("submit", action);
        assertThat(NativeFormController.parameters(request, definition()))
                .containsEntry("submit", action).doesNotContainKey("CSRF-TOKEN");
    }

    @ParameterizedTest
    @ValueSource(strings = {"update", "c_lastVisited", "ID", "demographicNo", "provider_no",
            "formId", "demographic_no", "submit", "distance"})
    void rejectsUnknownAndRepeatedInputs(String key) {
        var request = request();
        request.addParameter(key, "1");
        assertThatThrownBy(() -> NativeFormController.parameters(request, definition()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"graph", "printAll", "saveFormLetter", "saveExit", ""})
    void unsupportedOperationsAreNeverDispatched(String action) {
        var request = request();
        request.setParameter("submit", action);
        assertThatThrownBy(() -> NativeFormController.parameters(request, definition()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void ticketIsBoundToTheOpeningSessionAccountProviderPatientAndSource() {
        var user = new Security();
        user.setSecurityNo(78);
        var actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInSecurity()).thenReturn(user);
        when(actor.getLoggedInProviderNo()).thenReturn("125");
        var editors = NativeEditors.forSession(new MockHttpSession());
        String token = editors.issue(actor, definition(), blank());
        assertThatThrownBy(() -> NativeEditors.forSession(new MockHttpSession())
                .claim(token, actor, definition(), 12, 0)).isInstanceOf(RehabSubmission.Stale.class);
        assertThatThrownBy(() -> editors.claim(token, actor, definition(), 11, 0)).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> editors.claim(token, actor, definition(), 12, 8)).isInstanceOf(SecurityException.class);
        user.setSecurityNo(79);
        assertThatThrownBy(() -> editors.claim(token, actor, definition(), 12, 0)).isInstanceOf(SecurityException.class);
        user.setSecurityNo(78);
        when(actor.getLoggedInProviderNo()).thenReturn("126");
        assertThatThrownBy(() -> editors.claim(token, actor, definition(), 12, 0)).isInstanceOf(SecurityException.class);
        when(actor.getLoggedInProviderNo()).thenReturn("125");
        assertThat(editors.claim(token, actor, definition(), 12, 0)).isEqualTo(blank().fingerprint());
        assertThatThrownBy(() -> editors.claim(token, actor, definition(), 12, 0))
                .isInstanceOf(RehabSubmission.Stale.class);
    }
}
