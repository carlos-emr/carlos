/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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
package io.github.carlos_emr.carlos.form.structured.service;

import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.service.FormLifecycleService.Opening;
import io.github.carlos_emr.carlos.form.structured.service.FormLifecycleService.Operation;
import io.github.carlos_emr.carlos.form.structured.service.LegacyPatchService.Edit;

import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Canonical retry identity. Never log commands or retain raw clinical edits in receipts. */
public final class SubmissionFingerprint {
    private SubmissionFingerprint() {}

    public static String snapshot(LegacyFormValues values) {
        return hash(out -> {
            text(out, "form-snapshot-1");
            fields(out, values.columns());
            fields(out, values.flags());
            fields(out, values.extensions());
        });
    }

    private static void fields(DataOutputStream out, Map<String, ?> values) throws IOException {
        out.writeInt(values.size());
        for (var field : new TreeMap<>(values).entrySet()) {
            text(out, field.getKey());
            var value = field.getValue();
            text(out, value == null ? null : value.toString());
        }
    }

    static String of(Opening opening, Operation operation, List<? extends Edit> edits,
                     boolean confirmedIncomplete) {
        return hash(out -> {
            text(out, "form-command-2");
            text(out, opening.id().toString());
            text(out, opening.source().name());
            out.writeLong(opening.selected());
            out.writeLong(opening.base());
            out.writeLong(opening.last());
            text(out, opening.demographicVersion());
            text(out, opening.snapshotDigest());
            var context = opening.context();
            var scope = context.scope();
            text(out, scope.instance().toString());
            text(out, scope.backend().name());
            text(out, scope.clinic());
            out.writeInt(scope.patient());
            text(out, scope.form());
            text(out, scope.edition());
            text(out, scope.digest());
            var actor = context.actor();
            out.writeLong(actor.securityId());
            text(out, actor.provider());
            text(out, actor.site());
            out.writeInt(actor.appointment() == null ? 0 : actor.appointment());
            text(out, operation.name());
            out.writeBoolean(confirmedIncomplete);
            out.writeInt(edits.size());
            for (var edit : edits) {
                text(out, edit.key());
                switch (edit) {
                    case LegacyPatchService.ColumnEdit change -> {
                        out.writeByte(1);
                        text(out, change.value());
                    }
                    case LegacyPatchService.FlagEdit change -> {
                        out.writeByte(2);
                        text(out, change.value().name());
                    }
                    case LegacyPatchService.ExtensionEdit change -> {
                        out.writeByte(3);
                        text(out, change.value());
                    }
                }
            }
        });
    }

    @FunctionalInterface
    private interface Writer {
        void write(DataOutputStream out) throws IOException;
    }

    private static String hash(Writer writer) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            try (var out = new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(), digest))) {
                writer.write(out);
            }
            return java.util.HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Required digest unavailable", ex);
        } catch (IOException _) {
            throw new IllegalArgumentException("Invalid submission encoding");
        }
    }

    private static void text(DataOutputStream out, String value) throws IOException {
        if (value == null) {
            out.writeInt(-1);
        } else {
            ByteBuffer bytes = StandardCharsets.UTF_8.newEncoder().encode(CharBuffer.wrap(value));
            out.writeInt(bytes.remaining());
            if (bytes.hasArray()) {
                out.write(bytes.array(), bytes.arrayOffset() + bytes.position(), bytes.remaining());
            } else {
                while (bytes.hasRemaining()) out.writeByte(bytes.get());
            }
        }
    }
}
