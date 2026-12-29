/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.operation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.form.engine.lifecycle.MessageComposer;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.stream.Collectors;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.mockito.stubbing.Answer;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** FAKE user and patient for the operation tests. */
final class OperationFixture {
    static final int PATIENT = 4711;
    static final String USER = "101";
    static final LocalDate TODAY = LocalDate.of(2026, 3, 9);
    static final String RECEIPT = "7d3c5f0e-6a0b-4d55-9f43-0c8f0f1f2a11";

    final SecurityInfoManager security = mock(SecurityInfoManager.class);
    final LoggedInInfo user = new LoggedInInfo();

    OperationFixture() {
        user.setLoggedInProvider(provider(USER, "FAKE-Userson", "Una", null));
        when(security.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(true);
        when(security.hasPrivilege(any(), anyString(), anyString(), anyString())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
    }

    static ChartQueries queries(EntityManager em) {
        var queries = new ChartQueries();
        queries.em = em;
        return queries;
    }

    void deny(String object, String right) {
        when(security.hasPrivilege(user, object, right, PATIENT)).thenReturn(false);
    }

    void allowOnly(String object) {
        when(security.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenAnswer(call -> call.getArgument(1).equals(object));
    }

    /** A form that is opened with this right. */
    OperationContext reading(String right) {
        return new OperationContext(user, "example", PATIENT, null, TODAY, ZoneId.systemDefault(), null, null, true, right);
    }

    OperationContext reading() {
        return new OperationContext(user, "example", PATIENT, null, TODAY, ZoneId.systemDefault(), null, null);
    }

    OperationContext saved() {
        return new OperationContext(user, "example", PATIENT, 55, TODAY, ZoneId.systemDefault(), new RecordRef("example", 9), RECEIPT);
    }

    /** Runs a write the way a save does: inside a read-write transaction and with a receipt. */
    OperationResult write(FormOperation operation, Map<String, Object> input) throws Exception {
        return inTransaction(() -> operation.execute(saved(), input));
    }

    /** The operation refuses with this sentence, and a log that names the exception has only the key of it. */
    static void assertRefused(ThrowingCallable call, String key, Object... arguments) {
        assertThatThrownBy(call).hasMessage(key)
                .isInstanceOfSatisfying(OperationFailure.class, failure -> assertThat(failure.reason()).isEqualTo(OperationResult.Remark.of(key, arguments)));
    }

    /** The caller names the questions behind the input, because the clinician does not know its name. */
    static void assertUnanswered(ThrowingCallable call, String input) {
        assertThatThrownBy(call).isInstanceOfSatisfying(OperationFailure.class, failure -> assertThat(failure.input()).isEqualTo(input)).hasMessage("incomplete: " + input);
    }

    /** What the clinician reads in English for a remark. Everything else stays as it is. */
    static Object said(Object words) {
        return words instanceof OperationResult.Remark remark ? new MessageComposer().remark("en", remark, null) : words;
    }

    /** All that a result says beside its rows, or null. */
    static String told(OperationResult result) {
        return result.remarks().isEmpty() ? null : result.remarks().stream().map(remark -> (String) said(remark)).collect(Collectors.joining(" "));
    }

    static <T> T inTransaction(Callable<T> work) throws Exception {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        TransactionSynchronizationManager.initSynchronization();
        try {
            var result = work.call();
            TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
            return result;
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }
    }

    /** What a DAO does with a new row: gives it an identifier. */
    static Answer<Void> stores(int id) {
        return call -> {
            ReflectionTestUtils.setField((Object) call.getArgument(0), "id", id);
            return null;
        };
    }

    static Provider provider(String number, String last, String first, String ohip) {
        var provider = new Provider();
        provider.setProviderNo(number);
        provider.setLastName(last);
        provider.setFirstName(first);
        provider.setOhipNo(ohip);
        return provider;
    }
}
