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

package io.github.carlos_emr.carlos.login;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;
import java.util.Set;

import org.apache.logging.log4j.Logger;

import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;

/**
 * The localized texts of the sign-in, and the closed list of those that the address of the login failure page
 * may name. {@code Login2Action} and the reset page build that address here, and {@code loginfailed.jsp} reads
 * it back here, so both sides know the same codes.
 *
 * @since 2026-12-29
 */
public final class LoginMessages {
    private static final Logger logger = MiscUtils.getLogger();

    /**
     * Closed allowlist of resource-bundle keys permitted in {@code /loginfailed?errorCode=...}
     * redirects so attacker-crafted query strings cannot inject arbitrary prose into the login
     * failure alert banner.
     */
    private static final Set<String> ALLOWED_LOGIN_FAILED_KEYS = Set.of(
            "login.errorApplicationError",
            "login.errorUnableToProcess",
            "provider.providerchangepassword.errorSessionExpired",
            "login.errorResetPersistence",
            "login.passwordUpdatedLoginAgain",
            "login.errorSignInBusy",
            "login.errorAccountLocked",
            "login.errorAccountInactive",
            "login.errorSecurityRecordMissing",
            "login.errorResetStaging",
            "login.errorAccountExpired");

    private LoginMessages() {
    }

    /**
     * Builds the extensionless login failure redirect URL with an allowlisted symbolic
     * resource-bundle error code parameter.
     *
     * <p>Unrecognized or null error codes fall back to {@code login.errorUnableToProcess} so
     * caller mistakes cannot emit arbitrary text into the login failure URL.</p>
     *
     * @param request servlet request used to resolve the application context path
     * @param errorCode symbolic {@code oscarResources} bundle key from {@link #ALLOWED_LOGIN_FAILED_KEYS}
     * @return context-relative login failure URL including an encoded {@code errorCode} parameter
     */
    public static String loginFailedRedirectUrl(HttpServletRequest request, String errorCode) {
        return ContainerRequestPath.localPath(request, loginFailedAddress(errorCode));
    }

    /** The same address without the context path, for a handler that returns {@code redirect:}. */
    public static String loginFailedAddress(String errorCode) {
        String safeCode = errorCode != null && ALLOWED_LOGIN_FAILED_KEYS.contains(errorCode)
                ? errorCode
                : "login.errorUnableToProcess";
        return "/loginfailed?errorCode=" + URLEncoder.encode(safeCode, StandardCharsets.UTF_8);
    }

    /**
     * Resolves an allowlisted symbolic {@code errorCode} query parameter from {@code /loginfailed}
     * to its localized resource-bundle message.
     *
     * <p>Returns {@code null} for null or non-allowlisted values so attacker-supplied query text is
     * never echoed into the login failure alert banner.</p>
     *
     * @param request servlet request carrying the active locale
     * @param errorCode candidate symbolic key from the {@code errorCode} query parameter
     * @return localized message when {@code errorCode} is allowlisted, or {@code null} otherwise
     */
    public static String resolveLoginFailedErrorCode(HttpServletRequest request, String errorCode) {
        if (errorCode == null || !ALLOWED_LOGIN_FAILED_KEYS.contains(errorCode)) {
            return null;
        }
        return message(request, errorCode);
    }

    /**
     * Looks up a localized message from the CARLOS EMR oscarResources bundle
     * using the current request locale, then falling back to English, then to a hardcoded generic
     * message if even the English bundle is missing the requested key.
     *
     * <p>A null request is tolerated for static helper call sites and uses English directly.</p>
     *
     * @param request servlet request carrying the active locale
     * @param key resource bundle key to resolve
     * @return localized resource bundle message
     */
    public static String message(HttpServletRequest request, String key) {
        Locale locale = request == null ? Locale.ENGLISH : request.getLocale();
        try {
            return ResourceBundle.getBundle("oscarResources", locale).getString(key);
        } catch (MissingResourceException e) {
            logger.warn("Missing localized message: bundle=oscarResources locale={} key={}", locale, key);
            try {
                return ResourceBundle.getBundle("oscarResources", Locale.ENGLISH).getString(key);
            } catch (MissingResourceException fallbackException) {
                logger.error("Missing default message: bundle=oscarResources locale={} key={}",
                        Locale.ENGLISH, key, fallbackException);
                return "Unable to process your request. Please try again.";
            }
        }
    }
}
