/**
 * Copyright (c) 2015-2019. The Pharmacists Clinic, Faculty of Pharmaceutical Sciences, University of British Columbia. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * The Pharmacists Clinic
 * Faculty of Pharmaceutical Sciences
 * University of British Columbia
 * Vancouver, British Columbia, Canada
 *
 * <p>
 * Migrated from legacy JUnit 4 PdfCoverPageCreatorTest to JUnit 5 for the CARLOS EMR project (2026).
 */
package io.github.carlos_emr.carlos.fax.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.fax.core.FaxAccount;
import io.github.carlos_emr.carlos.fax.core.FaxRecipient;

/**
 * Unit tests for {@link PdfCoverPageCreator}.
 *
 * <p>Tests PDF cover page generation for fax transmissions.
 * Migrated from legacy JUnit 4 PdfCoverPageCreatorTest.
 *
 * @since 2026-03-07
 */
@Tag("unit")
@DisplayName("PdfCoverPageCreator unit tests")
class PdfCoverPageCreatorUnitTest {

    @Test
    @DisplayName("should create non-empty PDF cover page byte array")
    void shouldCreateNonEmptyPdfCoverPage() {
        FaxRecipient recipient = new FaxRecipient();
        recipient.setName("Test Recipient Clinic");
        recipient.setFax("778-998-0876");

        FaxAccount account = new FaxAccount();
        account.setName("The MOA Name");
        account.setPhone("604-555-1212");
        account.setFax("604-234-2345");
        account.setSubText("Primary Care Network (PCN) ");
        account.setFaxNumberOwner("MOA Name Here");
        account.setLetterheadName("Dr. So Andso");

        String coverNote = "Lorem ipsum dolor sit amet, consectetur adipiscing elit. " +
                "Integer laoreet nisi ante, vel dictum lacus egestas nec.";

        PdfCoverPageCreator creator = new PdfCoverPageCreator(coverNote, 5, recipient, account);
        byte[] result = creator.createCoverPage();

        assertThat(result).isNotNull().isNotEmpty();
    }
    @Test
    void shouldShowExtensionOnCover_whenOnlyBaseDigitsAreDialled() throws Exception {
        var number = io.github.carlos_emr.carlos.phone.PhoneNumber.fromStored("+14165550100;ext=22");
        var recipient = FaxRecipient.typed("Synthetic recipient", number);
        FaxAccount account = new FaxAccount();
        account.setName("Synthetic sender");
        account.setPhone("416-555-0101");
        account.setFax("416-555-0102");
        account.setSubText("");
        account.setFaxNumberOwner("Synthetic sender");
        account.setLetterheadName("Synthetic sender");
        assertThat(recipient.getFax()).isEqualTo("4165550100");
        byte[] bytes = new PdfCoverPageCreator("", 2, recipient, account).createCoverPage();
        try (var pdf = org.apache.pdfbox.Loader.loadPDF(bytes)) {
            assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(pdf))
                    .contains("416-555-0100 ext. 22");
        }
    }

    @Test
    @DisplayName("should say that a note fits exactly when its last word is on the cover page")
    void shouldTellWhetherTheNoteFits_forLinesAndParagraphs() throws Exception {
        FaxRecipient recipient = new FaxRecipient();
        recipient.setName("FAKE-Recipient");
        recipient.setFax("5551234567");
        FaxAccount account = new FaxAccount();
        account.setSubText("");
        account.setFaxNumberOwner("FAKE-Sender");
        account.setLetterheadName("FAKE-Sender");
        for (String filler : new String[] {"FAKE-line\n", "FAKE-comment words of several lengths ", "\u8bca\u6240 \u226b\n"}) {
            boolean fitted = false;
            boolean cut = false;
            for (int count = 1; count < 160; count += filler.length() > 20 ? 3 : 1) {
                var creator = new PdfCoverPageCreator(filler.repeat(count) + "FAKE-END", 1, recipient, account);
                boolean printed;
                try (var pdf = org.apache.pdfbox.Loader.loadPDF(creator.createCoverPage())) {
                    printed = new org.apache.pdfbox.text.PDFTextStripper().getText(pdf).contains("FAKE-END");
                }
                assertThat(creator.noteFits()).as("%d times %s", count, filler.trim()).isEqualTo(printed);
                fitted |= printed;
                cut |= !printed;
            }
            assertThat(fitted && cut).as("both cases seen for %s", filler.trim()).isTrue();
        }
    }

    @Test
    void shouldPreserveUnicodeText_whenPrintingFaxCover() throws Exception {
        FaxRecipient recipient = new FaxRecipient();
        recipient.setName("Łukasz Żółć");
        recipient.setFax("5551234567");
        FaxAccount account = new FaxAccount();
        account.setName("Nguyễn");
        account.setPhone("5551234567");
        account.setFax("5557654321");
        account.setSubText("İstanbul");
        account.setFaxNumberOwner("Nguyễn");
        account.setLetterheadName("İstanbul");
        byte[] bytes = new PdfCoverPageCreator("Nguyễn ≥ 5 ≤ 9", 2, recipient, account).createCoverPage();
        try (var pdf = org.apache.pdfbox.Loader.loadPDF(bytes)) {
            assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(pdf))
                    .contains("Łukasz Żółć", "Nguyễn", "İstanbul", "≥ 5 ≤ 9");
        }
    }

    @Test
    void shouldKeepChineseJapaneseAndKorean_whenPrintingFaxCover() throws Exception {
        // Issue #5046: cover-page cells were Phrases in DejaVu alone, which has no CJK characters.
        // Values are synthetic.
        FaxRecipient recipient = new FaxRecipient();
        recipient.setName("FAKE-诊所 陈");
        recipient.setFax("5551234567");
        FaxAccount account = new FaxAccount();
        account.setName("FAKE-さくら");
        account.setPhone("5551234567");
        account.setFax("5557654321");
        account.setAddress("FAKE 1 北京路");
        account.setSubText("FAKE-김민준 의원");
        account.setFaxNumberOwner("FAKE-さくら");
        account.setLetterheadName("Dr FAKE-김민준");
        byte[] bytes = new PdfCoverPageCreator("FAKE-请回电 ≥ 5", 2, recipient, account).createCoverPage();
        try (var pdf = org.apache.pdfbox.Loader.loadPDF(bytes)) {
            for (var page : pdf.getPages()) {
                for (var name : page.getResources().getFontNames()) {
                    assertThat(page.getResources().getFont(name).isEmbedded()).as("font %s", name).isTrue();
                }
            }
            assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(pdf))
                    .contains("To: FAKE-诊所 陈", "From: Dr FAKE-김민준", "FAKE-さくら", "FAKE 1 北京路",
                            "FAKE-김민준 의원", "FAKE-请回电 ≥ 5");
        }
    }
}
