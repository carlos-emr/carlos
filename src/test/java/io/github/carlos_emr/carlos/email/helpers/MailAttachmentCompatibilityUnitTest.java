/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.email.helpers;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import jakarta.xml.soap.MessageFactory;
import jakarta.xml.soap.SOAPConstants;

import org.apache.wss4j.common.util.AttachmentUtils;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** SOAP consumers of Jakarta Mail must keep their wire formats when the SMTP provider changes. */
@Tag("unit")
class MailAttachmentCompatibilityUnitTest {
    @ParameterizedTest
    @ValueSource(strings = {SOAPConstants.SOAP_1_1_PROTOCOL, SOAPConstants.SOAP_1_2_PROTOCOL})
    void shouldPreserveBinaryAttachment_whenSaajReadsMultipart(String protocol) throws Exception {
        byte[] content = {0, 1, 13, 10, 46, -1, 0, -128};
        var factory = MessageFactory.newInstance(protocol);
        var request = factory.createMessage();
        request.getSOAPBody().addChildElement("document", "m", "urn:synthetic");
        var part = request.createAttachmentPart();
        part.setContentId("<document@example.invalid>");
        part.setRawContentBytes(content, 0, content.length, "application/octet-stream");
        request.addAttachmentPart(part);
        request.saveChanges();
        var wire = new ByteArrayOutputStream();
        request.writeTo(wire);
        var received = factory.createMessage(request.getMimeHeaders(), new ByteArrayInputStream(wire.toByteArray()));
        assertThat(received.countAttachments()).isOne();
        assertThat(received.getAttachments().next().getRawContentBytes()).isEqualTo(content);
    }

    @Test
    void shouldKeepCanonicalHeaderBytes_whenSigningAttachments() throws Exception {
        var wire = new ByteArrayOutputStream();
        AttachmentUtils.canonizeMimeHeaders(wire, Map.of(
                "Content-ID", "<document@example.invalid>",
                "Content-Type", "Application/Octet-Stream",
                "Content-Description", "=?UTF-8?B?UsOpc3Vtw6k=?="));
        assertThat(wire.toString(StandardCharsets.UTF_8)).isEqualTo(
                "Content-Description:Résumé\r\nContent-ID:<document@example.invalid>\r\n"
                        + "Content-Type:Application/Octet-Stream\r\n");
    }
}
