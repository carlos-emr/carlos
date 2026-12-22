/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.commn.web;

import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

@Tag("unit")
class ContactConsentUnitTest {
    @Test void shouldKeepConsentUnknown_whenMissingOrUnknownRatherThanGrantingPermission() {
        assertNull(ContactConsentParser.parse(null));
        assertNull(ContactConsentParser.parse(""));
        DemographicContact association = new DemographicContact();
        association.setConsentToContact((Boolean) null);
        assertNull(association.getConsentToContact());
        assertFalse(association.isConsentToContact());
    }
    @Test void shouldChangeConsent_onlyForExplicitValidFormValues() {
        assertEquals(Boolean.TRUE, ContactConsentParser.parse("1"));
        assertEquals(Boolean.FALSE, ContactConsentParser.parse("0"));
        for (String invalid : new String[]{"true", "false", "2", " ", "null"}) {
            assertThrows(NumberFormatException.class, () -> ContactConsentParser.parse(invalid));
        }
    }
}
