create table accounts (
    id            uuid primary key,
    customer_id   uuid        not null,
    currency      varchar(3)  not null,
    balance_minor bigint      not null default 0,
    version       bigint      not null default 0,
    created_at    timestamptz not null default now(),
    constraint ck_accounts_balance_non_negative check (balance_minor >= 0),
    constraint ck_accounts_currency_format check (currency ~ '^[A-Z]{3}$')
);

create index ix_accounts_customer_id on accounts (customer_id);

-- Ledger rows outlive closed accounts, so account_id deliberately has no foreign key.
create table ledger_entries (
    id                  uuid primary key,
    account_id          uuid         not null,
    type                varchar(6)   not null,
    amount_minor        bigint       not null,
    reference           varchar(255) not null,
    balance_after_minor bigint       not null,
    created_at          timestamptz  not null default now(),
    constraint ck_ledger_entries_type check (type in ('DEBIT', 'CREDIT'))
);

create index ix_ledger_entries_account_created on ledger_entries (account_id, created_at desc);

create function ledger_entries_append_only() returns trigger
    language plpgsql as
$$
begin
    raise exception 'ledger_entries is append-only';
end;
$$;

create trigger trg_ledger_entries_append_only
    before update or delete on ledger_entries
    for each row execute function ledger_entries_append_only();
