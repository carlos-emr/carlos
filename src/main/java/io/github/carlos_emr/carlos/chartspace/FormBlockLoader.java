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
package io.github.carlos_emr.carlos.chartspace;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.encounter.pageUtil.StartedFormMarkResolver;
import io.github.carlos_emr.carlos.form.engine.availability.FormAccess;
import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.history.ChartForms;
import io.github.carlos_emr.carlos.form.engine.history.FormHistory;
import io.github.carlos_emr.carlos.form.engine.history.HistoryEntry;
import io.github.carlos_emr.carlos.form.engine.operation.HistoryMarkResolver.Mark;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Data logic of the ChartSpace Forms block (#4349).
 *
 * <p>Lists the started forms of the legacy eChart's Forms box ({@code EctDisplayFormController}): one
 * row per form the patient has, dated and opened by its newest record, undated first and then most
 * recently edited first. A lab requisition with no report linked yet is flagged
 * {@link RowFlag#NO_REPORT} (the legacy {@code *name*}), one of which nobody knows it
 * {@link RowFlag#REPORT_UNKNOWN}, and a form that this installation cannot open
 * {@link RowFlag#UNAVAILABLE}. The same read supplies the menu of new forms.</p>
 *
 * @since 2026-11-30
 */
@Service
public class FormBlockLoader implements ChartSpaceBlockLoader {

    /** The block's id in the layout, the page and {@code encounter/chartspace/block?id=}. */
    public static final String BLOCK_ID = "forms";

    private final SecurityInfoManager securityInfoManager;
    private final FormHistory history;
    private final Marks marks;

    @Autowired
    public FormBlockLoader(SecurityInfoManager securityInfoManager, FormHistory history, StartedFormMarkResolver marks) {
        this(securityInfoManager, history, marks::mark);
    }

    /** Test seam: {@code marks} replaces the lookup of linked reports. */
    FormBlockLoader(SecurityInfoManager securityInfoManager, FormHistory history, Marks marks) {
        this.securityInfoManager = securityInfoManager;
        this.history = history;
        this.marks = marks;
    }

    /** Whether a requisition still waits for its report. */
    interface Marks {
        Mark of(LoggedInInfo user, HistoryEntry form);
    }

    @Override
    public String blockId() {
        return BLOCK_ID;
    }

    @Override
    public RowBlockDto load(LoggedInInfo info, int demographicNo) {
        return load(new ChartSpaceBlockContext(info, demographicNo)).rows();
    }

    /** Retain the offers for the write check without a second chart read or exposing the raw menu. */
    record Loaded(@JsonUnwrapped RowBlockDto rows, @JsonIgnore List<ChartForms.Offer> offers) implements ChartSpaceBlockData {
        @Override
        public BlockStatus status() {
            return rows.status();
        }
    }

    @Override
    public Loaded load(ChartSpaceBlockContext context) {
        LoggedInInfo info = context.loggedInInfo();
        int demographicNo = context.demographicNo();
        ChartForms forms;
        try {
            if (!FormAccess.mayOpenSome(securityInfoManager, info, String.valueOf(demographicNo))) {
                return new Loaded(new RowBlockDto(BlockStatus.NO_ACCESS, List.of()), List.of());
            }
            forms = history.chart(info, demographicNo);
        } catch (SecurityException noAccess) {
            return new Loaded(new RowBlockDto(BlockStatus.NO_ACCESS, List.of()), List.of());
        }
        List<RowBlockDto.Row> rows = new ArrayList<>();
        // The legacy order (NavBarDisplayDAO.DATESORT_ASC): undated first, then most recent first.
        forms.started().stream()
                .sorted(Comparator.comparing(HistoryEntry::edited, Comparator.nullsFirst(Comparator.<LocalDateTime>reverseOrder())))
                .forEach(form -> rows.add(new RowBlockDto.Row(form.label(), "",
                        RowBlockDto.isoDay(form.edited() == null ? null : Timestamp.valueOf(form.edited())),
                        form.problem() == null ? "" : form.problem().clinical(), form.latestUrl(), flags(info, form))));
        for (HandlerProblem problem : forms.problems()) {
            rows.add(new RowBlockDto.Row(problem.label() == null ? problem.clinical() : problem.label(), "", "", problem.clinical(), "/encounter/ViewFormlist?demographic_no=" + demographicNo,
                    List.of(RowFlag.UNAVAILABLE)));
        }
        RowBlockDto data = rows.isEmpty() ? RowBlockDto.of(rows) : new RowBlockDto(BlockStatus.OK, rows, !forms.problems().isEmpty());
        return new Loaded(data, forms.offered());
    }

    private List<RowFlag> flags(LoggedInInfo info, HistoryEntry form) {
        if (form.problem() != null) return List.of(RowFlag.UNAVAILABLE);
        return switch (marks.of(info, form)) {
            case NONE -> List.of();
            case WAITING -> List.of(RowFlag.NO_REPORT);
            case UNKNOWN -> List.of(RowFlag.REPORT_UNKNOWN);
        };
    }
}
