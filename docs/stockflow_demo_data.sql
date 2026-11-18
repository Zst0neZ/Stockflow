-- StockFlow 演示数据（适用于已执行 V1、V2、V3 的 PostgreSQL 数据库）
-- 可重复执行：商品、仓库和库存按业务唯一键更新，流水按 request_id 去重。
-- 建议导入前先备份目标数据库。本脚本不会删除任何现有数据。

begin;

insert into products (sku, name, unit, safety_stock, enabled)
values
    ('DEMO-LAPTOP-14', '14 英寸商务笔记本', '台', 10.000, true),
    ('DEMO-MOUSE-WL', '无线办公鼠标', '个', 20.000, true),
    ('DEMO-KEYBOARD', '机械键盘', '个', 8.000, true),
    ('DEMO-MONITOR-27', '27 英寸显示器', '台', 6.000, true),
    ('DEMO-CABLE-C', 'USB-C 数据线', '条', 30.000, true),
    ('DEMO-LEGACY-HUB', '旧款 USB 扩展坞', '个', 0.000, false)
on conflict (sku) do update set
    name = excluded.name,
    safety_stock = excluded.safety_stock,
    enabled = excluded.enabled,
    updated_at = current_timestamp;

insert into warehouses (code, name, address, enabled)
values
    ('DEMO-MEL', '墨尔本中心仓', '120 Collins Street, Melbourne VIC', true),
    ('DEMO-SYD', '悉尼中心仓', '88 George Street, Sydney NSW', true),
    ('DEMO-BNE', '布里斯班备用仓', '40 Queen Street, Brisbane QLD', true)
on conflict (code) do update set
    name = excluded.name,
    address = excluded.address,
    enabled = excluded.enabled,
    updated_at = current_timestamp;

-- 当前库存。部分数量刻意低于安全库存，方便验证低库存筛选。
insert into inventory (product_id, warehouse_id, quantity)
select p.id, w.id, sample.quantity
from (values
    ('DEMO-LAPTOP-14', 'DEMO-MEL', 65.000::numeric),
    ('DEMO-MOUSE-WL', 'DEMO-MEL', 24.000::numeric),
    ('DEMO-KEYBOARD', 'DEMO-MEL', 6.000::numeric),
    ('DEMO-LAPTOP-14', 'DEMO-SYD', 35.000::numeric),
    ('DEMO-MONITOR-27', 'DEMO-SYD', 12.000::numeric),
    ('DEMO-CABLE-C', 'DEMO-BNE', 40.000::numeric),
    ('DEMO-MONITOR-27', 'DEMO-BNE', 3.000::numeric)
) as sample(sku, warehouse_code, quantity)
join products p on p.sku = sample.sku
join warehouses w on w.code = sample.warehouse_code
on conflict (product_id, warehouse_id) do update set
    quantity = excluded.quantity,
    version = inventory.version + 1,
    updated_at = current_timestamp;

-- 库存流水需要关联一个真实用户。优先选启用的 operator；没有 operator 时选任意启用用户。
-- 如果数据库完全没有启用用户，只跳过流水，不影响商品、仓库和当前库存数据。
do $$
declare
    demo_operator_id bigint;
begin
    select u.id into demo_operator_id
    from users u
    where u.enabled = true
    order by case when exists (
        select 1 from user_roles ur
        join roles r on r.id = ur.role_id
        where ur.user_id = u.id and r.code = 'operator'
    ) then 0 else 1 end, u.id
    limit 1;

    if demo_operator_id is null then
        raise notice '没有启用用户：已导入商品、仓库和当前库存，库存流水已跳过。';
    else
        insert into inventory_transactions (
            request_id, product_id, warehouse_id, type, change_quantity,
            before_quantity, after_quantity, reason, note, operator_id, created_at
        )
        select sample.request_id::uuid, p.id, w.id, sample.type, sample.change_quantity,
               sample.before_quantity, sample.after_quantity, sample.reason, sample.note,
               demo_operator_id, sample.created_at
        from (values
            ('10000000-0000-0000-0000-000000000001', 'DEMO-LAPTOP-14', 'DEMO-MEL', 'STOCK_IN', 80.000::numeric, 0.000::numeric, 80.000::numeric, '演示采购入库', '第一批商务电脑', current_timestamp - interval '12 days'),
            ('10000000-0000-0000-0000-000000000002', 'DEMO-LAPTOP-14', 'DEMO-MEL', 'STOCK_OUT', -15.000::numeric, 80.000::numeric, 65.000::numeric, '演示销售出库', '企业客户订单', current_timestamp - interval '9 days'),
            ('10000000-0000-0000-0000-000000000003', 'DEMO-MOUSE-WL', 'DEMO-MEL', 'STOCK_IN', 24.000::numeric, 0.000::numeric, 24.000::numeric, '演示采购入库', null, current_timestamp - interval '8 days'),
            ('10000000-0000-0000-0000-000000000004', 'DEMO-KEYBOARD', 'DEMO-MEL', 'STOCK_IN', 8.000::numeric, 0.000::numeric, 8.000::numeric, '演示采购入库', null, current_timestamp - interval '7 days'),
            ('10000000-0000-0000-0000-000000000005', 'DEMO-KEYBOARD', 'DEMO-MEL', 'ADJUSTMENT', -2.000::numeric, 8.000::numeric, 6.000::numeric, '演示盘点调整', '盘点发现两件损坏', current_timestamp - interval '5 days'),
            ('10000000-0000-0000-0000-000000000006', 'DEMO-LAPTOP-14', 'DEMO-SYD', 'STOCK_IN', 35.000::numeric, 0.000::numeric, 35.000::numeric, '演示调拨入库', '初始化悉尼仓库存', current_timestamp - interval '6 days'),
            ('10000000-0000-0000-0000-000000000007', 'DEMO-MONITOR-27', 'DEMO-SYD', 'STOCK_IN', 12.000::numeric, 0.000::numeric, 12.000::numeric, '演示采购入库', null, current_timestamp - interval '4 days'),
            ('10000000-0000-0000-0000-000000000008', 'DEMO-CABLE-C', 'DEMO-BNE', 'STOCK_IN', 40.000::numeric, 0.000::numeric, 40.000::numeric, '演示采购入库', null, current_timestamp - interval '3 days'),
            ('10000000-0000-0000-0000-000000000009', 'DEMO-MONITOR-27', 'DEMO-BNE', 'STOCK_IN', 3.000::numeric, 0.000::numeric, 3.000::numeric, '演示采购入库', '用于低库存提示演示', current_timestamp - interval '1 day')
        ) as sample(request_id, sku, warehouse_code, type, change_quantity,
                    before_quantity, after_quantity, reason, note, created_at)
        join products p on p.sku = sample.sku
        join warehouses w on w.code = sample.warehouse_code
        on conflict (request_id) do nothing;

        raise notice '库存流水已关联到用户 ID %。', demo_operator_id;
    end if;
end $$;

commit;

-- 导入后快速检查：
-- select sku, name, safety_stock, enabled from products where sku like 'DEMO-%' order by sku;
-- select code, name, enabled from warehouses where code like 'DEMO-%' order by code;
-- select count(*) as demo_transaction_count from inventory_transactions
-- where request_id::text like '10000000-0000-0000-0000-%';
