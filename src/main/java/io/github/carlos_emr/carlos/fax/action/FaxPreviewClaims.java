/**
 * Copyright (c) 2015-2019. The Pharmacists Clinic, Faculty of Pharmaceutical Sciences, University of British Columbia. All Rights Reserved.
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
 * The Pharmacists Clinic
 * Faculty of Pharmaceutical Sciences
 * University of British Columbia
 * Vancouver, British Columbia, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Split off from FaxController.java.
 */
package io.github.carlos_emr.carlos.fax.action;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.servlet.http.HttpSession;

import org.apache.commons.lang3.StringUtils;

/**
 * The files that a session has staged for a fax and neither sent nor dropped yet, each with its
 * {@link FaxPreviewClaim}. There can be several: a user may prepare faxes in more than one window.
 *
 * <p>The answers are the paths as they were stored here, not as the request spelled them.</p>
 *
 * @since 2026-12-31
 */
final class FaxPreviewClaims {

    static final String SESSION_KEY = "io.github.carlos_emr.carlos.fax.action.FaxPreviewClaims.v4";

    private FaxPreviewClaims() {
    }

    static void issue(HttpSession session, String file, FaxPreviewClaim claim) {
        if (claim.number() == null || claim.demographicNo() == null || StringUtils.isBlank(claim.providerNo())) {
            throw new IllegalArgumentException("A staged fax belongs to a record, a patient and a provider");
        }
        synchronized (FaxPreviewClaimLocks.lockFor(session)) {
            Map<String, FaxPreviewClaim> claims = in(session);
            claims.put(file, claim);
            session.setAttribute(SESSION_KEY, claims);
        }
    }

    /** @return what the file was made from, if this provider staged it and has not dropped it */
    static Optional<FaxPreviewClaim> find(HttpSession session, String file, String providerNo) {
        Map<String, FaxPreviewClaim> claims = in(session);
        return issued(claims, file).map(claims::get)
                .filter(claim -> !claim.cancelled() && claim.providerNo().equals(providerNo));
    }

    /** @return the file if the claim is still open */
    static Optional<String> open(HttpSession session, String file, FaxPreviewClaim claim) {
        Map<String, FaxPreviewClaim> claims = in(session);
        return issued(claims, file).filter(path -> claim.equals(claims.get(path)));
    }

    /** Takes the claim, so that the file can be sent once only. */
    static Optional<String> consume(HttpSession session, String file, FaxPreviewClaim claim) {
        Map<String, FaxPreviewClaim> claims = in(session);
        return issued(claims, file).filter(path -> claims.remove(path, claim));
    }

    /** From now on the file can only be dropped, before anything is removed from the disk. */
    static Optional<String> cancel(HttpSession session, String file, FaxPreviewClaim claim) {
        Map<String, FaxPreviewClaim> claims = in(session);
        return issued(claims, file).filter(path -> claims.replace(path, claim, claim.asCancelled())
                || claim.asCancelled().equals(claims.get(path)));
    }

    /** Once the files of a dropped fax are gone. */
    static void forget(HttpSession session, String file, FaxPreviewClaim claim) {
        in(session).remove(file, claim.asCancelled());
    }

    private static Optional<String> issued(Map<String, FaxPreviewClaim> claims, String file) {
        return claims.keySet().stream().filter(path -> path.equals(file)).findFirst();
    }

    @SuppressWarnings("unchecked") // Only issue(..) stores something under this name.
    private static Map<String, FaxPreviewClaim> in(HttpSession session) {
        synchronized (FaxPreviewClaimLocks.lockFor(session)) {
            Object claims = session.getAttribute(SESSION_KEY);
            return claims == null ? new ConcurrentHashMap<>() : (Map<String, FaxPreviewClaim>) claims;
        }
    }
}
