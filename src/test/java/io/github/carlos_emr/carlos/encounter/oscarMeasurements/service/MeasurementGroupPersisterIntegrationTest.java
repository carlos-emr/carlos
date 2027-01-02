/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.service;

import io.github.carlos_emr.carlos.commn.dao.MeasurementCSSLocationDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupStyleDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementCSSLocation;
import io.github.carlos_emr.carlos.commn.model.MeasurementGroup;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctStyleSheetBean;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

/** Changes to FAKE groups in the database, and what the pages are shown of them. */
@Tag("integration")
@Tag("measurement")
@Transactional
class MeasurementGroupPersisterIntegrationTest extends CarlosTestBase {

    private static final String GROUP = "FAKE IT changed group";
    private static final String OTHER = "FAKE IT other group";

    @Autowired
    private MeasurementGroupPersister persister;
    @Autowired
    private MeasurementGroupCreationService creation;
    @Autowired
    private MeasurementGroupStyleDao styles;
    @Autowired
    private MeasurementGroupDao members;
    @Autowired
    private MeasurementTypeDao types;
    @Autowired
    private MeasurementCSSLocationDao styleSheets;
    @Autowired
    private PropertyDao settings;
    @Autowired
    private PlatformTransactionManager transactions;

    private MeasurementGroupLoader loader() {
        return new MeasurementGroupLoader(styles, members, types, styleSheets, settings);
    }

    private List<String> membersOf(String group) {
        return members.findByName(group).stream().map(MeasurementGroup::getTypeDisplayName).toList();
    }

    @Test
    void shouldAddAndRemoveTypes_inTheNamedGroupOnly() {
        creation.create(GROUP, 0, List.of("FAKE Weight"));
        creation.create(OTHER, 0, List.of("FAKE Weight"));

        persister.addTypes(GROUP, List.of("FAKE Height", "FAKE Pulse"));
        persister.removeTypes(GROUP, List.of("FAKE Weight", "FAKE Pulse", "FAKE not there"));

        assertThat(membersOf(GROUP)).containsExactly("FAKE Height");
        assertThat(membersOf(OTHER)).containsExactly("FAKE Weight");
    }

    @Test
    void shouldKeepATypeOnce_whenItIsAddedAgain() {
        creation.create(GROUP, 0, List.of("FAKE Weight"));

        persister.addTypes(GROUP, List.of("FAKE Weight", "FAKE Height", "FAKE Height"));

        assertThat(membersOf(GROUP)).containsExactlyInAnyOrder("FAKE Weight", "FAKE Height");
    }

    /** Older groups can have a type twice, and the page shows it as one. */
    @Test
    void shouldTakeATypeOut_thatTheGroupHasTwice() {
        for (int row = 0; row < 2; row++) {
            MeasurementGroup member = new MeasurementGroup();
            member.setName(GROUP);
            member.setTypeDisplayName("FAKE Weight");
            members.persist(member);
        }

        persister.removeTypes(GROUP, List.of("FAKE Weight"));

        assertThat(membersOf(GROUP)).isEmpty();
    }

    @Test
    void shouldDeleteTheGroupWithItsMembers_andNoOther() {
        creation.create(GROUP, 0, List.of("FAKE Weight", "FAKE Height"));
        creation.create(OTHER, 0, List.of("FAKE Weight"));

        persister.delete(GROUP);

        assertThat(styles.findByGroupName(GROUP)).isEmpty();
        assertThat(membersOf(GROUP)).isEmpty();
        assertThat(styles.findByGroupName(OTHER)).hasSize(1);
        assertThat(membersOf(OTHER)).containsExactly("FAKE Weight");
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldAddNone_whenOneOfTheTypesCannotBeStored() {
        TransactionTemplate committed = new TransactionTemplate(transactions);
        // typeDisplayName has 255 characters at most.
        List<String> chosen = List.of("FAKE Weight", "x".repeat(300));
        try {
            assertThatThrownBy(() -> persister.addTypes(GROUP, chosen)).isInstanceOf(RuntimeException.class);
            assertThat(committed.<List<String>>execute(status -> membersOf(GROUP))).isEmpty();
        } finally {
            committed.executeWithoutResult(status -> persister.delete(GROUP));
        }
    }

    @Test
    void shouldDivideTheTypes_byTheGroup() {
        store("FAKEA", "FAKE Weight");
        store("FAKEB", "FAKE Height");
        store("FAKEC", "FAKE Height");
        creation.create(GROUP, 0, List.of("FAKE Weight"));

        assertThat(loader().typeNames()).contains("FAKE Weight").containsOnlyOnce("FAKE Height");
        assertThat(loader().typeNamesOf(GROUP)).containsExactly("FAKE Weight");
        assertThat(loader().typeNamesOutside(GROUP)).contains("FAKE Height").doesNotContain("FAKE Weight");
        assertThat(loader().names()).contains(GROUP);
    }

    @Test
    void shouldNameTheStyleSheet_thatTheGroupHas() {
        MeasurementCSSLocation sheet = new MeasurementCSSLocation();
        sheet.setLocation("FAKE.css");
        styleSheets.persist(sheet);
        creation.create(GROUP, sheet.getId(), List.of("FAKE Weight"));
        creation.create(OTHER, 0, List.of("FAKE Weight"));

        assertThat(loader().styleSheetOf(GROUP)).isEqualTo("FAKE.css");
        assertThat(loader().styleSheetOf(OTHER)).isNull();
        assertThat(loader().styleSheets()).extracting(EctStyleSheetBean::getCssId, EctStyleSheetBean::getStyleSheetName)
                .contains(tuple(sheet.getId(), "FAKE.css"));
    }

    @Test
    void shouldNameTheDecisionSupport_thatTheGroupHas() {
        Property setting = new Property();
        setting.setName("mgroup.ds.html.990014");
        setting.setValue("FAKE.html");
        settings.persist(setting);

        assertThat(loader().decisionSupportOf("990014")).isEqualTo("FAKE.html");
        assertThat(loader().decisionSupportOf("990015")).isNull();
    }

    private void store(String code, String displayName) {
        MeasurementType type = new MeasurementType();
        type.setType(code);
        type.setTypeDisplayName(displayName);
        type.setTypeDescription("FAKE");
        type.setMeasuringInstruction("FAKE");
        type.setValidation("5");
        types.persist(type);
    }
}
