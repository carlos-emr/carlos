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
package io.github.carlos_emr.carlos.billings.ca.bc.Teleplan;

import java.util.function.Supplier;
import java.util.stream.Stream;

import io.github.carlos_emr.CarlosProperties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every way of making a TeleplanAPI client, the plain one, the legacy one that takes credentials (and ignores them)
 * and a Send's one with a deadline, sends its requests to the Teleplan address the clinic configured in
 * {@code TELEPLAN_URL}.
 *
 * @since 2026-12-09
 */
@DisplayName("TeleplanAPI client construction")
@Tag("unit")
@Tag("billing")
class TeleplanApiClientUnitTest {

    private static final String CONFIGURED_URL = "https://teleplan.synthetic.invalid/TeleplanBroker";

    static Stream<Arguments> constructors() {
        io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanResponseLogDao logDao =
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanResponseLogDao.class);
        return Stream.of(
                Arguments.of("plain", (Supplier<TeleplanAPI>) () -> new TeleplanAPI(logDao)),
                Arguments.of("a Send's", (Supplier<TeleplanAPI>) () -> new TeleplanAPI(TeleplanAPI.SEND_EXCHANGE_DEADLINE, logDao)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("constructors")
    @DisplayName("should send requests to the configured Teleplan address whichever constructor makes the client")
    void shouldUseTheConfiguredTeleplanAddress_whicheverConstructorMakesTheClient(String name,
            Supplier<TeleplanAPI> constructor) {
        String previous = CarlosProperties.getInstance().getProperty("TELEPLAN_URL");
        CarlosProperties.getInstance().setProperty("TELEPLAN_URL", CONFIGURED_URL);
        try {
            assertThat(constructor.get().CONTACT_URL).isEqualTo(CONFIGURED_URL);
        } finally {
            if (previous == null) {
                CarlosProperties.getInstance().remove("TELEPLAN_URL");
            } else {
                CarlosProperties.getInstance().setProperty("TELEPLAN_URL", previous);
            }
        }
    }
}
