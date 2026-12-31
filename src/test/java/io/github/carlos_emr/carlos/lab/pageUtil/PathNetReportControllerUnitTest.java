/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Who may look for the reports of PathNet and choose a patient for one.
 *
 * @since 2026-12-31
 */
@Tag("unit")
@Tag("lab")
class PathNetReportControllerUnitTest {

    @ParameterizedTest
    @ValueSource(strings = {"search", "choosePatient"})
    void shouldNeedTheRightToReadLabs_forEachPage(String handler) {
        DeclaredRights.assertNeeds(new PathNetReportController(), handler, SecurityInfoManager.READ, "_lab");
    }

    /** Both pages send their own form with POST and link the next part of the list. */
    @ParameterizedTest
    @ValueSource(strings = {"search", "choosePatient"})
    void shouldAnswerGetAndPost_forEachPage(String handler) {
        assertThat(DeclaredMethods.of(PathNetReportController.class, handler)).contains("GET", "POST");
    }
}
