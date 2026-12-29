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

import java.io.Serializable;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.lang3.StringUtils;

import org.alfresco.model.ContentModel;
import org.alfresco.repo.lock.JobLockService;
import org.alfresco.repo.lock.JobLockService.JobLockRefreshCallback;
import org.alfresco.repo.lock.LockAcquisitionException;
import org.alfresco.repo.security.authentication.AuthenticationUtil;
import org.alfresco.repo.security.authentication.identityservice.user.AccessTokenToDecodedTokenUserMapper;
import org.alfresco.repo.security.authentication.identityservice.user.DecodedTokenUser;
import org.alfresco.repo.security.authentication.identityservice.user.OIDCUserInfo;
import org.alfresco.repo.security.authentication.identityservice.user.TokenUserToOIDCUserMapper;
import org.alfresco.repo.security.authentication.identityservice.user.UserInfoAttrMapping;
import org.alfresco.repo.transaction.AlfrescoTransactionSupport;
import org.alfresco.service.cmr.security.PersonService;
import org.alfresco.service.namespace.QName;
import org.alfresco.service.transaction.TransactionService;
import org.alfresco.util.transaction.TransactionListenerAdapter;

/**
 * This class handles Just in Time user provisioning. It extracts {@link OIDCUserInfo} from the given bearer token and creates a new user if it does not exist in the repository.
 */
public class IdentityServiceJITProvisioningHandler
{
    private static final String LOCK_NAMESPACE = "http://www.alfresco.org/identity-service/jit-provisioning";
    private static final long LOCK_TTL = 30000L;
    private static final long LOCK_RETRY_WAIT = 100L;
    private static final int LOCK_RETRY_COUNT = 300;

    private final IdentityServiceFacade identityServiceFacade;
    private final PersonService personService;
    private final TransactionService transactionService;
    private final IdentityServiceConfig identityServiceConfig;
    private final JobLockService jobLockService;
    private volatile UserInfoAttrMapping userInfoAttrMapping;
    private TokenUserToOIDCUserMapper tokenUserToOIDCUserMapper;
    private AccessTokenToDecodedTokenUserMapper tokenToDecodedTokenUserMapper;

    public IdentityServiceJITProvisioningHandler(IdentityServiceFacade identityServiceFacade,
            PersonService personService,
            TransactionService transactionService,
            IdentityServiceConfig identityServiceConfig,
            JobLockService jobLockService)
    {
        this.identityServiceFacade = identityServiceFacade;
        this.personService = personService;
        this.transactionService = transactionService;
        this.identityServiceConfig = identityServiceConfig;
        this.jobLockService = jobLockService;
    }

    /**
     * Extracts {@link OIDCUserInfo} from the given bearer token and creates a new user if it does not exist in the repository. Call to the UserInfo endpoint is made only if the token does not contain a username claim or if user needs to be created and some of the {@link OIDCUserInfo} fields are empty.
     * <p>
     * Provisioning is skipped when the repository is read-only for the caller, even though normalization runs as SYSTEM.
     */
    public Optional<OIDCUserInfo> extractUserInfoAndCreateUserIfNeeded(String bearerToken)
    {
        if (userInfoAttrMapping == null)
        {
            initMappers(identityServiceConfig);
        }

        Optional<DecodedTokenUser> decodedUser = Optional.ofNullable(bearerToken)
                .filter(Predicate.not(String::isEmpty))
                .flatMap(token -> extractUserInfoResponseFromAccessToken(token).filter(decodedTokenUser -> StringUtils.isNotEmpty(decodedTokenUser.username()))
                        .or(() -> extractUserInfoResponseFromEndpoint(token, userInfoAttrMapping)));

        return decodedUser.map(user -> {
            boolean readOnly = transactionService.isReadOnly();
            return AuthenticationUtil.runAsSystem(() -> createUserIfNeeded(bearerToken, user, readOnly));
        });
    }

    private synchronized void initMappers(IdentityServiceConfig identityServiceConfig)
    {
        if (userInfoAttrMapping != null)
        {
            return;
        }
        UserInfoAttrMapping mapping = initUserInfoAttrMapping(identityServiceConfig);
        this.tokenUserToOIDCUserMapper = new TokenUserToOIDCUserMapper(personService);
        this.tokenToDecodedTokenUserMapper = new AccessTokenToDecodedTokenUserMapper(mapping);
        this.userInfoAttrMapping = mapping;
    }

    private record ProvisioningCandidate(OIDCUserInfo userInfo, boolean needsCreating)
    {}

