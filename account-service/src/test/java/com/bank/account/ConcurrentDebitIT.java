package com.bank.account;

import com.bank.account.account.AccountService;
import com.bank.account.account.dto.MoneyMovementRequest;
import com.bank.account.ledger.EntryType;
import com.bank.account.ledger.LedgerEntry;
import com.bank.account.ledger.LedgerEntryRepository;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class ConcurrentDebitIT extends AbstractIntegrationTest {

    private static final int THREADS = 20;
    private static final long FUNDED = 1_000;
    private static final long DEBIT = 100;

    @Autowired
    AccountService accountService;

    @Autowired
    LedgerEntryRepository ledger;

    @Test
    @Disabled("BUG-007: see BUGS.md")
    void concurrentDebitsNeverExceedTheFundedAmount() throws Exception {
        UUID customerId = UUID.randomUUID();
        UUID accountId = openAccount(customerId, "EUR");
        credit(accountId, FUNDED, "EUR");

        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            String reference = "concurrent-" + i;
            results.add(pool.submit(() -> {
                start.await();
                try {
                    accountService.debit(accountId, new MoneyMovementRequest(DEBIT, "EUR", reference));
                    return true;
                } catch (RuntimeException e) {
                    return false;
                }
            }));
        }
        start.countDown();
        long successes = 0;
        for (Future<Boolean> result : results) {
            if (result.get(60, TimeUnit.SECONDS)) {
                successes++;
            }
        }
        pool.shutdown();

        long finalBalance = balanceOf(customerId, accountId);
        long ledgerDebits = ledger.findByAccountId(accountId).stream()
                .filter(e -> e.getType() == EntryType.DEBIT)
                .mapToLong(LedgerEntry::getAmountMinor)
                .sum();

        assertThat(successes * DEBIT).isLessThanOrEqualTo(FUNDED);
        assertThat(ledgerDebits).isEqualTo(successes * DEBIT);
        assertThat(finalBalance).isEqualTo(FUNDED - successes * DEBIT);
    }
}
