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

import java.util.Locale;

import org.apache.logging.log4j.Logger;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Whether a flagged account has to choose a new password before it may be used. The web login, the SOAP and
 * OAuth authentication and the check of open sessions ask the same switch here.
 *
 * @since 2026-12-29
 */
public final class ForcedPasswordReset {
    private static final Logger logger = MiscUtils.getLogger();

    private ForcedPasswordReset() {
    }

    /**
     * Returns whether flagged accounts must be routed through forced password reset.
     *
     * <p>This setting is a security control, so an omitted key is treated as enabled. The shared
     * {@code getBooleanProperty(key, "true")} helper only checks whether the configured value is
     * active and therefore returns false for missing positive-valued keys.</p>
     *
     * <p>SOAP authentication ({@code WsUtils}) applies the same switch, so a flagged account is
     * refused there exactly when the web login would send it through the reset.</p>
     *
     * @return true when {@code mandatory_password_reset} is missing, set to true/yes/on/1, or
     *         contains an unrecognized value; false only for explicit false/no/off/0
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public static boolean isMandatoryPasswordResetEnabled() {
        String value = CarlosProperties.getInstance().getProperty("mandatory_password_reset", "true");
        if (value == null || value.trim().isEmpty()) {
            return true;
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        if ("true".equals(normalized) || "yes".equals(normalized)
                || "on".equals(normalized) || "1".equals(normalized)) {
            return true;
        }
        if ("false".equals(normalized) || "no".equals(normalized)
                || "off".equals(normalized) || "0".equals(normalized)) {
            return false;
        }
        logger.warn("Unrecognized mandatory_password_reset value {}; defaulting to enabled", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                LogSafe.sanitize(value));
        return true;
    }
}
