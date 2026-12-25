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
package io.github.carlos_emr.carlos.test.base;

import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/** All web tests of one JVM share the application context, so a stand-in must not outlive its test. */
@Tag("integration")
@DisplayName("Web test base puts replaced beans back")
class CarlosWebTestBaseBeanRestoreIntegrationTest extends CarlosWebTestBase {

    @Test
    void shouldLeaveNoStandInBehind_whenABeanIsReplacedAgain() {
        for (int round = 1; round <= 3; round++) {
            assertThat(accessCheckOfTheTicklerManager()).as("during test %d", round).isSameAs(mockSecurityInfoManager);

            restoreSpringUtilsBeans();

            assertThat(accessCheckOfTheTicklerManager()).as("after test %d", round)
                    .isNotSameAs(mockSecurityInfoManager)
                    .isSameAs(applicationContext.getBean("securityInfoManager", SecurityInfoManager.class));
            replaceSpringUtilsBean(SecurityInfoManager.class, mockSecurityInfoManager);
        }
    }

    @Test
    void shouldLeaveNoStandInBehind_whenAnotherBeanOfTheSameUserWasReplaced() {
        restoreSpringUtilsBeans();
        accessCheckOfTheTicklerManager();
        // The tickler manager uses this one too, so replacing it takes the tickler manager down as well.
        replaceSpringUtilsBean(ProgramManager.class, mock(ProgramManager.class));
        restoreSpringUtilsBeans();
        accessCheckOfTheTicklerManager();

        replaceSpringUtilsBean(SecurityInfoManager.class, mockSecurityInfoManager);
        assertThat(accessCheckOfTheTicklerManager()).isSameAs(mockSecurityInfoManager);
        restoreSpringUtilsBeans();

        assertThat(accessCheckOfTheTicklerManager()).isSameAs(applicationContext.getBean("securityInfoManager", SecurityInfoManager.class));
    }

    private SecurityInfoManager accessCheckOfTheTicklerManager() {
        Object ticklerManager = AopTestUtils.getTargetObject(applicationContext.getBean(TicklerManager.class));
        return (SecurityInfoManager) ReflectionTestUtils.getField(ticklerManager, "securityInfoManager");
    }
}
