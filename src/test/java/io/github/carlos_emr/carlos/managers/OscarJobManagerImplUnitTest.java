/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.managers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.AbstractDao;
import io.github.carlos_emr.carlos.commn.dao.OscarJobDao;
import io.github.carlos_emr.carlos.commn.dao.OscarJobTypeDao;
import io.github.carlos_emr.carlos.commn.jobs.OscarJobUtils;
import io.github.carlos_emr.carlos.commn.model.OscarJob;
import io.github.carlos_emr.carlos.commn.model.OscarJobType;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.stereotype.Service;

/**
 * Pins {@link OscarJobManagerImpl}, the manager over the scheduled-job and job-type tables: what each call hands
 * its DAO, which audit line it writes (and when it writes none), the list size it asks for, the validity
 * filter, and the "add the type unless one with the same name and class is loaded" rule. The two DAOs are
 * mocks, the audit writer and the job-type validity check are static mocks, and every row is made up.
 *
 * @since 2026-12-07
 */
@Tag("unit")
@ExtendWith(MockitoExtension.class)
@DisplayName("OscarJobManagerImpl")
class OscarJobManagerImplUnitTest {
    @Mock private OscarJobDao jobDao;
    @Mock private OscarJobTypeDao typeDao;
    @Mock private LoggedInInfo info;
    @InjectMocks private OscarJobManagerImpl manager;

    private static OscarJob job(Integer id) {
        OscarJob job = new OscarJob();
        job.setId(id);
        job.setName("Fake job " + id);
        return job;
    }

    private static OscarJobType type(Integer id, String name, String className) {
        OscarJobType type = new OscarJobType();
        type.setId(id);
        type.setName(name);
        type.setClassName(className);
        return type;
    }

    @Nested
    @DisplayName("saving and updating")
    class Saving {
        @Test
        @DisplayName("should persist the job and audit the id the persist assigned")
        void shouldPersistThenAudit_withTheAssignedId() {
            OscarJob job = new OscarJob();
            doAnswer(call -> { ((OscarJob) call.getArgument(0)).setId(77); return null; }).when(jobDao).persist(job);
            try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
                manager.saveJob(info, job);

                verify(jobDao).persist(job);
                log.verify(() -> LogAction.addLogSynchronous(info, "OscarJobManager.saveJob", "oscarJob.id=77"));
                log.verifyNoMoreInteractions();
            }
            verifyNoMoreInteractions(jobDao, typeDao);
        }

