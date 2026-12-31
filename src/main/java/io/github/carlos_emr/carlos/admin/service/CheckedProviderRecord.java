/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.admin.service;

import java.util.Date;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderArchive;
import io.github.carlos_emr.carlos.phone.PhoneFormResult;

/**
 * The parts of a provider form that had to be checked, ready to be stored, or what is wrong with them.
 *
 * @param problem          the key of the text about a wrong number or date of birth, or {@code null}
 * @param phones           the phone numbers as they are stored, or what is wrong with them
 * @param provider         the provider as stored before the change, or a new one with nothing but the number
 * @param before           the row for the history of a stored provider, or {@code null} for a new one
 * @param dateOfBirth      {@code null} if there is none
 * @param comments         the comments with the entered elements
 * @param commentsAsEntered the same with the phone numbers as they were typed, or {@code null} if CARLOS corrected none
 * @since 2026-12-31
 */
public record CheckedProviderRecord(String problem, PhoneFormResult phones, Provider provider, ProviderArchive before,
        Date dateOfBirth, String comments, String commentsAsEntered) {

    static CheckedProviderRecord refused(String problem) {
        return new CheckedProviderRecord(problem, null, null, null, null, null, null);
    }

    static CheckedProviderRecord refused(PhoneFormResult phones) {
        return new CheckedProviderRecord(null, phones, null, null, null, null, null);
    }

    /** Whether nothing may be stored. */
    public boolean refused() {
        return provider == null;
    }
}
