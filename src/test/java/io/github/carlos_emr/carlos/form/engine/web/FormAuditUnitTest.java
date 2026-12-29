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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mockStatic;

import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class FormAuditUnitTest {
    @Test
    void shouldNameFormRecordPatientAndOutcome_andNothingElse() {
        try (var log = mockStatic(LogAction.class)) {
            var audit = new FormAudit();
            audit.write(WebFixture.USER, FormAudit.Event.SAVED, "fake-visit", "fakeSource", "41", 12, "timed");
            audit.write(WebFixture.USER, FormAudit.Event.REFUSED, new FormAddress("fake-visit", null, 0, "latest"), "invalid");
            audit.write(WebFixture.USER, FormAudit.Event.UNAVAILABLE, FormAddress.NONE, null);

            log.verify(() -> LogAction.addLog(WebFixture.USER, "add", "form", "41", "12", "form=fake-visit source=fakeSource outcome=saved detail=timed"));
            log.verify(() -> LogAction.addLog(WebFixture.USER, "refused", "form", null, null, "form=fake-visit outcome=refused detail=invalid"));
            log.verify(() -> LogAction.addLog(WebFixture.USER, "refused", "form", null, null, "form= outcome=unavailable"));
        }
    }

    @Test
    void shouldTellAMissingHandler_fromARefusal() {
        for (FormRefusal.Code code : FormRefusal.Code.values()) {
            var refusal = new FormRefusal(code, "SECRET", List.of(new FormRefusal.Issue("SECRET", null, "SECRET", false)));

            assertThat(FormAudit.Event.of(refusal)).isEqualTo(code == FormRefusal.Code.UNAVAILABLE ? FormAudit.Event.UNAVAILABLE : FormAudit.Event.REFUSED);
        }
    }

    @Test
    void shouldNeverWriteTheText_ofARefusal() {
        try (var log = mockStatic(LogAction.class)) {
            new FormAudit().write(WebFixture.USER, FormAudit.Event.REFUSED, new FormAddress("fake-visit", null, 12, "41"), JsonReply.code(FormRefusal.Code.CHECK));

            log.verify(() -> LogAction.addLog(any(LoggedInInfo.class), anyString(), anyString(), anyString(), anyString(),
                    org.mockito.ArgumentMatchers.eq("form=fake-visit outcome=refused detail=check")));
        }
    }
}
