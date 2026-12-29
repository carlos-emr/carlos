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
package io.github.carlos_emr.carlos.form.engine.store;

import io.github.carlos_emr.carlos.form.engine.store.StoreRefusal.Code;
import io.github.carlos_emr.carlos.form.model.nativeforms.NativeFormDelivery;
import jakarta.persistence.PersistenceException;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;

/** {@code native_form_delivery}. */
@Repository
class DeliveryDao implements DeliveryStore {
    private final FormPersistence persistence;

    DeliveryDao(FormPersistence persistence) {
        this.persistence = persistence;
    }

    @Override
    public List<Delivery> find(UUID receipt) {
        return persistence.read(() -> persistence.em.createQuery("""
                select d from NativeFormDelivery d where d.receiptId = :receipt order by d.deliveryId
                """, NativeFormDelivery.class).setParameter("receipt", receipt.toString())
                .getResultList().stream().map(DeliveryDao::delivery).toList());
    }

    @Override
    public Optional<Delivery> find(int demographicNo, RecordRef record, String effect) {
        return persistence.read(() -> Optional.ofNullable(persistence.em.createQuery("""
                select d from NativeFormDelivery d where d.demographicNo = :patient and d.recordSource = :source
                and d.recordId = :id and d.effectKey = :effect order by d.deliveryId desc
                """, NativeFormDelivery.class).setParameter("patient", demographicNo).setParameter("source", record.source())
                .setParameter("id", record.id()).setParameter("effect", effect).setMaxResults(1).getSingleResultOrNull())
                .map(DeliveryDao::delivery));
    }

    private static Delivery delivery(NativeFormDelivery row) {
        return new Delivery(UUID.fromString(row.receiptId()), row.effectKey(), row.operation(), row.demographicNo(),
                row.securityNo(), row.providerNo(), row.recordSource() == null ? null : new RecordRef(row.recordSource(), row.recordId()),
                State.valueOf(row.deliveryState()), HexFormat.of().formatHex(row.commandSha256()), row.payload(), row.result());
    }

    @Override
    public void write(Delivery delivery) {
        persistence.write(() -> {
            try {
                return persistence.insert(new NativeFormDelivery(delivery.receipt().toString(), delivery.effect(), delivery.operation(),
                        delivery.demographicNo(), delivery.securityNo(), delivery.providerNo(), delivery.record() == null ? null : delivery.record().source(),
                        delivery.record() == null ? null : delivery.record().id(), delivery.state().name(), HexFormat.of().parseHex(delivery.command()),
                        delivery.payload(), delivery.result()));
            } catch (PersistenceException failure) {
                if (StoreRefusal.vendorCode(failure) != 1062) throw failure;
                throw new StoreRefusal(Code.ALTERED, "This receipt already has a result for the effect");
            }
        });
        if (!find(delivery.receipt()).contains(delivery)) throw new StoreRefusal(Code.ALTERED, "The delivery was not stored as written");
    }
}
