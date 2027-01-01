/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

import io.github.carlos_emr.carlos.commn.dao.TableModificationDao;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.commn.model.TableModification;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.xml.XmlGoldens;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

/**
 * Freezes the XML text {@link ArchiveDeletedRecords} stores for a deleted lab routing row, ahead of
 * the JDOM 2 removal (#5482). The class is exercised only through its public method.
 *
 * <p>The record's {@code timestamp} stays null: {@code Textualizer.toMap} writes a date with
 * {@code Date.toString()} in the JVM's time zone, which would make a golden depend on the machine.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("db")
class ArchiveDeletedRecordsXmlUnitTest extends CarlosUnitTestBase {

    private TableModificationDao dao;

    @BeforeEach
    void registerDao() {
        dao = createAndRegisterMock(TableModificationDao.class);
    }

    private ProviderLabRoutingModel routingRow(String comment) {
        return new ProviderLabRoutingModel("999998", 4242, "N", comment, null, "HL7");
    }

    private String archive(ProviderLabRoutingModel row) {
        assertThat(new ArchiveDeletedRecords(dao).recordRowsToBeDeleted(List.of(row), "999998", "providerLabRouting"))
                .isEqualTo(1);
        ArgumentCaptor<TableModification> captor = ArgumentCaptor.forClass(TableModification.class);
        verify(dao).persist(captor.capture());
        return captor.getValue().getResultSet();
    }

    @Test
    void shouldWriteOneEntryPerProperty_inPropertyNameOrder() {
        String xml = archive(routingRow("FAKE routed comment"));

        assertThat(xml).startsWith("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\r\n<result><entry>")
                .endsWith("</entry></result>\r\n");
        XmlGoldens.assertMatches("archive-provider-lab-routing.xml", xml);
    }

    @Test
    void shouldWriteEmptyElement_whenPropertyIsNullOrEmpty() {
        String xml = archive(routingRow(""));

        assertThat(xml).contains("<comment />");
        assertThat(xml).contains("<mrpDemographicNo />");
    }

    @Test
    void shouldWriteEmptyElement_whenPropertyTextIsNullOrEmpty() {
        // A Date whose text form is null reaches the writer as a null value; an empty comment as "".
        java.util.Date unprintable = new java.util.Date(0L) {
            private static final long serialVersionUID = 1L;

            @Override
            public String toString() {
                return null;
            }
        };
        ProviderLabRoutingModel nullText = new ProviderLabRoutingModel("999998", 4242, "N", "", unprintable, "HL7");

        String xml = archive(nullText);

        assertThat(xml).contains("<timestamp />").contains("<comment />").contains("<lab_type>HL7</lab_type>");
    }

    @Test
    void shouldEscapeMarkup_whenPropertyHoldsXmlCharacters() {
        String xml = archive(routingRow("a<b>&\"c"));

        assertThat(xml).contains(">a&lt;b&gt;&amp;\"c<");
    }

    @Test
    void shouldReturnMinusOne_whenPersistenceFails() {
        doThrow(new IllegalStateException("FAKE persistence failure")).when(dao).persist(Mockito.any(TableModification.class));

        assertThat(new ArchiveDeletedRecords(dao).recordRowsToBeDeleted(
                List.of(routingRow("FAKE")), "999998", "providerLabRouting")).isEqualTo(-1);
    }
}
