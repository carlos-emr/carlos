/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.service;

import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDeletedDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementGroup;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.MeasurementTypeDeleted;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypePersister.Outcome;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

/** Changes to FAKE types of measurements in the database, and what the pages are shown of them. */
@Tag("integration")
@Tag("measurement")
@Transactional
class MeasurementTypePersisterIntegrationTest extends CarlosTestBase {

    private static final String CODE = "FAKEITWT";
    private static final String WEIGHT = "FAKE IT Weight";
    private static final String GROUP = "FAKE IT types";

    @Autowired
    private MeasurementTypePersister persister;
    @Autowired
    private MeasurementTypeDao types;
    @Autowired
    private MeasurementTypeDeletedDao deletedTypes;
    @Autowired
    private MeasurementGroupDao groups;
    @Autowired
    private ValidationsDao rules;
    @Autowired
    private PlatformTransactionManager transactions;

    private static MeasurementType type(String code, String name, String instruction, String rule) {
        MeasurementType type = new MeasurementType();
        type.setType(code);
        type.setTypeDisplayName(name);
        type.setTypeDescription("FAKE description of " + code);
        type.setMeasuringInstruction(instruction);
        type.setValidation(rule);
        return type;
    }

    private void putIntoTheGroup(String name) {
        MeasurementGroup member = new MeasurementGroup();
        member.setName(GROUP);
        member.setTypeDisplayName(name);
        groups.persist(member);
    }

    private List<String> namesInTheGroup() {
        return groups.findByName(GROUP).stream().map(MeasurementGroup::getTypeDisplayName).toList();
    }

    @Test
    void shouldStoreATypeOnce_byItsCode() {
        assertThat(persister.add(type(CODE, WEIGHT, "in kg", "1"))).isTrue();
        assertThat(persister.add(type(CODE, "FAKE IT other name", "in lbs", "1"))).isFalse();

        assertThat(types.findByType(CODE)).extracting(MeasurementType::getTypeDisplayName).containsExactly(WEIGHT);
    }

    @Test
    void shouldGiveAnInstructionTheCodeAndTheDescription_ofItsType() {
        persister.add(type(CODE, WEIGHT, "in kg", "1"));

        assertThat(persister.addInstruction(WEIGHT, "in lbs", "2")).isEqualTo(Outcome.ADDED);
        assertThat(persister.addInstruction(WEIGHT, "in lbs", "3")).isEqualTo(Outcome.EXISTS);
        assertThat(persister.addInstruction("FAKE IT not there", "in lbs", "2")).isEqualTo(Outcome.NO_SUCH_TYPE);

        assertThat(types.findByType(CODE)).extracting(MeasurementType::getTypeDisplayName,
                        MeasurementType::getTypeDescription, MeasurementType::getMeasuringInstruction,
                        MeasurementType::getValidation)
                .containsExactlyInAnyOrder(tuple(WEIGHT, "FAKE description of " + CODE, "in kg", "1"),
                        tuple(WEIGHT, "FAKE description of " + CODE, "in lbs", "2"));
    }

    @Test
    void shouldTakeADeletedTypeOutOfTheGroups_andKeepACopyOfIt() {
        MeasurementType weight = type(CODE, WEIGHT, "in kg", "1");
        persister.add(weight);
        MeasurementType height = type("FAKEITHT", "FAKE IT Height", "in cm", "1");
        persister.add(height);
        putIntoTheGroup(WEIGHT);
        putIntoTheGroup("FAKE IT Height");

        persister.delete(List.of(weight.getId(), Integer.MAX_VALUE));

        assertThat(types.findByType(CODE)).isEmpty();
        assertThat(types.findByType("FAKEITHT")).hasSize(1);
        assertThat(namesInTheGroup()).containsExactly("FAKE IT Height");
        assertThat(copies()).extracting(MeasurementTypeDeleted::getTypeDisplayName,
                        MeasurementTypeDeleted::getTypeDescription, MeasurementTypeDeleted::getMeasuringInstruction,
                        MeasurementTypeDeleted::getValidation)
                .containsExactly(tuple(WEIGHT, "FAKE description of " + CODE, "in kg", "1"));
    }

    @Test
    void shouldKeepATypeInTheGroups_whileItHasAnotherInstruction() {
        MeasurementType inKg = type(CODE, WEIGHT, "in kg", "1");
        persister.add(inKg);
        persister.addInstruction(WEIGHT, "in lbs", "1");
        persister.addInstruction(WEIGHT, "in stones", "1");
        putIntoTheGroup(WEIGHT);

        persister.delete(List.of(inKg.getId()));
        assertThat(namesInTheGroup()).containsExactly(WEIGHT);

        persister.delete(types.findByType(CODE).stream().map(MeasurementType::getId).toList());
        assertThat(namesInTheGroup()).isEmpty();
        assertThat(copies()).extracting(MeasurementTypeDeleted::getMeasuringInstruction)
                .containsExactlyInAnyOrder("in kg", "in lbs", "in stones");
    }

    private List<MeasurementTypeDeleted> copies() {
        return deletedTypes.findAll(0, 100).stream().filter(copy -> CODE.equals(copy.getType())).toList();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldDeleteNone_whenOneOfThemCannotBeDeleted() {
        TransactionTemplate committed = new TransactionTemplate(transactions);
        MeasurementType weight = type(CODE, WEIGHT, "in kg", "1");
        try {
            persister.add(weight);
            committed.executeWithoutResult(status -> putIntoTheGroup(WEIGHT));

            assertThatThrownBy(() -> persister.delete(Arrays.asList(weight.getId(), null)))
                    .isInstanceOf(RuntimeException.class);

            committed.executeWithoutResult(status -> {
                assertThat(types.findByType(CODE)).hasSize(1);
                assertThat(namesInTheGroup()).containsExactly(WEIGHT);
                assertThat(copies()).isEmpty();
            });
        } finally {
            committed.executeWithoutResult(status -> {
                types.findByType(CODE).forEach(types::remove);
                groups.findByName(GROUP).forEach(groups::remove);
                copies().forEach(deletedTypes::remove);
            });
        }
    }

    @Test
    void shouldListEachInstructionWithTheNameOfItsRule_andEachNameOnce() {
        Validations rule = new Validations();
        rule.setName("FAKE IT rule");
        rules.persist(rule);
        String number = String.valueOf(rule.getId());
        persister.add(type(CODE, WEIGHT, "in kg", number));
        persister.addInstruction(WEIGHT, "in lbs", number);
        persister.add(type("FAKEITNO", "FAKE IT without a rule", "none", "2147483647"));

        MeasurementTypeLoader loader = new MeasurementTypeLoader(types, rules);

        assertThat(loader.all()).filteredOn(shown -> shown.getType().startsWith("FAKEIT"))
                .extracting(EctMeasurementTypesBean::getType, EctMeasurementTypesBean::getMeasuringInstrc,
                        EctMeasurementTypesBean::getValidation)
                .containsExactlyInAnyOrder(tuple(CODE, "in kg", "FAKE IT rule"), tuple(CODE, "in lbs", "FAKE IT rule"));
        assertThat(loader.names()).containsOnlyOnce(WEIGHT).contains("FAKE IT without a rule").isSorted();
        assertThat(loader.rules()).anySatisfy(shown -> {
            assertThat(shown.getName()).isEqualTo("FAKE IT rule");
            assertThat(shown.getId()).isEqualTo(rule.getId());
        });
    }
}
