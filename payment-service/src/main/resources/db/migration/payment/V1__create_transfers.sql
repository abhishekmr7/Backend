create table transfers (
    id              uuid primary key,
    customer_id     uuid         not null,
    from_account_id uuid         not null,
    to_account_id   uuid         not null,
    amount_minor    bigint       not null,
    currency        varchar(3)   not null,
    status          varchar(16)  not null,
    idempotency_key varchar(128) not null,
    request_hash    varchar(64)  not null,
    created_at      timestamptz  not null default now(),
    constraint uk_transfers_idempotency_key unique (idempotency_key),
    constraint ck_transfers_status check (status in ('PENDING', 'COMPLETED', 'FAILED'))
);

create index ix_transfers_customer_created on transfers (customer_id, created_at desc);
