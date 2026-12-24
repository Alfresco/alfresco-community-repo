/*
 * #%L
 * Alfresco Repository
 * %%
 * Copyright (C) 2026 Alfresco Software Limited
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
package org.alfresco.messaging;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import org.alfresco.repo.policy.PolicyComponent;
import org.alfresco.repo.rendition2.RenditionService2Impl;
import org.alfresco.repo.transaction.RetryingTransactionHelper;
import org.alfresco.repo.transaction.RetryingTransactionHelper.RetryingTransactionCallback;
import org.alfresco.service.transaction.TransactionService;

/**
 * Repository services the messaging code needs, without a database: the processors run their work directly and the producers get transaction synchronization from a transaction manager with no resource.
 */
@Configuration
public class MessagingTestConfiguration
{
    @Bean
    public RenditionService2Impl renditionService2()
    {
        return mock(RenditionService2Impl.class);
    }

    @Bean
    public PolicyComponent policyComponent()
    {
        return mock(PolicyComponent.class);
    }

    @Bean
    public TransactionService transactionService()
    {
        RetryingTransactionHelper helper = mock(RetryingTransactionHelper.class);
        when(helper.doInTransaction(any())).thenAnswer(invocation -> invocation.<RetryingTransactionCallback<?>> getArgument(0).execute());
        TransactionService transactionService = mock(TransactionService.class);
        when(transactionService.getRetryingTransactionHelper()).thenReturn(helper);
        return transactionService;
    }

    @Bean
    public TransactionTemplate transactionTemplate()
    {
        return new TransactionTemplate(new AbstractPlatformTransactionManager() {
            @Override
            protected Object doGetTransaction()
            {
                return new Object();
            }

            @Override
            protected void doBegin(Object transaction, TransactionDefinition definition)
            {
                // no resources to begin
            }

            @Override
            protected void doCommit(DefaultTransactionStatus status)
            {
                // no resources to commit
            }

            @Override
            protected void doRollback(DefaultTransactionStatus status)
            {
                // no resources to roll back
            }
        });
    }
}
