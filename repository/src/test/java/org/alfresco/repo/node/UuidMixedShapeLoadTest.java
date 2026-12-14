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
package org.alfresco.repo.node;

import java.io.Serializable;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.sql.DataSource;

import junit.framework.TestCase;
import org.springframework.context.ApplicationContext;

import org.alfresco.model.ContentModel;
import org.alfresco.repo.security.authentication.AuthenticationUtil;
import org.alfresco.repo.transaction.RetryingTransactionHelper.RetryingTransactionCallback;
import org.alfresco.service.cmr.repository.ChildAssociationRef;
import org.alfresco.service.cmr.repository.CopyService;
import org.alfresco.service.cmr.repository.NodeRef;
import org.alfresco.service.cmr.repository.NodeService;
import org.alfresco.service.cmr.repository.StoreRef;
import org.alfresco.service.cmr.version.VersionService;
import org.alfresco.service.namespace.NamespaceService;
import org.alfresco.service.namespace.QName;
import org.alfresco.service.transaction.TransactionService;
import org.alfresco.util.ApplicationContextHelper;

/**
 * PoC test for the UUIDv7 investigation (PostgreSQL only, not for CI). Creates versionable content, adds versions, copies, updates and deletes (archive store) through the ACS services, one thread by default, then prints the leaf density of the store_id index per store.
 *
 * Settings: -Duuidmix.nodes (default 20000), -Duuidmix.deletepct (default 10), -Duuidmix.label, -Duuidmix.lowids=true, -Duuidmix.noupdates=true (no versionable aspect, versions or property updates), -Duuidmix.aspect/versions/props=false to leave out one update type, -Duuidmix.checkpointsecs, -Duuidmix.threads (writer threads for every phase, default 1), -Duuidmix.readers (threads doing uuid lookups while writing and for 30 s afterwards, default 0). Prints UUIDMIX_RESULT, UUIDMIX_STORE and UUIDMIX_READS lines.
 */
public class UuidMixedShapeLoadTest extends TestCase
{
    private static final int NODES = Integer.getInteger("uuidmix.nodes", 20_000);
    private static final String LABEL = System.getProperty("uuidmix.label", "unlabelled");
    private static final boolean LOW_IDS = Boolean.getBoolean("uuidmix.lowids");
    private static final int DELETE_PCT = Integer.getInteger("uuidmix.deletepct", 10);
    private static final boolean NO_UPDATES = Boolean.getBoolean("uuidmix.noupdates");
    // Update types, all on by default: versionable aspect (adds the first version), second version, property update phase.
    private static final boolean ASPECT = !NO_UPDATES && Boolean.parseBoolean(System.getProperty("uuidmix.aspect", "true"));
    private static final boolean VERSIONS = !NO_UPDATES && Boolean.parseBoolean(System.getProperty("uuidmix.versions", "true"));
    private static final boolean PROPS = !NO_UPDATES && Boolean.parseBoolean(System.getProperty("uuidmix.props", "true"));
    private static final int CHECKPOINT_SECS = Integer.getInteger("uuidmix.checkpointsecs", 0);
    private static final int THREADS = Integer.getInteger("uuidmix.threads", 1);
    private static final int READERS = Integer.getInteger("uuidmix.readers", 0);
    private static final int BATCH = 100;
    private static final int FOLDER_SIZE = 500;

    private NodeService nodeService;
    private VersionService versionService;
    private CopyService copyService;
    private TransactionService txnService;
    private DataSource dataSource;

    @Override
    protected void setUp() throws Exception
    {
        ApplicationContext ctx = ApplicationContextHelper.getApplicationContext();
        nodeService = (NodeService) ctx.getBean("nodeService");
        versionService = (VersionService) ctx.getBean("VersionService");
        copyService = (CopyService) ctx.getBean("CopyService");
        txnService = (TransactionService) ctx.getBean("transactionComponent");
        dataSource = (DataSource) ctx.getBean("dataSource");
        AuthenticationUtil.setAdminUserAsFullyAuthenticatedUser();
    }

    private <T> T tx(RetryingTransactionCallback<T> cb)
    {
        return txnService.getRetryingTransactionHelper().doInTransaction(cb);
    }

    private static QName q(String name)
    {
        return QName.createQName(NamespaceService.APP_MODEL_1_0_URI, name);
    }

    private NodeRef folder(NodeRef parent, String name)
    {
        Map<QName, Serializable> props = new HashMap<>();
        props.put(ContentModel.PROP_NAME, name);
        return nodeService.createNode(parent, ContentModel.ASSOC_CONTAINS, q(name), ContentModel.TYPE_FOLDER, props).getChildRef();
    }

