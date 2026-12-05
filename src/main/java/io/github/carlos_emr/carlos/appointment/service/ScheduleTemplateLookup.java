/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.appointment.service;

import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Template rows for the provider and date columns of a single schedule render. */
public final class ScheduleTemplateLookup {
    private record Column(String providerNo, String date) { }

    private final ScheduleDateDao dates;
    private final Map<Column, List<Object[]>> columns = new HashMap<>();

    public ScheduleTemplateLookup(ScheduleDateDao dates) {
        this.dates = dates;
    }

    public List<Object[]> forColumn(String providerNo, String date) {
        return columns.computeIfAbsent(new Column(providerNo, date),
                column -> dates.search_appttimecode(ConversionUtils.fromDateString(column.date()), column.providerNo()));
    }
}
