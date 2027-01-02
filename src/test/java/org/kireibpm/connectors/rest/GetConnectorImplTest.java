/**
 * Copyright (C) 2022 BonitaSoft S.A.
 * BonitaSoft, 32 rue Gustave Eiffel - 38000 Grenoble
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 2.0 of the License, or
 * (at your option) any later version.
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.kireibpm.connectors.rest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.kireibpm.connectors.rest.model.HTTPMethod;
import org.junit.Test;

public class GetConnectorImplTest {

    @Test
    public void testGetMethod() throws Exception {
        assertEquals(HTTPMethod.GET.name(), new GetConnectorImpl().getMethod());
        assertFalse(new GetConnectorImpl().hasBody());
    }

    @Test
    public void migrated_descriptors_reference_the_matching_kirei_implementation() throws Exception {
        Map<String, Class<?>> connectors = Map.of(
                "kireibpm-rest-get", GetConnectorImpl.class,
                "kireibpm-rest-post", PostConnectorImpl.class,
                "kireibpm-rest-put", PutConnectorImpl.class,
                "kireibpm-rest-delete", DeleteConnectorImpl.class,
                "kireibpm-rest-head", HeadConnectorImpl.class,
                "kireibpm-rest-patch", PatchConnectorImpl.class,
                "kireibpm-rest-file-post", PostConnectorImpl.class,
                "kireibpm-rest-file-put", PutConnectorImpl.class,
                "kireibpm-oauth-auth", Oauth2ConnectorImpl.class);
        for (var connector : connectors.entrySet()) {
            String id = connector.getKey();
            try (InputStream descriptor = getClass().getResourceAsStream("/" + id + ".impl");
                    InputStream definition = getClass().getResourceAsStream("/" + id + ".def")) {
                assertNotNull(descriptor);
                assertNotNull(definition);
                String xml = new String(descriptor.readAllBytes(), StandardCharsets.UTF_8);
                String definitionXml = new String(definition.readAllBytes(), StandardCharsets.UTF_8);
                assertTrue(definitionXml.contains("<id>" + id + "</id>"));
                String version = definitionXml.split("<version>", 2)[1].split("</version>", 2)[0];
                assertFalse(version.contains("${"));
                assertTrue(xml.contains("<definitionId>" + id + "</definitionId>"));
                assertTrue(xml.contains("<definitionVersion>" + version + "</definitionVersion>"));
                assertTrue(xml.contains("<implementationId>" + id + "-impl</implementationId>"));
                assertTrue(xml.contains("<implementationClassname>" + connector.getValue().getName()
                        + "</implementationClassname>"));
                assertFalse(xml.contains("${"));
            }
        }
    }

}
