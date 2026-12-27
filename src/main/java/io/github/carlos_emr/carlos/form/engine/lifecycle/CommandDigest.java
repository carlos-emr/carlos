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

import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collection;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * SHA-256 of a complete request, so that a repeated receipt with other content is noticed. Every part is written with its
 * length, so no two different requests give the same bytes. The receipt digest stays on the server.
 */
final class CommandDigest {
    private final ByteArrayOutputStream request = new ByteArrayOutputStream();

    private CommandDigest() { }

    static String of(Opening opening, SaveRequest request) {
        var digest = new CommandDigest().editor("save", opening);
        digest.add(request.submission()).add(request.page()).add(request.timed()).add(request.keepDraft()).add(new TreeSet<>(request.acceptedChecks()))
                .add(new TreeSet<>(request.refreshItems())).add(new TreeMap<>(request.patch().values())).add(new TreeMap<>(request.patch().rows()));
        return digest.hex();
    }

    /** A separate review id. A confirmation cannot carry over to another base revision, release or set of proposed answers. */
    static String review(Opening opening, String submission, Answers answers) {
        return new CommandDigest().editor("release-review", opening).add(opening.record().manifest()).add(submission)
                .add(new TreeMap<>(answers.values())).add(new TreeMap<>(answers.rows())).hex();
    }

    static String of(Opening opening, String operation, Map<String, Object> arguments) {
        return new CommandDigest().editor("invoke", opening).add(operation).add(new TreeMap<>(arguments)).hex();
    }

    /** What the server knows about the editor. The day is left out: a retry after midnight is the same request. */
    private CommandDigest editor(String kind, Opening opening) {
        return add(kind).add(opening.plan().id()).add(opening.plan().manifest()).add(opening.demographicNo())
                .add(opening.record() == null ? null : opening.record().ref()).add(opening.record() == null ? null : opening.record().fingerprint())
                .add(opening.appointmentNo());
    }

    private CommandDigest add(Object value) {
        switch (value) {
            case null -> text("-", "");
            case Answer answer -> text(answer.state().name(), answer.text() == null ? "" : answer.text());
            case Answers.Row row -> add(row.key()).add(new TreeMap<>(row.values()));
            case RecordRef ref -> add(ref.source()).add(ref.id());
            case BigDecimal number -> text("n", number.stripTrailingZeros().toPlainString());
            case Map<?, ?> map -> {
                text("m", Integer.toString(map.size()));
                map.forEach((key, entry) -> add(key).add(entry));
            }
            case List<?> list -> each(list);
            case Collection<?> set -> each(set);
            default -> text(value.getClass().getSimpleName(), value.toString());
        }
        return this;
    }

    private void each(Collection<?> values) {
        text("l", Integer.toString(values.size()));
        values.forEach(this::add);
    }

    private void text(String kind, String text) {
        byte[] bytes = (kind + ':' + text).getBytes(StandardCharsets.UTF_8);
        request.writeBytes((bytes.length + ";").getBytes(StandardCharsets.US_ASCII));
        request.writeBytes(bytes);
    }

    private String hex() {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(request.toByteArray()));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
