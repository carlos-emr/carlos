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
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.eform.actions;

import io.github.carlos_emr.carlos.eform.data.EForm;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Objects;

/**
 * The tickler that a form of the visual editor promises to its reader ("Include Set Tickler").
 *
 * @param fields whether the form has sent both fields that the editor adds, blank or not
 * @param weeks as sent; {@code null} from a form that was made before this box had a name
 */
record PromisedTickler(boolean fields, String weeks) {

    /** What the editor puts into the box. */
    private static final int USUAL_WEEKS = 5;
    private static final int MOST_WEEKS = 520;

    static PromisedTickler read(HttpServletRequest request) {
        return new PromisedTickler(request.getParameter("tickler_send_to") != null
                && request.getParameter("tickler_patient_id") != null, request.getParameter("tickler_weeks"));
    }

    /**
     * The forms of the older generator, and some written by hand, send their own request for a tickler. A second one from
     * here would double it.
     */
    boolean isPromisedBy(EForm form) {
        return fields && !Objects.toString(form.getFormHtml(), "").contains("/tickler/add");
    }

    /**
     * Keeps the weeks that were sent in the stored form. Its PDF must not name another day than the tickler, and the page
     * after the save is drawn from it: with the number of the template it would ask for a second tickler when it is sent
     * again.
     */
    void keepWeeks(EForm form) {
        if (weeks != null && isPromisedBy(form)) {
            form.setTicklerWeeks(weeks.isBlank() ? String.valueOf(USUAL_WEEKS) : weeks.trim());
        }
    }

    /** @throws IllegalArgumentException for a number that cannot be meant; it is never replaced by a guess */
    int chosenWeeks() {
        if (weeks == null || weeks.isBlank()) {
            return USUAL_WEEKS;
        }
        int chosen = Integer.parseInt(weeks.trim());
        if (chosen < 0 || chosen > MOST_WEEKS) {
            throw new IllegalArgumentException("Tickler weeks out of range");
        }
        return chosen;
    }
}
