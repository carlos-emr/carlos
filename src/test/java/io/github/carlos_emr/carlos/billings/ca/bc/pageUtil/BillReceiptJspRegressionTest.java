/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The BC private receipt posts its "Billing To" fields and its note back on "Update Invoice", and
 * opens Receive Payment for one line of the receipt (issue #6938, W2B-D14-01).
 *
 * <p>After the Struts tag conversion the fields rendered without their stored values, so the
 * receipt printed an empty recipient and an update saved the empty values. Every Receive Payment
 * link also named the receipt's first bill, which the payment action refuses for a line saved
 * under another bill, and a private bill is saved one bill per service line.</p>
 */
@Tag("unit")
@Tag("billing")
@DisplayName("BC private receipt page")
class BillReceiptJspRegressionTest {

    private static final Path RECEIPT_JSP = Path.of("src/main/webapp/WEB-INF/jsp/billing/CA/BC/billReceipt.jsp");

    private static String page() throws IOException {
        return Files.readString(RECEIPT_JSP, StandardCharsets.UTF_8);
    }

    @ParameterizedTest
    @ValueSource(strings = {"recipientName", "recipientAddress", "recipientCity", "recipientProvince",
            "recipientPostal"})
    void shouldRenderTheStoredValue_forEachBillingToField(String field) throws IOException {
        Matcher input = Pattern.compile("<input[^>]*\\bname=\"" + field + "\"[^>]*>", Pattern.DOTALL).matcher(page());

        assertThat(input.find()).as("the %s input", field).isTrue();
        assertThat(input.group())
                .contains("value=\"${carlos:forHtmlAttribute(billingViewForm." + field + ")}\"");
    }

    @Test
    void shouldRenderTheStoredNote_inTheBillingNotesBox() throws IOException {
        Matcher notes = Pattern.compile("<textarea[^>]*\\bname=\"messageNotes\"[^>]*>(.*?)</textarea>", Pattern.DOTALL)
                .matcher(page());

        assertThat(notes.find()).as("the messageNotes textarea").isTrue();
        // A literal &nbsp; here was posted back as the note on every update.
        assertThat(notes.group(1)).isEqualTo("<carlos:encode value=\"${billingViewForm.messageNotes}\"/>");
    }

    @Test
    void shouldNameEachLinesOwnBill_inItsReceivePaymentLink() throws IOException {
        String page = page();
        int link = page.indexOf("viewReceivePaymentAction?lineNo=");
        assertThat(link).as("the Receive Payment link").isNotNegative();
        int billNoSource = page.lastIndexOf("<c:set var=\"__enc_1\">", link);
        assertThat(billNoSource).as("the link's bill number").isNotNegative();

        assertThat(page.substring(billNoSource, link))
                .contains("bi.getBillingNo()")
                .as("the receipt's first bill is only the fallback for a line without its own")
                .containsPattern("bi\\.getBillingNo\\(\\)\\s*!=\\s*null\\s*\\?\\s*bi\\.getBillingNo\\(\\)\\s*:\\s*bean\\.getBillingNo\\(\\)");

        int linkEnd = page.indexOf('\n', link);
        assertThat(page.substring(link, linkEnd))
                .as("the link passes that value, not another bill number")
                .contains("billNo=<carlos:encode value='${__enc_1}'");
    }
}
