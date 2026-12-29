/**
 * Copyright (c) 2026. CARLOS EMR Project Contributors. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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

import java.time.Instant;
import java.util.List;
import java.util.Set;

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
 * @param measurements the viewable results, as they will be filed
 * @param olis for an OLIS report, what this copy of it contains; {@code null} for every other source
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
        OlisCopy olis) {

    /**
     * One copy of an OLIS report. OLIS can keep part of a report from a clinic, so a newer copy may
     * hold fewer results than the one already stored.
     *
     * @param partial whether OLIS says that it withheld something from this copy
     * @param released the results this copy does contain, whatever their status
     */
    public record OlisCopy(boolean partial, Set<ReportedResult> released) {
        public OlisCopy {
            released = Set.copyOf(released);
        }

        /** Whether this copy replaces a value filed from another copy of the same report. */
        boolean replaces(ReportedResult filed) {
            return !partial || released.contains(filed);
        }
    }

    /**
     * What identifies one result across the copies of a report: the test, and when it was observed
     * (a tolerance test reports the same test several times).
     */
    public record ReportedResult(String identifier, Instant observed) {
    }

    public LabMeasurementFilingDto(String labNo, Integer patient, boolean revisionOrdered, String accession,
                                  String fillerOrderNumber, List<FiledMeasurementDto> measurements) {
        this(labNo, patient, revisionOrdered, false, false, false, accession, fillerOrderNumber, measurements, null);
    }

    public LabMeasurementFilingDto(String labNo, Integer patient, boolean revisionOrdered, boolean ontario, String accession,
                                  String fillerOrderNumber, List<FiledMeasurementDto> measurements) {
        this(labNo, patient, revisionOrdered, ontario, false, false, accession, fillerOrderNumber, measurements, null);
    }

    public LabMeasurementFilingDto(String labNo, Integer patient, boolean revisionOrdered, boolean ontario, boolean gdml,
                                  String accession, String fillerOrderNumber, List<FiledMeasurementDto> measurements) {
        this(labNo, patient, revisionOrdered, ontario, gdml, false, accession, fillerOrderNumber, measurements, null);
    }

    public LabMeasurementFilingDto(String labNo, Integer patient, boolean revisionOrdered, boolean ontario, boolean gdml,
                                  boolean gdmlAbnormal, String accession, String fillerOrderNumber,
                                  List<FiledMeasurementDto> measurements) {
        this(labNo, patient, revisionOrdered, ontario, gdml, gdmlAbnormal, accession, fillerOrderNumber, measurements, null);
    }

    public LabMeasurementFilingDto {
        measurements = List.copyOf(measurements);
    }
}
