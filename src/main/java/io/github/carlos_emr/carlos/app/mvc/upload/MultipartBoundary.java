/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026.
 * The rule for a valid boundary comes from MultiReadHttpServletRequest.java.
 */
package io.github.carlos_emr.carlos.app.mvc.upload;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.lang3.Strings;

/**
 * The line between the parts of a multipart body, as the content type of the request names it.
 *
 * <p>Whoever looks into such a body depends on this value: the filters and pages here, and a firewall
 * in front of them. A content type in which two readers could find two different ones has none. It is
 * therefore read by the letter of its grammar and nothing is forgiven, not a space beside the equals
 * sign and no mark without its quotes. Browsers and the usual HTTP clients keep to that.</p>
 *
 * @since 2026-12-29
 */
public final class MultipartBoundary {

    /** The longest one that RFC 2046, section 5.1.1, allows. */
    static final int MAX_LENGTH = 70;

    private static final String NAME = "boundary";

    /** A name, or a value that needs no quotes (RFC 9110, section 5.6.2). */
    static final String UNQUOTED_WORD = "[0-9A-Za-z!#$%&'*+.^_`|~-]++";

    private static final Pattern TYPE = Pattern.compile(UNQUOTED_WORD + "/" + UNQUOTED_WORD);

    /**
     * One parameter with the semicolon in front of it. The quotes may hold neither a backslash nor
     * another semicolon, where some readers would end the value.
     */
    private static final Pattern PARAMETER = Pattern.compile(
            "[ \\t]*+;[ \\t]*+(" + UNQUOTED_WORD + ")=(?:(" + UNQUOTED_WORD + ")|\"([\\t -~&&[^\";\\\\]]*+)\")");

    /** The characters of RFC 2046; the last one is not a space. */
    private static final Pattern VALID =
            Pattern.compile("[0-9A-Za-z'()+_,./:=? -]{0,69}[0-9A-Za-z'()+_,./:=?-]");

    /** Text inside the boundary that a simple reader would take for the parameter. The bare word is in that of most browsers. */
    private static final Pattern NAME_INSIDE = Pattern.compile(NAME + " *=", Pattern.CASE_INSENSITIVE);

    private MultipartBoundary() {
    }

    /** The boundary; empty if there is none, more than one or no valid one, or if anything else is out of order. */
    public static Optional<String> of(String contentType) {
        if (contentType == null) {
            return Optional.empty();
        }
        Matcher type = TYPE.matcher(contentType);
        if (!type.lookingAt()) {
            return Optional.empty();
        }
        Matcher parameter = PARAMETER.matcher(contentType);
        String boundary = null;
        for (int next = type.end(); next < contentType.length(); next = parameter.end()) {
            if (!parameter.region(next, contentType.length()).lookingAt()) {
                return Optional.empty();
            }
            String name = parameter.group(1);
            String value = parameter.group(2) == null ? parameter.group(3) : parameter.group(2);
            if (boundary == null && Strings.CI.equals(name, NAME)) {
                boundary = value;
            } else if (Strings.CI.contains(name, NAME) || Strings.CI.contains(value, NAME)) {
                // A second one, "boundary*" for a coded one, or text in which a simple reader would find one.
                return Optional.empty();
            }
        }
        return Optional.ofNullable(boundary)
                .filter(text -> VALID.matcher(text).matches() && !NAME_INSIDE.matcher(text).find());
    }
}
