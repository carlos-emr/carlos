/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.prevention;

import java.util.Date;

import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDateDTO;

import io.github.carlos_emr.carlos.util.ConversionUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * @author Jay Gallagher
 */
public class PreventionItem {

    String id = null;
    String name = null;
    Date datePreformed = null;
    private PreventionDateDTO performedDate;
    private boolean cdsImported;
    Date nextDate = null;
    String never = null;
    boolean refused;
    private boolean outcomeKnown = true;
    // Raw refused status value (0=active, 1=refused, 2=ineligible, 3=completedExternally).
    // For the "Smoking" type: 0=Yes (current), 1=No (non-smoker), 2=Previous (ex-smoker).
    // Defaults to -1 (unknown/uninitialized) to avoid misclassifying items built via
    // constructors that do not hydrate this field from a Prevention record.
    private int refusedStatus = -1;
    private boolean inelligible = false;
    private boolean remoteEntry = false;

    public PreventionItem() {
    }

    public PreventionItem(String name, Date d) {
        this.name = name;
        datePreformed = d;
    }

    public PreventionItem(String name, Date dPreformed, String never, Date dNext) {
        this.name = name;
        this.datePreformed = dPreformed;
        this.never = never;
        this.nextDate = dNext;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public PreventionItem(String name, Date dPreformed, String never, Date dNext, String result) {
        this.name = name;
        this.datePreformed = dPreformed;
        this.never = never;
        this.nextDate = dNext;
        this.refused = "1".equals(result);
        this.inelligible = "2".equals(result);
    }

    /** Native records require their external partial_date metadata at this boundary. */
    public PreventionItem(Prevention pp, PreventionDateDTO performedDate) {
        this.name = pp.getPreventionType();
        this.performedDate = java.util.Objects.requireNonNull(performedDate);
        this.cdsImported = pp.isCdsImported();
        this.datePreformed = !cdsImported || performedDate.isExact() ? pp.getPreventionDate() : null;
        this.never = ConversionUtils.toBoolString(pp.isNever());
        this.nextDate = pp.getNextDate();
        this.refused = pp.isRefused();
        this.refusedStatus = pp.getRefusedRawValue();
        this.outcomeKnown = refusedStatus == 0 || refusedStatus == 3;
        this.inelligible = pp.isIneligible();
    }

    /** Smoking uses the status as an assessment answer, including former and never smokers. */
    public boolean isPerformed() {
        return "Smoking".equals(name) || (outcomeKnown && !refused && !inelligible);
    }

    public boolean getNeverVal() {
        boolean ret = false;
        if (never != null && never.equals("1")) {
            ret = true;
        }
        return ret;
    }

    /**
     * Returns the raw refused status value from the underlying prevention record.
     * <p>
     * Standard semantics: {@code 0}=active/completed, {@code 1}=refused,
     * {@code 2}=ineligible, {@code 3}=completed externally.
     * <p>
     * For the "Smoking" prevention type, this field is repurposed to encode
     * smoking history: {@code 0}=Yes (current smoker), {@code 1}=No (non-smoker),
     * {@code 2}=Previous (ex-smoker).
     *
     * @return int raw refused status value
     * @since 2026-03-14
     */
    public int getRefusedStatus() {
        return refusedStatus;
    }

    /**
     * Getter for property datePreformed.
     *
     * @return Value of property datePreformed.
     */
    public java.util.Date getDatePreformed() {
        return datePreformed;
    }

    public PreventionDateDTO getPerformedDate() {
        return performedDate == null ? PreventionDateDTO.from(datePreformed, null) : performedDate;
    }

    public boolean requiresDateReview() {
        return cdsImported && !getPerformedDate().isExact();
    }

    /**
     * Setter for property datePreformed.
     *
     * @param datePreformed New value of property datePreformed.
     */
    public void setDatePreformed(java.util.Date datePreformed) {
        this.datePreformed = datePreformed;
        this.performedDate = null;
    }

    /**
     * Getter for property next_date.
     *
     * @return Value of property next_date.
     */
    public java.util.Date getNextDate() {
        return nextDate;
    }

    /**
     * Setter for property next_date.
     *
     * @param nextDate New value of property next_date.
     */
    public void setNextDate(java.util.Date nextDate) {
        this.nextDate = nextDate;
    }

    public boolean isRemoteEntry() {
        return remoteEntry;
    }

    public void setRemoteEntry(boolean remoteEntry) {
        this.remoteEntry = remoteEntry;
    }

    public boolean isInelligible() {
        return this.inelligible;
    }

    public void setInelligible(boolean inelligible) {
        this.inelligible = inelligible;
    }
}
