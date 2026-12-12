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

import java.util.List;

/**
 * Everything {@link LabMeasurementFilingService} needs to file one report's measurements, read
 * from the parsed report and the report's own row before the filing transaction begins.
 *
 * @param labNo the report to file
 * @param patient the matched patient, or {@code null} when none that can be compared was supplied
 * @param revisionOrdered true when the report's chain is ordered by the lab's own revision evidence
 *                        (a CML report), so its last version is current
 * @param ontario whether exact retransmissions must retain the first delivery of each Ontario report
 * @param gdml whether a Dynacare projection needs its routed history reread under the filing locks
 * @param gdmlAbnormal whether that projection contains a current abnormal observation
 * @param accession the report's accession number used to lock the rows of its chain, when supplied and non-blank
 * @param fillerOrderNumber the report's filler order number, which locks a glucose tolerance
 *                          series filed under several accession numbers; may be blank
 * @param temporalAttempt null for the ordinary path, zero before an EPSILON rehearsal enqueue,
 *                        otherwise the exact committed attempt that may spend the pending entry
 * @param measurements the viewable results, as they will be filed
 */
public record LabMeasurementFilingDto(
        String labNo,
        Integer patient,
        boolean revisionOrdered,
        boolean ontario,
        boolean gdml,
        boolean gdmlAbnormal,
        String accession,
        String fillerOrderNumber,
        List<FiledMeasurementDto> measurements,
        Long temporalAttempt) {

    public LabMeasurementFilingDto(String labNo, Integer patient, boolean revisionOrdered, boolean ontario,
                                  boolean gdml, boolean gdmlAbnormal, String accession, String fillerOrderNumber,
                                  List<FiledMeasurementDto> measurements) {
        this(labNo, patient, revisionOrdered, ontario, gdml, gdmlAbnormal, accession, fillerOrderNumber,
                measurements, null);
    }

    public LabMeasurementFilingDto(String labNo, Integer patient, boolean revisionOrdered, boolean ontario,
                                  String accession, String fillerOrderNumber, List<FiledMeasurementDto> measurements,
                                  Long temporalAttempt) {
        this(labNo, patient, revisionOrdered, ontario, false, false, accession, fillerOrderNumber,
                measurements, temporalAttempt);
    }

    LabMeasurementFilingDto withAttempt(long attempt) {
        return new LabMeasurementFilingDto(labNo, patient, revisionOrdered, ontario, gdml, gdmlAbnormal,
                accession, fillerOrderNumber, measurements, attempt);
    }

    int routedPatient() { return patient == null ? 0 : patient; }

    public LabMeasurementFilingDto(String labNo, Integer patient, boolean revisionOrdered, String accession,
                                  String fillerOrderNumber, List<FiledMeasurementDto> measurements) {
        this(labNo, patient, revisionOrdered, false, false, false, accession, fillerOrderNumber, measurements);
    }

    public LabMeasurementFilingDto(String labNo, Integer patient, boolean revisionOrdered, boolean ontario, String accession,
                                  String fillerOrderNumber, List<FiledMeasurementDto> measurements) {
        this(labNo, patient, revisionOrdered, ontario, false, false, accession, fillerOrderNumber, measurements);
    }

    public LabMeasurementFilingDto(String labNo, Integer patient, boolean revisionOrdered, boolean ontario, boolean gdml,
                                  String accession, String fillerOrderNumber, List<FiledMeasurementDto> measurements) {
        this(labNo, patient, revisionOrdered, ontario, gdml, false, accession, fillerOrderNumber, measurements);
    }

    public LabMeasurementFilingDto {
        measurements = List.copyOf(measurements);
    }
}
