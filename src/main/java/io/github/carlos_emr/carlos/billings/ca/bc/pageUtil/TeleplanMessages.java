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
 * Modifications by CARLOS Contributors, 2026: rewritten from ManageTeleplan2Action.java.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.Locale;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanLogOnException;
import io.github.carlos_emr.carlos.utility.LocaleUtils;

/**
 * What the pages say when Teleplan refuses a request or does not answer.
 *
 * @since 2026-12-29
 */
final class TeleplanMessages {

    /**
     * For a request that got no reply with a result: none came, the exchange failed once the request was sent, or
     * Teleplan redirected it, which is never followed. Whether Teleplan acted on the request is not known.
     */
    static final String NO_ANSWER = "Teleplan did not answer. Please try again or contact support.";

    /** For a log on that failed before Teleplan could refuse it. */
    static final String NOT_REACHED = "Failed to connect to Teleplan. Please try again or contact support.";

    private TeleplanMessages() {
    }

    /**
     * Why the log on failed: Teleplan's own reason, or a text of CARLOS's own when the password has expired, when
     * Teleplan gave no reason, and when it could not be reached.
     */
    static String logOnFailed(Exception failure, Locale locale) {
        if (!(failure instanceof TeleplanLogOnException logOn) || !logOn.isRefusal()) {
            return NOT_REACHED;
        }
        if (logOn.isPasswordExpired()) {
            return LocaleUtils.getMessage(locale, "billing.bc.manageTeleplan.passwordExpired");
        }
        return reason(logOn.getMessage(), "billing.bc.manageTeleplan.logOnRefused", locale);
    }

    /** Teleplan's own message, which the page encodes, or the text of {@code keyWithoutReason} when it gave none. */
    static String reason(String teleplanMessage, String keyWithoutReason, Locale locale) {
        return StringUtils.isBlank(teleplanMessage)
                ? LocaleUtils.getMessage(locale, keyWithoutReason) : teleplanMessage.trim();
    }
}
