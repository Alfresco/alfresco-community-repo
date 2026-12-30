/*
 * #%L
 * Alfresco Repository
 * %%
 * Copyright (C) 2005 - 2018 Alfresco Software Limited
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
package org.alfresco.repo.rendition2;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.logging.log4j.Level;
import org.junit.Before;
import org.junit.Test;

import org.alfresco.error.AlfrescoRuntimeException;
import org.alfresco.repo.rawevents.types.OnContentUpdatePolicyEvent;
import org.alfresco.repo.transaction.RetryingTransactionHelper;
import org.alfresco.repo.transaction.RetryingTransactionHelper.RetryingTransactionCallback;
import org.alfresco.service.cmr.repository.NodeRef;
import org.alfresco.service.transaction.TransactionService;
import org.alfresco.util.log4j.Log4jAppenderUtil;

/**
 * Provides a base set of tests for {@link RenditionEventProcessor}
 *
 * @author Cristian Turlica
 */
public class RenditionEventProcessorTest
{
    private static final NodeRef NODE_REF = new NodeRef("workspace://SpacesStore/test-id");

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final RenditionService2Impl renditionService2 = mock(RenditionService2Impl.class);
    private RenditionEventProcessor renditionEventProcessor;

    @Before
    public void setUp()
    {
        RetryingTransactionHelper transactionHelper = mock(RetryingTransactionHelper.class);
        when(transactionHelper.doInTransaction(any())).thenAnswer(invocation -> invocation.<RetryingTransactionCallback<?>> getArgument(0).execute());
        TransactionService transactionService = mock(TransactionService.class);
        when(transactionService.getRetryingTransactionHelper()).thenReturn(transactionHelper);

        renditionEventProcessor = new RenditionEventProcessor();
        renditionEventProcessor.setMessagingObjectMapper(objectMapper);
        renditionEventProcessor.setTransactionService(transactionService);
        renditionEventProcessor.setRenditionService2(renditionService2);
    }

    @Test
    public void process() throws Exception
    {
        renditionEventProcessor.process(event(NODE_REF.toString()));

        verify(renditionService2).onContentUpdate(NODE_REF, true);
    }

    @Test
    public void processEmptyBody()
    {
        renditionEventProcessor.process("");
        renditionEventProcessor.process(null);

        verifyNoInteractions(renditionService2);
    }

    @Test
    public void processMissingNodeRef() throws Exception
    {
        renditionEventProcessor.process(event(null));

        verifyNoInteractions(renditionService2);
    }

    @Test
    public void processInvalidBody()
    {
        List<String> errors = Log4jAppenderUtil.messagesLoggedWhile(RenditionEventProcessor.class, Level.ERROR, () -> renditionEventProcessor.process("invalidContent"));

        verifyNoInteractions(renditionService2);
        assertEquals("The body is logged once: " + errors, 1, errors.size());
        assertTrue(errors.get(0), errors.get(0).contains("invalidContent"));
    }

    @Test
    public void processException() throws Exception
    {
        doThrow(new AlfrescoRuntimeException("any")).when(renditionService2).onContentUpdate(NODE_REF, true);

        renditionEventProcessor.process(event(NODE_REF.toString()));

        verify(renditionService2).onContentUpdate(NODE_REF, true);
    }

    private String event(String nodeRef) throws Exception
    {
        OnContentUpdatePolicyEvent policyEvent = new OnContentUpdatePolicyEvent();
        policyEvent.setNodeRef(nodeRef);
        policyEvent.setNewContent(true);
        return objectMapper.writeValueAsString(policyEvent);
    }
}
