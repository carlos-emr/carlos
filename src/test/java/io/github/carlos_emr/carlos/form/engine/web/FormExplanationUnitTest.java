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

import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.status.HandlerState;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** An explanation is the last thing that a user gets when a form cannot open, so it does not depend on a language that is known. */
@Tag("unit")
@Tag("form")
class FormExplanationUnitTest {
    @Test
    void shouldExplainInEnglish_whenNoLanguageIsKnown() {
        var page = FormExplanation.of(FormExplanation.Reason.INVALID, null, "FAKE visit", null, null, 0);

        assertThat(page.language()).isEqualTo("en");
        assertThat(page.title()).isEqualTo("The form cannot be opened with this link");
    }

    @Test
    void shouldLeadToTheFormInEnglish_whenAnOldWindowHasNoLanguage() {
        var page = FormExplanation.outdated(null, "FAKE visit", "/form/native?form=fake-visit&demographic_no=7");

        assertThat(page.language()).isEqualTo("en");
        assertThat(page.title()).isEqualTo("This window is out of date");
        assertThat(page.links()).isEqualTo(List.of(new FormExplanation.Link("Open the form again", "/form/native?form=fake-visit&demographic_no=7")));
    }

    @Test
    void shouldSayInEnglishThatNothingWasSaved_whenNoLanguageIsKnown() {
        var page = FormExplanation.notSaved(null, HandlerProblem.of(HandlerState.MISSING, null, "FAKE visit", "original address"));

        assertThat(page.language()).isEqualTo("en");
        assertThat(page.form()).isEqualTo("FAKE visit");
        assertThat(page.text()).startsWith("What you did last was not saved.");
    }
}
