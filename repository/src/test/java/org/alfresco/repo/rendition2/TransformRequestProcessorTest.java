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
package org.alfresco.repo.rendition2;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.logging.log4j.Level;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;

import org.alfresco.error.AlfrescoRuntimeException;
import org.alfresco.repo.transaction.RetryingTransactionHelper;
import org.alfresco.repo.transaction.RetryingTransactionHelper.RetryingTransactionCallback;
import org.alfresco.service.cmr.repository.NodeRef;
import org.alfresco.service.transaction.TransactionService;
import org.alfresco.util.log4j.Log4jAppenderUtil;

public class TransformRequestProcessorTest
{
    private static final NodeRef NODE_REF = new NodeRef("workspace://SpacesStore/test-id");

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final RenditionService2Impl renditionService2 = mock(RenditionService2Impl.class);
    private TransformRequestProcessor transformRequestProcessor;

    @Before
    public void setUp()
    {
        RetryingTransactionHelper transactionHelper = mock(RetryingTransactionHelper.class);
        when(transactionHelper.doInTransaction(any())).thenAnswer(invocation -> invocation.<RetryingTransactionCallback<?>> getArgument(0).execute());
        TransactionService transactionService = mock(TransactionService.class);
        when(transactionService.getRetryingTransactionHelper()).thenReturn(transactionHelper);

        transformRequestProcessor = new TransformRequestProcessor();
        transformRequestProcessor.setMessagingObjectMapper(objectMapper);
        transformRequestProcessor.setTransactionService(transactionService);
        transformRequestProcessor.setRenditionService2(renditionService2);
    }

    @Test
    public void process() throws Exception
    {
        transformRequestProcessor.process(request("jms:reply-queue"));

        ArgumentCaptor<TransformDefinition> definition = ArgumentCaptor.forClass(TransformDefinition.class);
        verify(renditionService2).transform(eq(NODE_REF), definition.capture());
        assertEquals("request-1", definition.getValue().getRequestId());
        assertEquals("reply-queue", definition.getValue().getReplyQueue());
        assertEquals("application/pdf", definition.getValue().getTargetMimetype());
    }

    @Test
    public void processEmptyBody()
    {
        transformRequestProcessor.process("");
        transformRequestProcessor.process(null);

        verifyNoInteractions(renditionService2);
    }

    @Test
    public void processInvalidRequest() throws Exception
    {
        transformRequestProcessor.process(request(null));

        verifyNoInteractions(renditionService2);
    }

    @Test
    public void requestIsRejectedWhenItsReplyQueueIsNotAQueue() throws Exception
    {
        for (String replyQueue : List.of("file:/tmp/reply", "log:reply?level=ERROR", "topic:alfresco.repo.event2", "reply,topic://alfresco.repo.event2",
                "reply?jmsMessageType=Text"))
        {
            transformRequestProcessor.process(request(replyQueue));
        }

        verifyNoInteractions(renditionService2);
    }

    @Test
    public void replyQueueIsKeptAsAQueueNameWithoutPrefixes() throws Exception
    {
        List<String> replyQueues = List.of("reply-queue", "queue://reply-queue", "jms:reply-queue", "activemq:queue:reply-queue");
        for (String replyQueue : replyQueues)
        {
            transformRequestProcessor.process(request(replyQueue));
        }

        ArgumentCaptor<TransformDefinition> definition = ArgumentCaptor.forClass(TransformDefinition.class);
        verify(renditionService2, times(replyQueues.size())).transform(eq(NODE_REF), definition.capture());
        definition.getAllValues().forEach(transform -> assertEquals("reply-queue", transform.getReplyQueue()));
    }

    @Test
    public void processInvalidBody()
    {
        List<String> errors = Log4jAppenderUtil.messagesLoggedWhile(TransformRequestProcessor.class, Level.ERROR, () -> transformRequestProcessor.process("invalidContent"));

        verifyNoInteractions(renditionService2);
        assertEquals("The body is logged once: " + errors, 1, errors.size());
        assertTrue(errors.get(0), errors.get(0).contains("invalidContent"));
    }

    @Test
    public void processException() throws Exception
    {
        doThrow(new AlfrescoRuntimeException("any")).when(renditionService2).transform(eq(NODE_REF), any());

        transformRequestProcessor.process(request("reply-queue"));

        verify(renditionService2).transform(eq(NODE_REF), any());
    }

    private String request(String replyQueue) throws Exception
    {
        TransformRequest request = new TransformRequest();
        request.setRequestId("request-1");
        request.setNodeRef(NODE_REF.toString());
        request.setTargetMediaType("application/pdf");
        request.setReplyQueue(replyQueue);
        return objectMapper.writeValueAsString(request);
    }
}