    /** Runs the tasks on THREADS writer threads (in the calling thread when THREADS is 1). */
    private void parallel(List<Runnable> tasks) throws Exception
    {
        if (THREADS <= 1)
        {
            tasks.forEach(Runnable::run);
            return;
        }
        ExecutorService pool = Executors.newFixedThreadPool(THREADS, r -> new Thread(r, "uuidmix-writer"));
        try
        {
            List<Future<?>> futures = new ArrayList<>();
            for (Runnable task : tasks)
            {
                futures.add(pool.submit(() -> {
                    AuthenticationUtil.setAdminUserAsFullyAuthenticatedUser();
                    task.run();
                }));
            }
            for (Future<?> f : futures)
            {
                f.get();
            }
        }
        finally
        {
            pool.shutdownNow();
        }
    }

    /** Looks up random known node uuids straight in alf_node (no ACS cache) and records each latency in nanoseconds. */
    private void readerLoop(String storeId, List<String> readable, AtomicBoolean stop, List<long[]> out)
    {
        long[] buf = new long[1 << 16];
        int n = 0;
        Random rnd = new Random();
        try (Connection c = dataSource.getConnection(); PreparedStatement ps = c.prepareStatement("SELECT id FROM alf_node WHERE store_id = ? AND uuid = ?"))
        {
            c.setAutoCommit(true);
            ps.setLong(1, Long.parseLong(storeId));
            while (!stop.get())
            {
                String id;
                synchronized (readable)
                {
                    id = readable.isEmpty() ? null : readable.get(rnd.nextInt(readable.size()));
                }
                if (id == null)
                {
                    Thread.sleep(50);
                    continue;
                }
                long t = System.nanoTime();
                ps.setString(2, id);
                try (ResultSet rs = ps.executeQuery())
                {
                    rs.next();
                }
                long d = System.nanoTime() - t;
                if (n == buf.length)
                {
                    buf = Arrays.copyOf(buf, n * 2);
                }
                buf[n++] = d;
            }
        }
        catch (Exception e)
        {
            System.out.println("UUIDMIX_WARN reader failed: " + e);
        }
        out.add(Arrays.copyOf(buf, n));
    }

    private List<Thread> startReaders(String storeId, List<String> readable, AtomicBoolean stop, List<long[]> out)
    {
        List<Thread> threads = new ArrayList<>();
        for (int r = 0; r < READERS; r++)
        {
            Thread t = new Thread(() -> readerLoop(storeId, readable, stop, out), "uuidmix-reader-" + r);
            t.start();
            threads.add(t);
        }
        return threads;
    }

    private void stopReaders(List<Thread> threads, AtomicBoolean stop, List<long[]> out, String when, long startNanos) throws Exception
    {
        stop.set(true);
        for (Thread t : threads)
        {
            t.join();
        }
        long nanos = System.nanoTime() - startNanos;
        int total = 0;
        for (long[] part : out)
        {
            total += part.length;
        }
        long[] all = new long[total];
        int k = 0;
        for (long[] part : out)
        {
            System.arraycopy(part, 0, all, k, part.length);
            k += part.length;
        }
        Arrays.sort(all);
        System.out.println("UUIDMIX_READS label=" + LABEL + " when=" + when + " readers=" + READERS + " count=" + total
                + " per_s=" + String.format("%.0f", total / (nanos / 1e9)) + " p50_us=" + micros(all, 0.50) + " p95_us=" + micros(all, 0.95)
                + " p99_us=" + micros(all, 0.99) + " max_us=" + (total == 0 ? "0" : String.format("%.0f", all[total - 1] / 1e3)));
    }

    private static String micros(long[] sorted, double q)
    {
        return sorted.length == 0 ? "0" : String.format("%.0f", sorted[(int) Math.min(sorted.length - 1, Math.floor(q * sorted.length))] / 1e3);
    }

