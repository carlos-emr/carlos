/**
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
package io.github.carlos_emr.carlos.eform;

import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Resolves the form and patient identity an interactive APCache lookup runs under.
 *
 * <p>{@code APCache.js} forwards the page's own query string with every lookup it sends to
 * {@code eform/efmformapconfig_lookup}. The add/edit viewer is opened with {@code fid} and
 * {@code demographic_no}, but the save result view is a different URL: {@link
 * io.github.carlos_emr.carlos.eform.data.EForm} writes the form action as
 * {@code addEForm?efmfid=..&efmdemographic_no=..&efmprovider_no=..}, so once a form has been
 * saved the same lookups arrive carrying only the {@code efm}-prefixed names. Reading the plain
 * names alone answered every post-save lookup with an "Invalid fid" 400, which left the form's
 * APCache fields blank behind the library's "an error has occurred" alert. Both spellings are
 * accepted here; the plain name wins when both are present.</p>
 *
 * <p>A saved form reopened from the chart ({@code efmshowform_data?fdid=..}) carries neither name,
 * only the saved form's {@code fdid}. When no form id is given, the form id and the patient are
 * read from that saved row on the server, so the lookup runs for the form and patient the row
 * belongs to, never for a patient named alongside it in the query (#6922).</p>
 *
 * <p>The lookup page returns chart data (allergies, medications and the like) for the patient
 * resolved here, so {@link #mayReadPatient} decides whether this user may have it for that
 * patient, before any key is read.</p>
 *
 * <p>An {@code fdid} that names no saved form gets the same refusal as a patient this user may
 * not read (see {@link #namesSavedForm}), so the page does not tell which saved-form ids exist.</p>
 *
 * <p>Static utility, no state; not instantiable.</p>
 */
public final class ApCacheLookupParameterResolver {

    private static final Pattern DIGITS = Pattern.compile("\\d+");

    private ApCacheLookupParameterResolver() {
    }

    /**
     * The eForm id the lookup runs against.
     *
     * @param request      HttpServletRequest carrying form identifiers
     * @param eFormDataDao EFormDataDao used to resolve the saved form row when only {@code fdid} is provided
     * @return the digits-only form id from {@code fid} or, failing that, {@code efmfid}; else the
     *     form id of the saved form named by {@code fdid}; {@code null} when none of these yields
     *     one, in which case the caller must refuse the lookup rather than construct an
     *     {@code EForm} from it
     */
    public static String resolveFid(HttpServletRequest request, EFormDataDao eFormDataDao) {
        String fid = requestedFid(request);
        if (fid != null) {
            return fid;
        }
        EFormData saved = savedForm(request, eFormDataDao);
        return saved == null || saved.getFormId() == null ? null : saved.getFormId().toString();
    }

    /**
     * Whether the request names a saved form by a numeric {@code fdid} and gives no numeric
     * {@code fid} or {@code efmfid}, so that {@link #resolveFid} reads the form id from the saved
     * row. When it then gives none (the row does not exist or has no form id), the page must refuse
     * the lookup exactly as it refuses a patient this user may not read (403, "Access denied"),
     * not as a malformed request. Answering a missing saved form differently from an existing one
     * whose patient is refused would tell a user with general {@code _eform} read access which
     * saved-form ids exist for patients whose charts they cannot open. A request naming no form at
     * all, or an {@code fdid} that is not a number, names no saved form and is still malformed.
     *
     * @return whether a missing form id must be answered as a refused patient
     */
    public static boolean namesSavedForm(HttpServletRequest request) {
        return requestedFid(request) == null && firstNumeric(request, "fdid") != null;
    }

