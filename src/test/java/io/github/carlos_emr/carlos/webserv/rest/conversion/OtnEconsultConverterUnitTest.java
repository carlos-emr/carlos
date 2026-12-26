/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.webserv.rest.conversion;

import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.model.OtnEconsult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The OTN eConsult import stores the caller's description as written in document.docdesc: every page
 * encodes a description when it shows it, so an encoded one would show its entities to the reader.
 * The column is a utf8mb4 VARCHAR(255) that the packaged database cuts at 255 characters without a
 * word, so a longer description is shortened to what fits, never leaving half a surrogate pair.
 */
@Tag("unit")
@DisplayName("OtnEconsultConverter description")
class OtnEconsultConverterUnitTest {

    private static final int MAX = Document.DESCRIPTION_MAX_LENGTH;

    private static Document convert(String description) throws Exception {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        OtnEconsult econsult = new OtnEconsult();
        econsult.setDocDescription(description);
        econsult.setFileName("econsult.pdf");
        econsult.setContentType("application/pdf");
        econsult.setContents(new byte[] {1});
        econsult.setImportDate(new Date());
        return new OtnEconsultConverter().getAsDomainObject(loggedInInfo, econsult);
    }

    @Test
    void shouldStoreAsMuchTextAsTheColumnHolds_whenTheDescriptionIsLonger() throws Exception {
        assertThat(convert("x&".repeat(100)).getDocdesc()).isEqualTo("x&".repeat(100));
        assertThat(convert("x<".repeat(200)).getDocdesc()).isEqualTo("x<".repeat(127) + "x");
    }

    @Test
    void shouldShortenByCodePoints_whenTheDescriptionHasEmoji() throws Exception {
        String emoji = "😀";

        String stored = convert(emoji.repeat(300)).getDocdesc();

        assertThat(stored).isEqualTo(emoji.repeat(MAX));
    }

    @Test
    void shouldStoreTheDescriptionAsWritten_whenItFits() throws Exception {
        assertThat(convert("Skin & nail <b> reply").getDocdesc()).isEqualTo("Skin & nail <b> reply");
        assertThat(convert(null).getDocdesc()).isEqualTo("OTN eConsult Consultation");
        assertThat(convert("  ").getDocdesc()).isEqualTo("OTN eConsult Consultation");
    }
}
