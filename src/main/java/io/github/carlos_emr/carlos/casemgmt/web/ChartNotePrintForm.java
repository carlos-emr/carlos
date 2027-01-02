/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.casemgmt.web;

/**
 * What the print window of the chart asks to have printed.
 *
 * @param notes2print      the numbers of the notes with a comma between them, {@code ALL_NOTES}, or empty for none
 * @param pType            {@code dates} for a range of dates
 * @param pStartDate       first day of the range, as the dialog writes it in the language of the user
 * @param pEndDate         last day of the range
 * @param printCPP         {@code true} for the cumulative patient profile
 * @param printRx          {@code true} for the prescriptions
 * @param printLabs        {@code true} for the laboratory results
 * @param printPreventions {@code true} for the preventions
 * @param printAllergies   {@code true} for the allergies
 */
public record ChartNotePrintForm(String notes2print, String pType, String pStartDate, String pEndDate, String printCPP,
        String printRx, String printLabs, String printPreventions, String printAllergies) {

    private static final String ALL_NOTES = "ALL_NOTES";

    boolean allNotes() {
        return ALL_NOTES.equals(notes2print);
    }

    boolean rangeOfDates() {
        return "dates".equals(pType);
    }

    String[] noteNumbers() {
        return notes2print.isEmpty() ? new String[0] : notes2print.split(",");
    }

    boolean profile() {
        return Boolean.parseBoolean(printCPP);
    }

    boolean prescriptions() {
        return Boolean.parseBoolean(printRx);
    }

    boolean laboratoryResults() {
        return Boolean.parseBoolean(printLabs);
    }

    boolean preventions() {
        return Boolean.parseBoolean(printPreventions);
    }

    boolean allergies() {
        return Boolean.parseBoolean(printAllergies);
    }
}
