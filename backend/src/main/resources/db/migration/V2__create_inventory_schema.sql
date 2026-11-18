-- V2 尚未执行：统一创建商品、仓库和二者之间的当前库存。
-- 先创建被引用的基础表，再创建带外键的库存表。
create table products (
    id bigint generated always as identity primary key,
    sku varchar(64) not null,
    name varchar(100) not null,
    unit varchar(20) not null,
    safety_stock numeric(19, 3) not null default 0,
    enabled boolean not null default true,
    created_at timestamptz not null default current_timestamp,
    updated_at timestamptz not null default current_timestamp,

    constraint uk_products_sku unique (sku),
    constraint ck_products_sku check (length(trim(sku)) > 0 and sku = trim(sku)),
    constraint ck_products_name check (length(trim(name)) > 0),
    constraint ck_products_unit check (length(trim(unit)) > 0),
    constraint ck_products_safety_stock check (
        safety_stock >= 0 and safety_stock <> 'NaN'::numeric
    )
);

comment on table products is '商品基础资料，不保存分仓实际库存';
comment on column products.sku is '唯一商品编码，区分大小写，不允许首尾空格';
comment on column products.unit is '计量单位，例如 件、箱、kg';
comment on column products.safety_stock is '商品级安全库存阈值，后续在各仓库分别比较';
comment on column products.enabled is '启用状态；停用保留商品及历史引用';

create table warehouses (
    id bigint generated always as identity primary key,
    code varchar(64) not null,
    name varchar(100) not null,
    address varchar(255) not null,
    enabled boolean not null default true,
    created_at timestamptz not null default current_timestamp,
    updated_at timestamptz not null default current_timestamp,

    constraint uk_warehouses_code unique (code),
    constraint ck_warehouses_code check (length(trim(code)) > 0 and code = trim(code)),
    constraint ck_warehouses_name check (length(trim(name)) > 0),
    constraint ck_warehouses_address check (length(trim(address)) > 0)
);

comment on table warehouses is '仓库基础资料，不保存具体商品的实际库存';
comment on column warehouses.code is '唯一仓库编码，区分大小写，不允许首尾空格';
comment on column warehouses.address is '仓库实际地址';
comment on column warehouses.enabled is '启用状态；停用保留仓库及历史引用';

create table inventory (
    id bigint generated always as identity primary key,
    product_id bigint not null,
    warehouse_id bigint not null,
    quantity numeric(19, 3) not null default 0,
    version bigint not null default 0,
    created_at timestamptz not null default current_timestamp,
    updated_at timestamptz not null default current_timestamp,

    constraint uk_inventory_product_warehouse unique (product_id, warehouse_id),
    constraint fk_inventory_product foreign key (product_id) references products(id),
    constraint fk_inventory_warehouse foreign key (warehouse_id) references warehouses(id),
    constraint ck_inventory_quantity check (quantity >= 0 and quantity <> 'NaN'::numeric),
    constraint ck_inventory_version check (version >= 0)
);

create index idx_inventory_warehouse_id on inventory(warehouse_id);

comment on table inventory is '商品在指定仓库中的当前库存，每个商品和仓库组合唯一';
comment on column inventory.quantity is '按商品计量单位保存的实际库存数量，不在商品表或仓库表重复保存';
comment on column inventory.version is '库存并发控制版本，后续由应用乐观锁逻辑维护';
