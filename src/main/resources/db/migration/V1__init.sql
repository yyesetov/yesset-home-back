-- YESSET home schema (docs/BACKEND.md §4). Money: bigint tenge. Percent: numeric(5,2).
-- IDs are text: seed rows use readable ids ("item0"), API-created rows use UUIDs.
-- seq gives a stable creation order when created_at is equal.

create table users (
    id            varchar(64) primary key,
    seq           bigserial   not null,
    login         varchar(32) not null,
    name          varchar(80) not null,
    role          varchar(10) not null check (role in ('admin', 'seller')),
    active        boolean     not null default true,
    password_hash text        not null,
    created_at    timestamptz not null,
    updated_at    timestamptz not null
);
create unique index users_login_lower_key on users (lower(login));

create table sessions (
    id         uuid primary key,
    user_id    varchar(64) not null references users (id),
    token_hash bytea       not null,
    created_at timestamptz not null,
    expires_at timestamptz not null,
    revoked_at timestamptz,
    ip         varchar(64),
    user_agent varchar(300)
);
create unique index sessions_token_hash_key on sessions (token_hash);
create index sessions_user_id_idx on sessions (user_id) where revoked_at is null;

create table products (
    id            varchar(64)  primary key,
    seq           bigserial    not null,
    sku           varchar(40)  not null,
    name          varchar(120) not null,
    category      varchar(40)  not null check (category in ('Диваны', 'Кровати', 'Кресла', 'Комоды', 'Тумбы', 'Шкафы',
                                                            'Журнальные столы', 'Панели', 'Книжные шкафчики')),
    collection    varchar(80)  not null,
    supplier      varchar(80)  not null default '',
    material      varchar(160) not null default '',
    dimensions    varchar(60)  not null default '',
    photo_url     varchar(500),
    price         bigint       not null check (price >= 0),
    cost_price    bigint       not null check (cost_price >= 0),
    shipping_cost bigint       not null check (shipping_cost >= 0),
    quantity      integer      not null default 0,
    reserved      integer      not null default 0,
    in_transit    integer      not null default 0,
    created_at    timestamptz  not null,
    updated_at    timestamptz  not null,
    constraint products_stock_check check (
        reserved >= 0 and in_transit >= 0 and reserved <= quantity and quantity <= 999999 and in_transit <= 999999)
);
create unique index products_sku_lower_key on products (lower(sku));

create table stock_movements (
    id              varchar(64)  primary key,
    seq             bigserial    not null,
    product_id      varchar(64)  references products (id) on delete set null,
    product_name    varchar(120) not null,
    product_sku     varchar(40)  not null,
    type            varchar(20)  not null check (type in ('initial', 'receipt', 'sale', 'reserve', 'unreserve',
                                                         'sale_from_reserve', 'return', 'write_off', 'supplier_order',
                                                         'transit_receipt')),
    quantity        integer      not null check (quantity between 1 and 999999),
    unit_price      bigint,
    payment_method  varchar(12)  check (payment_method in ('card', 'installment')),
    commission_rate numeric(5, 2) not null default 0,
    tax_rate        numeric(5, 2) not null default 0,
    commission      bigint       not null default 0,
    tax             bigint       not null default 0,
    revenue         bigint       not null default 0,
    profit          bigint       not null default 0,
    balance_after   integer      not null,
    note            varchar(300) not null default '',
    user_id         varchar(64)  references users (id),
    created_at      timestamptz  not null
);
create index stock_movements_product_created_idx on stock_movements (product_id, created_at);
create index stock_movements_created_idx on stock_movements (created_at, seq);

create table settings (
    id                       smallint primary key check (id = 1),
    owner_name               varchar(80)   not null,
    city                     varchar(80)   not null,
    location                 varchar(120)  not null,
    tax_rate                 numeric(5, 2) not null check (tax_rate between 0 and 100),
    card_payment_rate        numeric(5, 2) not null check (card_payment_rate between 0 and 100),
    installment_payment_rate numeric(5, 2) not null check (installment_payment_rate between 0 and 100),
    monthly_fixed_costs      bigint        not null check (monthly_fixed_costs >= 0),
    updated_at               timestamptz   not null default now()
);
-- Defaults: Astana 2026 simplified tax 3 % (maslikhat decision 349/46-VIII), card 1 %, installment 12.5 %.
insert into settings (id, owner_name, city, location, tax_rate, card_payment_rate, installment_payment_rate, monthly_fixed_costs)
values (1, 'Ерген', 'Астана', 'ТЦ Ncity', 3, 1, 12.5, 1200000);

create table photos (
    id          uuid primary key,
    storage_key varchar(200) not null,
    size        integer      not null,
    created_by  varchar(64)  references users (id),
    created_at  timestamptz  not null
);

create table supply_offers (
    id              varchar(64) primary key,
    seq             bigserial   not null,
    product_id      varchar(64) not null references products (id) on delete cascade,
    supplier        varchar(80) not null,
    delivery_method varchar(80) not null,
    delivery_days   integer     not null check (delivery_days between 0 and 999),
    cost_price      bigint      not null check (cost_price >= 0),
    shipping_cost   bigint      not null check (shipping_cost >= 0)
);
create index supply_offers_product_idx on supply_offers (product_id);

create table plan_items (
    id       varchar(64)   primary key,
    seq      bigserial     not null,
    board    varchar(10)   not null check (board in ('tasks', 'content', 'launch')),
    title    varchar(160)  not null,
    tag      varchar(80)   not null,
    due_date date,
    done     boolean       not null default false,
    owner    varchar(80),
    format   varchar(80),
    note     varchar(3000) not null default ''
);

create table audit_log (
    id        bigserial primary key,
    at        timestamptz not null,
    user_id   varchar(64),
    action    varchar(40) not null,
    entity    varchar(40),
    entity_id varchar(64),
    details   text,
    ip        varchar(64)
);
create index audit_log_at_idx on audit_log (at);
