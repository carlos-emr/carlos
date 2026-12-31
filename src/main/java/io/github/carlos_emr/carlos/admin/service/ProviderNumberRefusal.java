/*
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
 */
package io.github.carlos_emr.carlos.admin.service;

/**
 * Why a provider may not have a number, for the page that says so.
 *
 * @param message the key of what happened
 * @param detail  the key of the reason, or {@code null}
 * @param range   the numbers that are allowed, or {@code null}
 * @since 2026-12-31
 */
public record ProviderNumberRefusal(String message, String detail, Range range) {

    /** From the first to the last number that is allowed. */
    public record Range(int from, int to) {
        static final Range NONE = new Range(0, 0);
    }

    static ProviderNumberRefusal inUse() {
        return new ProviderNumberRefusal("admin.provideraddrecord.msgAdditionFailure", "admin.provideraddrecord.msgAlreadyExists",
                null);
    }

    static ProviderNumberRefusal severalSites() {
        return new ProviderNumberRefusal("admin.provideraddrecord.msgFormalizeProviderIdMultiSiteFailure", null, Range.NONE);
    }

    static ProviderNumberRefusal outside(Range range) {
        return new ProviderNumberRefusal("admin.provideraddrecord.msgFormalizeProviderIdFailure", null, range);
    }
}