    public void testMixedShape() throws Exception
    {
        if (LOW_IDS)
        {
            lowIds();
        }
        final NodeRef root = tx(() -> {
            NodeRef storeRoot = nodeService.getRootNode(StoreRef.STORE_REF_WORKSPACE_SPACESSTORE);
            NodeRef companyHome = nodeService.getChildAssocs(storeRoot, ContentModel.ASSOC_CHILDREN, q("company_home")).get(0).getChildRef();
            return folder(companyHome, "uuidmix-" + System.nanoTime());
        });
        final NodeRef copiesFolder = tx(() -> folder(root, "copies"));

        ScheduledExecutorService checkpointer = null;
        if (CHECKPOINT_SECS > 0)
        {
            execute("ALTER SYSTEM SET max_wal_size = '64GB'");
            execute("ALTER SYSTEM SET checkpoint_timeout = '1d'");
        }
        // keep the WAL so that the split count can be read afterwards
        execute("ALTER SYSTEM SET wal_keep_size = '32GB'");
        execute("SELECT pg_reload_conf()");
        execute("CREATE EXTENSION IF NOT EXISTS pg_walinspect");
        execute("CHECKPOINT");
        final String lsnStart = query("SELECT pg_current_wal_lsn()::text");
        final String walStart = query("SELECT wal_fpi || ' ' || wal_records FROM pg_stat_wal");
        final String cpStart = query("SELECT num_timed + num_requested FROM pg_stat_checkpointer");
        final String statStart = query("SELECT n_tup_ins || ' ' || n_tup_upd FROM pg_stat_user_tables WHERE relname='alf_node'");
        if (CHECKPOINT_SECS > 0)
        {
            checkpointer = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "uuidmix-checkpoint");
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
                    System.out.println("UUIDMIX_WARN checkpoint failed: " + e);
                }
            }, CHECKPOINT_SECS, CHECKPOINT_SECS, TimeUnit.SECONDS);
        }
        final List<String> readable = Collections.synchronizedList(new ArrayList<>());
        final String spacesStoreId = query("SELECT id FROM alf_store WHERE protocol = 'workspace' AND identifier = 'SpacesStore'");
        final AtomicBoolean stopDuring = new AtomicBoolean(false);
        final List<long[]> readsDuring = Collections.synchronizedList(new ArrayList<>());
        final long readStart = System.nanoTime();
        final List<Thread> readersDuring = READERS > 0 ? startReaders(spacesStoreId, readable, stopDuring, readsDuring) : new ArrayList<>();
        long t0 = System.nanoTime();
        // 1. content with the versionable aspect (initial version goes to the version store)
        final int folderCount = (NODES + FOLDER_SIZE - 1) / FOLDER_SIZE;
        final Map<Integer, List<NodeRef>> perFolder = new ConcurrentHashMap<>();
        List<Runnable> tasks = new ArrayList<>();
        for (int fi = 0; fi < folderCount; fi++)
        {
            final int idx = fi;
            final int f = fi * FOLDER_SIZE;
            final int count = Math.min(FOLDER_SIZE, NODES - f);
            tasks.add(() -> {
                List<NodeRef> result = tx(() -> {
                    List<NodeRef> made = new ArrayList<>();
                    NodeRef dir = folder(root, "folder" + f);
                    for (int i = 0; i < count; i++)
                    {
                        Map<QName, Serializable> props = new HashMap<>();
                        props.put(ContentModel.PROP_NAME, "n" + (f + i));
                        ChildAssociationRef ref = nodeService.createNode(dir, ContentModel.ASSOC_CONTAINS, q("n" + (f + i)), ContentModel.TYPE_CONTENT, props);
                        if (ASPECT)
                        {
                            nodeService.addAspect(ref.getChildRef(), ContentModel.ASPECT_VERSIONABLE, null);
                        }
                        made.add(ref.getChildRef());
                    }
                    return made;
                });
                perFolder.put(idx, result);
                List<String> ids = new ArrayList<>();
                for (NodeRef n : result)
                {
                    ids.add(n.getId());
                }
                readable.addAll(ids);
            });
        }
        parallel(tasks);
        final List<NodeRef> nodes = new ArrayList<>(NODES);
        for (int fi = 0; fi < folderCount; fi++)
        {
            nodes.addAll(perFolder.get(fi));
        }
        long t1 = System.nanoTime();
        phase("create", statStart);
        execute("CREATE EXTENSION IF NOT EXISTS pageinspect");
        printStores("after_create");

        // 2. a second version for every node
        tasks = new ArrayList<>();
        for (int first = 0; VERSIONS && first < NODES; first += BATCH)
        {
            final List<NodeRef> part = nodes.subList(first, Math.min(NODES, first + BATCH));
            tasks.add(() -> tx(() -> {
                for (NodeRef n : part)
                {
                    nodeService.setProperty(n, ContentModel.PROP_TITLE, "v2");
                    versionService.createVersion(n, null);
                }
                return null;
            }));
        }
        parallel(tasks);
        long t2 = System.nanoTime();
        if (READERS > 0)
        {
            stopReaders(readersDuring, stopDuring, readsDuring, "during_writes", readStart);
        }
        phase("versions", statStart);
        printStores("after_versions");

        // 3. copies of 10% of the nodes, 4. property updates on 20%, 5. delete DELETE_PCT% (to the archive store), random order
        final Random rnd = new Random(42);
        List<NodeRef> shuffled = new ArrayList<>(nodes);
        Collections.shuffle(shuffled, rnd);
        final int copyCount = NODES / 10;
        final int updateCount = PROPS ? NODES / 5 : 0;
        final int deleteCount = NODES * DELETE_PCT / 100;
        tasks = new ArrayList<>();
        for (int first = 0; first < copyCount; first += BATCH)
        {
            final int from = first;
            tasks.add(() -> tx(() -> {
                for (int i = from; i < Math.min(copyCount, from + BATCH); i++)
                {
                    copyService.copy(shuffled.get(i), copiesFolder, ContentModel.ASSOC_CONTAINS, q("c" + i));
                }
                return null;
            }));
        }
        parallel(tasks);
        long t3 = System.nanoTime();
        phase("copies", statStart);
        tasks = new ArrayList<>();
        for (int first = 0; first < updateCount; first += BATCH)
        {
            final int from = first;
            tasks.add(() -> tx(() -> {
                for (int i = from; i < Math.min(updateCount, from + BATCH); i++)
                {
                    nodeService.setProperty(shuffled.get(NODES - 1 - i), ContentModel.PROP_TITLE, "updated" + i);
                }
                return null;
            }));
        }
        parallel(tasks);
        long t4 = System.nanoTime();
        phase("updates", statStart);
        execute("CREATE EXTENSION IF NOT EXISTS pageinspect");
        execute("VACUUM alf_node");
        printStores("before_delete");
        tasks = new ArrayList<>();
        for (int first = 0; first < deleteCount; first += BATCH)
        {
            final int from = first;
            tasks.add(() -> tx(() -> {
                for (int i = from; i < Math.min(deleteCount, from + BATCH); i++)
                {
                    nodeService.deleteNode(shuffled.get(copyCount + i));
                }
                return null;
            }));
        }
        parallel(tasks);
        long t5 = System.nanoTime();
        phase("deletes", statStart);
        if (checkpointer != null)
        {
            checkpointer.shutdownNow();
        }
        final String lsnEnd = query("SELECT pg_current_wal_lsn()::text");
        final String[] w1 = query("SELECT wal_fpi || ' ' || wal_records FROM pg_stat_wal").split(" ");
        final String[] w0 = walStart.split(" ");
        final String walInfo = "wal_mb=" + query("SELECT round(pg_wal_lsn_diff('" + lsnEnd + "'::pg_lsn, '" + lsnStart + "'::pg_lsn) / 1048576)")
                + " wal_fpi=" + (Long.parseLong(w1[0]) - Long.parseLong(w0[0])) + " wal_records=" + (Long.parseLong(w1[1]) - Long.parseLong(w0[1]))
                + " checkpoints=" + (Long.parseLong(query("SELECT num_timed + num_requested FROM pg_stat_checkpointer")) - Long.parseLong(cpStart));
        String splitInfo = "splits=?";
        try
        {
            splitInfo = "splits=" + query("SELECT count(*) FROM pg_get_wal_records_info('" + lsnStart + "', '" + lsnEnd + "') WHERE resource_manager = 'Btree' "
                    + "AND record_type LIKE 'SPLIT%' AND block_ref LIKE '%/' || pg_relation_filenode('store_id') || ' fork%'");
        }
        catch (Exception e)
        {
            System.out.println("UUIDMIX_WARN split count unavailable: " + e);
        }

        execute("CREATE EXTENSION IF NOT EXISTS pageinspect");
        execute("CREATE EXTENSION IF NOT EXISTS pgstattuple");
        execute("VACUUM alf_node");
        execute("CHECKPOINT");
        String total = query("SELECT pg_relation_size('store_id') || ' ' || avg_leaf_density || ' ' || leaf_fragmentation FROM pgstatindex('store_id')");
        String[] p = total.split(" ");
        System.out.println("UUIDMIX_RESULT label=" + LABEL + " nodes=" + NODES + " threads=" + THREADS + " create_s=" + sec(t0, t1) + " version_s=" + sec(t1, t2)
                + " copy_s=" + sec(t2, t3) + " update_s=" + sec(t3, t4) + " delete_s=" + sec(t4, t5)
                + " idx_bytes=" + p[0] + " density=" + p[1] + " frag=" + p[2]
                + " table_bytes=" + query("SELECT pg_relation_size('alf_node')") + " all_idx_bytes=" + query("SELECT pg_indexes_size('alf_node')")
                + " " + walInfo + " " + splitInfo + " rows=" + query("SELECT count(*) FROM alf_node")
                + " " + query("SELECT 'tup_ins=' || n_tup_ins || ' tup_upd=' || n_tup_upd || ' tup_hot_upd=' || n_tup_hot_upd FROM pg_stat_user_tables WHERE relname='alf_node'"));

        printStores("final");

        if (READERS > 0)
        {
            final AtomicBoolean stopAfter = new AtomicBoolean(false);
            final List<long[]> readsAfter = Collections.synchronizedList(new ArrayList<>());
            final long afterStart = System.nanoTime();
            List<Thread> readersAfter = startReaders(spacesStoreId, readable, stopAfter, readsAfter);
            Thread.sleep(30_000);
            stopReaders(readersAfter, stopAfter, readsAfter, "after_load", afterStart);
        }
    }

    private void printStores(String phase) throws Exception
    {
        // Density per store: each leaf page counts for the store of its first data item.
        String sql = "WITH leaf AS (SELECT s.blkno, s.free_size, s.btpo_next FROM generate_series(1, (pg_relation_size('store_id') / 8192)::int - 1) b, "
                + "LATERAL bt_page_stats('store_id', b) s WHERE s.type = 'l'), "
                + "pg AS (SELECT l.blkno, l.free_size, (SELECT ('x' || split_part(data, ' ', 1))::bit(8)::int FROM bt_page_items('store_id', l.blkno) "
                + "WHERE itemoffset = CASE WHEN l.btpo_next = 0 THEN 1 ELSE 2 END) AS sid FROM leaf l) "
                + "SELECT st.protocol || '://' || st.identifier || ' ' || pg.sid || ' ' || count(*) || ' ' || round(avg(100 - pg.free_size * 100.0 / 8192), 1) "
                + "|| ' ' || (SELECT count(*) FROM alf_node n WHERE n.store_id = pg.sid) "
                + "|| ' ' || (SELECT count(*) FROM alf_node n WHERE n.store_id = pg.sid AND n.uuid::text LIKE '________-____-7%') "
                + "FROM pg JOIN alf_store st ON st.id = pg.sid GROUP BY st.protocol, st.identifier, pg.sid ORDER BY pg.sid";
        try (Connection c = dataSource.getConnection(); Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql))
        {
            while (rs.next())
            {
                String[] f = rs.getString(1).split(" ");
                System.out.println("UUIDMIX_STORE label=" + LABEL + " phase=" + phase + " store=" + f[0] + " store_id=" + f[1] + " leaf_pages=" + f[2]
                        + " density=" + f[3] + " rows=" + f[4] + " v7_rows=" + f[5]);
            }
        }
    }

    private void phase(String name, String statStart) throws Exception
    {
        Thread.sleep(1500); // statistics reach other sessions with a short delay
        String[] a = statStart.split(" ");
        String[] b = query("SELECT n_tup_ins || ' ' || n_tup_upd || ' ' || n_tup_hot_upd FROM pg_stat_user_tables WHERE relname='alf_node'").split(" ");
        System.out.println("UUIDMIX_PHASE label=" + LABEL + " phase=" + name + " tup_ins=" + (Long.parseLong(b[0]) - Long.parseLong(a[0]))
                + " tup_upd=" + (Long.parseLong(b[1]) - Long.parseLong(a[1])) + " tup_hot_upd=" + b[2]);
    }

    private static String sec(long from, long to)
    {
        return String.format("%.1f", (to - from) / 1e9);
    }

    /** Same remap as UuidNodeCreationLoadTest: moves every non-v7 id (all stores) to a low-prefix id. */
    private void lowIds() throws Exception
    {
        String type = "uuid".equals(query("SELECT data_type FROM information_schema.columns WHERE table_name='alf_node' AND column_name='uuid'")) ? "uuid" : "text";
        execute("WITH t AS (SELECT id, row_number() OVER (ORDER BY id) rn FROM alf_node WHERE "
                + "uuid::text NOT LIKE '________-____-7%' AND uuid::text NOT LIKE '00000000-%') "
                + "UPDATE alf_node n SET uuid = ('00000000-0000-0000-0001-' || lpad(to_hex(t.rn), 12, '0'))::" + type + " FROM t WHERE n.id = t.id");
        execute("VACUUM alf_node");
        execute("REINDEX INDEX store_id");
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
