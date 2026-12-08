create table customers (
    id            uuid primary key,
    email         varchar(254) not null,
    password_hash varchar(100) not null,
    full_name     varchar(200) not null,
    created_at    timestamptz  not null default now(),
    constraint uk_customers_email unique (email)
);
