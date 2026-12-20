/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.fax.core.FaxRecipient;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * Unit tests for {@link ConsultationFaxSubmissionInput}.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@DisplayName("ConsultationFaxSubmissionInput Unit Tests")
class ConsultationFaxSubmissionInputUnitTest {

    @Test
    void shouldDeclareExactlyFifteenActiveRecordComponents_inStrictAlphabeticalOrder() {
        List<String> componentNames = Arrays.stream(ConsultationFaxSubmissionInput.class.getRecordComponents())
                .map(RecordComponent::getName)
                .toList();

        assertThat(componentNames).containsExactly(
                "comments",
                "coverpage",
                "demographicNo",
                "faxRecipientFragments",
                "from",
                "method",
                "nativeCopies",
                "note",
                "recipient",
                "recipientFaxNumber",
                "reqIdAlias",
                "requestId",
                "senderFaxNumber",
                "sendersPhone",
                "transType");
    }

    @Test
    void shouldExtractAndNormalizeRequestParameters_withFallbacksAndDistinctReqIdAlias() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/ConsultationFormFax");
        request.setParameter("comments", "  Line 1\nLine 2  ");
        request.setParameter("coverpage", " TRUE ");
        request.setParameter("demographicNo", " 42 ");
        request.setParameter("faxRecipients", new String[] {"{\"name\":\"Copy\",\"fax\":\"4165550101\"}"});
        request.setParameter("from", " Dr. FAKE ");
        request.setParameter("method", " send ");
        request.setParameter("note", "   ");
        request.setParameter("recipient", " FAKE Specialist ");
        request.setParameter("recipientFaxNumber", " 4165550199 ");
        request.setParameter("requestId", " 1001 ");
        request.setParameter("sendersFax", " 4165550100 ");
        request.setParameter("sendersPhone", " 4165550102 ");
        request.setParameter("transType", " 3 ");

        ConsultationFaxSubmissionInput input = ConsultationFaxSubmissionInput.fromRequest(request);

        assertThat(input.comments()).isEqualTo("  Line 1\nLine 2  ");
        assertThat(input.coverpage()).isTrue();
        assertThat(input.demographicNo()).isEqualTo("42");
        assertThat(input.faxRecipientFragments()).containsExactly("{\"name\":\"Copy\",\"fax\":\"4165550101\"}");
        assertThat(input.from()).isEqualTo("Dr. FAKE");
        assertThat(input.method()).isEqualTo("send");
        assertThat(input.nativeCopies()).isEmpty();
        assertThat(input.note()).isEqualTo("   ");
        assertThat(input.recipient()).isEqualTo("FAKE Specialist");
        assertThat(input.recipientFaxNumber()).isEqualTo("4165550199");
        assertThat(input.reqIdAlias()).isNull();
        assertThat(input.requestId()).isEqualTo("1001");
        assertThat(input.senderFaxNumber()).isEqualTo("4165550100");
        assertThat(input.sendersPhone()).isEqualTo("4165550102");
        assertThat(input.transType()).isEqualTo("3");
        assertThat(input.effectiveCoverNote()).isEqualTo("  Line 1\nLine 2  ");
    }

    @Test
    void shouldFallbackRequestIdToReqIdAndPreferNonBlankNote_whenPopulated() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/ConsultationFormFax");
        request.setParameter("reqId", " 777 ");
        request.setParameter("senderFaxNumber", " 4165550111 ");
        request.setParameter("sendersFax", " 4165550999 ");
        request.setParameter("note", "Urgent review requested");
        request.setParameter("comments", "Fallback comment");

        ConsultationFaxSubmissionInput input = ConsultationFaxSubmissionInput.fromRequest(request);

        assertThat(input.reqIdAlias()).isEqualTo(" 777 ");
        assertThat(input.requestId()).isEqualTo("777");
        assertThat(input.senderFaxNumber()).isEqualTo("4165550111");
        assertThat(input.effectiveCoverNote()).isEqualTo("Urgent review requested");
    }

    @Test
    void shouldFailClosedWithoutFallbackToSendersFax_whenPrimarySenderFaxParameterPresentAsBlank() {
        MockHttpServletRequest emptyPrimary = new MockHttpServletRequest("POST", "/ConsultationFormFax");
        emptyPrimary.setParameter("senderFaxNumber", "");
        emptyPrimary.setParameter("sendersFax", "416-555-0100");
        assertThat(ConsultationFaxSubmissionInput.fromRequest(emptyPrimary).senderFaxNumber()).isEmpty();

        MockHttpServletRequest whitespacePrimary = new MockHttpServletRequest("POST", "/ConsultationFormFax");
        whitespacePrimary.setParameter("senderFaxNumber", "   ");
        whitespacePrimary.setParameter("sendersFax", "416-555-0100");
        assertThat(ConsultationFaxSubmissionInput.fromRequest(whitespacePrimary).senderFaxNumber()).isEmpty();

        MockHttpServletRequest absentPrimary = new MockHttpServletRequest("POST", "/ConsultationFormFax");
        absentPrimary.setParameter("sendersFax", "416-555-0100");
        assertThat(ConsultationFaxSubmissionInput.fromRequest(absentPrimary).senderFaxNumber())
                .isEqualTo("416-555-0100");
    }

    @Test
    void shouldDefensivelyCopyCollectionsAndRedactPhiInToString() {
        List<String> mutableFragments = new ArrayList<>(List.of("fragment-1"));
        List<FaxRecipient> mutableCopies = new ArrayList<>(List.of(new FaxRecipient("FAKE Copy", "4165550155")));

        ConsultationFaxSubmissionInput input = new ConsultationFaxSubmissionInput(
                "Sensitive clinical comment",
                true,
                "987654",
                mutableFragments,
                "Dr. FAKE Sender",
                "send",
                mutableCopies,
                "Sensitive cover note",
                "Dr. FAKE Receiver",
                "4165550188",
                "555",
                "555",
                "4165550177",
                "4165550166",
                "3");

        mutableFragments.add("fragment-2");
        mutableCopies.clear();

        assertThat(input.faxRecipientFragments()).containsExactly("fragment-1");
        assertThat(input.nativeCopies()).hasSize(1);
        assertThatThrownBy(() -> input.faxRecipientFragments().add("mutated"))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> input.nativeCopies().clear())
                .isInstanceOf(UnsupportedOperationException.class);

        String rendered = input.toString();
        assertThat(rendered).isEqualTo("ConsultationFaxSubmissionInput[protected]");
        assertThat(rendered).doesNotContain("987654", "4165550188", "Sensitive", "FAKE");

        ConsultationFaxSubmissionInput nullCollections = new ConsultationFaxSubmissionInput(
                null, false, "", null, "", "", null, null, "", "", null, "", "", "", "");
        assertThat(nullCollections.faxRecipientFragments()).isEmpty();
        assertThat(nullCollections.nativeCopies()).isEmpty();
        assertThat(nullCollections.effectiveCoverNote()).isEmpty();
    }
}
