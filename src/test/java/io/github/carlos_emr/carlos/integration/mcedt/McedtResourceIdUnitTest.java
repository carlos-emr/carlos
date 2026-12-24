/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.mcedt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.io.StringReader;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.CarlosExceptionMappingInterceptor;
import io.github.carlos_emr.carlos.test.logging.LogCapture;

import org.apache.struts2.ActionInvocation;
import org.apache.struts2.ActionProxy;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.config.entities.ActionConfig;
import org.apache.struts2.config.entities.ExceptionMappingConfig;
import org.apache.struts2.util.ValueStack;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

/**
 * Pins how MCEDT reads posted resource ids and how a malformed one is answered.
 *
 * <p>{@link ActionUtils#getResourceIds} keeps ids larger than an {@code int} intact and refuses
 * anything but ASCII digits with {@link McedtResourceIdException}. The {@code integration} Struts
 * package maps that exception to an HTTP 400 result, and the CARLOS exception interceptor treats it
 * as a handled condition: no 500 status, one log line naming only the exception type.</p>
 *
 * @since 2026-12-10
 */
@DisplayName("MCEDT resource id parsing and its HTTP 400 answer")
@Tag("unit")
@Tag("fast")
class McedtResourceIdUnitTest {

    private static final Path STRUTS_INTEGRATION =
            Path.of("src", "main", "webapp", "WEB-INF", "classes", "struts-integration.xml");

    @Test
    @DisplayName("should return no ids when the request posts none")
    void shouldReturnNoIds_whenNoneArePosted() {
        assertThat(ActionUtils.getResourceIds(new MockHttpServletRequest())).isEmpty();
    }

    @Test
    @DisplayName("should keep every posted id in order, including ids larger than an int or a long")
    void shouldKeepEveryId_inRequestOrder() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("resourceId", "57", "3000000000", "007", "123456789012345678901234567890");

