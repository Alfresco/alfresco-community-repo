/*
 * #%L
 * Alfresco Repository
 * %%
 * Copyright (C) 2005 - 2016 Alfresco Software Limited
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
package org.alfresco.repo.node;

import java.io.Serializable;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;

import junit.framework.TestCase;
import org.springframework.context.ApplicationContext;

import org.alfresco.model.ContentModel;
import org.alfresco.repo.security.authentication.AuthenticationUtil;
import org.alfresco.repo.transaction.RetryingTransactionHelper.RetryingTransactionCallback;
import org.alfresco.service.cmr.repository.ChildAssociationRef;
import org.alfresco.service.cmr.repository.NodeRef;
import org.alfresco.service.cmr.repository.NodeService;
import org.alfresco.service.cmr.repository.StoreRef;
import org.alfresco.service.namespace.NamespaceService;
import org.alfresco.service.namespace.QName;
import org.alfresco.service.transaction.TransactionService;
import org.alfresco.util.ApplicationContextHelper;

/**
 * PoC load test for the UUIDv7 investigation (PostgreSQL only, not for CI). Creates cm:content nodes in workspace://SpacesStore through the NodeService, one folder and a batch of nodes per transaction, on a single thread.
 *
 * Settings: -Duuidload.nodes (default 200000), -Duuidload.batch (default 1000), -Duuidload.label. Prints one UUIDLOAD_RESULT line.
 */
public class UuidNodeCreationLoadTest extends TestCase
{
    private static final int NODES = Integer.getInteger("uuidload.nodes", 200_000);
    private static final int BATCH = Integer.getInteger("uuidload.batch", 1000);
    private static final String LABEL = System.getProperty("uuidload.label", "unlabelled");
    // Optional bulk seeding of alf_node rows by SQL before the measured load: -Duuidload.seedrows, -Duuidload.seeduuid=v4|v7.
    private static final long SEED_ROWS = Long.getLong("uuidload.seedrows", 0L);
    // Optional: -Duuidload.lowids=true moves every non-v7 id in SpacesStore to a low-prefix id before the load.
    private static final boolean LOW_IDS = Boolean.getBoolean("uuidload.lowids");
    // Optional: -Duuidload.checkpointsecs=N runs CHECKPOINT every N seconds during the load and turns off the other checkpoints.
    private static final int CHECKPOINT_SECS = Integer.getInteger("uuidload.checkpointsecs", 0);
    private static final String SEED_UUID = System.getProperty("uuidload.seeduuid", "v4");
    // Test control: shifts seeded v7 timestamps forward (milliseconds), see GUID -Dalf.uuid.v7.offset.ms.
    private static final long SEED_SHIFT_MS = Long.getLong("uuidload.seedshiftms", 0L);

    private ApplicationContext applicationContext;
    private NodeService nodeService;
    private TransactionService txnService;
    private DataSource dataSource;

    @Override
    protected void setUp() throws Exception
    {
        applicationContext = ApplicationContextHelper.getApplicationContext();
        nodeService = (NodeService) applicationContext.getBean("nodeService");
        txnService = (TransactionService) applicationContext.getBean("transactionComponent");
        dataSource = (DataSource) applicationContext.getBean("dataSource");
        AuthenticationUtil.setAdminUserAsFullyAuthenticatedUser();
    }

