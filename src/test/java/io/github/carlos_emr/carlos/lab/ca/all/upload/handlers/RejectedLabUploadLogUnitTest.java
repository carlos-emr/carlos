/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.upload.handlers;

import io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader;
import io.github.carlos_emr.carlos.lab.ca.all.util.Utilities;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.sql.SQLException;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.LogEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedStatic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.Mockito.mockStatic;

/**
 * What an upload handler writes to the server log about a lab file it could not store: once, with the
 * types of the failure and where it arose, and without any text of the failure. A parser and a database
 * both quote the value they refuse, and that value is part of a patient's report.
 *
 * @since 2026-12-25
 */
@Tag("unit")
@Tag("lab")
@Tag("upload")
@Tag("security")
class RejectedLabUploadLogUnitTest extends CarlosUnitTestBase {

    private static final String FILE = "synthetic.hl7";
    private static final int FILE_ID = 7;

    /** MessageUploader looks its collaborators up in static initialisers, before it can be mocked. */
    @BeforeEach
    void registerUploaderDependencies() {
        for (var field : MessageUploader.class.getDeclaredFields()) {
            if (java.lang.reflect.Modifier.isStatic(field.getModifiers())
                    && !java.lang.reflect.Modifier.isFinal(field.getModifiers())
                    && (field.getName().endsWith("Dao") || field.getName().endsWith("Manager"))) {
                createAndRegisterMock(field.getType());
            }
        }
    }

    static Stream<Arguments> handlers() {
        return Stream.of(handler("BIOTEST", BioTestHandler::new), handler("CDL", CDLHandler::new),
                handler("CLS", CLSHandler::new), handler("CML", CMLHandler::new), handler("EPSILON", EpsilonHandler::new),
                handler("GDML", GDMLHandler::new), handler("HL7", HL7Handler::new), handler("MDS", MDSHandler::new),
                handler("Spire", SpireHandler::new), handler("TRUENORTH", TRUENORTHHandler::new));
    }

    private static Arguments handler(String feed, Supplier<MessageHandler> handler) {
        return arguments(feed, handler);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("handlers")
    void shouldLogTheFailureOnceWithoutItsText_whenALabFileIsRefused(String feed, Supplier<MessageHandler> handler) {
        try (MockedStatic<Utilities> utilities = mockStatic(Utilities.class);
             MockedStatic<MessageUploader> uploader = mockStatic(MessageUploader.class);
             LogCapture log = LogCapture.forLogger("io.github.carlos_emr.carlos")) {
            utilities.when(() -> Utilities.separateMessages(FILE)).thenThrow(new IllegalStateException("FAKE^RESULT",
                    new SQLException("Incorrect string value: 'FAKE^RESULT' for column `last_name`")));

            assertThat(handler.get().parse(null, "synthetic-service", FILE, FILE_ID, "127.0.0.1")).isNull();

            uploader.verify(() -> MessageUploader.clean(FILE_ID));
            assertThat(log.events()).allSatisfy(event -> assertThat(written(event)).doesNotContain("FAKE"));
            List<LogEvent> errors = log.events().stream().filter(event -> event.getLevel() == Level.ERROR).toList();
            assertThat(errors).hasSize(1);
            assertThat(written(errors.getFirst())).contains(IllegalStateException.class.getName(),
                    "Caused by: " + SQLException.class.getName());
        }
    }

    /** The line and, when the logger is given the exception itself, the text the layout prints for it. */
    private static String written(LogEvent event) {
        StringBuilder text = new StringBuilder(event.getMessage().getFormattedMessage());
        for (Throwable thrown = event.getThrown(); thrown != null; thrown = thrown.getCause()) {
            text.append('\n').append(thrown);
        }
        return text.toString();
    }
}
