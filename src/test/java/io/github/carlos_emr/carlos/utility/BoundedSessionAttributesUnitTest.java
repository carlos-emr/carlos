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
package io.github.carlos_emr.carlos.utility;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies bounded disposable session metadata retains refreshed patients and leaves
 * other metadata categories and unsaved clinical drafts untouched.
 *
 * @since 2026-10-24
 */
@Tag("unit")
class BoundedSessionAttributesUnitTest {
    @Test
    void shouldRequireTheExactIssuedKey_withinTheCurrentSessionAndCategory() {
        var session = new MockHttpSession();
        session.setAttribute("issued.tmp", Boolean.TRUE);
        assertThat(BoundedSessionAttributes.containsKey(session, "reports", "issued.tmp")).isFalse();
        BoundedSessionAttributes.put(session, "different", "issued.tmp", Boolean.TRUE);
        assertThat(BoundedSessionAttributes.containsKey(session, "reports", "issued.tmp")).isFalse();
        BoundedSessionAttributes.put(session, "reports", "issued.tmp", Boolean.TRUE);
        assertThat(BoundedSessionAttributes.containsKey(session, "reports", "issued.tmp")).isTrue();
        assertThat(BoundedSessionAttributes.containsKey(session, "reports", "ISSUED.tmp")).isFalse();
        session.invalidate();
        assertThat(BoundedSessionAttributes.containsKey(new MockHttpSession(), "reports", "issued.tmp")).isFalse();
    }

    @Test
    void shouldEvictOldMetadata_withoutAffectingOtherCategoriesOrDrafts() {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("draft:1", "unsaved");
        BoundedSessionAttributes.put(session, "visits", "visit:1", "first visit");
        for (int i = 0; i <= BoundedSessionAttributes.MAX_ENTRIES; i++) {
            BoundedSessionAttributes.put(session, "encounters", "entry:" + i, "entry");
        }
        assertThat(session.getAttribute("entry:0")).isNull();
        assertThat(session.getAttribute("entry:1")).isEqualTo("entry");
        assertThat(session.getAttribute("visit:1")).isEqualTo("first visit");
        assertThat(session.getAttribute("draft:1")).isEqualTo("unsaved");
    }

    @Test
    void shouldRetainRefreshedPatient_whenMetadataReachesItsBound() {
        MockHttpSession session = new MockHttpSession();
        for (int i = 0; i < BoundedSessionAttributes.MAX_ENTRIES; i++) {
            BoundedSessionAttributes.put(session, "visits", "visit:" + i, "old visit");
        }
        BoundedSessionAttributes.put(session, "visits", "visit:0", "new visit");
        BoundedSessionAttributes.put(session, "visits", "visit:100", "latest visit");
        assertThat(session.getAttribute("visit:0")).isEqualTo("new visit");
        assertThat(session.getAttribute("visit:1")).isNull();
    }
}
