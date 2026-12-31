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

import jakarta.servlet.http.HttpServletRequest;

/**
 * What the user wants with the eForm once it is stored. The toolbar and the buttons of the form send it as flags beside
 * the fields.
 *
 * @param previewOnly the user wants to look at the PDF and has not submitted the form
 * @param submitsWithPdf the form is submitted and its PDF downloaded, and the window closes after that
 */
record EFormFollowOnSteps(boolean fax, boolean email, boolean download, boolean addToDocuments, boolean previewOnly,
        boolean submitsWithPdf) {

    /**
     * {@code print=true} comes from {@code library/eforms/printControl.js}. The Rich Text Letter and every form of the
     * generator and of the visual editor load it, and it adds the buttons "PDF" ({@code skipSave=true}) and
     * "Submit &amp; PDF". Both need a stored form, because a PDF is always made from one.
     */
    static EFormFollowOnSteps read(HttpServletRequest request) {
        boolean print = isSet(request, "print");
        boolean previewOnly = print && isSet(request, "skipSave");
        return new EFormFollowOnSteps(isSet(request, "faxEForm"), isSet(request, "emailEForm"),
                print || isSet(request, "saveAndDownloadEForm"), isSet(request, "saveAsEdoc"), previewOnly,
                print && !previewOnly);
    }

    /**
     * Whether the form writes into the chart what its template asks for. A form that is faxed, sent or only downloaded has
     * not been submitted yet, and the entries would be there twice when it is.
     */
    boolean writeIntoTheChart() {
        return !fax && !email && (!download || submitsWithPdf);
    }

    private static boolean isSet(HttpServletRequest request, String name) {
        return "true".equals(request.getParameter(name));
    }
}
