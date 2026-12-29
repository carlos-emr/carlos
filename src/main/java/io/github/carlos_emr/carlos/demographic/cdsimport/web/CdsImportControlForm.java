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
package io.github.carlos_emr.carlos.demographic.cdsimport.web;

/**
 * The fields of a request to {@link CdsImportControlController}.
 *
 * @since 2026-12-29
 */
public class CdsImportControlForm {

    private String operation;
    private String runId;
    private String kind;
    private String patientKey;
    private String unitKey;
    private String sourceXPath;
    private String replacementValue;
    private String reason;
    private Long diagnosticId;
    private Long expectedVersion = -1L;

    public void setOperation(String value) {
        operation = value;
    }

    public void setRunId(String value) {
        runId = value;
    }

    public void setKind(String value) {
        kind = value;
    }

    public void setDiagnosticId(Long value) {
        diagnosticId = value;
    }

    public void setPatientKey(String value) {
        patientKey = value;
    }

    public void setUnitKey(String value) {
        unitKey = value;
    }

    public void setExpectedVersion(Long value) {
        if (value != null) {
            expectedVersion = value;
        }
    }

    public void setSourceXPath(String value) {
        sourceXPath = value;
    }

    public void setReplacementValue(String value) {
        replacementValue = value;
    }

    public void setReason(String value) {
        reason = value;
    }

    public Long getDiagnosticId() {
        return diagnosticId;
    }

    public Long getExpectedVersion() {
        return expectedVersion;
    }

    public String getKind() {
        return kind;
    }

    public String getOperation() {
        return operation;
    }

    public String getPatientKey() {
        return patientKey;
    }

    public String getReason() {
        return reason;
    }

    public String getReplacementValue() {
        return replacementValue;
    }

    public String getRunId() {
        return runId;
    }

    public String getSourceXPath() {
        return sourceXPath;
    }

    public String getUnitKey() {
        return unitKey;
    }
}
