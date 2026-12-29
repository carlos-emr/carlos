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

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.function.IntFunction;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayMeasurements2Action;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Data logic of the ChartSpace Measurements block (#4349).
 *
 * <p>Lists the measurement rows of the legacy eChart's Measurements box
 * ({@link EctDisplayMeasurements2Action}): the latest reading of each measurement type the patient
 * has, its value and date (observed, else entered), undated first and then newest first, each
 * opening the legacy history of that type. Reads go through {@link EctMeasurementsDataBeanHandler},
 * as the legacy box's do.</p>
 *
 * <p>The legacy box also lists flowsheet links (the Health Tracker, universal, diagnosis and program
 * flowsheets), each behind a role-based check. ChartSpace offers the group menu separately
 * through {@link ChartSpaceAddActions}.</p>
 *
 * @since 2026-11-30
 */
@Service
public class MeasurementBlockLoader implements ChartSpaceBlockLoader {

    /** The block's id in the layout, the page and {@code encounter/chartspace/block?id=}. */
    public static final String BLOCK_ID = "measurements";

    private final SecurityInfoManager securityInfoManager;
    private final IntFunction<List<EctMeasurementsDataBean>> latestPerType;

    @Autowired
    public MeasurementBlockLoader(SecurityInfoManager securityInfoManager) {
        this(securityInfoManager, MeasurementBlockLoader::legacyLatestPerType);
    }

    /** Test seam: {@code latestPerType} replaces the measurement reads. */
    MeasurementBlockLoader(SecurityInfoManager securityInfoManager,
                           IntFunction<List<EctMeasurementsDataBean>> latestPerType) {
        this.securityInfoManager = securityInfoManager;
        this.latestPerType = latestPerType;
    }

    @Override
    public String blockId() {
        return BLOCK_ID;
    }

    @Override
    public RowBlockDto load(LoggedInInfo info, int demographicNo) {
        if (!securityInfoManager.hasPrivilege(info, "_measurement", "r", String.valueOf(demographicNo))) {
            return new RowBlockDto(BlockStatus.NO_ACCESS, List.of());
        }
        List<Dated> dated = new ArrayList<>();
        for (EctMeasurementsDataBean latest : latestPerType.apply(demographicNo)) {
            Date date = latest.getDateObservedAsDate() != null ? latest.getDateObservedAsDate()
                    : latest.getDateEnteredAsDate();
            String path = "/encounter/oscarMeasurements/SetupDisplayHistory?type="
                    + URLEncoder.encode(latest.getType() == null ? "" : latest.getType(), StandardCharsets.UTF_8)
                    + "&demographicNo=" + demographicNo;
            dated.add(new Dated(new RowBlockDto.Row(latest.getTypeDisplayName(), latest.getDataField(),
                    RowBlockDto.isoDay(date), latest.getTypeDisplayName(), path, List.of()), date));
        }
        // The legacy order (NavBarDisplayDAO.DATESORT_ASC): undated first, then newest first.
        dated.sort(Comparator.comparing(Dated::date, Comparator.nullsFirst(Comparator.<Date>reverseOrder())));
        return RowBlockDto.of(dated.stream().map(Dated::row).toList());
    }

    /** The legacy box's reads: the patient's measurement types, then the newest reading of each. */
    private static List<EctMeasurementsDataBean> legacyLatestPerType(int demographicNo) {
        List<EctMeasurementsDataBean> latest = new ArrayList<>();
        for (EctMeasurementsDataBean type : new EctMeasurementsDataBeanHandler(demographicNo).getMeasurementsDataVector()) {
            List<EctMeasurementsDataBean> readings = new ArrayList<>(
                    new EctMeasurementsDataBeanHandler(demographicNo, type.getType(), 0, true).getMeasurementsDataVector());
            if (!readings.isEmpty()) {
                latest.add(readings.get(0));
            }
        }
        return latest;
    }

    private record Dated(RowBlockDto.Row row, Date date) {
    }
}
