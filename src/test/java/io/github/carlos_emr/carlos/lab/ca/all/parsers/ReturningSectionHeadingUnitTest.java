/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.parsers;

import java.util.function.Supplier;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The lab page and the print show every result of a section below each heading in the list, so a heading that
 * stood in the list twice would show each of its results twice.
 */
@Tag("unit")
@Tag("lab")
@DisplayName("Section headings of a report whose first section comes back after another one")
class ReturningSectionHeadingUnitTest {

    private enum Feed {
        PATHL7(PATHL7Handler::new, "2.3", ""),
        EXCELLERIS_ON(ExcellerisOntarioHandler::new, "2.3.1", ""),
        IHA(IHAHandler::new, "2.3", "QA_"),
        ALPHA_V22(AlphaHandler::new, "2.2", ""),
        ALPHA_V23(AlphaHandler::new, "2.3", "");

        private final Supplier<MessageHandler> parser;
        private final String version;
        private final String prefix;

        Feed(Supplier<MessageHandler> parser, String version, String prefix) {
            this.parser = parser;
            this.version = version;
            this.prefix = prefix;
        }

        /** The section stands in OBR-24 or, for IHA and Alpha, in the name of the panel. */
        private String order(int number, String section) {
            return "ORC|RE||FAKE-ACC\r"
                    + "OBR|" + number + "||FAKE-ACC|" + section + "^" + section + "^L^" + section
                    + "|||20260610111213|||||||||||||||||" + section + "|F\r"
                    + "OBX|1|NM|T" + number + "^FAKE test " + number + "||" + number + "|mmol/L|||||F\r";
        }

        private MessageHandler report() throws Exception {
            MessageHandler handler = parser.get();
            handler.init("MSH|^~\\&|QA|QALAB|EMR|FAKE-CLINIC|20260612130000||ORU^R01|FAKE-MSG|P|" + version + "\r"
                    + "PID|1||FAKE-ID||FAKE^Patient||19800102|F\r"
                    + order(1, "CHEM") + order(2, "HAEM") + order(3, "CHEM"));
            return handler;
        }
    }

    @ParameterizedTest
    @EnumSource(Feed.class)
    void shouldListEachHeadingOnce_whenASectionComesBack(Feed feed) throws Exception {
        MessageHandler report = feed.report();

        assertThat(report.getOBRCount()).isEqualTo(3);
        assertThat(report.getHeaders()).containsExactly(feed.prefix + "CHEM", feed.prefix + "HAEM");
        // The third order still belongs to the first heading.
        assertThat(report.getObservationHeader(2, 0)).isEqualTo(feed.prefix + "CHEM");
        assertThat(report.getOBXResult(2, 0)).isEqualTo("3");
    }
}
