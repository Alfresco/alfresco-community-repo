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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.MockitoAnnotations.initMocks;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import com.nimbusds.openid.connect.sdk.claims.PersonClaims;
import org.apache.commons.codec.digest.DigestUtils;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Answers;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionSynchronizationUtils;

import org.alfresco.repo.lock.JobLockService;
import org.alfresco.repo.lock.JobLockService.JobLockRefreshCallback;
import org.alfresco.repo.lock.LockAcquisitionException;
import org.alfresco.repo.security.authentication.AuthenticationUtil;
import org.alfresco.repo.security.authentication.identityservice.user.DecodedTokenUser;
import org.alfresco.repo.security.authentication.identityservice.user.OIDCUserInfo;
import org.alfresco.repo.security.authentication.identityservice.user.UserInfoAttrMapping;
import org.alfresco.repo.transaction.RetryingTransactionHelper;
import org.alfresco.repo.transaction.RetryingTransactionHelper.RetryingTransactionCallback;
import org.alfresco.service.cmr.security.PersonService;
import org.alfresco.service.namespace.QName;
import org.alfresco.service.transaction.TransactionService;

public class IdentityServiceJITProvisioningHandlerUnitTest
{

    @Mock
    private IdentityServiceFacade identityServiceFacade;

    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private ClientRegistration clientRegistration;

    @Mock
    private PersonService personService;

    @Mock
    private IdentityServiceFacade.DecodedAccessToken decodedAccessToken;

    @Mock
    private TransactionService transactionService;

    @Mock
    private IdentityServiceConfig identityServiceConfig;

    @Mock
    private JobLockService jobLockService;

    @Mock
    private RetryingTransactionHelper retryingTransactionHelper;

    @Mock
    private DecodedTokenUser decodedTokenUser;

    private IdentityServiceJITProvisioningHandler jitProvisioningHandler;

    private UserInfoAttrMapping expectedMapping;

    private static final String JWT_TOKEN = "myToken";
    private static final String LOCK_TOKEN = "lockToken";
    private static final String USERNAME = "johny123";
    private static final String FIRST_NAME = "John";
    private static final String LAST_NAME = "Doe";
    private static final String EMAIL = "johny123@email.com";

    public static final String USERNAME_CLAIM = "nickname";
    public static final String EMAIL_CLAIM = "email";
    public static final String FIRST_NAME_CLAIM = "given_name";
    public static final String LAST_NAME_CLAIM = "family_name";

    @Before
    public void setup()
    {
        initMocks(this);

        when(transactionService.isReadOnly()).thenReturn(false);
        when(transactionService.getRetryingTransactionHelper()).thenReturn(retryingTransactionHelper);
        when(retryingTransactionHelper.doInTransaction(any(), eq(true), eq(true))).thenAnswer(invocation -> ((RetryingTransactionCallback<?>) invocation.getArgument(0)).execute());
        when(retryingTransactionHelper.doInTransaction(any(), eq(false), eq(true))).thenAnswer(invocation -> executeWriteTransaction(invocation.getArgument(0)));
        when(jobLockService.getLock(any(), anyLong(), anyLong(), anyInt())).thenReturn(LOCK_TOKEN);
        when(identityServiceFacade.decodeToken(JWT_TOKEN)).thenReturn(decodedAccessToken);
        when(personService.createMissingPeople()).thenReturn(true);
        when(identityServiceFacade.getClientRegistration()).thenReturn(clientRegistration);
        when(clientRegistration.getProviderDetails().getUserInfoEndpoint().getUserNameAttributeName()).thenReturn(USERNAME_CLAIM);
        when(identityServiceConfig.getEmailAttribute()).thenReturn(EMAIL_CLAIM);
        when(identityServiceConfig.getFirstNameAttribute()).thenReturn(FIRST_NAME_CLAIM);
        when(identityServiceConfig.getLastNameAttribute()).thenReturn(LAST_NAME_CLAIM);
        expectedMapping = new UserInfoAttrMapping(USERNAME_CLAIM, FIRST_NAME_CLAIM, LAST_NAME_CLAIM, EMAIL_CLAIM);
        jitProvisioningHandler = new IdentityServiceJITProvisioningHandler(identityServiceFacade, personService, transactionService, identityServiceConfig, jobLockService);
    }