        assertThat(ActionUtils.getResourceIds(request)).containsExactly(
                BigInteger.valueOf(57),
                new BigInteger("3000000000"),
                BigInteger.valueOf(7),
                new BigInteger("123456789012345678901234567890"));
    }

    @ParameterizedTest(name = "[{index}] \"{0}\"")
    @ValueSource(strings = {"", " ", "abc", "12abc", " 12", "12 ", "-1", "+1", "1.0", "1e3", "0x1F",
            "١٢", "12\n"})
    @DisplayName("should refuse a posted id that is not plain ASCII digits, without repeating it")
    void shouldRefuseTheId_whenItIsNotAWholeNumber(String posted) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("resourceId", "12", posted);

        assertThatThrownBy(() -> ActionUtils.getResourceIds(request))
                .isInstanceOf(McedtResourceIdException.class)
                .hasMessage("MCEDT resource id must be a whole number")
                .hasNoCause();
    }

    @Test
    @DisplayName("should refuse a missing value among the posted ids rather than fail with a null pointer")
    void shouldRefuseTheId_whenTheRequestReportsANullValue() {
        // Tomcat never reports a null element, but a wrapped or test request can.
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getParameterValues("resourceId")).thenReturn(new String[] {"12", null});

        assertThatThrownBy(() -> ActionUtils.getResourceIds(request))
                .isInstanceOf(McedtResourceIdException.class)
                .hasMessage("MCEDT resource id must be a whole number")
                .hasNoCause();
    }

    @Test
    @DisplayName("should map the refusal to an httpheader result that sends 400 in the integration package")
    void shouldMapTheRefusal_toA400Result() throws Exception {
        Element pkg = integrationPackage();

        String result = mappedResult(pkg, McedtResourceIdException.class.getName());
        assertThat(result).as("integration package maps McedtResourceIdException").isNotNull();

        Element globalResult = children(pkg, "global-results", "result").stream()
                .filter(r -> result.equals(r.getAttribute("name")))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no global result named " + result));
        assertThat(globalResult.getAttribute("type")).isEqualTo("httpheader");
        NodeList params = globalResult.getElementsByTagName("param");
        assertThat(params.getLength()).isEqualTo(1);
        Element error = (Element) params.item(0);
        assertThat(error.getAttribute("name")).isEqualTo("error");
        assertThat(error.getTextContent().trim()).isEqualTo("400");
    }

    @Test
    @DisplayName("should answer the mapped result without a 500 and log only the exception type")
    void shouldAnswerTheMappedResult_withoutA500() throws Exception {
        String result = mappedResult(integrationPackage(), McedtResourceIdException.class.getName());
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos/mcedt/mcedt");
        request.setParameter("resourceId", "secret-looking-value");
        MockHttpServletResponse response = new MockHttpServletResponse();

        ActionConfig config = new ActionConfig.Builder("integration", "mcedt/mcedt", Resource2Action.class.getName())
                .addExceptionMapping(new ExceptionMappingConfig.Builder(
                        "mcedt", McedtResourceIdException.class.getName(), result).build())
                .addExceptionMapping(new ExceptionMappingConfig.Builder(
                        "security", SecurityException.class.getName(), "securityError").build())
                .build();
        ActionProxy proxy = mock(ActionProxy.class);
        when(proxy.getConfig()).thenReturn(config);
        ActionInvocation invocation = mock(ActionInvocation.class);
        ValueStack stack = mock(ValueStack.class);
        when(invocation.getProxy()).thenReturn(proxy);
        when(invocation.getStack()).thenReturn(stack);
        when(invocation.invoke()).thenAnswer(call -> {
            ActionUtils.getResourceIds(request);
            return "success";
        });

        String answered;
        List<String> messages;
        try (MockedStatic<ServletActionContext> context = mockStatic(ServletActionContext.class);
             LogCapture logCapture = LogCapture.forLogger(CarlosExceptionMappingInterceptor.class)) {
            context.when(ServletActionContext::getRequest).thenReturn(request);
            context.when(ServletActionContext::getResponse).thenReturn(response);
            answered = new CarlosExceptionMappingInterceptor().intercept(invocation);
            messages = logCapture.messages();
        }

        assertThat(answered).isEqualTo(result);
        // The interceptor sets 500 only for the catch-all "error" result; the httpheader result sends the 400.
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(messages).hasSize(1);
        assertThat(messages.get(0))
                .contains(McedtResourceIdException.class.getName())
                .doesNotContain("secret-looking-value");
    }

    private static String mappedResult(Element pkg, String exceptionClass) {
        return children(pkg, "global-exception-mappings", "exception-mapping").stream()
                .filter(m -> exceptionClass.equals(m.getAttribute("exception")))
                .map(m -> m.getAttribute("result"))
                .findFirst()
                .orElse(null);
    }

    private static Element integrationPackage() throws Exception {
        NodeList packages = parse(STRUTS_INTEGRATION).getElementsByTagName("package");
        for (int i = 0; i < packages.getLength(); i++) {
            Element pkg = (Element) packages.item(i);
            if ("integration".equals(pkg.getAttribute("name"))) {
                return pkg;
            }
        }
        throw new AssertionError("struts-integration.xml has no integration package");
    }

    /** The {@code child} elements of the package's own {@code block} element (not of nested actions). */
    private static List<Element> children(Element pkg, String block, String child) {
        List<Element> out = new ArrayList<>();
        for (Node n = pkg.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element e && block.equals(e.getTagName())) {
                NodeList items = e.getElementsByTagName(child);
                for (int i = 0; i < items.getLength(); i++) {
                    out.add((Element) items.item(i));
                }
            }
        }
        return out;
    }

    private static Document parse(Path configPath) throws Exception {
        DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
        dbf.setValidating(false);
        dbf.setNamespaceAware(false);
        dbf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        dbf.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        dbf.setFeature("http://xml.org/sax/features/external-general-entities", false);
        dbf.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        // Struts config files declare a DOCTYPE; the resolver returns an empty local source so
        // parsing never touches the network.
        dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", false);
        dbf.setXIncludeAware(false);
        dbf.setExpandEntityReferences(false);
        DocumentBuilder db = dbf.newDocumentBuilder();
        db.setEntityResolver((publicId, systemId) -> new InputSource(new StringReader("")));
        try (var in = Files.newInputStream(configPath)) {
            return db.parse(in);
        }
    }
}
