/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/**
 * The {@code mailSender} bean must give up on a mail server that accepts the connection and then
 * says nothing: the ONE ID clean-up sends its notices through this bean on its only thread. Jakarta
 * Mail waits without limit unless the limit is set under the name of the protocol in use.
 */
@Tag("unit")
@DisplayName("Time limits of the shared mail sender")
class MailSenderTimeLimitUnitTest {

    @ParameterizedTest(name = "email.protocol={0}")
    @ValueSource(strings = {"smtp", "smtps"})
    @DisplayName("should give up when the mail server accepts the connection and stays silent")
    void shouldGiveUp_whenTheMailServerStaysSilent(String protocol) throws Exception {
        try (ServerSocket silent = new ServerSocket(0, 5, InetAddress.getLoopbackAddress());
             GenericApplicationContext context = new GenericApplicationContext()) {
            JavaMailSenderImpl mailSender = shippedMailSender(context, protocol, silent.getLocalPort());
            Properties limits = mailSender.getJavaMailProperties();
            for (String limit : new String[] {"connectiontimeout", "timeout", "writetimeout"}) {
                assertThat(limits.getProperty("mail." + protocol + "." + limit)).as(limit).isEqualTo("30000");
                // The test does not wait for the shipped half minute.
                limits.setProperty("mail." + protocol + "." + limit, "200");
            }
            SimpleMailMessage notice = new SimpleMailMessage();
            notice.setFrom("fake.clinic@example.invalid");
            notice.setTo("fake.clinician@example.invalid");
            notice.setText("FAKE notice");

            assertTimeoutPreemptively(Duration.ofSeconds(10), () ->
                    assertThatThrownBy(() -> mailSender.send(notice)).isInstanceOf(MailException.class));
        }
    }

    private static JavaMailSenderImpl shippedMailSender(
            GenericApplicationContext context, String protocol, int port) throws Exception {
        Properties settings = new Properties();
        settings.setProperty("email.host", InetAddress.getLoopbackAddress().getHostAddress());
        settings.setProperty("email.port", String.valueOf(port));
        settings.setProperty("email.protocol", protocol);
        settings.setProperty("email.username", "fake-user");
        settings.setProperty("email.password", "fake-password");
        PropertySourcesPlaceholderConfigurer placeholders = new PropertySourcesPlaceholderConfigurer();
        placeholders.setProperties(settings);
        context.addBeanFactoryPostProcessor(placeholders);
        new XmlBeanDefinitionReader(context).registerBeanDefinitions(mailSenderDefinition(), null);
        context.refresh();
        return context.getBean("mailSender", JavaMailSenderImpl.class);
    }

    /** The shipped file with every other element taken out. */
    private static Document mailSenderDefinition() throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newDefaultInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        Document document;
        try (InputStream input = MailSenderTimeLimitUnitTest.class.getResourceAsStream("/applicationContext.xml")) {
            document = factory.newDocumentBuilder().parse(input);
        }
        Element root = document.getDocumentElement();
        for (Node child = root.getFirstChild(); child != null;) {
            Node next = child.getNextSibling();
            if (!(child instanceof Element element) || !"mailSender".equals(element.getAttribute("id"))) {
                root.removeChild(child);
            }
            child = next;
        }
        return document;
    }
}
