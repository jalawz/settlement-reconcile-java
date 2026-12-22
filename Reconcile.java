import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Daily reconciliation: does every payout in our ledger match what the bank settled today?
 *
 * data/ledger.csv           ours:      payout_id, amount_cents, sent_time_ny (time we sent it, New York time, HH:mm)
 * data/bank_settlement.csv  the bank:  trace_id, payout_id, amount_cents, type (CREDIT or FEE)
 *
 * Run: java Reconcile.java
 */
public class Reconcile {

    private static final LocalTime BANK_CUTOFF = LocalTime.of(17, 0);

    /** Cents the bank settled for each payout: {payout_id: cents}. */
    static Map<String, Long> settledCents(List<Map<String, String>> bank) {
        Map<String, Long> settled = new HashMap<>();
        for (Map<String, String> row : bank) {
            if (!"CREDIT".equals(row.get("type"))) continue;
            settled.merge(row.get("payout_id").trim(), Long.parseLong(row.get("amount_cents")), Long::sum);
        }
        return settled;
    }

    /** Total bank fees of the day, in cents (negative). */
    static long totalFeesCents(List<Map<String, String>> bank) {
        long total = 0;
        for (Map<String, String> row : bank) {
            if (row.get("type").equals("FEE")) total += Long.parseLong(row.get("amount_cents"));
        }
        return total;
    }

    /** Return {payout_id: result}. Results: matched, amount_mismatch, missing_at_bank, pending_next_day, not_in_ledger. */
    static Map<String, String> reconcile(List<Map<String, String>> ledger, List<Map<String, String>> bank) {
        Map<String, Long> settled = settledCents(bank);
        Map<String, String> results = new TreeMap<>();
        for (Map<String, String> row : ledger) {
            String id = row.get("payout_id").trim();
            long cents = Long.parseLong(row.get("amount_cents"));
            if (!settled.containsKey(id)) {
                boolean afterCutoff = LocalTime.parse(row.get("sent_time_ny")).isAfter(BANK_CUTOFF);
                results.put(id, afterCutoff ? "pending_next_day" : "missing_at_bank");
            } else if (settled.get(id) == cents) {
                results.put(id, "matched");
            } else {
                results.put(id, "amount_mismatch");
            }
        }
        for (String id : settled.keySet()) {
            results.putIfAbsent(id, "not_in_ledger");
        }
        return results;
    }

    static List<Map<String, String>> load(String name) throws IOException {
        List<String> lines = Files.readAllLines(Path.of("data", name));
        String[] header = lines.get(0).split(",");
        List<Map<String, String>> rows = new ArrayList<>();
        for (String line : lines.subList(1, lines.size())) {
            if (line.isBlank()) continue;
            String[] cells = line.split(",");
            Map<String, String> row = new HashMap<>();
            for (int i = 0; i < header.length; i++) row.put(header[i], cells[i]);
            rows.add(row);
        }
        return rows;
    }

    public static void main(String[] args) throws IOException {
        List<Map<String, String>> ledger = load("ledger.csv"), bank = load("bank_settlement.csv");
        reconcile(ledger, bank).forEach((id, result) -> System.out.println("[" + id + "]  " + result));
        System.out.println("Bank fees today (cents): " + totalFeesCents(bank));
    }
}
