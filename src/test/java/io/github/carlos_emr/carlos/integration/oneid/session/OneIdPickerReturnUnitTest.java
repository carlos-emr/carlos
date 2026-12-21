/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.session;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * {@link OneIdPickerReturn}: the destination kept for the organisation picker is used only for the
 * grant it was kept for, only for a short time, and can only ever be a member of the closed list.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("security")
@DisplayName("ONE ID picker return destination")
class OneIdPickerReturnUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-08T15:00:00Z");
    private static final String GRANT = "a".repeat(64);
    private static final String OTHER_GRANT = "b".repeat(64);

    @Test
    @DisplayName("should return the kept destination when it was kept for this grant and has not expired")
    void shouldReturnKeptDestination_whenSameGrantAndNotExpired() {
        MockHttpSession session = new MockHttpSession();
        OneIdPickerReturn.keep(session, OneIdReturnDestination.DHDR_RESUME, GRANT, NOW);

        assertThat(OneIdPickerReturn.resolve(session, GRANT, NOW.plusSeconds(60)))
                .isEqualTo(OneIdReturnDestination.DHDR_RESUME);
        // Reading does not use it up; the caller discards it.
        assertThat(OneIdPickerReturn.resolve(session, GRANT, NOW.plusSeconds(61)))
                .isEqualTo(OneIdReturnDestination.DHDR_RESUME);
    }

    @Test
    @DisplayName("should return the account page when the kept destination was kept for another grant")
    void shouldReturnAccountPage_whenKeptForAnotherGrant() {
        MockHttpSession session = new MockHttpSession();
        OneIdPickerReturn.keep(session, OneIdReturnDestination.DHDR_RESUME, GRANT, NOW);

        assertThat(OneIdPickerReturn.resolve(session, OTHER_GRANT, NOW.plusSeconds(60)))
                .isEqualTo(OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT);
    }

    @Test
    @DisplayName("should return the account page from the moment the kept destination expires")
    void shouldReturnAccountPage_whenExpired() {
        MockHttpSession session = new MockHttpSession();
        OneIdPickerReturn.keep(session, OneIdReturnDestination.DHDR_RESUME, GRANT, NOW);

        long lifetime = OneIdPickerReturn.LIFETIME.getSeconds();
        assertThat(OneIdPickerReturn.resolve(session, GRANT, NOW.plusSeconds(lifetime - 1)))
                .isEqualTo(OneIdReturnDestination.DHDR_RESUME);
        assertThat(OneIdPickerReturn.resolve(session, GRANT, NOW.plusSeconds(lifetime)))
                .isEqualTo(OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT);
    }

    @Test
    @DisplayName("should return the account page when nothing is kept, or the session or grant is missing")
    void shouldReturnAccountPage_whenNothingUsableIsKept() {
        MockHttpSession session = new MockHttpSession();

        assertThat(OneIdPickerReturn.resolve(session, GRANT, NOW)).isEqualTo(OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT);
        assertThat(OneIdPickerReturn.resolve(null, GRANT, NOW)).isEqualTo(OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT);

        OneIdPickerReturn.keep(session, OneIdReturnDestination.DHDR_RESUME, GRANT, NOW);
        assertThat(OneIdPickerReturn.resolve(session, null, NOW)).isEqualTo(OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT);
        assertThat(OneIdPickerReturn.resolve(session, " ", NOW)).isEqualTo(OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT);
        assertThat(OneIdPickerReturn.resolve(session, GRANT, null)).isEqualTo(OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT);
    }

    @Test
    @DisplayName("should keep nothing, and remove what was kept, when the destination is the default or the picker itself")
    void shouldKeepNothing_whenDestinationIsDefaultOrPicker() {
        MockHttpSession session = new MockHttpSession();
        OneIdPickerReturn.keep(session, OneIdReturnDestination.DHDR_RESUME, GRANT, NOW);

        OneIdPickerReturn.keep(session, OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT, GRANT, NOW);
        assertThat(session.getAttribute(OneIdPickerReturn.SESSION_ATTRIBUTE)).isNull();

        OneIdPickerReturn.keep(session, OneIdReturnDestination.DHDR_RESUME, GRANT, NOW);
        OneIdPickerReturn.keep(session, OneIdReturnDestination.ONEID_UAO_SELECT, GRANT, NOW);
        assertThat(session.getAttribute(OneIdPickerReturn.SESSION_ATTRIBUTE)).isNull();

        OneIdPickerReturn.keep(session, OneIdReturnDestination.DHDR_RESUME, GRANT, NOW);
        OneIdPickerReturn.keep(session, null, GRANT, NOW);
        assertThat(session.getAttribute(OneIdPickerReturn.SESSION_ATTRIBUTE)).isNull();
    }

    @Test
    @DisplayName("should keep nothing, and remove what was kept, when the grant is not identified")
    void shouldKeepNothing_whenGrantIsNotIdentified() {
        MockHttpSession session = new MockHttpSession();
        for (String unusable : new String[] {null, "", "  ", "abc|def"}) {
            OneIdPickerReturn.keep(session, OneIdReturnDestination.DHDR_RESUME, GRANT, NOW);
            OneIdPickerReturn.keep(session, OneIdReturnDestination.DHDR_RESUME, unusable, NOW);
            assertThat(session.getAttribute(OneIdPickerReturn.SESSION_ATTRIBUTE))
                    .as("grant '%s'", unusable).isNull();
        }
    }

    @Test
    @DisplayName("should replace a destination kept before")
    void shouldReplaceEarlierDestination_whenKeptAgain() {
        MockHttpSession session = new MockHttpSession();
        OneIdPickerReturn.keep(session, OneIdReturnDestination.DHDR_RESUME, GRANT, NOW);
        OneIdPickerReturn.keep(session, OneIdReturnDestination.DHDR_RESUME, OTHER_GRANT, NOW.plusSeconds(5));

        assertThat(OneIdPickerReturn.resolve(session, GRANT, NOW.plusSeconds(6)))
                .isEqualTo(OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT);
        assertThat(OneIdPickerReturn.resolve(session, OTHER_GRANT, NOW.plusSeconds(6)))
                .isEqualTo(OneIdReturnDestination.DHDR_RESUME);
    }

    @Test
    @DisplayName("should return the account page for a kept value that is not what this class writes")
    void shouldReturnAccountPage_whenKeptValueIsMalformed() {
        MockHttpSession session = new MockHttpSession();
        long later = NOW.plusSeconds(600).getEpochSecond();
        Object[] malformed = {
                42,
                "",
                "DHDR_RESUME",
                "DHDR_RESUME|" + GRANT,
                "DHDR_RESUME|" + GRANT + "|notANumber",
                "DHDR_RESUME|" + GRANT + "|" + later + "|extra",
                // Not a member of the closed list: an address can never be smuggled in as a name.
                "https://evil.example/|" + GRANT + "|" + later,
                "/dhdr/resume|" + GRANT + "|" + later,
                "dhdr_resume|" + GRANT + "|" + later,
                // The picker itself is never a destination of the picker.
                "ONEID_UAO_SELECT|" + GRANT + "|" + later,
        };
        for (Object value : malformed) {
            session.setAttribute(OneIdPickerReturn.SESSION_ATTRIBUTE, value);
            assertThat(OneIdPickerReturn.resolve(session, GRANT, NOW))
                    .as("kept value '%s'", value)
                    .isEqualTo(OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT);
        }
    }

    @Test
    @DisplayName("should discard the kept destination and tolerate a missing or ended session")
    void shouldDiscardKeptDestination_whenAsked() {
        MockHttpSession session = new MockHttpSession();
        OneIdPickerReturn.keep(session, OneIdReturnDestination.DHDR_RESUME, GRANT, NOW);

        OneIdPickerReturn.discard(session);

        assertThat(session.getAttribute(OneIdPickerReturn.SESSION_ATTRIBUTE)).isNull();
        assertThat(OneIdPickerReturn.resolve(session, GRANT, NOW)).isEqualTo(OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT);

        assertThatCode(() -> OneIdPickerReturn.discard(null)).doesNotThrowAnyException();
        MockHttpSession ended = new MockHttpSession();
        ended.invalidate();
        assertThatCode(() -> OneIdPickerReturn.discard(ended)).doesNotThrowAnyException();
        assertThat(OneIdPickerReturn.resolve(ended, GRANT, NOW)).isEqualTo(OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT);
        assertThatCode(() -> OneIdPickerReturn.keep(null, OneIdReturnDestination.DHDR_RESUME, GRANT, NOW))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("should resolve the search resume route under the context path")
    void shouldResolveResumeRoute_forContextPath() {
        assertThat(OneIdReturnDestination.DHDR_RESUME.resolvePath("/carlos")).isEqualTo("/carlos/dhdr/resume");
        assertThat(OneIdReturnDestination.parseOrDefault("DHDR_RESUME", OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT))
                .isEqualTo(OneIdReturnDestination.DHDR_RESUME);
    }
}
