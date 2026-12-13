/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.appointment.service;

import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Template rows for the provider and date columns of a single schedule render. */
public final class ScheduleTemplateLoader {
    private record Column(String providerNo, String date) { }

    private final ScheduleDateDao dates;
    private final Map<Column, List<Object[]>> columns = new HashMap<>();

    public ScheduleTemplateLoader(ScheduleDateDao dates) {
        this.dates = dates;
    }

    /**
     * Loads the ordered template rows once for a provider and date in this render.
     * Empty results are reused. A DAO failure propagates and leaves the column available for retry.
     *
     * @param providerNo provider whose schedule column is being rendered
     * @param date schedule date in year-month-day format
     * @return the rows in the DAO's template precedence order
     */
    public List<Object[]> forColumn(String providerNo, String date) {
        return columns.computeIfAbsent(new Column(providerNo, date),
                column -> dates.search_appttimecode(ConversionUtils.fromDateString(column.date()), column.providerNo()));
    }
}
