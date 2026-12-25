/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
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
 * Magenta Health
 * Toronto, Ontario, Canada
 */
package io.github.carlos_emr.carlos.lab.ca.all.util;

import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ca.uhn.hl7v2.HL7Exception;

/**
 * Helpers for reading HAPI HL7 v2 messages.
 *
 * <p>HAPI 2.x no longer declares the checked {@link HL7Exception} on its generated accessors.
 * A repetition or field that is not there (for example {@code getORDER_OBSERVATION(5)} on a
 * message with two) now surfaces as a {@link RuntimeException} whose cause is the
 * {@link HL7Exception}. The lab handlers answer such a lookup with an empty or default value, so
 * code that used to catch {@link HL7Exception} catches {@link RuntimeException} and calls
 * {@link #rethrowUnlessHl7AccessFailure(RuntimeException)} to keep every other runtime failure
 * visible.
 */
public final class Hl7Utils {

    private static final Logger logger = LoggerFactory.getLogger(Hl7Utils.class);

    private Hl7Utils() {} // utility class

    /**
     * Compare report contents across resends, ignoring the transmission time (MSH-7) and control ID (MSH-10).
     * @param message the decoded HL7 message, including all segments
     * @return the comparison value, which still contains the clinical content
     */
    public static String reportContentIdentity(String message) {
        StringBuilder identity = new StringBuilder(message.length());
        for (String segment : message.replace("\r\n", "\r").replace('\n', '\r').split("\r")) {
            if (segment.isEmpty()) continue;
            if (segment.startsWith("MSH") && segment.length() > 3) {
                String separator = String.valueOf(segment.charAt(3));
                String[] fields = segment.split(java.util.regex.Pattern.quote(separator), -1);
                // fields[0] is "MSH" and fields[1] is MSH-2, so MSH-n is fields[n - 1].
                if (fields.length > 6) fields[6] = "";
                if (fields.length > 9) fields[9] = "";
                segment = String.join(separator, fields);
            }
            identity.append(segment).append('\r');
        }
        return identity.toString();
    }

    public static String safeHl7String(CheckedSupplier<String> s) {
        try {
            return Optional.ofNullable(s.get()).map(String::trim).orElse("");
        } catch (HL7Exception e) {
            logger.warn("HL7 access error: {}", e.getMessage());
            return "";
        } catch (Exception e) {
            logger.warn("Unexpected error: {}", e.getMessage());
            return "";
        }
    }

    /**
     * Tells whether {@code t} is HAPI reporting that a repetition, field or component is not in
     * the message.
     *
     * @param t the failure caught around an HAPI accessor
     * @return true for an {@link HL7Exception} or a {@link RuntimeException} caused by one
     */
    public static boolean isHl7AccessFailure(Throwable t) {
        return t instanceof HL7Exception
                || (t instanceof RuntimeException && t.getCause() instanceof HL7Exception);
    }

    /**
     * Rethrows {@code e} unless it is an HAPI access failure, so a handler's empty-value fallback
     * covers what it covered with HAPI 1.x and does not hide programming errors.
     *
     * @param e the runtime failure caught around an HAPI accessor
     */
    public static void rethrowUnlessHl7AccessFailure(RuntimeException e) {
        if (!isHl7AccessFailure(e)) {
            throw e;
        }
    }

    /**
     * Gives back the checked {@link HL7Exception} that HAPI 2.x wraps in a {@link RuntimeException},
     * for public handler methods whose callers were written against {@code throws HL7Exception}.
     *
     * @param e the runtime failure caught around an HAPI accessor
     * @return the wrapped {@link HL7Exception}, ready to be thrown
     * @throws RuntimeException {@code e} itself when it is not an HAPI access failure
     */
    public static HL7Exception unwrapHl7AccessFailure(RuntimeException e) {
        if (e.getCause() instanceof HL7Exception hl7Exception) {
            return hl7Exception;
        }
        throw e;
    }

    @FunctionalInterface
    public interface CheckedSupplier<T> {
        T get() throws Exception;
    }
}

