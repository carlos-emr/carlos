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
package io.github.carlos_emr.carlos.report.oscarMeasurements.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementGroup;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.report.oscarMeasurements.pageUtil.RptMeasurementTypesBean;
import io.github.carlos_emr.carlos.report.oscarMeasurements.pageUtil.RptMeasurementTypesBeanHandler;
import io.github.carlos_emr.carlos.report.oscarMeasurements.pageUtil.RptMeasuringInstructionBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** What a chronic disease report can be made for, and the rules of the values. */
@Tag("unit")
@Tag("report")
@Tag("measurement")
@DisplayName("Definitions of the chronic disease reports")
class CdmReportDefinitionLoaderUnitTest {

    private static final String GROUP = "FAKE-OMD-CDM";

    private final MeasurementGroupDao groups = mock(MeasurementGroupDao.class);
    private final MeasurementTypeDao types = mock(MeasurementTypeDao.class);
    private final MeasurementDao measurements = mock(MeasurementDao.class);
    private final ValidationsDao validations = mock(ValidationsDao.class);
    private final CdmReportDefinitionLoader loader =
            new CdmReportDefinitionLoader(groups, types, measurements, validations);

    @Test
    void shouldNameEachGroupOnce_inTheOrderOfTheTable() {
        when(groups.findAll()).thenReturn(List.of(member("FAKE B", "x"), member("FAKE A", "x"), member("FAKE B", "y")));

        assertThat(loader.groupNames()).containsExactly("FAKE B", "FAKE A");
    }

    @Test
    void shouldOfferTheTypesOfTheGroup_sortedAndWithTheirInstructions() {
        group("Weight", "Asthma Action Plan ", null);
        MeasurementType plan = type("AACP", "Asthma Action Plan ", "Asthma Action Plan ", "Provided/Revised/Reviewed");
        MeasurementType pounds = type("WT", "Weight", "Weight in lbs", "lbs");
        MeasurementType kilograms = type("WT", "Weight", "Weight in kg", "kg");
        when(types.findByTypeDisplayName("Asthma Action Plan ")).thenReturn(List.of(plan));
        when(types.findByTypeDisplayName("Weight")).thenReturn(List.of(pounds, kilograms));
        when(measurements.findDistinctMeasuringInstructionsByTypes(any())).thenReturn(Map.of("AACP",
                List.of("Yes/No", "Provided/Revised/Reviewed", "FAKE-Patient Smith asked about inhaler on 2026-01-02")));

        RptMeasurementTypesBeanHandler offered = loader.load(GROUP);

        assertThat(offered.getMeasurementTypeVector()).extracting(RptMeasurementTypesBean::getTypeDesc)
                .containsExactly("Asthma Action Plan ", "Weight in kg", "Weight in lbs");
        // Stored free text never reaches the clinic-wide setup page; only controlled instructions do.
        assertThat(offered.getMeasuringInstrcBeanVector().get(0).getMeasuringInstrcVector())
                .extracting(RptMeasuringInstructionBean::getMeasuringInstrc)
                .containsExactly("Provided/Revised/Reviewed", "Yes/No");
        assertThat(offered.getMeasuringInstrcBeanVector()).hasSize(3);
    }

    @Test
    void shouldReadTheStoredInstructionsOnce_forManyTypes() {
        group("Asthma Action Plan ", "Blood Pressure", "Weight");
        MeasurementType plan = type("AACP", "Asthma Action Plan ", "", "Provided/Revised/Reviewed");
        MeasurementType pressure = type("BP", "Blood Pressure", "", "sitting position");
        MeasurementType weight = type("WT", "Weight", "", "in kg");
        when(types.findByTypeDisplayName("Asthma Action Plan ")).thenReturn(List.of(plan));
        when(types.findByTypeDisplayName("Blood Pressure")).thenReturn(List.of(pressure));
        when(types.findByTypeDisplayName("Weight")).thenReturn(List.of(weight));

        loader.load(GROUP);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Collection<String>> asked = ArgumentCaptor.forClass(Collection.class);
        verify(measurements).findDistinctMeasuringInstructionsByTypes(asked.capture());
        assertThat(asked.getValue()).containsExactlyInAnyOrder("AACP", "BP", "WT");
    }

    @Test
    void shouldTakeARuleAsNumeric_onlyIfItSaysSo() {
        rule("WT", "", 3, Boolean.TRUE);
        rule("AACP", "", 12, null);
        rule("BP", "", 4, Boolean.FALSE);

        assertThat(loader.isNumeric("WT")).isTrue();
        assertThat(Stream.of("AACP", "BP", "UNKNOWN")).noneMatch(loader::isNumeric);
    }

    @Test
    void shouldLetTheFirstDefinitionDecide_whenATypeHasSeveral() {
        MeasurementType first = validated(12);
        MeasurementType second = validated(3);
        when(types.findByType("AACP")).thenReturn(List.of(first, second));
        Validations numeric = new Validations();
        numeric.setNumeric(true);
        when(validations.find((Object) 3)).thenReturn(numeric);

        assertThat(loader.isNumeric("AACP")).isFalse();
    }

    @Test
    void shouldFindTheRule_forTheInstruction() {
        Validations rule = rule("WT", "in kg", 3, Boolean.TRUE);

        assertThat(loader.rule("WT", "in kg")).containsSame(rule);
        assertThat(loader.rule("WT", "in lbs")).isEmpty();
    }

    private Validations rule(String type, String instruction, int number, Boolean numeric) {
        MeasurementType definition = validated(number);
        Validations rule = new Validations();
        rule.setNumeric(numeric);
        when(types.findByType(type)).thenReturn(List.of(definition));
        when(types.findByTypeAndMeasuringInstruction(type, instruction)).thenReturn(List.of(definition));
        when(validations.find((Object) number)).thenReturn(rule);
        return rule;
    }

    private static MeasurementType validated(int number) {
        MeasurementType type = new MeasurementType();
        type.setValidation(Integer.toString(number));
        return type;
    }

    private void group(String... names) {
        List<MeasurementGroup> members = new ArrayList<>();
        Arrays.stream(names).forEach(name -> members.add(member(GROUP, name)));
        when(groups.findByName(GROUP)).thenReturn(members);
    }

    private static MeasurementGroup member(String group, String displayName) {
        MeasurementGroup member = new MeasurementGroup();
        member.setName(group);
        member.setTypeDisplayName(displayName);
        return member;
    }

    /** A mock, because the entity has no way to set its number and the page's copy needs one. */
    private static MeasurementType type(String code, String displayName, String description, String instruction) {
        MeasurementType type = mock(MeasurementType.class);
        when(type.getId()).thenReturn(Math.abs(description.hashCode()));
        when(type.getType()).thenReturn(code);
        when(type.getTypeDisplayName()).thenReturn(displayName);
        when(type.getTypeDescription()).thenReturn(description);
        when(type.getMeasuringInstruction()).thenReturn(instruction);
        return type;
    }
}
