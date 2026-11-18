create table inventory_transactions (
    id bigint generated always as identity primary key,
    request_id uuid not null,
    product_id bigint not null,
    warehouse_id bigint not null,
    type varchar(20) not null,
    change_quantity numeric(19, 3) not null,
    before_quantity numeric(19, 3) not null,
    after_quantity numeric(19, 3) not null,
    reason varchar(200) not null,
    note varchar(500),
    operator_id bigint not null,
    created_at timestamptz not null default current_timestamp,

    constraint uk_inventory_transactions_request_id unique (request_id),
    constraint fk_inventory_transactions_product foreign key (product_id) references products(id),
    constraint fk_inventory_transactions_warehouse foreign key (warehouse_id) references warehouses(id),
    constraint fk_inventory_transactions_operator foreign key (operator_id) references users(id),
    constraint ck_inventory_transactions_type check (type in ('STOCK_IN', 'STOCK_OUT', 'ADJUSTMENT')),
    constraint ck_inventory_transactions_change check (change_quantity <> 0 and change_quantity <> 'NaN'::numeric),
    constraint ck_inventory_transactions_before check (before_quantity >= 0 and before_quantity <> 'NaN'::numeric),
    constraint ck_inventory_transactions_after check (after_quantity >= 0 and after_quantity <> 'NaN'::numeric),
    constraint ck_inventory_transactions_balance check (after_quantity = before_quantity + change_quantity),
    constraint ck_inventory_transactions_reason check (length(trim(reason)) > 0)
);

create index idx_inventory_transactions_product_created on inventory_transactions(product_id, created_at desc);
create index idx_inventory_transactions_warehouse_created on inventory_transactions(warehouse_id, created_at desc);
create index idx_inventory_transactions_operator on inventory_transactions(operator_id);

comment on table inventory_transactions is '不可修改的库存变化流水；库存更新与流水插入必须处于同一事务';
comment on column inventory_transactions.request_id is '客户端每次库存操作生成的幂等请求标识';
comment on column inventory_transactions.change_quantity is '正数表示增加，负数表示减少';
