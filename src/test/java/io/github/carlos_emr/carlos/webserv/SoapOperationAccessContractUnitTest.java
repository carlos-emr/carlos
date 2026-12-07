/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 */

package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.jws.WebMethod;
import jakarta.jws.WebService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verifyNoInteractions;

/** Deny unprivileged callers before a listed SOAP operation can reach its dependencies. */
@Tag("unit")
class SoapOperationAccessContractUnitTest {

    private static final List<Class<? extends AbstractWs>> IN_SCOPE = List.of(
            LabUploadWs.class, MeasurementWs.class, AllergyWs.class, PreventionWs.class,
            PrescriptionWs.class, DocumentWs.class, ScheduleWs.class, BookingWs.class,
            ProgramWs.class, FacilityWs.class, ProviderWs.class, DemographicWs.class);

    private static final Map<String, String> EXEMPT = Map.of(
            "ProviderWs.getProviders", "AUTH-HIGH-14 directory scope",
            "ProviderWs.getProviders2", "AUTH-HIGH-14 directory scope",
            "FacilityWs.getDefaultFacility", "Pending FacilityService role policy",
            "FacilityWs.getDefaultFacilities", "Pending FacilityService role policy");

    static Stream<Method> guardedOperations() {
        return IN_SCOPE.stream()
                .filter(type -> type.isAnnotationPresent(WebService.class))
                .flatMap(type -> Arrays.stream(type.getDeclaredMethods()))
                .filter(method -> Modifier.isPublic(method.getModifiers()) && !Modifier.isStatic(method.getModifiers()))
                .filter(method -> {
                    WebMethod annotation = method.getAnnotation(WebMethod.class);
                    return annotation == null || !annotation.exclude();
                })
                .filter(method -> !EXEMPT.containsKey(method.getDeclaringClass().getSimpleName() + "." + method.getName()));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("guardedOperations")
    void shouldDenyBeforeTouchingDependencies_whenCallerHoldsNothing(Method operation) throws ReflectiveOperationException {
        Class<?> type = operation.getDeclaringClass();
        List<Object> dependencies = new ArrayList<>();
        Constructor<?> constructor = type.getConstructors()[0];
        Object[] injected = Arrays.stream(constructor.getParameterTypes()).map(dependency -> {
            Object value = mock(dependency);
            dependencies.add(value);
            return value;
        }).toArray();
        AbstractWs service = spy((AbstractWs) constructor.newInstance(injected));
        for (var field : type.getDeclaredFields()) {
            if (field.isAnnotationPresent(Autowired.class)) {
                Object value = mock(field.getType());
                field.setAccessible(true);
                field.set(service, value);
                dependencies.add(value);
            }
        }
        doReturn(mock(LoggedInInfo.class)).when(service).getLoggedInInfo();
        doReturn(mock(SecurityInfoManager.class)).when(service).getSecurityInfoManager();
        Object[] args = Arrays.stream(operation.getParameterTypes())
                .map(parameter -> Array.get(Array.newInstance(parameter, 1), 0))
                .toArray();

        try (var audit = mockStatic(LogAction.class)) {
            assertThatThrownBy(() -> {
                try {
                    operation.invoke(service, args);
                } catch (InvocationTargetException invocation) {
                    throw invocation.getCause();
                }
            }).isInstanceOf(SecurityException.class);
        }

        dependencies.forEach(dependency -> verifyNoInteractions(dependency));
    }
}
