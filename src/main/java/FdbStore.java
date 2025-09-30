import com.apple.foundationdb.*;
import com.apple.foundationdb.directory.*;
import com.apple.foundationdb.tuple.Tuple;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;

public class FdbStore implements AutoCloseable {
    static { FDB.selectAPIVersion(740); }
    private final FDB fdb = FDB.instance();
    private final Database db;
    private final ObjectMapper om = new ObjectMapper();
    private final DirectorySubspace root;

    public FdbStore(String clusterFile) throws Exception {
        this.db = (clusterFile == null || clusterFile.isBlank()) ? fdb.open() : fdb.open(clusterFile);
        this.root = db.run(tr -> DirectoryLayer.getDefault().createOrOpen(tr, List.of("b")).join());
    }

    private byte[] k(String tenant, String id, String suff) {
        return Tuple.from("b", tenant, id, suff).pack();
    }

    public void putMeta(String tenant, String id, Metadata m) {
        db.run(tr -> {
            try {
                byte[] meta = om.writeValueAsBytes(m);
                tr.set(k(tenant,id,"meta"), meta);
                tr.set(k(tenant,id,"state"), new byte[]{1});
            } catch (Exception e) { throw new RuntimeException(e); }
            return null;
        });
    }

    public Optional<Metadata> getMeta(String tenant, String id) {
        return db.read(tr -> {
            byte[] raw = tr.get(k(tenant,id,"meta")).join();
            if (raw == null) return Optional.empty();
            try { return Optional.of(om.readValue(raw, Metadata.class)); }
            catch (Exception e) { throw new RuntimeException(e); }
        });
    }

    public List<String> listIds(String tenant, String prefix, int limit) {
        return db.read(tr -> {
            byte[] begin = Tuple.from("b", tenant, prefix).pack();
            // rango hasta prefix + 0xFF para acotar ids que comparten prefijo
            byte[] end   = Tuple.from("b", tenant, prefix + "\uFFFF").pack();
            List<String> out = new ArrayList<>();
            for (KeyValue kv : tr.getRange(begin, end, limit)) {
                Tuple t = Tuple.fromBytes(kv.getKey());
                // ("b", tenant, objId, suff)
                String objId = (String) t.get(2);
                if (!out.contains(objId)) out.add(objId);
            }
            return out;
        });
    }

    public boolean delete(String tenant, String id) {
        return db.run(tr -> {
            boolean existed = tr.get(k(tenant,id,"meta")).join()!=null;
            tr.clear(k(tenant,id,"meta"));
            tr.clear(k(tenant,id,"state"));
            return existed;
        });
    }

    @Override public void close() { db.close(); }
}