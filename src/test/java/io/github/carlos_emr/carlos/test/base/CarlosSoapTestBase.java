/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.test.base;

import com.sun.xml.ws.api.BindingID;
import com.sun.xml.ws.api.message.Packet;
import com.sun.xml.ws.api.server.Container;
import com.sun.xml.ws.api.server.Invoker;
import com.sun.xml.ws.api.server.WSEndpoint;
import com.sun.xml.ws.client.sei.StubHandler;
import com.sun.xml.ws.model.AbstractSEIModelImpl;
import com.sun.xml.ws.model.JavaMethodImpl;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.AbstractWs;
import io.github.carlos_emr.carlos.webserv.SoapServlet;
import io.github.carlos_emr.carlos.webserv.SoapRequestContext;
import jakarta.xml.ws.BindingProvider;
import jakarta.xml.ws.handler.MessageContext;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import org.aopalliance.intercept.MethodInterceptor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.when;

/** Same-thread Metro SOAP dispatch with a pre-authenticated servlet request for business fixtures. */
@Tag("endpoint")
@Tag("soap")
public abstract class CarlosSoapTestBase extends CarlosUnitTestBase {

    private WSEndpoint<?> endpoint;
    private Object service;
    private final String serviceAddress = "local://soap-" + UUID.randomUUID();
    private AutoCloseable mockitoCloseable;
    private final Set<String> requestHeaderNames = new HashSet<>();

    @Mock
    protected LoggedInInfo mockLoggedInInfo;

    /**
     * The MockHttpServletRequest used by the endpoint. Tests can
     * configure additional attributes on this object before making requests.
     */
    protected MockHttpServletRequest mockServletRequest;

    /**
     * Returns the SOAP service implementation bean to publish.
     *
     * @return the {@code @WebService} annotated service instance
     */
    protected abstract Object getServiceBean();

    /**
     * Returns the service interface or implementation class for the JAX-WS
     * endpoint. This is used by both the server factory and client proxy factory.
     *
     * @return the {@code @WebService} annotated class
     */
    protected abstract Class<?> getServiceInterface();

    /**
     * Returns the local transport address for the test server. Override to
     * customize (e.g., to avoid address conflicts in parallel tests).
     *
     * @return a local transport address unique to this test instance
     */
    protected String getServiceAddress() {
        return serviceAddress;
    }

    /** Registers the persisted metadata lookups for an unfiled document fixture. */
    protected DocumentDao unfiledDocumentFixtures() {
        createAndRegisterMock(CtlDocumentDao.class);
        createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(QueueDocumentLinkDao.class);
        return createAndRegisterMock(DocumentDao.class);
    }

