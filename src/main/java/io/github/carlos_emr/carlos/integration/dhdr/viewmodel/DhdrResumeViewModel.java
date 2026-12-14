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
package io.github.carlos_emr.carlos.integration.dhdr.viewmodel;

import java.util.Locale;

/**
 * The small page ONE ID returns a reconnecting window to. It names no patient: the window's own
 * note, kept in its {@code sessionStorage}, says which DHDR page to go back to, and that page
 * makes its own access check.
 *
 * @param locale        Locale the language the page is written in
 * @param historyPath   String the address of the DHDR page, without a patient
 * @param maxAgeMinutes int how old a note may be and still be used
 * @since 2026-12-08
 */
public record DhdrResumeViewModel(Locale locale, String historyPath, int maxAgeMinutes) {
}
