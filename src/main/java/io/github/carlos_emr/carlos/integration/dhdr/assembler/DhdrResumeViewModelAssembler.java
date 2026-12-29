/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.assembler;

import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrResumeViewModel;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Objects;

/**
 * The page ONE ID returns a reconnecting window to (plan section 6.5). It reads nothing about any
 * patient; the window's own note decides where it goes next.
 *
 * @since 2026-12-08
 */
@Service
@Lazy
public class DhdrResumeViewModelAssembler {

    /** How old the window's note may be and still be used, in minutes. */
    public static final int NOTE_MAX_AGE_MINUTES = 15;

    /**
     * @param contextPath String the application's context path
     * @param locale      Locale the page's language
     * @return DhdrResumeViewModel the page
     */
    public DhdrResumeViewModel assemble(String contextPath, Locale locale) {
        Objects.requireNonNull(locale, "locale");
        return new DhdrResumeViewModel(locale, Objects.toString(contextPath, "") + "/dhdr/history",
                NOTE_MAX_AGE_MINUTES);
    }
}
