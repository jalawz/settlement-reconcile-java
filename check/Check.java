import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import javax.tools.ToolProvider;

/**
 * Run from the repository folder: java check/Check.java
 * Shows which of the 3 fixes work, for the interviewer. Do not edit anything in check/ or data/.
 * Each check is independent: one can pass while the others fail.
 */
public class Check {
    static Method totalFees, reconcile, load;

    static Map<String, String> L(String id, long cents, String time) {
        return new HashMap<>(Map.of("payout_id", id, "amount_cents", String.valueOf(cents), "sent_time_ny", time));
    }

    static Map<String, String> B(String trace, String id, long cents, String type) {
        return new HashMap<>(Map.of("trace_id", trace, "payout_id", id, "amount_cents", String.valueOf(cents), "type", type));
    }

    @SuppressWarnings("unchecked")
    static Map<String, String> reconcile(List<Map<String, String>> ledger, List<Map<String, String>> bank) throws Exception {
        Map<String, Object> raw = (Map<String, Object>) reconcile.invoke(null, ledger, bank);
        Map<String, String> out = new HashMap<>();
        raw.forEach((k, v) -> out.put(k, String.valueOf(v)));
        return out;
    }

    static boolean checkCutoff() throws Exception {
        Map<String, String> r = reconcile(
                List.of(L("A", 100, "16:59"), L("B", 100, "17:00"), L("C", 100, "17:01"), L("D", 100, "23:10"), L("E", 100, "09:00")),
                List.of(B("t1", "E", 100, "CREDIT")));
        return "missing_at_bank".equals(r.get("A")) && "missing_at_bank".equals(r.get("B"))
                && "pending_next_day".equals(r.get("C")) && "pending_next_day".equals(r.get("D")) && "matched".equals(r.get("E"));
    }

    static boolean checkFees() throws Exception {
        List<Map<String, String>> bank = List.of(B("t1", "F", 250000, "CREDIT"), B("t2", "F", -350, "FEE"),
                B("t3", "G", 5000, "CREDIT"), B("t4", "H", 4000, "CREDIT"), B("t5", "H", -100, "FEE"));
        Map<String, String> r = reconcile(List.of(L("F", 250000, "10:00"), L("G", 5000, "10:00"), L("H", 3900, "10:00")), bank);
        long fees = ((Number) totalFees.invoke(null, bank)).longValue();
        return "matched".equals(r.get("F")) && "matched".equals(r.get("G")) && "amount_mismatch".equals(r.get("H")) && fees == -450;
    }

    @SuppressWarnings("unchecked")
    static boolean checkIds() throws Exception {
        // Passes if reconcile() handles the spaces, or if the candidate's own load() trims them on today's files.
        Map<String, String> fromFiles = reconcile((List<Map<String, String>>) load.invoke(null, "ledger.csv"),
                (List<Map<String, String>>) load.invoke(null, "bank_settlement.csv"));
        boolean filesOk = "matched".equals(fromFiles.get("P-2004")) && "not_in_ledger".equals(fromFiles.get("P-2011"))
                && fromFiles.keySet().stream().noneMatch(k -> !k.equals(k.trim()));
        if (filesOk) return true;
        Map<String, String> r = reconcile(List.of(L("K-1", 700, "10:00"), L("K-2", 800, "10:00")),
                List.of(B("t1", "K-1  ", 700, "CREDIT"), B("t2", "K-2", 800, "CREDIT"), B("t3", " K-3 ", 900, "CREDIT")));
        return r.equals(Map.of("K-1", "matched", "K-2", "matched", "K-3", "not_in_ledger"));
    }

    static List<Map<String, String>> rows(String name) throws Exception {
        List<String> lines = Files.readAllLines(Path.of("data", name));
        String[] header = lines.get(0).split(",");
        List<Map<String, String>> out = new ArrayList<>();
        for (String line : lines.subList(1, lines.size())) {
            if (line.isBlank()) continue;
            String[] cells = line.split(",");
            Map<String, String> row = new HashMap<>();
            for (int i = 0; i < header.length; i++) row.put(header[i], cells[i]);
            out.add(row);
        }
        return out;
    }

    static String digest(String... paths) throws Exception {
        MessageDigest h = MessageDigest.getInstance("SHA-256");
        for (String p : paths) {
            h.update((p + "\0").getBytes("UTF-8"));
            h.update(Files.readAllBytes(Path.of(p)));
        }
        StringBuilder s = new StringBuilder();
        for (byte b : h.digest()) s.append(String.format("%02x", b));
        return s.substring(0, 8);
    }

    static boolean load() {
        try {
            Path out = Files.createTempDirectory("reconcile-check");
            int rc = ToolProvider.getSystemJavaCompiler().run(null, null, System.err, "-d", out.toString(), "Reconcile.java");
            if (rc != 0) {
                System.out.println("Reconcile.java does not compile (errors above)");
                return false;
            }
            Class<?> c = new URLClassLoader(new URL[]{out.toUri().toURL()}).loadClass("Reconcile");
            totalFees = c.getDeclaredMethod("totalFeesCents", List.class);
            reconcile = c.getDeclaredMethod("reconcile", List.class, List.class);
            totalFees.setAccessible(true);
            load = c.getDeclaredMethod("load", String.class);
            load.setAccessible(true);
            reconcile.setAccessible(true);
            return true;
        } catch (Exception e) {
            System.out.println("Reconcile.java does not load: " + e);
            return false;
        }
    }

    interface Fix { boolean run() throws Exception; }

    public static void main(String[] args) throws Exception {
        if (!Files.exists(Path.of("Reconcile.java"))) {
            System.out.println("Run it from the repository folder: java check/Check.java");
            return;
        }
        boolean loaded = load();
        String[] labels = {"Fix 1 Payouts sent after the 17:00 cutoff are pending_next_day",
                "Fix 2 Bank fees do not change a payout's match", "Fix 3 Payout ids with spaces are the same payout"};
        Fix[] fixes = {Check::checkCutoff, Check::checkFees, Check::checkIds};
        int passed = 0;
        for (int i = 0; i < fixes.length; i++) {
            String mark;
            try {
                boolean ok = loaded && fixes[i].run();
                mark = ok ? "pass" : "-";
                if (ok) passed++;
            } catch (Exception e) {
                Throwable t = e.getCause() != null ? e.getCause() : e;
                mark = "error (" + t.getClass().getSimpleName() + ")";
            }
            System.out.println(labels[i] + ": " + mark);
        }
        System.out.println("Fixes working: " + passed + "/3");

        Map<String, String> expected = Map.ofEntries(Map.entry("P-2001", "matched"), Map.entry("P-2002", "matched"),
                Map.entry("P-2003", "matched"), Map.entry("P-2004", "matched"), Map.entry("P-2005", "matched"),
                Map.entry("P-2006", "matched"), Map.entry("P-2007", "matched"), Map.entry("P-2008", "missing_at_bank"),
                Map.entry("P-2009", "pending_next_day"), Map.entry("P-2010", "pending_next_day"), Map.entry("P-2011", "not_in_ledger"));
        String today;
        try {
            today = loaded && reconcile(rows("ledger.csv"), rows("bank_settlement.csv")).equals(expected) ? "yes" : "no";
        } catch (Exception e) {
            today = "error";
        }
        System.out.println("Today's report as finance expects it: " + today);
        System.out.println("Data and check files " + digest("check/Check.java", "data/ledger.csv", "data/bank_settlement.csv"));
    }
}
