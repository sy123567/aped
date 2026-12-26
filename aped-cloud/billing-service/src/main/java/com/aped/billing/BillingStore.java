package com.aped.billing;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 账单服务数据层（落库版，2026-12-08）：原内存 List + AtomicLong 改为 MySQL 库
 *（spring-boot-starter-data-jpa + MySQL，库 aped_billing，重启不丢）。
 * 对外形态不变：ID 由库自增（重启后继续递增，不再从 1 重排）；账单号 BILL+… 与运单号
 * 88+…（8826+…）的生成规则不变，只是计数从“数内存行”改成“数库里行”，同日同流水
 * 规则与原版一致；种子：bills / bill_items / receipts / waybills 四张表在 db.js 里
 * 均无种子行，表空也不播种，数据由接口创建。
 * 实体字段沿用内存版的包内可见字段，控制器读写方式不变；写操作由各 save* 方法
 * 显式落库（控制器在原 synchronized(store.lock) 块内先改字段再调 save，与原版
 * tx() 的串行语义一致）。
 */
@Component
public class BillingStore {

    static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /* ---------------- JS 数值语义（与 rate-service PricingEngine 同口径） ---------------- */

    /** 等价于 JS 的 +v.toFixed(2)。 */
    static double round2(double v) {
        return new BigDecimal(v).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    /** JS 模板字符串里的数字形态：整数不带小数，其余最短表示。 */
    static String fmt(double v) {
        if (v == Math.rint(v) && Math.abs(v) < 1e15) return Long.toString((long) v);
        return Double.toString(v);
    }

    /** JSON 数值：整数值输出为整数（与 JS JSON.stringify(Number) 一致）。 */
    static Object num(double v) {
        if (v == Math.rint(v) && Math.abs(v) < 1e15) return (long) v;
        return v;
    }

    static String now() {
        return LocalDateTime.now().format(FMT);
    }

    /* ---------------- 客户种子（与原版 db.js 一致；Feign 不可用时的兜底 + 运单计费查月结标记） ---------------- */

    public record Cust(long id, String name, String phone, String addr, int monthly) {}

    static final List<Cust> CUSTOMER_SEED = List.of(
            new Cust(1, "张三", "13800001111", "杭州市滨江区江陵路88号", 0),
            new Cust(2, "李四", "13900002222", "杭州市西湖区文三路100号", 1),
            new Cust(3, "王五", "13700003333", "上海市浦东新区张江路500号", 1));

    static Cust seedCustomer(Long id) {
        if (id == null) return null;
        for (Cust c : CUSTOMER_SEED) if (c.id() == id) return c;
        return null;
    }

    /* ---------------- 持久化（MySQL + JPA） ---------------- */

    private final BillRepository billRepo;
    private final BillItemRepository itemRepo;
    private final ReceiptRepository receiptRepo;
    private final WaybillRepository waybillRepo;
    private final BillingNoAllocator allocator;

    public BillingStore(BillRepository billRepo, BillItemRepository itemRepo,
                        ReceiptRepository receiptRepo, WaybillRepository waybillRepo,
                        BillingNoAllocator allocator) {
        this.billRepo = billRepo;
        this.itemRepo = itemRepo;
        this.receiptRepo = receiptRepo;
        this.waybillRepo = waybillRepo;
        this.allocator = allocator;
    }

    /** 全店单一锁：出账/冻结/核销都是多行写，按原版 tx() 的串行语义处理。 */
    static final Object lock = new Object();

    /* ---------------- 读（与原内存版的遍历口径一致） ---------------- */

    /** ORDER BY b.id DESC（账单列表用）。 */
    List<Bill> billsDesc() {
        return billRepo.findAllByOrderByIdDesc();
    }

    /** 插入序 = id 升序（内部聚合、出账幂等扫描用）。 */
    List<Bill> billsAsc() {
        return billRepo.findAllByOrderByIdAsc();
    }

    /** ORDER BY w.id DESC（运单查询用）。 */
    List<Waybill> waybillsDesc() {
        return waybillRepo.findAllByOrderByIdDesc();
    }

    /** 插入序 = id 升序（内部聚合用，与原版全表扫描一致）。 */
    List<Waybill> waybillsAsc() {
        return waybillRepo.findAllByOrderByIdAsc();
    }

    List<String> billNos() {
        List<String> nos = new ArrayList<>();
        for (Bill b : billRepo.findAll()) nos.add(b.billNo);
        return nos;
    }

    List<String> waybillNos() {
        List<String> nos = new ArrayList<>();
        for (Waybill w : waybillRepo.findAll()) nos.add(w.waybillNo);
        return nos;
    }

    Waybill waybillByNo(String no) {
        return waybillRepo.findByWaybillNo(no).orElse(null);
    }

    Waybill waybillByOrderId(Long orderId) {
        if (orderId == null) return null;
        return waybillRepo.findByOrderId(orderId).orElse(null);
    }

    Waybill lockWaybillByOrderId(Long orderId) {
        if (orderId == null) return null;
        return waybillRepo.findByOrderIdForUpdate(orderId).orElse(null);
    }

    Waybill lockWaybill(String no) {
        return waybillRepo.findByWaybillNoForUpdate(no).orElse(null);
    }

    Bill billById(long id) {
        return billRepo.findById(id).orElse(null);
    }

    Bill lockBill(long id) {
        return billRepo.findForUpdate(id).orElse(null);
    }

    Bill lockBillByCustomerPeriod(long customerId, String period) {
        return billRepo.findByCustomerIdAndPeriodForUpdate(customerId, period).orElse(null);
    }

    Bill billByCustomerPeriod(long customerId, String period) {
        return billRepo.findByCustomerIdAndPeriod(customerId, period).orElse(null);
    }

    BillItem itemById(long id) {
        return itemRepo.findById(id).orElse(null);
    }

    BillItem lockItem(long id) {
        return itemRepo.findForUpdate(id).orElse(null);
    }

    String nextBillNo() {
        return allocator.next("BILL", "BILL", 4);
    }

    String nextWaybillNo() {
        return allocator.next("WB", "88", 5);
    }

    List<BillItem> itemsOf(long billId) {
        return itemRepo.findByBillIdOrderByIdAsc(billId);
    }

    List<Receipt> receiptsOf(long billId) {
        return receiptRepo.findByBillIdOrderByIdAsc(billId);
    }

    /* ---------------- 写（显式落库；ID 由库自增，save 后回填） ---------------- */

    @Transactional
    public Bill saveBill(Bill bill) {
        return billRepo.save(bill);
    }

    @Transactional
    public BillItem saveItem(BillItem item) {
        return itemRepo.save(item);
    }

    @Transactional
    public Receipt saveReceipt(Receipt receipt) {
        return receiptRepo.save(receipt);
    }

    @Transactional
    public Waybill saveWaybill(Waybill waybill) {
        return waybillRepo.save(waybill);
    }

    /**
     * 对应 helpers.js nextNo(prefix, table, col, width)：
     * 前缀 + yymmdd + 定长流水，流水 = 当日同前缀已有单量 + 1，撞号则继续 +1。
     * existingNos 现取自库里全量单号（数库里行，与原版数表行一致）。
     */
    String nextNo(String prefix, int width, List<String> existingNos) {
        String base = prefix + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyMMdd"));
        long count = existingNos.stream().filter(n -> n != null && n.startsWith(base)).count();
        long n = count + 1;
        String no;
        while (true) {
            no = base + String.format("%0" + width + "d", n);
            if (!existingNos.contains(no)) return no;
            n++;
        }
    }
}
