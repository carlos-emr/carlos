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
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.el.BeanELResolver;
import jakarta.el.CompositeELResolver;
import jakarta.el.ELContext;
import jakarta.el.ELResolver;
import jakarta.el.FunctionMapper;
import jakarta.el.PropertyNotFoundException;
import jakarta.el.RecordELResolver;
import jakarta.el.VariableMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The staff pages hand records to EL. Compiling a JSP does not check a property name, and EL reads a record only
 * through the method named like the property, so a name that looks right can fail the whole page when it renders.
 * This reads each page's own expressions and resolves them as a JSP does: the record resolver, then the bean
 * resolver. Each property must come out resolved. Both resolvers are needed because the test classpath carries
 * two {@code jakarta.el.RecordELResolver}s: the specification's refuses a name with no such method, while
 * Tomcat's returns nothing and leaves the property unresolved for the next resolver. A record resolver alone
 * would pass any name under Tomcat's.
 */
@Tag("unit")
@DisplayName("myCARLOS staff page expressions")
class PortalMyCarlosPageExpressionUnitTest {

    private static final Path PAGES = Path.of("src/main/webapp/WEB-INF/jsp/demographic");
    private static final Pattern EXPRESSION = Pattern.compile("\\$\\{[^}]*}");

    @Test
    void shouldResolveEveryStateProperty_onTheSendPage() throws IOException {
        for (var state : states()) {
            assertEveryPropertyResolves("mycarlosSend.jsp", "staffState", state);
        }
    }

    @Test
    void shouldResolveEveryStateProperty_onThePortalAccessPage() throws IOException {
        for (var state : states()) {
            assertEveryPropertyResolves("portalManage.jsp", "portalMyCarlosState", state);
        }
    }

    @Test
    void shouldResolveEveryDeviceAndDeliveryProperty_onTheSendPage() throws IOException {
        assertEveryPropertyResolves("mycarlosSend.jsp", "device",
                new PortalMyCarlosDeliveryApplicationService.Device("FAKE-key", "FAKE-fingerprint", Instant.EPOCH));
        assertEveryPropertyResolves("mycarlosSend.jsp", "row",
                new PortalMyCarlosDeliveryApplicationService.Delivery("FAKE-id", "FAKE-key", Instant.EPOCH, "waiting"));
    }

    @Test
    void shouldResolveEverySendingProperty_onTheSendPage() throws IOException {
        // A stop from the app, a stop from the portal, and a resume: each branch of the page's status line.
        for (var sending : List.of(
                new PortalMyCarlosDeliveryApplicationService.Sending(true, "device", Instant.EPOCH),
                new PortalMyCarlosDeliveryApplicationService.Sending(true, "patient", Instant.EPOCH),
                new PortalMyCarlosDeliveryApplicationService.Sending(false, "device", Instant.EPOCH))) {
            assertEveryPropertyResolves("mycarlosSend.jsp", "sending", sending);
        }
    }

    private static List<PortalMyCarlosReadiness.StaffState> states() {
        List<PortalMyCarlosReadiness.StaffState> states = new ArrayList<>();
        for (var kind : PortalMyCarlosReadiness.Kind.values()) {
            states.add(new PortalMyCarlosReadiness.StaffState(kind, null));
            states.add(new PortalMyCarlosReadiness.StaffState(kind, "switchOff"));
        }
        return states;
    }

    private static void assertEveryPropertyResolves(String page, String variable, Record value) throws IOException {
        Set<String> properties = new LinkedHashSet<>();
        var reference = Pattern.compile("(?<![\\w.])" + variable + "\\.([A-Za-z_]\\w*)");
        var expressions = EXPRESSION.matcher(Files.readString(PAGES.resolve(page), StandardCharsets.UTF_8));
        while (expressions.find()) {
            var reads = reference.matcher(expressions.group());
            while (reads.find()) properties.add(reads.group(1));
        }
        assertThat(properties).as("%s reads %s", page, variable).isNotEmpty();

        // As a JSP resolves a record: the record resolver first, then the bean resolver (read only).
        var resolver = new CompositeELResolver();
        resolver.add(new RecordELResolver());
        resolver.add(new BeanELResolver(true));
        var context = new ELContext() {
            @Override public ELResolver getELResolver() { return resolver; }
            @Override public FunctionMapper getFunctionMapper() { return null; }
            @Override public VariableMapper getVariableMapper() { return null; }
        };
        // A missing name throws PropertyNotFoundException (the specification's record resolver, or the bean
        // resolver after Tomcat's); a resolver that answered nothing would leave the property unresolved.
        for (String property : properties) {
            context.setPropertyResolved(false);
            resolver.getValue(context, value, property);
            assertThat(context.isPropertyResolved())
                    .as("%s: %s.%s is resolved", page, variable, property)
                    .isTrue();
        }

        // Named as EL reads a record: the record resolver ALONE resolves each property. Under Tomcat's
        // record resolver a getter-named method (isFromApp, getAtDate) is left unresolved and the bean
        // resolver above would still read it, so only this check catches the old names under either EL
        // (the specification's resolver throws PropertyNotFoundException instead).
        var recordOnly = new RecordELResolver();
        var strict = new ELContext() {
            @Override public ELResolver getELResolver() { return recordOnly; }
            @Override public FunctionMapper getFunctionMapper() { return null; }
            @Override public VariableMapper getVariableMapper() { return null; }
        };
        for (String property : properties) {
            strict.setPropertyResolved(false);
            try {
                recordOnly.getValue(strict, value, property);
            } catch (PropertyNotFoundException missing) {
                throw new AssertionError(page + ": " + variable + "." + property + " has no record method of that name", missing);
            }
            assertThat(strict.isPropertyResolved())
                    .as("%s: %s.%s is resolved by the record resolver alone", page, variable, property)
                    .isTrue();
        }
    }
}
