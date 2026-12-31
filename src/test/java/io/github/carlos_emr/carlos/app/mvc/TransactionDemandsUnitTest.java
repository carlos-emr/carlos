/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import io.github.carlos_emr.carlos.test.support.ApplicationBeans;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A method with {@code Propagation.MANDATORY} works only in a transaction of its caller. So one has to begin on every way
 * that leads to it, or the page answers 500. The test of a controller does not notice that, because it has a mock in the
 * place of the DAO; this one follows the calls in the compiled classes.
 *
 * @since 2026-12-31
 */
@Tag("unit")
@DisplayName("Demands of a transaction")
class TransactionDemandsUnitTest {

    /** Calls that hold although a transaction is demanded behind them and none is seen to begin, each with the reason. */
    private static final Map<String, String> HOLDING = Map.of(
            "billings.ca.bc.pageUtil.SimulateTeleplanFileController.execute TeleplanFileWriter.preview",
            "A preview reads the claims without locking them; only a real submission takes the way with the locks",
            "casemgmt.web.CaseManagementEntryController.replacingGroupNoteCopies lambda",
            "The method returns the lambda to its callers, and they hand it to saveWithOwnedNoteLock, which calls it in its transaction",
            "phone.PhoneColumnForm.save PhoneOriginalDao.save",
            "Runs only when the server has corrected a number, and then the whole lambda is given to a TransactionTemplate",
            "billings.ca.bc.pageUtil.BillingReProcessBillController.execute BillingmasterDAO.invoiceNumberForClaim",
            "A fault: the page for one bill answers 500. invoiceNumberForClaim only reads and has to begin a transaction itself");

    @Test
    @DisplayName("should find a transaction on each way into the application that leads to a demand")
    void shouldFindTransaction_onEachWay() throws IOException {
        ApplicationBeans beans = ApplicationBeans.read(TransactionDemandsUnitTest.class);
        Set<String> types = beans.types().stream().map(CompiledClasses::name).collect(Collectors.toSet());
        CompiledClasses classes = new CompiledClasses();
        StoredWrites calls = new StoredWrites(classes, types::contains);
        Set<StoredWrites.Node> entries = EntryPoints.of(classes, calls, beans.definitions());
        assertThat(entries).extracting(WriteBoundaries::describe).as("One entry point of each kind").contains(
                "tickler.pageUtil.AddTicklerController.execute", "webserv.rest.PersonaService.updatePreference", "webserv.DemographicWs.getDemographic",
                "report.pageUtil.RptDownloadCSVServlet.service", "login.RootEntryRedirectFilter.doFilter", "documentManager.inbox.InboxItemIncludeTag.doTag",
                "web.OscarSessionListener.sessionDestroyed", "service.OscarSuperManagerImpl.init", "mobile.MobileAdministrationService.maintain",
                "commn.jobs.OscarJobUtils$ScheduledInvocation.run").hasSizeGreaterThan(1_500);

        TransactionDemands demands = new TransactionDemands(calls, entries);
        assertThat(demands.unmet(HOLDING.keySet())).as("Calls without the transaction that they need; docs/web-pages.md, Writes").isEmpty();
        for (String one : HOLDING.keySet()) {
            assertThat(demands.unmet(HOLDING.keySet().stream().filter(other -> !other.equals(one)).toList())).as("Holds without being named: " + one).isNotEmpty();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"saved", "withTemplate", "handedOver", "inItsOwn"})
    @DisplayName("should accept a way on which a transaction begins")
    void shouldAcceptWay_withTransaction(String page) {
        assertThat(waysFrom(page)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            forgotten     | NotePage.forgotten NoteService.keep > NoteService.keep NoteDao.append
            forEach       | NotePage.forEach lambda > NotePage.forEach NoteDao.append
            pastTheProxy  | NotePage.pastTheProxy NoteService.saveNow > NoteService.saveNow NoteService.save, past the proxy that would begin one > NoteService.save NoteDao.append
            onOtherThread | NoteService.saveLater lambda > NoteService.saveLater NoteDao.append
            suspended     | NoteService.saveAndExport NoteExport.write > NoteExport.write NoteDao.append
            """)
    @DisplayName("should name the whole way to a demand that nothing meets")
    void shouldNameWay_withoutTransaction(String page, String way) {
        assertThat(waysFrom(page)).containsExactly(way + " > NoteDaoImpl.append demands a transaction");
    }

    @Test
    @DisplayName("should name an entry point that demands a transaction itself")
    void shouldNameEntryPoint_withDemand() {
        assertThat(waysFrom("demanding")).containsExactly("NotePage.demanding demands a transaction");
    }

    /** The ways behind one method of {@link NotePage}, each in one line and without the numbers of the lines. */
    private static List<String> waysFrom(String page) {
        Set<String> beans = Stream.of(NotePage.class, NoteService.class, NoteExport.class, NoteDaoImpl.class).map(CompiledClasses::name).collect(Collectors.toSet());
        StoredWrites calls = new StoredWrites(new CompiledClasses(TransactionDemandsUnitTest.class), beans::contains);
        List<StoredWrites.Node> entries = calls.methodsOf(CompiledClasses.name(NotePage.class), method -> method.name.equals(page));
        assertThat(entries).hasSize(1);
        return new TransactionDemands(calls, entries).unmet(List.of()).stream()
                .map(way -> way.strip().replaceAll(", line \\d+|app\\.mvc\\.|TransactionDemandsUnitTest\\$", "").replace("\n", " > ")).toList();
    }

    private static class NotePage {
        private NoteService service;
        private NoteDao notes;
        private TransactionTemplate transaction;

        void saved() {
            service.save();
        }

        void withTemplate() {
            transaction.executeWithoutResult(status -> notes.append("FAKE"));
        }

        void handedOver() {
            service.together(() -> notes.append("FAKE"));
        }

        @Transactional
        public void inItsOwn() {
            notes.append("FAKE");
        }

        void forgotten() {
            service.keep();
        }

        void forEach(List<String> texts) {
            texts.forEach(text -> notes.append(text));
        }

        void pastTheProxy() {
            service.saveNow();
        }

        void onOtherThread() {
            service.saveLater();
        }

        void suspended() {
            service.saveAndExport();
        }

        @Transactional(propagation = Propagation.MANDATORY)
        public void demanding() {
        }
    }

    private static class NoteService {
        private NoteDao notes;
        private NoteExport export;
        private Executor others;

        void keep() {
            notes.append("FAKE");
        }

        @Transactional
        public void save() {
            notes.append("FAKE");
        }

        void saveNow() {
            save();
        }

        @Transactional
        public void together(Runnable work) {
            work.run();
        }

        @Transactional
        public void saveLater() {
            others.execute(() -> notes.append("FAKE"));
        }

        @Transactional
        public void saveAndExport() {
            export.write();
        }
    }

    private static class NoteExport {
        private NoteDao notes;

        @Transactional(propagation = Propagation.NOT_SUPPORTED)
        public void write() {
            notes.append("FAKE");
        }
    }

    private interface NoteDao {
        void append(String note);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    private static class NoteDaoImpl implements NoteDao {
        @Override
        public void append(String note) {
        }
    }
}
