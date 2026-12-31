/**
 * Copyright (c) 2012- Centre de Medecine Integree
 * <p>
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for
 * Centre de Medecine Integree, Saint-Laurent, Quebec, Canada to be provided
 * as part of the OSCAR McMaster EMR System
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.provider.web;

import org.apache.commons.lang3.StringUtils;

/**
 * An entry as the page sends it.
 *
 * @param providerNo the owner. The page sends the word {@code null} for the list of the clinic.
 */
record DocumentDescriptionForm(String providerNo, String doctype, String shortcut, String description) {

    /** @return the provider whose own list is meant, {@code null} for the list of the clinic */
    static String owner(String providerNo) {
        return StringUtils.isBlank(providerNo) || "null".equals(providerNo) ? null : providerNo.trim();
    }

    String owner() {
        return owner(providerNo);
    }

    /** Whether each text is there and fits into its column. */
    boolean canBeStored() {
        return fits(doctype, 60) && fits(shortcut, 20) && fits(description, 255);
    }

    private static boolean fits(String text, int length) {
        return StringUtils.isNotBlank(text) && text.length() <= length;
    }
}
