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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.mds.data;

import java.util.Objects;

/**
 * Per-patient inbox summary carrying demographic identity and aggregated document,
 * laboratory, and Hospital Report Manager (HRM) counts for inbox sidebar views.
 *
 * @since 2026-12-19
 */
public class PatientInfo implements Comparable<PatientInfo> {

    private final int id;
    private final String firstName;
    private final String lastName;
    private int docCount;
    private int labCount;
    private int hrmCount;

    /**
     * Creates a patient inbox summary with zero initial item counts.
     *
     * @param id        int demographic identifier
     * @param firstName String patient given name (null coalesced to empty string)
     * @param lastName  String patient surname (null coalesced to empty string)
     */
    public PatientInfo(int id, String firstName, String lastName) {
        this.id = id;
        this.firstName = firstName == null ? "" : firstName;
        this.lastName = lastName == null ? "" : lastName;
    }

    /**
     * Returns the demographic identifier.
     *
     * @return int demographic number
     */
    public int getId() {
        return id;
    }

    /**
     * Returns the patient given name.
     *
     * @return String non-null first name
     */
    public String getFirstName() {
        return firstName;
    }

    /**
     * Returns the patient surname.
     *
     * @return String non-null last name
     */
    public String getLastName() {
        return lastName;
    }

    /**
     * Returns the aggregated document count (including folded HRM count for sidebar views).
     *
     * @return int document count
     */
    public int getDocCount() {
        return docCount;
    }

    /**
     * Sets the aggregated document count.
     *
     * @param docCount int document count
     */
    public void setDocCount(int docCount) {
        this.docCount = docCount;
    }

    /**
     * Adds the given delta to the document count.
     *
     * @param delta int increment to add
     */
    public void addDocCount(int delta) {
        this.docCount += delta;
    }

    /**
     * Returns the aggregated laboratory report count.
     *
     * @return int laboratory count
     */
    public int getLabCount() {
        return labCount;
    }

    /**
     * Sets the aggregated laboratory report count.
     *
     * @param labCount int laboratory count
     */
    public void setLabCount(int labCount) {
        this.labCount = labCount;
    }

    /**
     * Adds the given delta to the laboratory count.
     *
     * @param delta int increment to add
     */
    public void addLabCount(int delta) {
        this.labCount += delta;
    }

    /**
     * Returns the aggregated Hospital Report Manager (HRM) count.
     *
     * @return int HRM count
     */
    public int getHrmCount() {
        return hrmCount;
    }

    /**
     * Sets the aggregated HRM count.
     *
     * @param hrmCount int HRM count
     */
    public void setHrmCount(int hrmCount) {
        this.hrmCount = hrmCount;
    }

    /**
     * Adds the given delta to the HRM count.
     *
     * @param delta int increment to add
     */
    public void addHrmCount(int delta) {
        this.hrmCount += delta;
    }

    /**
     * Orders patients lexicographically by surname, then by given name.
     *
     * @param other PatientInfo patient summary to compare against
     * @return int negative, zero, or positive ordering indicator
     */
    @Override
    public int compareTo(PatientInfo other) {
        if (other == null) {
            return -1;
        }
        int lastComparison = this.lastName.compareTo(other.lastName);
        if (lastComparison != 0) {
            return lastComparison;
        }
        return this.firstName.compareTo(other.firstName);
    }

    /**
     * Compares patient identity strictly by demographic identifier.
     *
     * @param obj Object candidate object
     * @return boolean true when {@code obj} is a {@link PatientInfo} with the same {@link #id}
     */
    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof PatientInfo other)) {
            return false;
        }
        return this.id == other.id;
    }

    /**
     * Returns a hash code consistent with {@link #equals(Object)}.
     *
     * @return int hash code derived from {@link #id}
     */
    @Override
    public int hashCode() {
        return Objects.hashCode(id);
    }

    /**
     * Formats the display label as {@code "<lastName>, <firstName>"} when surname is non-empty,
     * otherwise {@code "<firstName>"}.
     *
     * @return String formatted patient display name
     */
    @Override
    public String toString() {
        return lastName.isEmpty() ? firstName : lastName + ", " + firstName;
    }
}