    /**
     * The patient the lookup runs for.
     *
     * @param request      HttpServletRequest carrying patient identifiers
     * @param eFormDataDao EFormDataDao used to resolve the saved form row when only {@code fdid} is provided
     * @return the patient of the saved form named by {@code fdid} when the form id comes from that
     *     row; otherwise the first of {@code demographic_no} and {@code efmdemographic_no} that is
     *     neither blank nor the text {@code null}, or {@code null} when neither is. Not validated
     *     beyond presence: the value only ever reaches the database as a bound query parameter, and
     *     patient-independent forms legitimately run without one
     */
    public static String resolveDemographicNo(HttpServletRequest request, EFormDataDao eFormDataDao) {
        if (requestedFid(request) == null) {
            EFormData saved = savedForm(request, eFormDataDao);
            if (saved != null) {
                return saved.getDemographicId() == null ? null : saved.getDemographicId().toString();
            }
        }
        for (String name : new String[] {"demographic_no", "efmdemographic_no"}) {
            String value = request.getParameter(name);
            // APCache.js sends a form opened without a patient as demographic_no=null
            // (encodeURIComponent(null)). That is no patient, as a blank value is: passed on, the
            // page's Integer.valueOf failed on it and blanked every key, patient-independent ones too.
            if (value != null && !value.isBlank() && !"null".equals(value)) {
                return value;
            }
        }
        return null;
    }

    /**
     * Whether the user may receive the chart data a lookup returns for {@code demographicNo}, the value
     * {@link #resolveDemographicNo} gave. The page's own check is {@code _eform} read with no patient;
     * this adds what opening that patient's chart would require: {@code _eform} read for this patient
     * (its {@code _eform$<n>} rows) and access to the patient's record (the {@code _demographic$<n>} and
     * {@code _eChart$<n>} lockouts). The same two checks guard the Rx pages' patient
     * ({@code RxRequestedPatientAccess}).
     *
     * <p>A lookup with no patient (no value, or the text {@code null} a form opened without one can
     * carry) reads no patient's data and is allowed, as before. A value that is not a number is refused:
     * no real patient is named that way, and the database would read a leading number from it. The
     * number is parsed as the lookup's query parses it, so {@code 007} is checked as patient 7; a number
     * that is zero or negative names no patient record and is allowed.</p>
     *
     * @param securityInfoManager the authorisation service
     * @param loggedInInfo the signed-in user; {@code null} is never allowed a patient
     * @param demographicNo the resolved patient, as {@link #resolveDemographicNo} returns it
     * @return whether the lookup may run for this patient
     */
    public static boolean mayReadPatient(SecurityInfoManager securityInfoManager, LoggedInInfo loggedInInfo,
                                         String demographicNo) {
        if (demographicNo == null || demographicNo.isBlank() || "null".equals(demographicNo)) {
            return true;
        }
        int patient;
        try {
            // Integer.valueOf, not a digits-only match: the page passes Integer.valueOf(demographic_no)
            // to the query, so this is the patient whose rows it would read.
            patient = Integer.valueOf(demographicNo);
        } catch (NumberFormatException _) {
            return false;
        }
        if (patient <= 0) {
            return true;
        }
        return loggedInInfo != null
                && securityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, patient)
                && securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, patient);
    }

    /** The form id the request names itself: a numeric {@code fid} or, failing that, {@code efmfid}. */
    private static String requestedFid(HttpServletRequest request) {
        return firstNumeric(request, "fid", "efmfid");
    }

    /** The saved form the request's {@code fdid} names, or {@code null} when it names none. */
    private static EFormData savedForm(HttpServletRequest request, EFormDataDao eFormDataDao) {
        String fdid = firstNumeric(request, "fdid");
        if (fdid == null) {
            return null;
        }
        try {
            return eFormDataDao.find(Integer.valueOf(fdid));
        } catch (NumberFormatException _) {
            return null;
        }
    }

    private static String firstNumeric(HttpServletRequest request, String... names) {
        for (String name : names) {
            String value = request.getParameter(name);
            if (value != null && DIGITS.matcher(value).matches()) {
                return value;
            }
        }
        return null;
    }
}
