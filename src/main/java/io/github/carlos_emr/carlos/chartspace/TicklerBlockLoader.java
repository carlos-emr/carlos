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

import com.google.common.base.Ascii;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayTicklerController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Data logic of the ChartSpace Ticklers block (#4349).
 *
 * <p>Lists what the legacy eChart's Tickler box lists ({@link EctDisplayTicklerController}): the
 * patient's active ticklers, oldest service date first, each flagged {@link RowFlag#OVERDUE} once a
 * full day past its service date and {@link RowFlag#HIGH_PRIORITY} when high priority, opening the
 * legacy tickler editor. Reads go through {@link TicklerManager}, which audits them.</p>
 *
 * @since 2026-11-30
 */
@Service
public class TicklerBlockLoader implements ChartSpaceBlockLoader {

    /** The block's id in the layout, the page and {@code encounter/chartspace/block?id=}. */
    public static final String BLOCK_ID = "ticklers";

    private static final long DAY_MILLIS = 1000L * 60L * 60L * 24L;

    private final SecurityInfoManager securityInfoManager;
    private final TicklerManager ticklerManager;
    private final ProviderDao providers;

    @Autowired
    public TicklerBlockLoader(SecurityInfoManager securityInfoManager, TicklerManager ticklerManager,
                              ProviderDao providers) {
        this.securityInfoManager = securityInfoManager;
        this.ticklerManager = ticklerManager;
        this.providers = providers;
    }

    @Override
    public String blockId() {
        return BLOCK_ID;
    }

    @Override
    public RowBlockDto load(LoggedInInfo info, int demographicNo) {
        if (!securityInfoManager.hasPrivilege(info, "_tickler", "r", String.valueOf(demographicNo))) {
            return new RowBlockDto(BlockStatus.NO_ACCESS, List.of());
        }
        List<Tickler> ticklers = new ArrayList<>(ticklerManager.findActiveByDemographicNo(info, demographicNo));
        // The legacy order (NavBarDisplayDAO.DATESORT): undated first, then oldest service date first.
        ticklers.sort(Comparator.comparing(Tickler::getServiceDate, Comparator.nullsFirst(Comparator.naturalOrder())));
        long now = System.currentTimeMillis();
        // Provider numbers by name, looked up once each: the tickler's own provider links are lazy and
        // this runs outside a persistence session.
        Map<String, String> names = new HashMap<>();
        Function<String, String> nameOf = providerNo -> providerNo == null || providerNo.isBlank() ? ""
                : names.computeIfAbsent(providerNo, no -> {
                    Provider provider = providers.getProvider(no);
                    return provider == null ? "" : provider.getFormattedName();
                });
        List<RowBlockDto.Row> rows = new ArrayList<>();
        for (Tickler tickler : ticklers) {
            rows.add(toRow(tickler, now, nameOf));
        }
        return RowBlockDto.of(rows);
    }

    /**
     * @param nameOf a provider's display name by provider number, empty when unknown
     */
    static RowBlockDto.Row toRow(Tickler tickler, long now, Function<String, String> nameOf) {
        Date service = tickler.getServiceDate();
        String priority = tickler.getPriorityWeb() == null ? "" : tickler.getPriorityWeb();
        List<RowFlag> flags = new ArrayList<>();
        // As the legacy box: red once a whole day has passed since the service date.
        if (service != null && (now - service.getTime()) / DAY_MILLIS > 0) {
            flags.add(RowFlag.OVERDUE);
        }
        if (Ascii.equalsIgnoreCase("HIGH", priority)) {
            flags.add(RowFlag.HIGH_PRIORITY);
        }
        String path = tickler.getId() == null ? ""
                : "/tickler/ViewTicklerEdit?tickler_no="
                        + URLEncoder.encode(String.valueOf(tickler.getId()), StandardCharsets.UTF_8);
        return new RowBlockDto.Row(tickler.getMessage(), "", RowBlockDto.isoDay(service), "", path, flags, List.of(
                new RowBlockDto.Detail("priority", priority),
                new RowBlockDto.Detail("assignedTo", nameOf.apply(tickler.getTaskAssignedTo())),
                new RowBlockDto.Detail("createdBy", nameOf.apply(tickler.getCreator()))));
    }
}
