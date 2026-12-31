/**
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026: rewritten from DxresearchReport2Action.java.
 */

/*
 * To change this template, choose Tools | Templates
 * and open the template in the editor.
 */

package io.github.carlos_emr.carlos.dxresearch.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

import org.apache.commons.lang3.EnumUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.AbstractCodeSystemDao;
import io.github.carlos_emr.carlos.commn.dao.CodeSystemDaoResolver;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.model.AbstractCodeSystemModel;
import io.github.carlos_emr.carlos.commn.model.DxRegistedPTInfo;
import io.github.carlos_emr.carlos.dxresearch.bean.dxCodeSearchBean;
import io.github.carlos_emr.carlos.managers.CodingSystemManager;

/**
 * The report on the disease registry: whose patients have one of the chosen diagnoses.
 *
 * @since 2026-12-31
 */
@Service
public class DiseaseRegistryReportService {

    /** Which entries of the registry the report lists. The names are the values of the radio buttons on the page. */
    public enum Status {
        /** One line for each patient. */
        DISTINCT,
        ALL,
        ACTIVE,
        DELETED,
        RESOLVED
    }

    /** A provider number has at most six letters and digits; {@code *} stands for every provider. */
    private static final Pattern PROVIDER = Pattern.compile("[a-zA-Z0-9]{1,6}|\\*");
    private static final Pattern CODE = Pattern.compile("[a-zA-Z0-9.]{1,10}");
    /** The list of providers on the page marks the groups with it. */
    private static final String GROUP = "_grp_";

    private final DxresearchDAO registry;
    private final MyGroupDao groups;
    private final CodingSystemManager codingSystems;
    private final CodeSystemDaoResolver codeTables;

    public DiseaseRegistryReportService(DxresearchDAO registry, MyGroupDao groups, CodingSystemManager codingSystems,
                                        CodeSystemDaoResolver codeTables) {
        this.registry = registry;
        this.groups = groups;
        this.codingSystems = codingSystems;
        this.codeTables = codeTables;
    }

    /**
     * The providers that a choice on the page stands for. The name of a group is free text, so it is looked up, not checked.
     *
     * @return nobody when the group has no members, as a deleted group has none
     * @throws IllegalArgumentException when the choice is neither a group nor the number of a provider
     */
    public List<String> providers(String chosen) {
        if (chosen.startsWith(GROUP)) {
            return Objects.requireNonNullElse(groups.getGroupDoctors(chosen.substring(GROUP.length())), List.of());
        }
        if (!PROVIDER.matcher(chosen).matches()) {
            throw new IllegalArgumentException("not a provider number");
        }
        return List.of(chosen);
    }

    /** @param codes the diagnoses to look for; without any the whole registry is listed */
    public List<DxRegistedPTInfo> patients(Status status, List<dxCodeSearchBean> codes, List<String> providers) {
        return Objects.requireNonNullElse(switch (status) {
            case DISTINCT -> registry.patientRegistedDistincted(codes, providers);
            case ALL -> registry.patientRegistedAll(codes, providers);
            case ACTIVE -> registry.patientRegistedActive(codes, providers);
            case DELETED -> registry.patientRegistedDeleted(codes, providers);
            case RESOLVED -> registry.patientRegistedResolve(codes, providers);
        }, List.of());
    }

    /**
     * Adds the codes of a quick list and one more code to the chosen ones. A code that its coding system does not have is
     * left out. Every code stays once for its coding system, whatever the case of its letters.
     *
     * @return a new list; the codes of the quick list come first
     * @throws IllegalArgumentException when the text cannot be a code
     */
    public List<dxCodeSearchBean> add(List<dxCodeSearchBean> chosen, String quickList, String codingSystem, String code) {
        List<dxCodeSearchBean> all = new ArrayList<>(registry.getQuickListItems(quickList));
        all.addAll(chosen);
        if (code != null && !code.isEmpty()) {
            if (!CODE.matcher(code).matches()) {
                throw new IllegalArgumentException("not a diagnostic code");
            }
            var system = EnumUtils.getEnumIgnoreCase(AbstractCodeSystemDao.codingSystem.class, StringUtils.trim(codingSystem));
            String description = system == null ? null : codingSystems.getCodeDescription(system.name(), code);
            if (StringUtils.isNotEmpty(description)) {
                dxCodeSearchBean added = new dxCodeSearchBean(description, code);
                added.setType(system.name());
                all.add(added);
            }
        }
        Map<List<String>, dxCodeSearchBean> once = new LinkedHashMap<>();
        for (dxCodeSearchBean each : all) {
            once.putIfAbsent(List.of(Objects.toString(each.getType(), ""),
                    Objects.toString(each.getDxSearchCode(), "").toUpperCase(Locale.ROOT)), each);
        }
        return new ArrayList<>(once.values());
    }

    /**
     * Changes the description that every chart and report shows for a code.
     *
     * @return whether there is such a coding system and such a code in it
     */
    @Transactional
    public boolean describe(String codingSystem, String code, String description) {
        if (!EnumUtils.isValidEnum(AbstractCodeSystemDao.codingSystem.class, codingSystem)) {
            return false;
        }
        AbstractCodeSystemDao<AbstractCodeSystemModel<?>> codes = codeTables.resolve(codingSystem);
        AbstractCodeSystemModel<?> stored = codes.findByCode(code);
        if (stored == null) {
            return false;
        }
        stored.setDescription(description);
        codes.merge(stored);
        return true;
    }
}
