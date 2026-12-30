/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.providers.service;

import io.github.carlos_emr.carlos.commn.dao.DemographicAccessoryDao;
import io.github.carlos_emr.carlos.commn.model.DemographicAccessory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Stores a complete encounter accessory document for one patient. */
@Service
public class DemographicAccessoryService {
    private final DemographicAccessoryDao accessories;

    public DemographicAccessoryService(DemographicAccessoryDao accessories) {
        this.accessories = accessories;
    }

    /** The patient number is also the primary key. Keep lookup and replacement in the same transaction. */
    @Transactional
    public void save(int demographicNo, String content) {
        DemographicAccessory record = accessories.find(demographicNo);
        if (record == null) {
            record = new DemographicAccessory();
            record.setDemographicNo(demographicNo);
            record.setContent(content);
            accessories.persist(record);
        } else {
            record.setContent(content);
        }
    }
}
