/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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
package io.github.carlos_emr.carlos.form.engine.store;

import io.github.carlos_emr.carlos.form.engine.store.StoreRefusal.Code;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

/** {@code native_form_delivery}. */
@Repository
class DeliveryDao implements DeliveryStore {
    private final StoreJdbc jdbc;

    DeliveryDao(StoreJdbc jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Delivery> find(UUID receipt) {
        return find("receipt_id = ? ORDER BY delivery_id", receipt.toString());
    }

    @Override
    public Optional<Delivery> find(int demographicNo, RecordRef record, String effect) {
        return find("demographic_no = ? AND record_source = ? AND record_id = ? AND effect_key = ? ORDER BY delivery_id DESC LIMIT 1",
                demographicNo, record.source(), record.id(), effect).stream().findFirst();
    }

    /** @param condition constant text of this class */
    private List<Delivery> find(String condition, Object... values) {
        return jdbc.read(() -> jdbc.sql("""
                SELECT receipt_id, effect_key, operation, demographic_no, security_no, provider_no, record_source, record_id, delivery_state, LOWER(HEX(command_sha256)), payload, result
                  FROM native_form_delivery WHERE\s""" + condition).params(values)
                .query((row, index) -> new Delivery(UUID.fromString(row.getString(1)), row.getString(2), row.getString(3), row.getInt(4), row.getInt(5), row.getString(6),
                        row.getString(7) == null ? null : new RecordRef(row.getString(7), row.getInt(8)), State.valueOf(row.getString(9)), row.getString(10), row.getString(11), row.getString(12)))
                .list());
    }

    @Override
    public void write(Delivery delivery) {
        jdbc.write(() -> {
            try {
                return jdbc.insert("""
                        INSERT INTO native_form_delivery (receipt_id, effect_key, operation, demographic_no, security_no, provider_no, record_source, record_id, delivery_state, command_sha256,
                                                          payload, result, lastUpdateUser)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", Arrays.asList(delivery.receipt().toString(), delivery.effect(), delivery.operation(), delivery.demographicNo(),
                        delivery.securityNo(), delivery.providerNo(), delivery.record() == null ? null : delivery.record().source(), delivery.record() == null ? null : delivery.record().id(),
                        delivery.state().name(), HexFormat.of().parseHex(delivery.command()), delivery.payload(), delivery.result(), delivery.providerNo()));
            } catch (DuplicateKeyException used) {
                throw new StoreRefusal(Code.ALTERED, "This receipt already has a result for the effect");
            }
        });
        if (!find(delivery.receipt()).contains(delivery)) throw new StoreRefusal(Code.ALTERED, "The delivery was not stored as written");
    }
}
