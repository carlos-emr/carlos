/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.documentManager;

import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.Comparator;
import java.util.Date;
import java.util.List;

/**
 * The day that a document in the chart speaks of. It is stored as text and can be missing or malformed.
 *
 * @since 2026-12-29
 */
public final class DocumentObservationDate {

    private DocumentObservationDate() {
    }

    /** Newest observation date first, undated last; shared with the ChartSpace Documents block. */
    public static void sortByDate(List<EDoc> list) {
        list.sort(Comparator.comparing((EDoc doc) -> observationDate(doc.getObservationDate()),
                Comparator.nullsLast(Comparator.reverseOrder())));
    }

    /**
     * Strictly parses a document's observation date ({@code yyyy-MM-dd}); shared with the ChartSpace
     * Documents block.
     *
     * @return the date, or {@code null} for a blank or malformed value
     */
    public static Date observationDate(String value) {
        if (value == null || value.isBlank()) return null;
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd");
        format.setLenient(false);
        ParsePosition position = new ParsePosition(0);
        Date date = format.parse(value, position);
        return position.getIndex() == value.length() ? date : null;
    }
}