    private OIDCUserInfo createUserIfNeeded(String bearerToken, DecodedTokenUser decodedUser, boolean readOnly)
    {
        // Authentication runs again in the request transaction after JIT commits. Avoid caching a
        // missing person in that transaction during normalization or the initial existence check.
        ProvisioningCandidate candidate = transactionService.getRetryingTransactionHelper().doInTransaction(() -> {
            OIDCUserInfo userInfo = tokenUserToOIDCUserMapper.toOIDCUser(decodedUser);
            return new ProvisioningCandidate(userInfo, !readOnly && userNeedsCreating(userInfo));
        }, true, true);
        if (!candidate.needsCreating())
        {
            return candidate.userInfo();
        }

        OIDCUserInfo completeUserInfo = completeUserInfo(bearerToken, candidate.userInfo());
        String username = completeUserInfo.username();
        String lockKey = DigestUtils.sha256Hex(username.toLowerCase(Locale.ROOT));
        QName lockQName = QName.createQName(LOCK_NAMESPACE, lockKey);

        // The transactional job lock releases in beforeCommit, before other requests can see the person.
        try (ProvisioningLock lock = new ProvisioningLock(lockQName))
        {
            jobLockService.refreshLock(lock.token, lockQName, LOCK_TTL, lock);
            transactionService.getRetryingTransactionHelper().doInTransaction(() -> {
                if (!personService.personExists(username))
                {
                    lock.checkActive();
                    createPerson(completeUserInfo);
                    AlfrescoTransactionSupport.bindListener(lock);
                }
                return null;
            }, false, true);
        }
        return completeUserInfo;
    }

    private final class ProvisioningLock extends TransactionListenerAdapter implements JobLockRefreshCallback, AutoCloseable
    {
        private final QName name;
        private final String token;
        private volatile boolean active = true;

        private ProvisioningLock(QName name)
        {
            this.name = name;
            this.token = jobLockService.getLock(name, LOCK_TTL, LOCK_RETRY_WAIT, LOCK_RETRY_COUNT);
        }

        @Override
        public boolean isActive()
        {
            return active;
        }

        @Override
        public void lockReleased()
        {
            active = false;
        }

        private void checkActive()
        {
            if (!active)
            {
                throw new LockAcquisitionException(name, token);
            }
        }

        @Override
        public void beforeCommit(boolean readOnly)
        {
            // Verify ownership in the database even if the scheduled refresh was delayed.
            checkActive();
            jobLockService.refreshLock(token, name, LOCK_TTL);
        }

        @Override
        public void close()
        {
            active = false;
            // The refresh task may already have released this token.
            jobLockService.releaseLockVerify(token, name);
        }
    }

    private boolean userNeedsCreating(OIDCUserInfo userInfo)
    {
        String username = userInfo.username();
        return username != null && personService.createMissingPeople() && !personService.personExists(username);
    }

    private OIDCUserInfo completeUserInfo(String bearerToken, OIDCUserInfo userInfo)
    {
        if (userInfo.allFieldsNotEmpty())
        {
            return userInfo;
        }
        return extractUserInfoResponseFromEndpoint(bearerToken, userInfoAttrMapping)
                .map(decodedUser -> transactionService.getRetryingTransactionHelper()
                        .doInTransaction(() -> tokenUserToOIDCUserMapper.toOIDCUser(decodedUser), true, true))
                .orElse(userInfo);
    }

    private Optional<DecodedTokenUser> extractUserInfoResponseFromAccessToken(String bearerToken)
    {
        return Optional.ofNullable(bearerToken)
                .map(identityServiceFacade::decodeToken)
                .flatMap(tokenToDecodedTokenUserMapper::toDecodedTokenUser);
    }

    private Optional<DecodedTokenUser> extractUserInfoResponseFromEndpoint(String bearerToken, UserInfoAttrMapping userInfoAttrMapping)
    {
        return identityServiceFacade.getUserInfo(bearerToken, userInfoAttrMapping)
                .filter(userInfo -> userInfo.username() != null && !userInfo.username().isEmpty());
    }

    private void createPerson(OIDCUserInfo userInfo)
    {
        Map<QName, Serializable> properties = new HashMap<>();
        properties.put(ContentModel.PROP_USERNAME, userInfo.username());
        properties.put(ContentModel.PROP_FIRSTNAME, userInfo.firstName());
        properties.put(ContentModel.PROP_LASTNAME, userInfo.lastName());
        properties.put(ContentModel.PROP_EMAIL, userInfo.email());
        properties.put(ContentModel.PROP_ORGID, "");
        properties.put(ContentModel.PROP_HOME_FOLDER_PROVIDER, null);
        properties.put(ContentModel.PROP_SIZE_CURRENT, 0L);
        properties.put(ContentModel.PROP_SIZE_QUOTA, -1L); // no quota

        personService.createPerson(properties);
    }

    private UserInfoAttrMapping initUserInfoAttrMapping(IdentityServiceConfig identityServiceConfig)
    {
        return new UserInfoAttrMapping(identityServiceFacade.getClientRegistration().getProviderDetails().getUserInfoEndpoint().getUserNameAttributeName(),
                identityServiceConfig.getFirstNameAttribute(),
                identityServiceConfig.getLastNameAttribute(),
                identityServiceConfig.getEmailAttribute());
    }
}
