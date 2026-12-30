/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cdsexport.dto;

import java.time.Instant;

/**
 * Versioned, PHI-free observation; authorization remains mandatory before returning it.
 *
 * <p>Resume evidence, counts and a time only: {@code keptCharts} is the most finished charts any
 * one stopped attempt of the job keeps, encrypted, for a resumed attempt to adopt (normally one
 * attempt keeps them), and {@code keptUntil} the earliest time a kept attempt becomes due for
 * erasure; both are lower bounds, 0 and null when nothing is kept. {@code adoptedCharts} and
 * {@code builtCharts} are what the job's latest attempt recorded in its checkpoint: charts adopted
 * unchanged from a stopped attempt and charts built from a new capture. They follow the attempt's
 * checkpoint, recorded at each lease heartbeat, and are final when the attempt ends.
 *
 * <p>{@code legacyLabReports} is the number of legacy-format laboratory reports (MDS, CML and BC
 * PathNet routes) the latest attempt wrote in Reports because the job selected LaboratoryResults
 * without Reports; 0 for any other job, and until the attempt has packaged its charts.
 *
 * <p>{@code passwordAvailable} identifies a published password ZIP. Retrieving its password
 * still requires a fresh authorized download lease.
 */
public record CdsExportJobDto(String id, CdsExportState state, long revision, Long totalPatients,
        long processedPatients, long blockedPatients, boolean cancelRequested, boolean workerOwned,
        long epoch, String safeCode, Instant createdAt, Instant updatedAt, boolean artifactAvailable,
        long keptCharts, Instant keptUntil, long adoptedCharts, long builtCharts,
        long legacyLabReports, boolean passwordAvailable) {
    public CdsExportJobDto {
        if (keptCharts < 0 || adoptedCharts < 0 || builtCharts < 0 || legacyLabReports < 0
                || (keptCharts == 0) != (keptUntil == null))
            throw new IllegalArgumentException("CDS_EXPORT_STATUS_INVALID");
    }
    /**
     * Construct a status observation without a verified delivery profile. Password retrieval
     * stays unavailable until the published package is verified.
     *
     * @param id String job identifier
     * @param state CdsExportState last recorded phase
     * @param revision long version of the observed job
     * @param totalPatients Long selection size, or null while discovery is incomplete
     * @param processedPatients long number of patients accounted for
     * @param blockedPatients long number of patients held out of delivery
     * @param cancelRequested boolean whether cancellation has been requested
     * @param workerOwned boolean whether a worker currently holds the job
     * @param epoch long execution attempt number
     * @param safeCode String diagnostic code safe for the operator, or null
     * @param createdAt Instant when the job was created
     * @param updatedAt Instant when the job was last updated
     * @param artifactAvailable boolean whether the transfer package is available
     * @param keptCharts long largest number of reusable charts kept by one stopped attempt
     * @param keptUntil Instant earliest erasure deadline, or null when no charts are kept
     * @param adoptedCharts long number of charts reused in the latest attempt
     * @param builtCharts long number of charts built in the latest attempt
     * @param legacyLabReports long count of legacy laboratory reports written in Reports
     * @throws IllegalArgumentException if keptCharts, adoptedCharts, builtCharts or legacyLabReports
     *         is negative, or if keptUntil does not match whether charts were kept
     */
    public CdsExportJobDto(String id, CdsExportState state, long revision, Long totalPatients,
            long processedPatients, long blockedPatients, boolean cancelRequested, boolean workerOwned,
            long epoch, String safeCode, Instant createdAt, Instant updatedAt, boolean artifactAvailable,
            long keptCharts, Instant keptUntil, long adoptedCharts, long builtCharts, long legacyLabReports) {
        this(id, state, revision, totalPatients, processedPatients, blockedPatients, cancelRequested, workerOwned,
                epoch, safeCode, createdAt, updatedAt, artifactAvailable, keptCharts, keptUntil, adoptedCharts,
                builtCharts, legacyLabReports, false);
    }
    /** An observation with resume evidence and no legacy laboratory report written in Reports. */
    public CdsExportJobDto(String id, CdsExportState state, long revision, Long totalPatients,
            long processedPatients, long blockedPatients, boolean cancelRequested, boolean workerOwned,
            long epoch, String safeCode, Instant createdAt, Instant updatedAt, boolean artifactAvailable,
            long keptCharts, Instant keptUntil, long adoptedCharts, long builtCharts) {
        this(id, state, revision, totalPatients, processedPatients, blockedPatients, cancelRequested, workerOwned,
                epoch, safeCode, createdAt, updatedAt, artifactAvailable, keptCharts, keptUntil, adoptedCharts,
                builtCharts, 0);
    }
    /** An observation without resume evidence: nothing kept, adopted or built. */
    public CdsExportJobDto(String id, CdsExportState state, long revision, Long totalPatients,
            long processedPatients, long blockedPatients, boolean cancelRequested, boolean workerOwned,
            long epoch, String safeCode, Instant createdAt, Instant updatedAt, boolean artifactAvailable) {
        this(id, state, revision, totalPatients, processedPatients, blockedPatients, cancelRequested, workerOwned,
                epoch, safeCode, createdAt, updatedAt, artifactAvailable, 0, null, 0, 0, 0);
    }
    /** A stopped/expired attempt can be waiting even if its last durable phase was capture. */
    public boolean waiting() { return !state.terminal() && !workerOwned; }
    /** A READY label cannot compensate for unknown/unaccounted patients or a cancellation. */
    public boolean complete() {
        return state == CdsExportState.READY && artifactAvailable && !cancelRequested && totalPatients != null
                && totalPatients > 0 && processedPatients == totalPatients && blockedPatients == 0;
    }
    /**
     * A downloadable package that deliberately leaves out the held patients it lists. It is never
     * a complete migration: complete() stays false and callers must surface the held count.
     */
    public boolean heldBack() {
        return state == CdsExportState.READY && artifactAvailable && !cancelRequested && totalPatients != null
                && totalPatients > 0 && processedPatients == totalPatients && blockedPatients > 0
                && blockedPatients < totalPatients;
    }
}
