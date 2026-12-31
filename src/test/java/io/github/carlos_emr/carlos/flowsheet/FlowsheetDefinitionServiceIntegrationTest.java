/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.flowsheet;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.IntConsumer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.FlowSheetUserCreatedDao;
import io.github.carlos_emr.carlos.commn.model.FlowSheetUserCreated;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet.Header.Item;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import static org.assertj.core.api.Assertions.assertThat;

/** Two administrators who change the same FAKE flowsheet at the same moment, each with a connection of their own. */
@Tag("integration")
@Tag("dao")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class FlowsheetDefinitionServiceIntegrationTest extends CarlosTestBase {

    @Autowired
    private FlowsheetDefinitionService definitions;
    @Autowired
    private FlowSheetUserCreatedDao flowsheets;
    @Autowired
    private PlatformTransactionManager transactions;

    private final ExecutorService administrators = Executors.newFixedThreadPool(2);
    private int flowsheet;

    @BeforeEach
    void storeAFlowsheet() {
        FlowSheetUserCreated stored = new FlowSheetUserCreated();
        stored.setName("FAKE flowsheet");
        stored.setDisplayName("FAKE flowsheet");
        stored.setScope(FlowSheetUserCreated.SCOPE_CLINIC);
        stored.setXmlContent("<flowsheet xmlns=\"flowsheets.oscarehr.org\" name=\"FAKE\"><header display_name=\"General\">"
                + "<item measurement_type=\"BP\" display_name=\"FAKE\"/></header></flowsheet>");
        new TransactionTemplate(transactions).executeWithoutResult(status -> flowsheets.persist(stored));
        flowsheet = stored.getId();
    }

    @AfterEach
    void removeTheFlowsheet() {
        administrators.shutdownNow();
        new TransactionTemplate(transactions).executeWithoutResult(status -> flowsheets.remove(flowsheet));
    }

    @Test
    void shouldKeepBothChanges_whenAnItemIsAddedDuringAnotherAddition() throws Exception {
        changeDuring(id -> definitions.change(id, definition -> add(definition, "FAKE2")));

        assertThat(FlowsheetDefinitionService.items(definitions.definition(flowsheet)).map(Item::getMeasurementType))
                .containsExactlyInAnyOrder("BP", "FAKE1", "FAKE2");
    }

    @Test
    void shouldKeepBothChanges_whenTheXmlOfAnItemIsChangedDuringAnAddition() throws Exception {
        changeDuring(id -> definitions.changeItemXml(id, FlowsheetItemKind.MEASUREMENT, "BP",
                item -> item.setAttribute("display_name", "FAKE changed")));

        assertThat(FlowsheetDefinitionService.items(definitions.definition(flowsheet)).map(Item::getDisplayName))
                .contains("FAKE changed").hasSize(2);
    }

    /** The second change starts while the first has read the definition and has not stored it yet. */
    private void changeDuring(IntConsumer second) throws Exception {
        CountDownLatch read = new CountDownLatch(1);
        CountDownLatch secondIsDone = new CountDownLatch(1);
        Future<?> first = administrators.submit(() -> definitions.change(flowsheet, definition -> {
            read.countDown();
            waitFor(secondIsDone, 500);
            add(definition, "FAKE1");
        }));
        assertThat(read.await(20, TimeUnit.SECONDS)).isTrue();
        Future<?> other = administrators.submit(() -> {
            second.accept(flowsheet);
            secondIsDone.countDown();
        });
        first.get(20, TimeUnit.SECONDS);
        other.get(20, TimeUnit.SECONDS);
    }

    private static void waitFor(CountDownLatch event, long milliseconds) {
        try {
            event.await(milliseconds, TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static void add(Flowsheet definition, String type) {
        Item item = definition.getHeaderArray(0).addNewItem();
        item.setMeasurementType(type);
        item.setDisplayName("FAKE");
    }
}
