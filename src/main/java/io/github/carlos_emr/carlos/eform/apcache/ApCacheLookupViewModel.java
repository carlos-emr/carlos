/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.eform.apcache;

import java.util.List;

/**
 * Immutable view model rendered by {@code /WEB-INF/jsp/eform/efmformapconfig_lookup.jsp}.
 *
 * @param lookupType     echoed {@code oscarAPCacheLookupType} request value (never {@code null})
 * @param entries        ordered key-value lookup results
 * @param unresolvedKeys ordered list of AP keys that could not be resolved
 * @since 2026-12-18
 */
public record ApCacheLookupViewModel(
        String lookupType,
        List<ApCacheLookupEntry> entries,
        List<String> unresolvedKeys) {

    public ApCacheLookupViewModel {
        lookupType = lookupType == null ? "" : lookupType;
        entries = entries == null ? List.of() : List.copyOf(entries);
        unresolvedKeys = unresolvedKeys == null ? List.of() : List.copyOf(unresolvedKeys);
    }

    /** JavaBean accessor for JSP EL compatibility. */
    public String getLookupType() {
        return lookupType;
    }

    /** JavaBean accessor for JSP EL compatibility. */
    public List<ApCacheLookupEntry> getEntries() {
        return entries;
    }

    /** JavaBean accessor for JSP EL compatibility. */
    public List<String> getUnresolvedKeys() {
        return unresolvedKeys;
    }

    /** JavaBean accessor indicating whether any requested key failed resolution. */
    public boolean isHasUnresolvedKeys() {
        return !unresolvedKeys.isEmpty();
    }

    /** Comma-joined unresolved AP key names for {@code oscarAPCacheLookupFailures}. */
    public String getUnresolvedKeysCsv() {
        return String.join(",", unresolvedKeys);
    }
}
