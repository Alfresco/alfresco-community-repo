/*
 * #%L
 * Alfresco Repository
 * %%
 * Copyright (C) 2005 - 2025 Alfresco Software Limited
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

import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Map;
import java.util.Vector;
import java.util.function.Supplier;
import jakarta.servlet.http.HttpServletRequest;

import com.nimbusds.openid.connect.sdk.claims.PersonClaims;
import junit.framework.TestCase;
import org.mockito.Mockito;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;

import org.alfresco.repo.lock.JobLockService;
import org.alfresco.repo.security.authentication.AuthenticationException;
import org.alfresco.repo.security.authentication.identityservice.IdentityServiceFacade.DecodedAccessToken;
import org.alfresco.repo.security.authentication.identityservice.IdentityServiceFacade.TokenDecodingException;
import org.alfresco.repo.transaction.RetryingTransactionHelper;
import org.alfresco.repo.transaction.RetryingTransactionHelper.RetryingTransactionCallback;
import org.alfresco.service.cmr.security.PersonService;
import org.alfresco.service.transaction.TransactionService;

/**
 * Tests the Identity Service based authentication subsystem.
 * 
 * @author Gavin Cornwell
 */
public class IdentityServiceRemoteUserMapperTest extends TestCase
{
    private static final String AUTHORIZATION_HEADER = "Authorization";
    private static final String BEARER_PREFIX = "Bearer ";

    public void testValidToken()
    {
        final IdentityServiceRemoteUserMapper mapper = givenMapper(Map.of("VaLiD-ToKeN", () -> "johny"));

        HttpServletRequest mockRequest = createMockTokenRequest("VaLiD-ToKeN");

        final String user = mapper.getRemoteUser(mockRequest);
        assertEquals("johny", user);
    }

    public void testWrongTokenWithSilentValidation()
    {
        final IdentityServiceRemoteUserMapper mapper = givenMapper(Map.of("WrOnG-ToKeN", () -> {
            throw new TokenDecodingException("Expected ");
        }));
        mapper.setValidationFailureSilent(true);

        HttpServletRequest mockRequest = createMockTokenRequest("WrOnG-ToKeN");

        final String user = mapper.getRemoteUser(mockRequest);
        assertNull(user);
    }

    public void testWrongTokenWithoutSilentValidation()
    {
        final IdentityServiceRemoteUserMapper mapper = givenMapper(Map.of("WrOnG-ToKeN", () -> {
            throw new TokenDecodingException("Expected");
        }));
        mapper.setValidationFailureSilent(false);

        HttpServletRequest mockRequest = createMockTokenRequest("WrOnG-ToKeN");

        assertThatExceptionOfType(AuthenticationException.class)
                .isThrownBy(() -> mapper.getRemoteUser(mockRequest))
                .havingCause().withNoCause().withMessage("Expected");
    }

    private IdentityServiceRemoteUserMapper givenMapper(Map<String, Supplier<String>> tokenToUser)
    {
        final TransactionService transactionService = mock(TransactionService.class);
        final IdentityServiceFacade facade = mock(IdentityServiceFacade.class, Mockito.RETURNS_DEEP_STUBS);
        final PersonService personService = mock(PersonService.class);
        final IdentityServiceConfig identityServiceConfig = mock(IdentityServiceConfig.class);
        when(transactionService.isReadOnly()).thenReturn(true);
        RetryingTransactionHelper txnHelper = mock(RetryingTransactionHelper.class);
        when(transactionService.getRetryingTransactionHelper()).thenReturn(txnHelper);
        when(txnHelper.doInTransaction(any(), eq(true), eq(true)))
                .thenAnswer(i -> ((RetryingTransactionCallback<?>) i.getArgument(0)).execute());
        when(facade.decodeToken(anyString()))
                .thenAnswer(i -> new TestDecodedToken(tokenToUser.get(i.getArgument(0, String.class))));
        when(facade.getClientRegistration().getProviderDetails().getUserInfoEndpoint().getUserNameAttributeName())
                .thenReturn(PersonClaims.PREFERRED_USERNAME_CLAIM_NAME);

        when(personService.getUserIdentifier(anyString())).thenAnswer(i -> i.getArgument(0, String.class));

        final IdentityServiceJITProvisioningHandler jitProvisioning = new IdentityServiceJITProvisioningHandler(
                facade, personService, transactionService, identityServiceConfig, mock(JobLockService.class));

        final IdentityServiceRemoteUserMapper mapper = new IdentityServiceRemoteUserMapper();
        mapper.setJitProvisioningHandler(jitProvisioning);
        mapper.setActive(true);
        mapper.setBearerTokenResolver(new DefaultBearerTokenResolver());

        return mapper;
    }

    /**
     * Utility method for creating a mocked Servlet request with a token.
     * 
     * @param token
     *            The token to add to the Authorization header
     * @return The mocked request object
     */
    private HttpServletRequest createMockTokenRequest(String token)
    {
        // Mock a request with the token in the Authorization header (if supplied)
        HttpServletRequest mockRequest = mock(HttpServletRequest.class);

        Vector<String> authHeaderValues = new Vector<>(1);
        if (token != null)
        {
            authHeaderValues.add(BEARER_PREFIX + token);
        }

        when(mockRequest.getHeaders(AUTHORIZATION_HEADER))
                .thenReturn(authHeaderValues.elements());
        when(mockRequest.getHeader(AUTHORIZATION_HEADER))
                .thenReturn(authHeaderValues.isEmpty() ? null : authHeaderValues.get(0));

        return mockRequest;
    }

    private static class TestDecodedToken implements DecodedAccessToken
    {

        private final Supplier<String> usernameSupplier;

        public TestDecodedToken(Supplier<String> usernameSupplier)
        {

            this.usernameSupplier = usernameSupplier;
        }

        @Override
        public String getTokenValue()
        {
            return "TEST";
        }

        @Override
        public Instant getExpiresAt()
        {
            return Instant.now();
        }

        @Override
        public Object getClaim(String claim)
        {
            return PersonClaims.PREFERRED_USERNAME_CLAIM_NAME.equals(claim) ? usernameSupplier.get() : null;
        }
    }
}
