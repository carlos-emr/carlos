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
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.github.carlos_emr.carlos.form.engine.expression.WorkLimit;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.operation.FormOperation;
import io.github.carlos_emr.carlos.form.engine.operation.OperationFailure;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour;
import io.github.carlos_emr.carlos.form.engine.store.DeliveryStore;
import io.github.carlos_emr.carlos.form.engine.store.DeliveryStore.Delivery;
import io.github.carlos_emr.carlos.form.engine.store.FormLedger;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Runs an operation of the package for an open editor: a lookup, or a clinical write that the clinician confirmed. */
@Service
public class InvocationService {
    private static final ObjectMapper JSON = JsonMapper.builder().addModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build();
    private final RecordLoader records;
    private final OperationRunner operations;
    private final FormLedger ledger;
    private final DeliveryStore deliveries;
    private final MessageComposer messages;
    private final Clock clock;

    @Autowired
    public InvocationService(RecordLoader records, OperationRunner operations, FormLedger ledger, DeliveryStore deliveries, MessageComposer messages) {
        this(records, operations, ledger, deliveries, messages, Clock.systemDefaultZone());
    }

    InvocationService(RecordLoader records, OperationRunner operations, FormLedger ledger, DeliveryStore deliveries, MessageComposer messages, Clock clock) {
        this.records = records;
        this.operations = operations;
        this.ledger = ledger;
        this.deliveries = deliveries;
        this.messages = messages;
        this.clock = clock;
    }

    /** @param arguments values of the page. The package names the inputs that they can be for, and decides all others itself */
    Behaviour.OperationUse find(Opening opening, String name, Map<String, Object> arguments) throws FormRefusal {
        Behaviour.OperationUse use = name == null ? null : opening.plan().behaviour().operations().get(name);
        if (use == null || !use.arguments().containsAll(arguments.keySet())) throw refusal(opening, Code.INVALID, "refusal.invalid");
        return use;
    }

    boolean isWrite(Opening opening, Behaviour.OperationUse use) throws FormRefusal {
        try {
            return operations.find(use.operation()).kind() == FormOperation.Kind.WRITE;
        } catch (OperationFailure _) {
            throw refusal(opening, Code.UNAVAILABLE, "operation.failed");
        }
    }

    OperationRunner.Answered read(LoggedInInfo user, Opening opening, Behaviour.OperationUse use, Map<String, Object> arguments) throws FormRefusal {
        records.requireAccess(user, opening.demographicNo(), opening.plan().right(), "r");
        if (!records.mayRead(user, opening.demographicNo(), opening.plan(), opening.record())) throw refusal(opening, Code.DENIED, "refusal.denied");
        records.requireUsable(opening.plan(), user, opening.language());
        LocalDate today = opening.today(clock);
        try {
            return operations.read(use, context(opening, today), arguments, opening.call(user, null, null, today));
        } catch (IllegalArgumentException _) {
            throw refusal(opening, Code.INVALID, "refusal.invalid");
        }
    }

    /**
     * A write outside a save. It has its own transaction and receipt, and a repeated receipt gives the first result again.
     *
     * @param written as for a save
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public OperationResult write(LoggedInInfo user, Editor editor, Behaviour.OperationUse use, Map<String, Object> arguments, UUID receipt,
                                 AtomicBoolean written) throws FormRefusal {
        Opening opening = editor.opening();
        String command = CommandDigest.of(opening, use.name(), arguments);
        ledger.lockPatient(opening.demographicNo());
        records.requireAccess(user, opening.demographicNo(), opening.plan().right(), "w");
        if (!records.mayWrite(user, opening.demographicNo(), opening.plan(), opening.record())) throw refusal(opening, Code.DENIED, "refusal.denied");
        if (opening.readOnly()) throw refusal(opening, Code.DENIED, "refusal.readOnly");
        List<Delivery> known = deliveries.find(receipt);
        if (!known.isEmpty()) return replay(editor, use, command, known);
        // The receipt of a save cannot be used for something else.
        if (ledger.receipt(receipt).isPresent()) throw refusal(opening, Code.CONFLICT, "refusal.conflict");
        if (editor.superseded()) throw refusal(opening, Code.STALE, "refusal.stale");
        records.requireUsable(opening.plan(), user, opening.language());

        LocalDate today = opening.today(clock);
        FormContext context = context(opening, today);
        OperationResult result;
        try {
            result = operations.write(use.operation(), use.input(), null, context, context, arguments, opening.call(user, null, receipt.toString(), today));
        } catch (IllegalArgumentException _) {
            throw refusal(opening, Code.INVALID, "refusal.invalid");
        }
        RecordRef record = opening.record() == null ? null : opening.record().ref();
        var done = new Delivery(receipt, use.name(), use.operation(), opening.demographicNo(), editor.securityNo(), editor.providerNo(), record,
                DeliveryStore.State.ACKNOWLEDGED, command, null, text(result.rows()));
        deliveries.write(done);
        if (result.message() != null) deliveries.write(Remarks.entry(done, List.of(result.message())));
        written.set(true);
        return result;
    }

    /** Whether this account has already done something under this receipt. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean isKnown(LoggedInInfo user, String receipt) {
        UUID id = SaveService.receipt(receipt);
        int account = Editors.account(user);
        return id != null && deliveries.find(id).stream().anyMatch(done -> done.securityNo() == account && done.providerNo().equals(user.getLoggedInProviderNo()));
    }

    private OperationResult replay(Editor editor, Behaviour.OperationUse use, String command, List<Delivery> known) throws FormRefusal {
        Opening opening = editor.opening();
        for (Delivery first : known) {
            if (first.securityNo() != editor.securityNo() || !first.providerNo().equals(editor.providerNo()) || first.demographicNo() != opening.demographicNo()) {
                throw new SecurityException("missing required sec object (" + opening.plan().right() + ")");
            }
            if (first.effect().equals(use.name()) && command.equals(first.command())) {
                return new OperationResult(OperationResult.State.OK, rows(first.result()), Remarks.of(known).stream().findFirst().orElse(null));
            }
        }
        throw refusal(opening, Code.CONFLICT, "refusal.conflict");
    }

    /** The package binds inputs to answers, and those that the browser sends with a command replace them. */
    private static FormContext context(Opening opening, LocalDate today) {
        return new FormContext(opening.known(opening.page(), new WorkLimit()).on(today), new AnswerState(opening.shown()));
    }

    static String text(List<Map<String, Object>> rows) {
        try {
            return JSON.writeValueAsString(rows);
        } catch (JsonProcessingException failure) {
            // Without its cause, because that quotes the row.
            throw new IllegalStateException("The result of an operation is not JSON: " + failure.getClass().getName());
        }
    }

    static List<Map<String, Object>> rows(String text) {
        if (text == null) return List.of();
        try {
            return JSON.readValue(text, new TypeReference<>() { });
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("A stored operation result cannot be read: " + failure.getClass().getName());
        }
    }

    private FormRefusal refusal(Opening opening, Code code, String key) {
        return new FormRefusal(code, messages.engine(opening.language(), key));
    }
}