    private Object executeWriteTransaction(RetryingTransactionCallback<?> work) throws Throwable
    {
        TransactionSynchronizationManager.initSynchronization();
        int status = TransactionSynchronization.STATUS_ROLLED_BACK;
        try
        {
            Object result = work.execute();
            TransactionSynchronizationUtils.triggerBeforeCommit(false);
            status = TransactionSynchronization.STATUS_COMMITTED;
            return result;
        }
        finally
        {
            TransactionSynchronizationUtils.triggerAfterCompletion(status);
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    public void shouldExtractUserInfoForExistingUser()
    {
        when(clientRegistration.getProviderDetails().getUserInfoEndpoint().getUserNameAttributeName()).thenReturn(PersonClaims.PREFERRED_USERNAME_CLAIM_NAME);
        when(personService.personExists(USERNAME)).thenReturn(true);
        when(decodedAccessToken.getClaim(PersonClaims.PREFERRED_USERNAME_CLAIM_NAME)).thenReturn(USERNAME);

        jitProvisioningHandler = new IdentityServiceJITProvisioningHandler(identityServiceFacade, personService, transactionService, identityServiceConfig, jobLockService);
        Optional<OIDCUserInfo> result = jitProvisioningHandler.extractUserInfoAndCreateUserIfNeeded(
                JWT_TOKEN);

        assertTrue(result.isPresent());
        assertEquals(USERNAME, result.get().username());
        assertFalse(result.get().allFieldsNotEmpty());
        verify(identityServiceFacade, never()).getUserInfo(JWT_TOKEN, expectedMapping);
        verify(jobLockService, never()).getLock(any(), anyLong(), anyLong(), anyInt());
    }

    @Test
    public void shouldExtractUserInfoForExistingUserWithProviderPrincipalAttribute()
    {
        when(identityServiceConfig.getPrincipalAttribute()).thenReturn(USERNAME_CLAIM);
        when(personService.personExists(USERNAME)).thenReturn(true);
        when(decodedAccessToken.getClaim(USERNAME_CLAIM)).thenReturn(USERNAME);

        Optional<OIDCUserInfo> result = jitProvisioningHandler.extractUserInfoAndCreateUserIfNeeded(
                JWT_TOKEN);

        assertTrue(result.isPresent());
        assertEquals(USERNAME, result.get().username());
        assertFalse(result.get().allFieldsNotEmpty());
        verify(identityServiceFacade, never()).getUserInfo(JWT_TOKEN, expectedMapping);
    }

    @Test
    public void shouldExtractUserInfoFromAccessTokenAndCreateUser()
    {
        when(clientRegistration.getProviderDetails().getUserInfoEndpoint().getUserNameAttributeName()).thenReturn(PersonClaims.PREFERRED_USERNAME_CLAIM_NAME);
        when(personService.personExists(USERNAME)).thenReturn(false);
        when(decodedAccessToken.getClaim(PersonClaims.PREFERRED_USERNAME_CLAIM_NAME)).thenReturn(USERNAME);
        when(decodedAccessToken.getClaim(PersonClaims.GIVEN_NAME_CLAIM_NAME)).thenReturn(FIRST_NAME);
        when(decodedAccessToken.getClaim(PersonClaims.FAMILY_NAME_CLAIM_NAME)).thenReturn(LAST_NAME);
        when(decodedAccessToken.getClaim(PersonClaims.EMAIL_CLAIM_NAME)).thenReturn(EMAIL);

        jitProvisioningHandler = new IdentityServiceJITProvisioningHandler(identityServiceFacade, personService, transactionService, identityServiceConfig, jobLockService);
        Optional<OIDCUserInfo> result = jitProvisioningHandler.extractUserInfoAndCreateUserIfNeeded(
                JWT_TOKEN);

        assertTrue(result.isPresent());
        assertEquals(USERNAME, result.get().username());
        assertEquals(FIRST_NAME, result.get().firstName());
        assertEquals(LAST_NAME, result.get().lastName());
        assertEquals(EMAIL, result.get().email());
        assertTrue(result.get().allFieldsNotEmpty());
        verify(jobLockService).getLock(any(), anyLong(), anyLong(), anyInt());
        verify(personService).createPerson(any());
        verify(identityServiceFacade, never()).getUserInfo(JWT_TOKEN, expectedMapping);
    }

    @Test
    public void shouldNotCreateUserWhenCallerIsReadOnlyButSystemIsWritable()
    {
        String tokenUsername = USERNAME.toUpperCase(Locale.ROOT);
        when(transactionService.isReadOnly()).thenAnswer(invocation -> !AuthenticationUtil.isRunAsUserTheSystemUser());
        when(decodedAccessToken.getClaim(USERNAME_CLAIM)).thenReturn(tokenUsername);
        when(personService.getUserIdentifier(tokenUsername)).thenReturn(USERNAME);

        AuthenticationUtil.pushAuthentication();
        try
        {
            AuthenticationUtil.clearCurrentSecurityContext();
            Optional<OIDCUserInfo> result = jitProvisioningHandler.extractUserInfoAndCreateUserIfNeeded(JWT_TOKEN);

            assertTrue(result.isPresent());
            assertEquals(USERNAME, result.get().username());
            verify(personService).getUserIdentifier(tokenUsername);
            verify(retryingTransactionHelper).doInTransaction(any(), eq(true), eq(true));
            verify(retryingTransactionHelper, never()).doInTransaction(any(), eq(false), eq(true));
            verify(personService, never()).createPerson(any());
            verify(jobLockService, never()).getLock(any(), anyLong(), anyLong(), anyInt());
            verify(identityServiceFacade, never()).getUserInfo(JWT_TOKEN, expectedMapping);
        }
        finally
        {
            AuthenticationUtil.popAuthentication();
        }
    }

    @Test
    public void shouldNotCreateUserWhenItAppearsWhileWaitingForLock()
    {
        when(clientRegistration.getProviderDetails().getUserInfoEndpoint().getUserNameAttributeName()).thenReturn(PersonClaims.PREFERRED_USERNAME_CLAIM_NAME);
        when(personService.personExists(USERNAME)).thenReturn(false, true);
        when(decodedAccessToken.getClaim(PersonClaims.PREFERRED_USERNAME_CLAIM_NAME)).thenReturn(USERNAME);

        jitProvisioningHandler = new IdentityServiceJITProvisioningHandler(identityServiceFacade, personService, transactionService, identityServiceConfig, jobLockService);
        Optional<OIDCUserInfo> result = jitProvisioningHandler.extractUserInfoAndCreateUserIfNeeded(JWT_TOKEN);

        assertTrue(result.isPresent());
        assertEquals(USERNAME, result.get().username());
        InOrder callOrder = inOrder(personService, jobLockService);
        callOrder.verify(personService).personExists(USERNAME);
        ArgumentCaptor<QName> lockQName = ArgumentCaptor.forClass(QName.class);
        callOrder.verify(jobLockService).getLock(lockQName.capture(), anyLong(), anyLong(), anyInt());
        callOrder.verify(personService).personExists(USERNAME);
        callOrder.verify(jobLockService).releaseLockVerify(LOCK_TOKEN, lockQName.getValue());
        verify(personService, never()).createPerson(any());
    }

    @Test
    public void shouldReleaseProvisioningLockIfTransactionFails()
    {
        when(decodedAccessToken.getClaim(USERNAME_CLAIM)).thenReturn(USERNAME);
        IllegalStateException failure = new IllegalStateException("Provisioning transaction failed");
        when(retryingTransactionHelper.doInTransaction(any(), eq(false), eq(true))).thenThrow(failure);

        assertEquals(failure, assertThrows(IllegalStateException.class,
                () -> jitProvisioningHandler.extractUserInfoAndCreateUserIfNeeded(JWT_TOKEN)));

        ArgumentCaptor<QName> lockQName = ArgumentCaptor.forClass(QName.class);
        ArgumentCaptor<JobLockRefreshCallback> callback = ArgumentCaptor.forClass(JobLockRefreshCallback.class);
        InOrder callOrder = inOrder(jobLockService, retryingTransactionHelper);
        callOrder.verify(jobLockService).getLock(lockQName.capture(), anyLong(), anyLong(), anyInt());
        callOrder.verify(jobLockService).refreshLock(eq(LOCK_TOKEN), eq(lockQName.getValue()), anyLong(), callback.capture());
        callOrder.verify(retryingTransactionHelper).doInTransaction(any(), eq(false), eq(true));
        callOrder.verify(jobLockService).releaseLockVerify(LOCK_TOKEN, lockQName.getValue());
        assertFalse(callback.getValue().isActive());
    }

    @Test
    public void shouldAbortWhenRenewalFailsDuringPersonCreation()
    {
        when(decodedAccessToken.getClaim(USERNAME_CLAIM)).thenReturn(USERNAME);
        ArgumentCaptor<JobLockRefreshCallback> callback = ArgumentCaptor.forClass(JobLockRefreshCallback.class);
        when(personService.createPerson(any())).thenAnswer(invocation -> {
            verify(jobLockService).refreshLock(eq(LOCK_TOKEN), any(), anyLong(), callback.capture());
            assertTrue(callback.getValue().isActive());
            callback.getValue().lockReleased();
            return null;
        });

        assertThrows(LockAcquisitionException.class, () -> jitProvisioningHandler.extractUserInfoAndCreateUserIfNeeded(JWT_TOKEN));

        assertFalse(callback.getValue().isActive());
        verify(jobLockService).releaseLockVerify(eq(LOCK_TOKEN), any());
    }

    @Test
    public void shouldAbortWhenAnotherRequestTookTheLockBeforeCommit()
    {
        when(decodedAccessToken.getClaim(USERNAME_CLAIM)).thenReturn(USERNAME);
        doThrow(LockAcquisitionException.class).when(jobLockService).refreshLock(eq(LOCK_TOKEN), any(), anyLong());

        assertThrows(LockAcquisitionException.class, () -> jitProvisioningHandler.extractUserInfoAndCreateUserIfNeeded(JWT_TOKEN));

        verify(personService).createPerson(any());
        verify(jobLockService).releaseLockVerify(eq(LOCK_TOKEN), any());
    }

    @Test
    public void shouldHashNormalizedUsernameForLockKey()
    {
        String mixedCaseUsername = "John..Doe";
        String normalizedUsername = "john..doe";
        String trailingDotUsername = "john.";
        when(clientRegistration.getProviderDetails().getUserInfoEndpoint().getUserNameAttributeName()).thenReturn(PersonClaims.PREFERRED_USERNAME_CLAIM_NAME);
        when(decodedAccessToken.getClaim(PersonClaims.PREFERRED_USERNAME_CLAIM_NAME))
                .thenReturn(mixedCaseUsername, normalizedUsername, trailingDotUsername);

        jitProvisioningHandler.extractUserInfoAndCreateUserIfNeeded(JWT_TOKEN);
        jitProvisioningHandler.extractUserInfoAndCreateUserIfNeeded(JWT_TOKEN);
        jitProvisioningHandler.extractUserInfoAndCreateUserIfNeeded(JWT_TOKEN);

        ArgumentCaptor<QName> lockQNameCaptor = ArgumentCaptor.forClass(QName.class);
        verify(jobLockService, times(3)).getLock(lockQNameCaptor.capture(), anyLong(), anyLong(), anyInt());
        List<QName> lockQNames = lockQNameCaptor.getAllValues();
        assertEquals(DigestUtils.sha256Hex(mixedCaseUsername.toLowerCase(Locale.ROOT)), lockQNames.get(0).getLocalName());
        assertEquals(lockQNames.get(0), lockQNames.get(1));
        assertEquals(DigestUtils.sha256Hex(trailingDotUsername), lockQNames.get(2).getLocalName());
        assertFalse(lockQNames.stream().map(QName::getLocalName).anyMatch(lockKey -> lockKey.contains(".")));
    }

    @Test
    public void shouldExtractUserInfoFromUserInfoEndpointAndCreateUser()
    {
        when(clientRegistration.getProviderDetails().getUserInfoEndpoint().getUserNameAttributeName()).thenReturn(PersonClaims.PREFERRED_USERNAME_CLAIM_NAME);
        expectedMapping = new UserInfoAttrMapping(PersonClaims.PREFERRED_USERNAME_CLAIM_NAME, FIRST_NAME_CLAIM, LAST_NAME_CLAIM, EMAIL_CLAIM);
        when(decodedTokenUser.username()).thenReturn(USERNAME);
        when(decodedTokenUser.firstName()).thenReturn(FIRST_NAME);
        when(decodedTokenUser.lastName()).thenReturn(LAST_NAME);
        when(decodedTokenUser.email()).thenReturn(EMAIL);
        when(personService.personExists(USERNAME)).thenReturn(false);
        when(decodedAccessToken.getClaim(PersonClaims.PREFERRED_USERNAME_CLAIM_NAME)).thenReturn(USERNAME);
        when(identityServiceFacade.getUserInfo(JWT_TOKEN, expectedMapping)).thenReturn(Optional.of(decodedTokenUser));

        Optional<OIDCUserInfo> result = jitProvisioningHandler.extractUserInfoAndCreateUserIfNeeded(
                JWT_TOKEN);

        assertTrue(result.isPresent());
        assertEquals(USERNAME, result.get().username());
        assertEquals(FIRST_NAME, result.get().firstName());
        assertEquals(LAST_NAME, result.get().lastName());
        assertEquals(EMAIL, result.get().email());
        assertTrue(result.get().allFieldsNotEmpty());
        ArgumentCaptor<QName> lockQName = ArgumentCaptor.forClass(QName.class);
        ArgumentCaptor<Long> ttl = ArgumentCaptor.forClass(Long.class);
        ArgumentCaptor<JobLockRefreshCallback> callback = ArgumentCaptor.forClass(JobLockRefreshCallback.class);
        InOrder callOrder = inOrder(retryingTransactionHelper, identityServiceFacade, jobLockService, personService);
        callOrder.verify(retryingTransactionHelper).doInTransaction(any(), eq(true), eq(true));
        callOrder.verify(identityServiceFacade).getUserInfo(JWT_TOKEN, expectedMapping);
        callOrder.verify(retryingTransactionHelper).doInTransaction(any(), eq(true), eq(true));
        callOrder.verify(jobLockService).getLock(lockQName.capture(), ttl.capture(), anyLong(), anyInt());
        callOrder.verify(jobLockService).refreshLock(eq(LOCK_TOKEN), eq(lockQName.getValue()), eq(ttl.getValue()), callback.capture());
        callOrder.verify(retryingTransactionHelper).doInTransaction(any(), eq(false), eq(true));
        callOrder.verify(personService).createPerson(any());
        callOrder.verify(jobLockService).refreshLock(LOCK_TOKEN, lockQName.getValue(), ttl.getValue());
        callOrder.verify(jobLockService).releaseLockVerify(LOCK_TOKEN, lockQName.getValue());
        assertFalse(callback.getValue().isActive());
        verify(identityServiceFacade).getUserInfo(JWT_TOKEN, expectedMapping);
    }

    @Test
    public void shouldReturnEmptyOptionalIfUsernameNotExtracted()
    {
        when(identityServiceFacade.getUserInfo(JWT_TOKEN, expectedMapping)).thenReturn(Optional.of(decodedTokenUser));

        Optional<OIDCUserInfo> result = jitProvisioningHandler.extractUserInfoAndCreateUserIfNeeded(
                JWT_TOKEN);

        assertFalse(result.isPresent());
        verify(personService, never()).createPerson(any());
        verify(identityServiceFacade).getUserInfo(JWT_TOKEN, expectedMapping);
    }

    @Test
    public void shouldCallUserInfoEndpointToGetUsername()
    {
        when(personService.personExists(USERNAME)).thenReturn(true);
        when(decodedAccessToken.getClaim(PersonClaims.PREFERRED_USERNAME_CLAIM_NAME)).thenReturn("");
        when(identityServiceFacade.getUserInfo(JWT_TOKEN, expectedMapping)).thenReturn(Optional.of(DecodedTokenUser.validateAndCreate(USERNAME, null, null, null)));
        Optional<OIDCUserInfo> result = jitProvisioningHandler.extractUserInfoAndCreateUserIfNeeded(
                JWT_TOKEN);

        assertTrue(result.isPresent());
        assertEquals(USERNAME, result.get().username());
        assertEquals("", result.get().firstName());
        assertEquals("", result.get().lastName());
        assertEquals("", result.get().email());
        assertFalse(result.get().allFieldsNotEmpty());
        verify(personService, never()).createPerson(any());
        verify(identityServiceFacade).getUserInfo(JWT_TOKEN, expectedMapping);
    }

    @Test
    public void shouldCallUserInfoEndpointToGetUsernameWithProvidedPrincipalAttribute()
    {
        when(identityServiceConfig.getPrincipalAttribute()).thenReturn(USERNAME_CLAIM);
        when(personService.personExists(USERNAME)).thenReturn(true);
        when(decodedAccessToken.getClaim(USERNAME_CLAIM)).thenReturn("");
        when(identityServiceFacade.getUserInfo(JWT_TOKEN, expectedMapping)).thenReturn(Optional.of(DecodedTokenUser.validateAndCreate(USERNAME, null, null, null)));

        Optional<OIDCUserInfo> result = jitProvisioningHandler.extractUserInfoAndCreateUserIfNeeded(
                JWT_TOKEN);

        assertTrue(result.isPresent());
        assertEquals(USERNAME, result.get().username());
        assertEquals("", result.get().firstName());
        assertEquals("", result.get().lastName());
        assertEquals("", result.get().email());
        assertFalse(result.get().allFieldsNotEmpty());
        verify(personService, never()).createPerson(any());
        verify(identityServiceFacade).getUserInfo(JWT_TOKEN, expectedMapping);
    }

    @Test
    public void shouldNotCallUserInfoEndpointIfTokenIsNullOrEmpty()
    {
        jitProvisioningHandler.extractUserInfoAndCreateUserIfNeeded(null);
        jitProvisioningHandler.extractUserInfoAndCreateUserIfNeeded("");

        verify(personService, never()).createPerson(any());
        verify(identityServiceFacade, never()).decodeToken(null);
        verify(identityServiceFacade, never()).decodeToken("");
        verify(identityServiceFacade, never()).getUserInfo(null, expectedMapping);
        verify(identityServiceFacade, never()).getUserInfo(null, expectedMapping);
    }

}