    public void testCreateNodes() throws Exception
    {
        // Load into the real workspace://SpacesStore, under a new folder in Company Home.
        final NodeRef root = txnService.getRetryingTransactionHelper().doInTransaction(
                (RetryingTransactionCallback<NodeRef>) () -> {
                    NodeRef storeRoot = nodeService.getRootNode(StoreRef.STORE_REF_WORKSPACE_SPACESSTORE);
                    NodeRef companyHome = nodeService.getChildAssocs(storeRoot, ContentModel.ASSOC_CHILDREN,
                            QName.createQName(NamespaceService.APP_MODEL_1_0_URI, "company_home")).get(0).getChildRef();
                    String name = "uuidload-" + System.nanoTime();
                    Map<QName, Serializable> props = new HashMap<>();
                    props.put(ContentModel.PROP_NAME, name);
                    return nodeService.createNode(companyHome, ContentModel.ASSOC_CONTAINS,
                            QName.createQName(NamespaceService.APP_MODEL_1_0_URI, name), ContentModel.TYPE_FOLDER, props).getChildRef();
                });

        ScheduledExecutorService checkpointer = null;
        if (CHECKPOINT_SECS > 0)
        {
            execute("ALTER SYSTEM SET max_wal_size = '64GB'");
            execute("ALTER SYSTEM SET checkpoint_timeout = '1d'");
            execute("SELECT pg_reload_conf()");
        }
        if (LOW_IDS)
        {
            String store = query("SELECT id FROM alf_store WHERE protocol='workspace' AND identifier='SpacesStore'");
            execute("WITH t AS (SELECT id, row_number() OVER (ORDER BY id) rn FROM alf_node WHERE store_id=" + store
                    + " AND uuid::text NOT LIKE '________-____-7%' AND uuid::text NOT LIKE '00000000-%') "
                    + "UPDATE alf_node n SET uuid = ('00000000-0000-0000-0001-' || lpad(to_hex(t.rn), 12, '0'))::" + ("uuid".equals(query("SELECT data_type FROM information_schema.columns WHERE table_name='alf_node' AND column_name='uuid'")) ? "uuid" : "text")
                    + " FROM t WHERE n.id = t.id");
            execute("VACUUM alf_node");
            // the old ids stay as dead index entries until the index is rebuilt
            execute("REINDEX INDEX store_id");
        }
        String seedInfo = "seed_rows=0";
        if (SEED_ROWS > 0)
        {
            long t0 = System.nanoTime();
            seed(SEED_ROWS, SEED_UUID);
            execute("CHECKPOINT");
            seedInfo = "seed_rows=" + SEED_ROWS + " seed_uuid=" + SEED_UUID + " seed_secs=" + (System.nanoTime() - t0) / 1_000_000_000
                    + " seed_idx_bytes=" + query("SELECT pg_relation_size('store_id')");
        }

        final String walBefore = query("SELECT wal_fpi || ' ' || wal_records FROM pg_stat_wal");
        final String lsnBefore = query("SELECT pg_current_wal_lsn()::text");
        final int batches = (NODES + BATCH - 1) / BATCH;
        final long[] batchMillis = new long[batches];
        long created = 0;

        final String cpBefore = query("SELECT num_timed + num_requested FROM pg_stat_checkpointer");
        if (CHECKPOINT_SECS > 0)
        {
            checkpointer = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "uuidload-checkpoint");
                t.setDaemon(true);
                return t;
            });
            checkpointer.scheduleAtFixedRate(() -> {
                try
                {
                    execute("CHECKPOINT");
                }
                catch (Exception e)
                {
                    System.out.println("UUIDLOAD_WARN checkpoint failed: " + e);
                }
            }, CHECKPOINT_SECS, CHECKPOINT_SECS, TimeUnit.SECONDS);
        }

        long start = System.nanoTime();
        for (int b = 0; b < batches; b++)
        {
            final int first = b * BATCH;
            final int count = Math.min(BATCH, NODES - first);
            long t0 = System.nanoTime();
            txnService.getRetryingTransactionHelper().doInTransaction(
                    (RetryingTransactionCallback<Void>) () -> {
                        Map<QName, Serializable> folderProps = new HashMap<>();
                        folderProps.put(ContentModel.PROP_NAME, "folder" + first);
                        ChildAssociationRef folder = nodeService.createNode(root, ContentModel.ASSOC_CONTAINS,
                                QName.createQName(NamespaceService.APP_MODEL_1_0_URI, "folder" + first), ContentModel.TYPE_FOLDER,
                                folderProps);
                        for (int i = 0; i < count; i++)
                        {
                            String name = "n" + (first + i);
                            Map<QName, Serializable> props = new HashMap<>();
                            props.put(ContentModel.PROP_NAME, name);
                            nodeService.createNode(folder.getChildRef(), ContentModel.ASSOC_CONTAINS,
                                    QName.createQName(NamespaceService.APP_MODEL_1_0_URI, name), ContentModel.TYPE_CONTENT, props);
                        }
                        return null;
                    });
            batchMillis[b] = (System.nanoTime() - t0) / 1_000_000;
            created += count + 1;
            if ((b + 1) % 20 == 0)
            {
                System.out.println("UUIDLOAD_PROGRESS " + LABEL + " nodes=" + created + " elapsedSecs=" + (System.nanoTime() - start) / 1_000_000_000);
            }
        }
        double secs = (System.nanoTime() - start) / 1e9;
        if (checkpointer != null)
        {
            checkpointer.shutdownNow();
        }
        String cpInfo = "checkpoints=" + (Long.parseLong(query("SELECT num_timed + num_requested FROM pg_stat_checkpointer")) - Long.parseLong(cpBefore));

        Arrays.sort(batchMillis);
        long p50 = batchMillis[batches / 2];
        long p99 = batchMillis[Math.min(batches - 1, (int) (batches * 0.99))];
        String walMb = query("SELECT round(pg_wal_lsn_diff(pg_current_wal_lsn(), '" + lsnBefore + "'::pg_lsn) / 1048576)");

        String indexInfo = "idx_bytes=? density=? frag=?";
        try
        {
            execute("CREATE EXTENSION IF NOT EXISTS pgstattuple");
            execute("CHECKPOINT");
            indexInfo = query("SELECT pg_relation_size('store_id') || ' ' || avg_leaf_density || ' ' || leaf_fragmentation FROM pgstatindex('store_id')");
            String[] p = indexInfo.split(" ");
            indexInfo = "idx_bytes=" + p[0] + " density=" + p[1] + " frag=" + p[2];
        }
        catch (Exception e)
        {
            System.out.println("UUIDLOAD_WARN index metrics unavailable: " + e);
        }
        String tableBytes = query("SELECT pg_relation_size('alf_node')");
        String allIdxBytes = query("SELECT pg_indexes_size('alf_node')");

        String[] w0 = walBefore.split(" ");
        String[] w1 = query("SELECT wal_fpi || ' ' || wal_records FROM pg_stat_wal").split(" ");
        String walInfo = "wal_fpi=" + (Long.parseLong(w1[0]) - Long.parseLong(w0[0])) + " wal_records=" + (Long.parseLong(w1[1]) - Long.parseLong(w0[1]));

        System.out.println("UUIDLOAD_RESULT label=" + LABEL + " nodes=" + created + " secs=" + String.format("%.1f", secs)
                + " nodes_per_s=" + String.format("%.0f", created / secs) + " batch_p50_ms=" + p50 + " batch_p99_ms=" + p99
                + " wal_mb=" + walMb + " " + walInfo + " " + cpInfo + " " + seedInfo + " " + indexInfo + " table_bytes=" + tableBytes + " all_idx_bytes=" + allIdxBytes);
    }

    /** Copies existing SpacesStore alf_node rows with new ids and uuids, in one session, in key order for v7. */
    private void seed(long rows, String version) throws Exception
    {
        boolean nativeUuid = "uuid".equals(query("SELECT data_type FROM information_schema.columns WHERE table_name='alf_node' AND column_name='uuid'"));
        String gen = "v7".equals(version) ? (SEED_SHIFT_MS > 0 ? "uuidv7(interval '" + SEED_SHIFT_MS + " milliseconds')" : "uuidv7()") : "gen_random_uuid()";
        String uuidExpr = nativeUuid ? gen : gen + "::text";
        String cols = query("SELECT string_agg(quote_ident(column_name), ',' ORDER BY ordinal_position) FROM information_schema.columns WHERE table_name='alf_node' AND table_schema='public'");
        String sel = query("SELECT string_agg(CASE column_name WHEN 'id' THEN 'nextval(''alf_node_seq'')' WHEN 'uuid' THEN '" + uuidExpr.replace("'", "''")
                + "' ELSE 's.' || quote_ident(column_name) END, ',' ORDER BY ordinal_position) FROM information_schema.columns WHERE table_name='alf_node' AND table_schema='public'");
        String storeId = query("SELECT id FROM alf_store WHERE protocol='workspace' AND identifier='SpacesStore'");
        String base = "(SELECT * FROM alf_node WHERE store_id=" + storeId + " ORDER BY id)";
        execute("INSERT INTO alf_node (" + cols + ") SELECT " + sel + " FROM generate_series(1, " + (rows / 500 + 1) + ") g CROSS JOIN LATERAL (SELECT * FROM alf_node WHERE store_id="
                + storeId + " ORDER BY id LIMIT 500) s LIMIT " + rows);
    }

    private String query(String sql) throws Exception
    {
        try (Connection c = dataSource.getConnection(); Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql))
        {
            rs.next();
            return rs.getString(1);
        }
    }

    private void execute(String sql) throws Exception
    {
        try (Connection c = dataSource.getConnection(); Statement s = c.createStatement())
        {
            c.setAutoCommit(true);
            s.execute(sql);
        }
    }
}