    @BeforeEach
    void setUpSoapEndpoint() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);

        mockServletRequest = new MockHttpServletRequest();
        MockHttpSession mockSession = new MockHttpSession();
        mockServletRequest.setSession(mockSession);

        LoggedInInfo.setLoggedInInfoIntoRequest(mockServletRequest, mockLoggedInInfo);
        LoggedInInfo.setLoggedInInfoIntoSession(mockSession, mockLoggedInInfo);

        // Wire-contract fixtures use an authorized caller. Authorization tests can register their own policy.
        SecurityInfoManager policy = createAndRegisterMock(SecurityInfoManager.class);
        when(policy.hasPrivilege(same(mockLoggedInInfo), anyString(), anyString(), nullable(String.class)))
            .thenReturn(true);
        when(policy.hasPrivilegeOrThrow(same(mockLoggedInInfo), anyString(), anyString(), nullable(String.class)))
            .thenReturn(true);
        when(policy.hasPrivilegeReadOnly(same(mockLoggedInInfo), anyString(), anyString(), nullable(String.class)))
            .thenReturn(true);
        when(policy.hasPrivilegeReadOnlyOrThrow(same(mockLoggedInInfo), anyString(), anyString(), nullable(String.class)))
            .thenReturn(true);
        when(policy.isAllowedAccessToPatientRecord(same(mockLoggedInInfo), anyInt())).thenReturn(true);

        Object published = getServiceBean();
        this.service = published;
        if (published instanceof AbstractWs
                && org.springframework.test.util.ReflectionTestUtils.getField(published, "securityInfoManager") == null) {
            injectDependency(published, "securityInfoManager", policy);
        }
        var invoker = new Invoker() {
            @Override public void start(com.sun.xml.ws.api.server.WSWebServiceContext context, WSEndpoint owner) { }

            @Override public Object invoke(Packet request, Method method, Object... args)
                    throws InvocationTargetException, IllegalAccessException {
                return method.invoke(published, args);
            }
        };
        endpoint = WSEndpoint.create(getServiceInterface(), false, invoker, null, null, Container.NONE,
                BindingID.SOAP11_HTTP.createBinding(), null, List.of(), null, true);
    }

    /**
     * Grants only the named objects and operation, and re-injects the resulting policy into
     * the published {@link AbstractWs} service because {@code AbstractWs} holds its checker in a field.
     *
     * @param operation String privilege operation such as {@code r} or {@code w}
     * @param securityObjects String security object names to grant
     * @return SecurityInfoManager the newly registered authorization mock
     */
    @Override
    protected SecurityInfoManager authorizeEndpoint(String operation, String... securityObjects) {
        SecurityInfoManager security = super.authorizeEndpoint(operation, securityObjects);
        if (service instanceof AbstractWs) {
            injectDependency(service, "securityInfoManager", security);
        }
        return security;
    }

    @AfterEach
    void tearDownSoapEndpoint() throws Exception {
        try {
            if (endpoint != null) endpoint.dispose();
        } finally {
            service = null;
            if (mockitoCloseable != null) mockitoCloseable.close();
        }
    }

    /** Metro generates interface clients. Adapt our concrete fixture classes to its client bridge. */
    protected <T> T createClient(Class<T> serviceClass) {
        var model = (AbstractSEIModelImpl) endpoint.getSEIModel();
        var binding = model.getDatabinding();
        var proxy = new ProxyFactory();
        if (serviceClass.isInterface()) {
            proxy.addInterface(serviceClass);
        } else {
            proxy.setTargetClass(serviceClass);
            proxy.setProxyTargetClass(true);
        }
        proxy.addInterface(BindingProvider.class);
        Map<String, Object> request = new HashMap<>();
        request.put(BindingProvider.ENDPOINT_ADDRESS_PROPERTY, getServiceAddress());
        Map<String, Object> response = new HashMap<>();
        proxy.addAdvice((MethodInterceptor) invocation -> {
            Method method = invocation.getMethod();
            if (method.getName().equals("getRequestContext")) return request;
            if (method.getName().equals("getResponseContext")) return response;
            Method serviceMethod = getServiceInterface().getMethod(method.getName(), method.getParameterTypes());
            var operation = (JavaMethodImpl) model.getJavaMethod(serviceMethod);
            var stub = new StubHandler(operation, binding.getMessageContextFactory());
            var call = binding.createJavaCallInfo(serviceMethod, invocation.getArguments());
            var packet = stub.createRequestPacket(call);
            var result = new MockHttpServletResponse();
            applyHeaders(request.get(MessageContext.HTTP_REQUEST_HEADERS));
            var context = new SoapRequestContext(mockServletRequest, result);
            context.selectProfile();
            var reply = SoapRequestContext.bind(context).call(() ->
                    endpoint.createPipeHead().process(packet, null, null));
            SoapServlet.responseHeaders(context);
            Map<String, List<String>> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            result.getHeaderNames().forEach(name -> headers.put(name, result.getHeaders(name)));
            response.put(MessageContext.HTTP_RESPONSE_HEADERS, headers);
            stub.readResponse(reply, call);
            if (call.getException() != null) throw call.getException();
            return call.getReturnValue();
        });
        return serviceClass.cast(proxy.getProxy());
    }

    private void applyHeaders(Object supplied) {
        requestHeaderNames.forEach(mockServletRequest::removeHeader);
        requestHeaderNames.clear();
        if (supplied instanceof Map<?, ?> headers) {
            headers.forEach((key, value) -> {
                requestHeaderNames.add(key.toString());
                mockServletRequest.removeHeader(key.toString());
                ((List<?>) value).forEach(item -> mockServletRequest.addHeader(key.toString(), item));
            });
        }
    }
}
