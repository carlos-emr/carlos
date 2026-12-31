/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cdsexport.web;

/**
 * A request to stop a run or to go on with it.
 *
 * @param runId String the run
 * @param expectedRevision Long the state of the run that the operator has seen
 * @since 2026-12-31
 */
public record CdsExportControlForm(String runId, Long expectedRevision) {

    /** @throws IllegalArgumentException if the request does not say what the operator has seen */
    long observedRevision() {
        if (expectedRevision == null || expectedRevision < 0) {
            throw new IllegalArgumentException("CDS_EXPORT_REVISION_REQUIRED");
        }
        return expectedRevision;
    }
}
