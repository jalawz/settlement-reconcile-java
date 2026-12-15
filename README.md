# Fix the daily payout reconciliation

Every morning, `Reconcile.java` compares our own record of the payouts we sent yesterday (the ledger,
`data/ledger.csv`) with the bank's file of the money that actually moved (`data/bank_settlement.csv`).
All amounts are in cents. Each bank line has a trace number (`trace_id`) and a type: `CREDIT` is the
payout itself, `FEE` is what the bank charged us for it.

Run it from this folder (Java 17 or newer, nothing else to install):

```
java Reconcile.java
```

## How to work

- Read this whole README first.
- Use your usual AI tool the way you normally do. No setup beyond that: no new agents, rules files or notes.
- Think out loud. We will ask you to explain the changes afterwards, without the AI tool.

## Finance's rules

- **Bank cutoff.** The bank only takes payouts sent up to 17:00 New York time. A payout sent **after**
  17:00 settles one business day later, so it is not in today's file yet, and that is normal. Such a
  payout must show `pending_next_day`, not `missing_at_bank`. The ledger's `sent_time_ny` is already in
  New York time. Example: sent 17:20 → `pending_next_day`; sent 16:58 and not in the file → `missing_at_bank`.
- **Fees.** Bank fees never change whether a payout matches. A payout of 2,500.00 dollars with a fee of
  3.50 is `matched` if the bank's `CREDIT` line is 250000 cents. Fees are reported only in the
  "Bank fees today" line.
- **Payout ids.** `P-2004` and `P-2004 ` (with spaces) are the same payout.

## Your task: 6 minutes

Finance says today's report is wrong in **3 ways**, one per rule above. Fix them in `Reconcile.java`, in
any order. If one takes more than 2 minutes, move on.

At 6 minutes we stop. Then run, from this folder:

```
java check/Check.java
```

It shows which fixes work. Do not edit the `check` or `data` folders.
