/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import io.github.carlos_emr.carlos.form.engine.store.DeliveryStore.Delivery;
import io.github.carlos_emr.carlos.form.engine.store.DeliveryStore.State;
import java.util.List;
import java.util.Map;

/**
 * What operations had to say about writes that they carried out otherwise than the form asked. It is kept under the receipt,
 * because nothing is written again for a repeated request, and its answer must not look better than the first one.
 */
final class Remarks {
    /** Entry of the delivery table that holds them. No effect id contains a colon. */
    private static final String EFFECT = "form:told";

    private Remarks() { }

    /** @param carriedOut entry of the request that the texts belong to; its receipt, person, record and command are the same */
    static Delivery entry(Delivery carriedOut, List<String> texts) {
        return new Delivery(carriedOut.receipt(), EFFECT, EFFECT, carriedOut.demographicNo(), carriedOut.securityNo(), carriedOut.providerNo(), carriedOut.record(),
                State.ACKNOWLEDGED, carriedOut.command(), null, InvocationService.text(texts.stream().map(text -> Map.<String, Object>of("text", text)).toList()));
    }

    static List<String> of(List<Delivery> underOneReceipt) {
        return underOneReceipt.stream().filter(entry -> EFFECT.equals(entry.effect())).flatMap(entry -> InvocationService.rows(entry.result()).stream())
                .map(row -> String.valueOf(row.get("text"))).toList();
    }
}
