package com.stockflow.backend.inventory;

import com.stockflow.backend.product.Product;
import com.stockflow.backend.product.ProductRepository;
import com.stockflow.backend.product.ProductRequest;
import com.stockflow.backend.product.ProductService;
import com.stockflow.backend.user.User;
import com.stockflow.backend.user.UserRepository;
import com.stockflow.backend.warehouse.Warehouse;
import com.stockflow.backend.warehouse.WarehouseRepository;
import com.stockflow.backend.warehouse.WarehouseService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.time.Instant;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class InventoryConcurrencyIntegrationTest {
    @Autowired InventoryService service;
    @Autowired InventoryRepository inventoryRepository;
    @Autowired InventoryTransactionRepository transactionRepository;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired UserRepository userRepository;
    @Autowired ProductService productService;
    @Autowired WarehouseService warehouseService;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactionManager;

    private Product product;
    private Warehouse warehouse;
    private User operator;

    @BeforeEach
    void setUp() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        product = productRepository.save(new Product("TEST-" + suffix, "并发测试商品", "件", BigDecimal.ONE));
        warehouse = warehouseRepository.save(new Warehouse("TEST-" + suffix, "并发测试仓", "测试地址"));
        operator = userRepository.save(new User("test_" + suffix, "not-used-by-test", "并发测试用户"));
        Inventory stock = new Inventory(product, warehouse);
        stock.changeQuantity(new BigDecimal("10.000"));
        inventoryRepository.saveAndFlush(stock);
    }

    @AfterEach
    void tearDown() {
        transactionRepository.deleteByProductId(product.getId());
        inventoryRepository.findByProductIdAndWarehouseId(product.getId(), warehouse.getId())
                .ifPresent(inventoryRepository::delete);
        productRepository.deleteById(product.getId());
        warehouseRepository.deleteById(warehouse.getId());
        userRepository.deleteById(operator.getId());
    }

    @Test
    void concurrentOverdrawAllowsOnlyOneWithdrawal() throws Exception {
        InventoryOperationRequest first = operation(UUID.randomUUID(), TransactionType.STOCK_OUT, "8.000", "并发出库 A");
        InventoryOperationRequest second = operation(UUID.randomUUID(), TransactionType.STOCK_OUT, "8.000", "并发出库 B");

        List<Throwable> failures = runConcurrently(first, second);

        assertThat(failures).hasSize(1);
        assertThat(failures.getFirst()).isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("库存不足");
        assertThat(currentQuantity()).isEqualByComparingTo("2.000");
        assertThat(transactionRepository.countByProductIdAndWarehouseId(product.getId(), warehouse.getId()))
                .isEqualTo(1);
    }

    @Test
    void concurrentRetryWithSameRequestIdChangesStockOnce() throws Exception {
        UUID requestId = UUID.randomUUID();
        InventoryOperationRequest request = operation(requestId, TransactionType.STOCK_IN, "5.000", "重复请求测试");

        List<Throwable> failures = runConcurrently(request, request);

        assertThat(failures).isEmpty();
        assertThat(currentQuantity()).isEqualByComparingTo("15.000");
        assertThat(transactionRepository.countByProductIdAndWarehouseId(product.getId(), warehouse.getId()))
                .isEqualTo(1);
    }

    @Test
    void invalidOperationRollsBackWholeBatch() {
        BatchInventoryOperationRequest batch = new BatchInventoryOperationRequest(List.of(
                operation(UUID.randomUUID(), TransactionType.STOCK_IN, "5.000", "批量入库"),
                operation(UUID.randomUUID(), TransactionType.STOCK_OUT, "100.000", "批量超量出库")
        ));

        assertThatThrownBy(() -> service.operateBatch(batch, operator.getId()))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("库存不足");
        assertThat(currentQuantity()).isEqualByComparingTo("10.000");
        assertThat(transactionRepository.countByProductIdAndWarehouseId(product.getId(), warehouse.getId()))
                .isZero();
    }

    @Test
    void staleAdjustmentLeavesAllOperationsInBatchUnapplied() {
        var stockIn = operation(UUID.randomUUID(), TransactionType.STOCK_IN, "2.000", "批量入库");
        var adjustment = operation(UUID.randomUUID(), TransactionType.ADJUSTMENT, "8.000", "盘点");
        var preview = service.preview(new BatchInventoryOperationRequest(List.of(stockIn, adjustment)));
        assertThat(preview.valid()).isTrue();
        assertThat(preview.operations().get(1).beforeQuantity()).isEqualByComparingTo("12.000");

        service.operate(operation(UUID.randomUUID(), TransactionType.STOCK_IN, "5.000", "并发入库"), operator.getId());
        var confirmed = new BatchInventoryOperationRequest(List.of(stockIn,
                withExpectedVersion(adjustment, preview.operations().get(1).inventoryVersion())));

        assertThatThrownBy(() -> service.operateBatch(confirmed, operator.getId()))
                .isInstanceOf(InventoryPreviewStaleException.class);
        assertThat(currentQuantity()).isEqualByComparingTo("15.000");
        assertThat(transactionRepository.findByRequestId(stockIn.requestId())).isEmpty();
        assertThat(transactionRepository.findByRequestId(adjustment.requestId())).isEmpty();
    }

    @Test
    void newAdjustmentRequiresVersionButSuccessfulRequestCanBeRetriedAfterStockChanges() {
        var draft = operation(UUID.randomUUID(), TransactionType.ADJUSTMENT, "8.000", "盘点");
        assertThatThrownBy(() -> service.operate(draft, operator.getId()))
                .isInstanceOf(InventoryPreviewStaleException.class);

        Long version = service.preview(new BatchInventoryOperationRequest(List.of(draft)))
                .operations().getFirst().inventoryVersion();
        var confirmed = withExpectedVersion(draft, version);
        var completed = service.operate(confirmed, operator.getId());
        service.operate(operation(UUID.randomUUID(), TransactionType.STOCK_IN, "2.000", "后续入库"), operator.getId());

        var retry = service.operate(confirmed, operator.getId());
        assertThat(retry.id()).isEqualTo(completed.id());
        assertThat(retry.afterQuantity()).isEqualByComparingTo("8.000");
        assertThat(currentQuantity()).isEqualByComparingTo("10.000");
        assertThat(transactionRepository.countByProductIdAndWarehouseId(product.getId(), warehouse.getId()))
                .isEqualTo(2);
    }

    @Test
    void batchUsesTheSameInitialVersionForRepeatedAdjustmentsToMissingStock() {
        inventoryRepository.findByProductIdAndWarehouseId(product.getId(), warehouse.getId())
                .ifPresent(inventoryRepository::delete);
        var stockIn = operation(UUID.randomUUID(), TransactionType.STOCK_IN, "5.000", "首次入库");
        var firstAdjustment = operation(UUID.randomUUID(), TransactionType.ADJUSTMENT, "4.000", "盘点 A");
        var secondAdjustment = operation(UUID.randomUUID(), TransactionType.ADJUSTMENT, "6.000", "盘点 B");
        var preview = service.preview(new BatchInventoryOperationRequest(List.of(stockIn, firstAdjustment, secondAdjustment)));

        assertThat(preview.valid()).isTrue();
        assertThat(preview.operations()).extracting(InventoryOperationPreview::inventoryVersion).containsExactly(-1L, -1L, -1L);
        var batch = new BatchInventoryOperationRequest(List.of(stockIn,
                withExpectedVersion(firstAdjustment, -1L), withExpectedVersion(secondAdjustment, -1L)));
        var completed = service.operateBatch(batch, operator.getId());
        var retry = service.operateBatch(batch, operator.getId());

        assertThat(retry.transactions()).extracting(InventoryTransactionResponse::id)
                .containsExactlyElementsOf(completed.transactions().stream().map(InventoryTransactionResponse::id).toList());
        assertThat(currentQuantity()).isEqualByComparingTo("6.000");
        assertThat(transactionRepository.countByProductIdAndWarehouseId(product.getId(), warehouse.getId()))
                .isEqualTo(3);
    }

    @Test
    void productDisableWaitsForConcurrentStockIn() throws Exception {
        setStockToZero();
        assertCatalogChangeBlockedByStockIn(() -> productService.setEnabled(product.getId(), false), "商品仍有库存");
        assertThat(productRepository.findById(product.getId()).orElseThrow().isEnabled()).isTrue();
    }

    @Test
    void warehouseDisableWaitsForConcurrentStockIn() throws Exception {
        setStockToZero();
        assertCatalogChangeBlockedByStockIn(() -> warehouseService.setEnabled(warehouse.getId(), false), "仓库仍有库存");
        assertThat(warehouseRepository.findById(warehouse.getId()).orElseThrow().isEnabled()).isTrue();
    }

    @Test
    void productUnitUpdateWaitsForFirstConcurrentTransaction() throws Exception {
        var update = new ProductRequest(product.getSku(), product.getName(), "箱", product.getSafetyStock());
        assertCatalogChangeBlockedByStockIn(() -> productService.update(product.getId(), update), "不能修改计量单位");
        assertThat(productRepository.findById(product.getId()).orElseThrow().getUnit()).isEqualTo("件");
    }

    @Test
    void inventorySearchIncludesDatabasePagedResult() {
        var page = service.list(product.getSku(), warehouse.getId(), false, 0, 20);

        assertThat(page.totalElements()).isEqualTo(1);
        assertThat(page.content()).singleElement().satisfies(item -> {
            assertThat(item.productId()).isEqualTo(product.getId());
            assertThat(item.warehouseId()).isEqualTo(warehouse.getId());
            assertThat(item.quantity()).isEqualByComparingTo("10.000");
        });
    }

    @Test
    void transactionSearchSupportsExclusiveDateRangeAndPagination() {
        service.operate(operation(UUID.randomUUID(), TransactionType.STOCK_IN, "2.000", "日期筛选测试"),
                operator.getId());

        var page = service.listTransactions(TransactionType.STOCK_IN, product.getId(), warehouse.getId(),
                operator.getId(), Instant.now().minusSeconds(60), Instant.now().plusSeconds(60), 0, 20);

        assertThat(page.totalElements()).isEqualTo(1);
        assertThat(page.content()).singleElement().satisfies(item ->
                assertThat(item.reason()).isEqualTo("日期筛选测试"));
    }

    @Test
    void emptyKeywordCanPageProductsAndWarehouses() {
        assertThat(productService.list(null, null, 0, 20).content()).isNotEmpty();
        assertThat(warehouseService.list(null, null, 0, 20).content()).isNotEmpty();
    }

    private List<Throwable> runConcurrently(InventoryOperationRequest first,
                                            InventoryOperationRequest second) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ConcurrentLinkedQueue<Throwable> failures = new ConcurrentLinkedQueue<>();
        Callable<Void> firstTask = task(first, ready, start, failures);
        Callable<Void> secondTask = task(second, ready, start, failures);
        Future<Void> firstFuture = executor.submit(firstTask);
        Future<Void> secondFuture = executor.submit(secondTask);
        ready.await(5, TimeUnit.SECONDS);
        start.countDown();
        firstFuture.get(10, TimeUnit.SECONDS);
        secondFuture.get(10, TimeUnit.SECONDS);
        executor.shutdownNow();
        return List.copyOf(failures);
    }

    private Callable<Void> task(InventoryOperationRequest request, CountDownLatch ready,
                                CountDownLatch start, ConcurrentLinkedQueue<Throwable> failures) {
        return () -> {
            ready.countDown();
            start.await(5, TimeUnit.SECONDS);
            try { service.operate(request, operator.getId()); }
            catch (Throwable error) { failures.add(error); }
            return null;
        };
    }

    private InventoryOperationRequest operation(UUID id, TransactionType type, String quantity, String reason) {
        return new InventoryOperationRequest(id, type, product.getId(), warehouse.getId(),
                new BigDecimal(quantity), reason, null, null);
    }

    private InventoryOperationRequest withExpectedVersion(InventoryOperationRequest draft, Long version) {
        return new InventoryOperationRequest(draft.requestId(), draft.type(), draft.productId(), draft.warehouseId(),
                draft.quantity(), draft.reason(), draft.note(), version);
    }

    private void setStockToZero() {
        Inventory stock = inventoryRepository.findByProductIdAndWarehouseId(product.getId(), warehouse.getId()).orElseThrow();
        stock.changeQuantity(BigDecimal.ZERO);
        inventoryRepository.saveAndFlush(stock);
    }

    private void assertCatalogChangeBlockedByStockIn(Runnable catalogChange, String conflictMessage) throws Exception {
        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            var transaction = new TransactionTemplate(transactionManager);
            var contenderPid = new CompletableFuture<Integer>();
            Future<?> contender = transaction.execute(status -> {
                service.operate(operation(UUID.randomUUID(), TransactionType.STOCK_IN, "2.000", "并发入库"), operator.getId());
                Future<?> future = executor.submit(() -> transaction.executeWithoutResult(ignored -> {
                    contenderPid.complete(jdbc.queryForObject("select pg_backend_pid()", Integer.class));
                    catalogChange.run();
                }));
                awaitDatabaseLock(future, contenderPid);
                return future;
            });
            assertThatThrownBy(() -> contender.get(5, TimeUnit.SECONDS))
                    .isInstanceOf(ExecutionException.class)
                    .cause().isInstanceOf(ResponseStatusException.class).hasMessageContaining(conflictMessage);
        }
    }

    private void awaitDatabaseLock(Future<?> contender, CompletableFuture<Integer> contenderPid) {
        try {
            int pid = contenderPid.get(5, TimeUnit.SECONDS);
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (!contender.isDone() && System.nanoTime() < deadline) {
                if (Boolean.TRUE.equals(jdbc.queryForObject("select cardinality(pg_blocking_pids(?)) > 0",
                        Boolean.class, pid))) {
                    return;
                }
                Thread.sleep(10);
            }
            throw new AssertionError("基础资料变更没有等待库存事务的行锁");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AssertionError("等待数据库行锁时被中断", exception);
        } catch (ExecutionException | TimeoutException exception) {
            throw new AssertionError("无法获取并发事务的 PostgreSQL 进程编号", exception);
        }
    }

    private BigDecimal currentQuantity() {
        return inventoryRepository.findByProductIdAndWarehouseId(product.getId(), warehouse.getId())
                .orElseThrow().getQuantity();
    }
}
