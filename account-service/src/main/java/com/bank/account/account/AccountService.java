package com.bank.account.account;

import com.bank.account.account.dto.MoneyMovementRequest;
import com.bank.account.ledger.EntryType;
import com.bank.account.ledger.LedgerEntry;
import com.bank.account.ledger.LedgerEntryRepository;
import com.bank.common.error.ApiException;
import com.bank.common.error.ErrorCode;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Currency;
import java.util.List;
import java.util.UUID;

@Service
public class AccountService {

    private final AccountRepository accounts;
    private final LedgerEntryRepository ledger;

    public AccountService(AccountRepository accounts, LedgerEntryRepository ledger) {
        this.accounts = accounts;
        this.ledger = ledger;
    }

    @Transactional
    public Account open(UUID customerId, String currency) {
        return accounts.save(new Account(customerId, normalizeCurrency(currency)));
    }

    @Transactional(readOnly = true)
    public List<Account> list(UUID customerId) {
        return accounts.findByCustomerIdOrderByCreatedAtAsc(customerId);
    }

    @Transactional(readOnly = true)
    public Account getAccount(UUID accountId, UUID customerId) {
        return accounts.findById(accountId)
                .orElseThrow(() -> ApiException.notFound("Account not found"));
    }

    @Transactional(readOnly = true)
    public Page<LedgerEntry> ledger(UUID accountId, UUID customerId, Pageable pageable) {
        Account account = requireOwned(accountId, customerId);
        return ledger.findByAccountIdOrderByCreatedAtDescIdDesc(account.getId(), pageable);
    }

    @Transactional
    public void close(UUID accountId, UUID customerId) {
        Account account = requireOwned(accountId, customerId);
        accounts.delete(account);
    }

    /** Account lookup for trusted internal callers; no ownership filter. */
    @Transactional(readOnly = true)
    public Account getInternal(UUID accountId) {
        return accounts.findById(accountId)
                .orElseThrow(() -> ApiException.notFound("Account not found"));
    }

    @Transactional
    public LedgerEntry debit(UUID accountId, MoneyMovementRequest request) {
        Account account = accounts.findById(accountId)
                .orElseThrow(() -> ApiException.notFound("Account not found"));
        requireCurrency(account, request.currency());

        long newBalance = account.getBalanceMinor() - request.amount();
        accounts.updateBalance(account.getId(), newBalance);

        return ledger.save(new LedgerEntry(account.getId(), EntryType.DEBIT, request.amount(),
                request.reference(), newBalance));
    }

    @Transactional
    public LedgerEntry credit(UUID accountId, MoneyMovementRequest request) {
        Account account = accounts.findByIdForUpdate(accountId)
                .orElseThrow(() -> ApiException.notFound("Account not found"));
        requireCurrency(account, request.currency());

        account.credit(request.amount());

        return ledger.save(new LedgerEntry(account.getId(), EntryType.CREDIT, request.amount(),
                request.reference(), account.getBalanceMinor()));
    }

    private Account requireOwned(UUID accountId, UUID customerId) {
        return accounts.findByIdAndCustomerId(accountId, customerId)
                .orElseThrow(() -> ApiException.notFound("Account not found"));
    }

    private static void requireCurrency(Account account, String currency) {
        if (!account.getCurrency().equals(currency)) {
            throw new ApiException(ErrorCode.CURRENCY_MISMATCH,
                    "Account currency is " + account.getCurrency() + " but request currency is " + currency);
        }
    }

    static String normalizeCurrency(String currency) {
        try {
            return Currency.getInstance(currency).getCurrencyCode();
        } catch (IllegalArgumentException | NullPointerException e) {
            throw ApiException.validation("currency: not a valid ISO 4217 code");
        }
    }
}
