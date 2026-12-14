/**
 * Copyright (c) 2026. CARLOS EMR Project Contributors. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * CARLOS EMR Project: https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.lab.ca.all;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Two real source messages and their filing queue foreign keys on the packaged provincial schemas. */
@Tag("integration")
@Tag("service")
@Tag("lab")
class StoredLabUploadIntegrationTest extends ConcurrentLabUploadTestBase {

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldFileOnlyTheCorrection_whenTwoStoredMessagesCommitConcurrently() throws Exception {
        List<Integer> labs = verifyConcurrentUploads("ACC-CONC-STORED", this::persistUploadedReport);
        Long messages = new TransactionTemplate(transactions).execute(status -> entityManager.createQuery(
                        "select count(m) from Hl7TextMessage m where m.id in :labs", Long.class)
                .setParameter("labs", labs).getSingleResult());
        assertThat(messages).as("committed source messages").isEqualTo(2L);
    }
}
