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
package io.github.carlos_emr.carlos.billings.ca.on.assembler;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.ManageBillingFormViewModel;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingServicePremiumDao;
import io.github.carlos_emr.carlos.commn.dao.CtlDiagCodeDao;
import io.github.carlos_emr.carlos.commn.model.CtlBillingService;
import io.github.carlos_emr.carlos.commn.model.CtlBillingServicePremium;
import io.github.carlos_emr.carlos.commn.model.CtlDiagCode;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles a {@link ManageBillingFormViewModel} for {@code manageBillingform.jsp}
 * and its three included tab fragments.
 *
 * <p>The assembler reads the same request parameters the legacy scriptlets
 * read ({@code billingform}, {@code reportAction}) and replicates the inline
 * DAO lookups against {@link CtlBillingServiceDao}, {@link CtlDiagCodeDao}
 * and {@link CtlBillingServicePremiumDao}. Each tab populates its own subset
 * of the view model — unselected tabs leave their lists empty, mirroring the
 * legacy "include only one fragment" pattern.</p>
 *
 * <p>Pure read: privilege gating is performed by
 * {@code ManageBillingFormController}; this assembler runs after the gate.</p>
 *
 * @since 2026-04-25
 */
@org.springframework.stereotype.Service
public class ManageBillingFormViewModelAssembler {

    private final CtlBillingServiceDao ctlBillingServiceDao;
    private final CtlDiagCodeDao ctlDiagCodeDao;
    private final CtlBillingServicePremiumDao ctlBillingServicePremiumDao;

    public ManageBillingFormViewModelAssembler(CtlBillingServiceDao ctlBillingServiceDao,
                                    CtlDiagCodeDao ctlDiagCodeDao,
                                    CtlBillingServicePremiumDao ctlBillingServicePremiumDao) {
        this.ctlBillingServiceDao = ctlBillingServiceDao;
        this.ctlDiagCodeDao = ctlDiagCodeDao;
        this.ctlBillingServicePremiumDao = ctlBillingServicePremiumDao;
    }

    /**
     * Build the view model for the active request.
     *
     * @param request live request — supplies {@code billingform},
     *                {@code reportAction}, and {@code errorMessage}
     * @return populated view model
     */
    public ManageBillingFormViewModel assemble(HttpServletRequest request, LoggedInInfo loggedInInfo) {
        ManageBillingFormViewModel.Builder b = ManageBillingFormViewModel.builder();

        String defaultView = CarlosProperties.getInstance().getProperty("default_view", "");
        String clinicView = request.getParameter("billingform") == null
                ? defaultView : request.getParameter("billingform");
        String reportAction = request.getParameter("reportAction") == null
                ? "" : request.getParameter("reportAction");
        b.clinicView(clinicView).reportAction(reportAction);

        // Service-type drop-down options (rendered in every tab).
        List<ManageBillingFormViewModel.ServiceTypeOption> serviceTypes = new ArrayList<>();
        List<io.github.carlos_emr.carlos.billings.ca.on.dto.ServiceTypeRow> billingServices =
                ctlBillingServiceDao.findServiceTypes();
        if (billingServices != null) {
            for (io.github.carlos_emr.carlos.billings.ca.on.dto.ServiceTypeRow row : billingServices) {
                serviceTypes.add(new ManageBillingFormViewModel.ServiceTypeOption(
                        row.serviceType(), row.serviceTypeName()));
            }
        }
        b.serviceTypes(serviceTypes);

        // dx-code tab: 45-slot grid.
        if ("dxcode".equals(reportAction)) {
            b.dxCodes(buildDxCodes(clinicView));
        }

        // premium tab: 10 add slots + paginated delete grid.
        if ("***".equals(clinicView)) {
            b.premiumAddSlots(rangeInclusive(1, 10));
            b.premiumDeleteRows(buildPremiumDeleteRows());
        }

        // service-code tab: 3 groups of 20 slots each.
        if ("servicecode".equals(reportAction)) {
            // The legacy JSP is laid out as three fixed-width columns of 20
            // service codes; keep the grouping in Java so the page stays a
            // pure renderer instead of reimplementing bucket math.
            ServiceGroupResult sg = buildServiceGroups(clinicView);
            b.serviceGroups(sg.groups);
            b.currentServiceTypeName(sg.lastSeenServiceTypeName);
        }

        // Unique service-types table for the manageBillingform_add.jspf
        // right-hand panel, with an explicit loaded flag for lookup failure.
        List<io.github.carlos_emr.carlos.billings.ca.on.dto.UniqueServiceTypeRow> uniqueRowsRaw =
                ctlBillingServiceDao.getUniqueServiceTypes();
        boolean uniqueLoaded = uniqueRowsRaw != null;
        List<ManageBillingFormViewModel.UniqueServiceTypeRow> uniqueRows = new ArrayList<>();
        if (uniqueLoaded) {
            for (io.github.carlos_emr.carlos.billings.ca.on.dto.UniqueServiceTypeRow row : uniqueRowsRaw) {
                uniqueRows.add(new ManageBillingFormViewModel.UniqueServiceTypeRow(
                        row.serviceType(), row.serviceTypeName()));
            }
        }
        b.uniqueServiceTypes(uniqueRows).uniqueServiceTypesLoaded(uniqueLoaded);

        // Echo the request parameters that the JSPs need to round-trip via
        // hidden inputs / display values, keeping the body free of scriptlets.
        Map<String, String> echoes = new LinkedHashMap<>();
        putEcho(echoes, request, "billingform");
        putEcho(echoes, request, "errorMessage");
        b.requestParamEchoes(echoes);

        return b.build();
    }