        @Test
        @DisplayName("should write no audit line when the persist fails")
        void shouldNotAudit_whenThePersistFails() {
            OscarJob job = job(1);
            RuntimeException failure = new IllegalStateException("fake persist failure");
            doThrow(failure).when(jobDao).persist(job);
            try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
                assertThatThrownBy(() -> manager.saveJob(info, job)).isSameAs(failure);

                log.verifyNoInteractions();
            }
        }

        @Test
        @DisplayName("should merge the job and audit the id of the job it was given")
        void shouldMergeThenAudit_withTheGivenId() {
            OscarJob job = job(8);
            try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
                manager.updateJob(info, job);

                verify(jobDao).merge(job);
                verify(jobDao, never()).persist(any(OscarJob.class));
                log.verify(() -> LogAction.addLogSynchronous(info, "OscarJobManager.updateJob", "oscarJob.id=8"));
                log.verifyNoMoreInteractions();
            }
        }

        @Test
        @DisplayName("should write no audit line when the merge fails")
        void shouldNotAudit_whenTheMergeFails() {
            OscarJob job = job(9);
            RuntimeException failure = new IllegalStateException("fake merge failure");
            doThrow(failure).when(jobDao).merge(job);
            try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
                assertThatThrownBy(() -> manager.updateJob(info, job)).isSameAs(failure);

                log.verifyNoInteractions();
            }
        }

        @Test
        @DisplayName("should persist a job type and audit the assigned type id")
        void shouldPersistTheType_andAuditItsId() {
            OscarJobType type = new OscarJobType();
            doAnswer(call -> { ((OscarJobType) call.getArgument(0)).setId(31); return null; }).when(typeDao).persist(type);
            try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
                manager.saveJobType(info, type);

                verify(typeDao).persist(type);
                log.verify(() -> LogAction.addLogSynchronous(info, "OscarJobManager.saveJobType", "oscarJobType.id=31"));
                log.verifyNoMoreInteractions();
            }
        }

        @Test
        @DisplayName("should merge a job type and audit the id of the type it was given")
        void shouldMergeTheType_andAuditItsId() {
            OscarJobType type = type(32, "Fake type", "io.github.carlos_emr.carlos.Fake");
            try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
                manager.updateJobType(info, type);

                verify(typeDao).merge(type);
                verify(typeDao, never()).persist(any(OscarJobType.class));
                log.verify(() -> LogAction.addLogSynchronous(info, "OscarJobManager.updateJobType", "oscarJobType.id=32"));
                log.verifyNoMoreInteractions();
            }
        }
    }

    @Nested
    @DisplayName("reading")
    class Reading {
        @Test
        @DisplayName("should list every job up to the 5000-row limit and audit the read with empty data")
        void shouldListAllJobs_andAudit() {
            List<OscarJob> jobs = List.of(job(1), job(2));
            when(jobDao.findAll(0, AbstractDao.MAX_LIST_RETURN_SIZE)).thenReturn(jobs);
            try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
                assertThat(manager.getAllJobs(info)).isSameAs(jobs);

                log.verify(() -> LogAction.addLogSynchronous(info, "OscarJobManager.getAllJobs", ""));
                log.verifyNoMoreInteractions();
            }
            assertThat(AbstractDao.MAX_LIST_RETURN_SIZE).isEqualTo(5000);
        }

        @Test
        @DisplayName("should find the jobs of a name and audit with the name, asynchronously")
        void shouldFindByName_andAudit() {
            List<OscarJob> jobs = List.of(job(3));
            when(jobDao.getJobByName("Nightly")).thenReturn(jobs);
            try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
                assertThat(manager.getJobByName(info, "Nightly")).isSameAs(jobs);

                log.verify(() -> LogAction.addLog(info, "OscarJobManager.getJobByName", null, null, null, "name=Nightly"));
                log.verifyNoMoreInteractions();
            }
        }

        @Test
        @DisplayName("should audit a name look-up of null as name=null")
        void shouldAuditNullName_asTheWordNull() {
            try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
                manager.getJobByName(info, null);

                log.verify(() -> LogAction.addLog(info, "OscarJobManager.getJobByName", null, null, null, "name=null"));
            }
        }

        @Test
        @DisplayName("should return the job and audit its id when the job exists")
        void shouldReturnAndAuditJob_whenItExists() {
            OscarJob job = job(4);
            // The manager calls find(Object) with its Integer id; an int literal would select find(int).
            when(jobDao.find(Integer.valueOf(4))).thenReturn(job);
            try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
                assertThat(manager.getJob(info, 4)).isSameAs(job);

                log.verify(() -> LogAction.addLogSynchronous(info, "OscarJobManager.getJob", "id=4"));
                log.verifyNoMoreInteractions();
            }
        }

        @Test
        @DisplayName("should return null and write no audit line when the job does not exist")
        void shouldReturnNullWithoutAudit_whenTheJobIsMissing() {
            try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
                assertThat(manager.getJob(info, 5)).isNull();

                log.verifyNoInteractions();
            }
            verify(jobDao).find(Integer.valueOf(5));
        }

        @Test
        @DisplayName("should return the job type and audit its id when it exists")
        void shouldReturnAndAuditType_whenItExists() {
            OscarJobType type = type(6, "Fake type", "io.github.carlos_emr.carlos.Fake");
            when(typeDao.find(Integer.valueOf(6))).thenReturn(type);
            try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
                assertThat(manager.getJobType(info, 6)).isSameAs(type);

                log.verify(() -> LogAction.addLogSynchronous(info, "OscarJobManager.getJobType", "id=6"));
                log.verifyNoMoreInteractions();
            }
        }

        @Test
        @DisplayName("should return null and write no audit line when the job type does not exist")
        void shouldReturnNullWithoutAudit_whenTheTypeIsMissing() {
            try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
                assertThat(manager.getJobType(info, 7)).isNull();

                log.verifyNoInteractions();
            }
            verify(typeDao).find(Integer.valueOf(7));
        }

        @Test
        @DisplayName("should list every job type up to the 5000-row limit, unfiltered, and audit nothing")
        void shouldListAllTypes_unfiltered() {
            List<OscarJobType> types = List.of(type(1, "a", "x"), type(2, "b", "y"));
            when(typeDao.findAll(0, AbstractDao.MAX_LIST_RETURN_SIZE)).thenReturn(types);
            try (MockedStatic<LogAction> log = mockStatic(LogAction.class);
                 MockedStatic<OscarJobUtils> utils = mockStatic(OscarJobUtils.class)) {
                assertThat(manager.getAllJobTypes()).isSameAs(types);

                log.verifyNoInteractions();
                utils.verifyNoInteractions();
            }
        }

        @Test
        @DisplayName("should keep only the types the validity check accepts, in the stored order")
        void shouldKeepOnlyTheValidTypes_inOrder() {
            OscarJobType first = type(1, "first", "io.github.carlos_emr.carlos.A");
            OscarJobType rejected = type(2, "rejected", "java.lang.Runtime");
            OscarJobType third = type(3, "third", "io.github.carlos_emr.carlos.C");
            when(typeDao.findAll(0, AbstractDao.MAX_LIST_RETURN_SIZE)).thenReturn(List.of(first, rejected, third));
            try (MockedStatic<OscarJobUtils> utils = mockStatic(OscarJobUtils.class)) {
                utils.when(() -> OscarJobUtils.isJobTypeCurrentlyValid(first)).thenReturn(true);
                utils.when(() -> OscarJobUtils.isJobTypeCurrentlyValid(rejected)).thenReturn(false);
                utils.when(() -> OscarJobUtils.isJobTypeCurrentlyValid(third)).thenReturn(true);

                assertThat(manager.getCurrentlyAvaliableJobTypes()).containsExactly(first, third);
            }
        }

        @Test
        @DisplayName("should return an empty list when no type is valid or none is stored")
        void shouldReturnEmpty_whenNoTypeIsValid() {
            OscarJobType only = type(1, "only", "x");
            when(typeDao.findAll(0, AbstractDao.MAX_LIST_RETURN_SIZE)).thenReturn(List.of(only), List.of());
            try (MockedStatic<OscarJobUtils> utils = mockStatic(OscarJobUtils.class)) {
                utils.when(() -> OscarJobUtils.isJobTypeCurrentlyValid(only)).thenReturn(false);

                assertThat(manager.getCurrentlyAvaliableJobTypes()).isEmpty();
                assertThat(manager.getCurrentlyAvaliableJobTypes()).isEmpty();
            }
        }
    }

    @Nested
    @DisplayName("addIfNotLoaded")
    class AddIfNotLoaded {
        private static final String CLASS_A = "io.github.carlos_emr.carlos.commn.jobs.FakeA";
        private static final String CLASS_B = "io.github.carlos_emr.carlos.commn.jobs.FakeB";

        @Test
        @DisplayName("should return the stored type and save nothing when one has the same name and class")
        void shouldReturnTheStoredType_whenNameAndClassMatch() {
            OscarJobType stored = type(1, "Nightly", CLASS_A);
            OscarJobType wanted = type(null, "Nightly", CLASS_A);
            when(typeDao.findAll(0, AbstractDao.MAX_LIST_RETURN_SIZE)).thenReturn(List.of(stored));
            try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
                assertThat(manager.addIfNotLoaded(info, wanted)).isSameAs(stored);

                log.verifyNoInteractions();
            }
            verify(typeDao, never()).persist(any(OscarJobType.class));
        }

        @Test
        @DisplayName("should save and return the given type when only the name or only the class matches")
        void shouldSaveTheGivenType_whenOnlyOneFieldMatches() {
            OscarJobType sameNameOtherClass = type(1, "Nightly", CLASS_B);
            OscarJobType otherNameSameClass = type(2, "Weekly", CLASS_A);
            OscarJobType wanted = type(null, "Nightly", CLASS_A);
            when(typeDao.findAll(0, AbstractDao.MAX_LIST_RETURN_SIZE)).thenReturn(List.of(sameNameOtherClass, otherNameSameClass));
            try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
                assertThat(manager.addIfNotLoaded(info, wanted)).isSameAs(wanted);

                verify(typeDao).persist(wanted);
                log.verify(() -> LogAction.addLogSynchronous(info, "OscarJobManager.saveJobType", "oscarJobType.id=null"));
            }
        }

        @Test
        @DisplayName("should compare names and classes exactly, ignoring neither case nor spaces")
        void shouldCompareExactly_notIgnoringCaseOrSpaces() {
            OscarJobType stored = type(1, "Nightly", CLASS_A);
            OscarJobType differentCase = type(null, "nightly", CLASS_A);
            OscarJobType padded = type(null, "Nightly ", CLASS_A);
            OscarJobType differentCaseClass = type(null, "Nightly", CLASS_A.toLowerCase(Locale.ROOT));
            OscarJobType paddedClass = type(null, "Nightly", CLASS_A + " ");
            when(typeDao.findAll(0, AbstractDao.MAX_LIST_RETURN_SIZE)).thenReturn(List.of(stored));
            try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
                assertThat(manager.addIfNotLoaded(info, differentCase)).isSameAs(differentCase);
                assertThat(manager.addIfNotLoaded(info, padded)).isSameAs(padded);
                assertThat(manager.addIfNotLoaded(info, differentCaseClass)).isSameAs(differentCaseClass);
                assertThat(manager.addIfNotLoaded(info, paddedClass)).isSameAs(paddedClass);
            }
            verify(typeDao).persist(differentCase);
            verify(typeDao).persist(padded);
            verify(typeDao).persist(differentCaseClass);
            verify(typeDao).persist(paddedClass);
        }

        @Test
        @DisplayName("should save the given type when nothing is stored")
        void shouldSaveTheGivenType_whenNothingIsStored() {
            OscarJobType wanted = type(null, "Nightly", CLASS_A);
            try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
                assertThat(manager.addIfNotLoaded(info, wanted)).isSameAs(wanted);

                verify(typeDao).persist(wanted);
            }
        }

        @Test
        @DisplayName("should return the first stored type that matches")
        void shouldReturnTheFirstMatch_whenSeveralMatch() {
            OscarJobType first = type(1, "Nightly", CLASS_A);
            OscarJobType second = type(2, "Nightly", CLASS_A);
            when(typeDao.findAll(0, AbstractDao.MAX_LIST_RETURN_SIZE)).thenReturn(List.of(first, second));

            assertThat(manager.addIfNotLoaded(info, type(null, "Nightly", CLASS_A))).isSameAs(first);
        }

        @Test
        @DisplayName("should treat a wanted type with no name or class as new, not as a match")
        void shouldSaveTheGivenType_whenItsNameAndClassAreNull() {
            OscarJobType stored = type(1, "Nightly", CLASS_A);
            OscarJobType wanted = type(null, null, null);
            when(typeDao.findAll(0, AbstractDao.MAX_LIST_RETURN_SIZE)).thenReturn(List.of(stored));
            try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
                assertThat(manager.addIfNotLoaded(info, wanted)).isSameAs(wanted);

                verify(typeDao).persist(wanted);
            }
        }

        @Test
        @DisplayName("should fail with a NullPointerException when a stored type has no name, before saving")
        void shouldFail_whenAStoredTypeHasNoName() {
            when(typeDao.findAll(0, AbstractDao.MAX_LIST_RETURN_SIZE)).thenReturn(List.of(type(1, null, CLASS_A)));

            assertThatThrownBy(() -> manager.addIfNotLoaded(info, type(null, "Nightly", CLASS_A)))
                    .isInstanceOf(NullPointerException.class);

            verify(typeDao, never()).persist(any(OscarJobType.class));
        }
    }

    @Test
    @DisplayName("should be a Spring service")
    void shouldBeAService_forTheContainerToFind() {
        assertThat(OscarJobManagerImpl.class.isAnnotationPresent(Service.class)).isTrue();
        assertThat(OscarJobManager.class).isAssignableFrom(OscarJobManagerImpl.class);
    }
}
