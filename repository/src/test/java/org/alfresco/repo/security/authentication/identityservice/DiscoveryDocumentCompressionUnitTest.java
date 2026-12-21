/*
 * #%L
 * Alfresco Repository
 * %%
 * Copyright (C) 2005 - 2026 Alfresco Software Limited
 * %%
 * This file is part of the Alfresco software.
 * If the software was purchased under a paid Alfresco license, the terms of
 * the paid license agreement will prevail.  Otherwise, the software is
 * provided under the following open source license terms:
 *
 * Alfresco is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Alfresco is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Alfresco. If not, see <http://www.gnu.org/licenses/>.
 * #L%
 */
package org.alfresco.repo.security.authentication.identityservice;

import static java.nio.charset.StandardCharsets.UTF_8;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.zip.GZIPOutputStream;

import com.nimbusds.openid.connect.sdk.op.OIDCProviderMetadata;
import com.sun.net.httpserver.HttpServer;
import org.apache.hc.client5.http.classic.HttpClient;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.http.RequestEntity;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

import org.alfresco.repo.security.authentication.identityservice.IdentityServiceFacadeFactoryBean.CustomClientHttpRequestFactory;

@SuppressWarnings("PMD.AvoidAccessibilityAlteration")
public class DiscoveryDocumentCompressionUnitTest
{
    private static final String DISCOVERY_JSON = "{\"issuer\":\"http://localhost/realms/alfresco\","
            + "\"authorization_endpoint\":\"http://localhost/realms/alfresco/auth\","
            + "\"token_endpoint\":\"http://localhost/realms/alfresco/token\","
            + "\"jwks_uri\":\"http://localhost/realms/alfresco/certs\","
            + "\"subject_types_supported\":[\"public\"],"
            + "\"response_types_supported\":[\"code\"],"
            + "\"id_token_signing_alg_values_supported\":[\"RS256\"],"
            + "\"padding\":\"" + "x".repeat(2000) + "\"}";

    private HttpServer server;

    @Before
    public void startServer() throws IOException
    {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
    }

    @After
    public void stopServer()
    {
        server.stop(0);
    }

    @Test
    public void shouldReadFullGzipCompressedDiscoveryDocumentWithFixedContentLength() throws IOException
    {
        byte[] compressed = gzip(DISCOVERY_JSON.getBytes(UTF_8));
        serve(compressed, "gzip");

        String body = fetchDiscoveryDocument();

        assertThat(body).isEqualTo(DISCOVERY_JSON);
        assertThat(parse(body).getIssuer().getValue()).isEqualTo("http://localhost/realms/alfresco");
    }

    @Test
    public void shouldReadUncompressedDiscoveryDocument() throws IOException
    {
        serve(DISCOVERY_JSON.getBytes(UTF_8), null);

        String body = fetchDiscoveryDocument();

        assertThat(body).isEqualTo(DISCOVERY_JSON);
        assertThat(parse(body).getIssuer().getValue()).isEqualTo("http://localhost/realms/alfresco");
    }

    private void serve(byte[] payload, String contentEncoding)
    {
        server.createContext("/.well-known/openid-configuration", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            if (contentEncoding != null)
            {
                exchange.getResponseHeaders().add("Content-Encoding", contentEncoding);
            }
            exchange.sendResponseHeaders(200, payload.length);
            try (OutputStream os = exchange.getResponseBody())
            {
                os.write(payload);
            }
        });
        server.start();
    }

    private String fetchDiscoveryDocument() throws IOException
    {
        IdentityServiceConfig config = mock(IdentityServiceConfig.class);
        when(config.getClientConnectionTimeout()).thenReturn(5000);
        when(config.getClientSocketTimeout()).thenReturn(5000);
        when(config.getConnectionPoolSize()).thenReturn(5);
        HttpClient httpClient = createHttpClient(config);
        ClientHttpRequestFactory requestFactory = new CustomClientHttpRequestFactory(httpClient);
        RestTemplate restTemplate = new RestTemplate(requestFactory);

        URI uri = URI.create("http://localhost:" + server.getAddress().getPort() + "/.well-known/openid-configuration");
        return restTemplate.exchange(RequestEntity.get(uri).build(), String.class).getBody();
    }

    private static HttpClient createHttpClient(IdentityServiceConfig config)
    {
        try
        {
            Class<?> providerClass = Class.forName(IdentityServiceFacadeFactoryBean.class.getName() + "$HttpClientProvider");
            Constructor<?> constructor = providerClass.getDeclaredConstructor(IdentityServiceConfig.class);
            constructor.setAccessible(true);
            Method createHttpClient = providerClass.getDeclaredMethod("createHttpClient");
            createHttpClient.setAccessible(true);
            return (HttpClient) createHttpClient.invoke(constructor.newInstance(config));
        }
        catch (ReflectiveOperationException e)
        {
            throw new IllegalStateException(e);
        }
    }

    private static OIDCProviderMetadata parse(String body)
    {
        try
        {
            return OIDCProviderMetadata.parse(body);
        }
        catch (Exception e)
        {
            throw new AssertionError("Failed to parse discovery document: " + e.getMessage(), e);
        }
    }

    private static byte[] gzip(byte[] data) throws IOException
    {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(bytes))
        {
            gz.write(data);
        }
        return bytes.toByteArray();
    }
}