    private List<ManageBillingFormViewModel.DxCodeSlot> buildDxCodes(String serviceType) {
        List<ManageBillingFormViewModel.DxCodeSlot> slots = new ArrayList<>(45);
        String[] codes = new String[45];
        for (int i = 0; i < 45; i++) codes[i] = "";
        if (serviceType != null && !serviceType.isEmpty()) {
            List<CtlDiagCode> cdcs = ctlDiagCodeDao.findByServiceType(serviceType);
            if (cdcs != null) {
                int idx = 0;
                for (CtlDiagCode cdc : cdcs) {
                    if (idx >= 45) break;
                    codes[idx] = nullToEmpty(cdc.getDiagnosticCode());
                    idx++;
                }
            }
        }
        for (int i = 0; i < 45; i++) {
            slots.add(new ManageBillingFormViewModel.DxCodeSlot(i, codes[i]));
        }
        return slots;
    }

    /**
     * Builds the premium delete grid: every active premium code once, three to a row.
     *
     * <p>A code may have several fee rows (the DAO lists them newest first, so the first
     * description wins) or none (it is still listed, with an empty description, so it can be
     * deleted). Deletion is by service code, so no fee row is needed.</p>
     */
    List<ManageBillingFormViewModel.PremiumDeleteRow> buildPremiumDeleteRows() {
        Map<String, String> descByCode = new LinkedHashMap<>();
        for (io.github.carlos_emr.carlos.billings.ca.on.dto.PremiumRow r
                : ctlBillingServicePremiumDao.search_ctlpremium("A")) {
            descByCode.putIfAbsent(r.serviceCode(), r.description());
        }

        java.util.Set<String> codes = new java.util.TreeSet<>();
        for (CtlBillingServicePremium p : ctlBillingServicePremiumDao.findByStatus("A")) {
            if (p.getServiceCode() != null) {
                codes.add(p.getServiceCode());
            }
        }

        List<String> ordered = new ArrayList<>(codes);
        List<ManageBillingFormViewModel.PremiumDeleteRow> rows = new ArrayList<>();
        for (int i = 0; i < ordered.size(); i += 3) {
            String c1 = ordered.get(i);
            String c2 = i + 1 < ordered.size() ? ordered.get(i + 1) : "";
            String c3 = i + 2 < ordered.size() ? ordered.get(i + 2) : "";
            rows.add(new ManageBillingFormViewModel.PremiumDeleteRow(
                    c1, descByCode.getOrDefault(c1, ""),
                    c2, descByCode.getOrDefault(c2, ""),
                    c3, descByCode.getOrDefault(c3, "")));
        }
        return rows;
    }

    private static final class ServiceGroupResult {
        final List<ManageBillingFormViewModel.ServiceGroup> groups;
        final String lastSeenServiceTypeName;
        ServiceGroupResult(List<ManageBillingFormViewModel.ServiceGroup> groups, String name) {
            this.groups = groups;
            this.lastSeenServiceTypeName = name;
        }
    }

    private ServiceGroupResult buildServiceGroups(String serviceType) {
        List<ManageBillingFormViewModel.ServiceGroup> groups = new ArrayList<>(3);
        String lastTypeName = "";
        for (int i = 1; i < 4; i++) {
            String[] codes = new String[20];
            String[] orders = new String[20];
            for (int j = 0; j < 20; j++) {
                codes[j] = "";
                orders[j] = "";
            }
            String groupName = "";
            if (serviceType != null && !serviceType.isEmpty()) {
                List<CtlBillingService> results =
                        ctlBillingServiceDao.findByServiceGroupAndServiceTypeId("Group" + i, serviceType);
                if (results != null) {
                    int idx = 0;
                    for (CtlBillingService r : results) {
                        if (idx >= 20) break;
                        if (r.getServiceTypeName() != null) {
                            lastTypeName = r.getServiceTypeName();
                        }
                        codes[idx] = nullToEmpty(r.getServiceCode());
                        orders[idx] = String.valueOf(r.getServiceOrder());
                        if (r.getServiceGroupName() != null) {
                            groupName = r.getServiceGroupName();
                        }
                        idx++;
                    }
                }
            }
            List<ManageBillingFormViewModel.ServiceSlot> slots = new ArrayList<>(20);
            for (int k = 0; k < 20; k++) {
                slots.add(new ManageBillingFormViewModel.ServiceSlot(k, codes[k], orders[k]));
            }
            groups.add(new ManageBillingFormViewModel.ServiceGroup(i, groupName, slots));
        }
        return new ServiceGroupResult(groups, lastTypeName);
    }

    private static List<Integer> rangeInclusive(int from, int to) {
        List<Integer> out = new ArrayList<>(to - from + 1);
        for (int i = from; i <= to; i++) out.add(i);
        return out;
    }

    private static void putEcho(Map<String, String> echoes, HttpServletRequest request, String name) {
        String v = request.getParameter(name);
        echoes.put(name, v == null ? "" : v);
    }

    private static String nullToEmpty(String s) { return s == null ? "" : s; }
}
