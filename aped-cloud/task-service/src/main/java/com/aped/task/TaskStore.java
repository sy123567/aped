package com.aped.task;

import jakarta.annotation.PostConstruct;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 任务服务数据层（落库版，2026-12-08）：原内存 List + AtomicLong 改为 MySQL 库
 *（spring-boot-starter-data-jpa + MySQL，库 aped_task，重启不丢）。
 * 对应原版 employees / pickup_tasks / delivery_tasks / transit_logs / routing_hubs 五表；
 * 表名、列名、种子值均按 ~/workspace/aped_midterm/src/backend/db.js。
 *
 * 种子只在表为空时播（db.js 的 cnt()==0 口径）：
 * - employees：分拣员 S6001 先行插入（id 序 S6001=1, K1001=2, K1002=3, D2001=4,
 *   C3001=5, F4001=6, O5001=7，与 auth-service 账号种子的 employee_id 口径一致）；
 * - routing_hubs：6 行，按 db.js 的播种值；
 * - pickup_tasks / transit_logs / delivery_tasks：无种子行，由接口创建。
 * 已落库后重启不再播种。
 *
 * 对外形态不变：ID 由库自增；时间字段仍为 "yyyy-MM-dd HH:mm:ss" 字符串；
 * 负载按 v_courier_load 定义实时算（揽收任务待接单/已接单计数，派件任务不计），
 * 用聚合查询，不建 SQL 视图。
 */
@Component
public class TaskStore {

    static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    static String now() {
        return LocalDateTime.now().format(FMT);
    }

    /** 等价于 JS 的 +v.toFixed(2)。 */
    static double round2(double v) {
        return new BigDecimal(v).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    /** JSON 数值：整数值输出为整数（与 JS JSON.stringify(Number) 一致）。 */
    static Object num(double v) {
        if (v == Math.rint(v) && Math.abs(v) < 1e15) return (long) v;
        return v;
    }

    /** 全店单一锁：多行写按原版 tx() 的串行语义处理（跨服务写链无分布式事务，同批次 3 口径）。 */
    static final Object lock = new Object();

    private final EmployeeRepository employeeRepo;
    private final RoutingHubRepository hubRepo;
    private final PickupTaskRepository pickupRepo;
    private final DeliveryTaskRepository deliveryRepo;
    private final TransitLogRepository transitRepo;

    @PersistenceContext
    private EntityManager entityManager;

    public TaskStore(EmployeeRepository employeeRepo, RoutingHubRepository hubRepo,
                     PickupTaskRepository pickupRepo, DeliveryTaskRepository deliveryRepo,
                     TransitLogRepository transitRepo) {
        this.employeeRepo = employeeRepo;
        this.hubRepo = hubRepo;
        this.pickupRepo = pickupRepo;
        this.deliveryRepo = deliveryRepo;
        this.transitRepo = transitRepo;
    }

    /** 种子：当且仅当表为空才播（值一字不动照 db.js）；已落库后重启不再播种。 */
    @PostConstruct
    void seed() {
        if (employeeRepo.count() == 0) {
            // 分拣员先行插入（db.js：先补种 sorter，再在主数据里插其余 6 人）
            employeeRepo.save(new Employee("S6001", "分拣员小吴", "sorter", null));
            employeeRepo.save(new Employee("K1001", "快递员小李", "courier", "G-HZ-BJ"));
            employeeRepo.save(new Employee("K1002", "快递员小王", "courier", "G-SH-PD"));
            employeeRepo.save(new Employee("D2001", "调度员老周", "dispatcher", null));
            employeeRepo.save(new Employee("C3001", "理赔专员小陈", "claims", null));
            employeeRepo.save(new Employee("F4001", "财务小赵", "finance", null));
            employeeRepo.save(new Employee("O5001", "运营小孙", "ops", null));
        }
        if (hubRepo.count() == 0) {
            hubRepo.save(new RoutingHub("HGH", "杭州萧山航空枢纽", "air", "浙江省", "杭州市", "浙江,上海,江苏,安徽,江西,福建"));
            hubRepo.save(new RoutingHub("SHA", "上海虹桥航空枢纽", "air", "上海市", "上海市", "上海,江苏,浙江,安徽,山东"));
            hubRepo.save(new RoutingHub("PEK", "北京首都航空枢纽", "air", "北京市", "北京市", "北京,天津,河北,山西,内蒙古,辽宁,吉林,黑龙江"));
            hubRepo.save(new RoutingHub("CAN", "广州白云航空枢纽", "air", "广东省", "广州市", "广东,广西,海南,福建,湖南"));
            hubRepo.save(new RoutingHub("CTU", "成都双流航空枢纽", "air", "四川省", "成都市", "四川,重庆,贵州,云南,西藏"));
            hubRepo.save(new RoutingHub("XIY", "西安咸阳陆运枢纽", "land", "陕西省", "西安市", "陕西,甘肃,宁夏,青海,新疆"));
        }
    }

    /* ---------------- 员工（employees） ---------------- */

    /** id 升序（= 原版表序）。 */
    public List<Employee> employees() {
        return employeeRepo.findAllByOrderByIdAsc();
    }

    public Employee employeeById(Long id) {
        if (id == null) return null;
        return employeeRepo.findById(id).orElse(null);
    }

    /* ---------------- 分拨枢纽（routing_hubs） ---------------- */

    /** code 升序（= 原版 getHubs 的 ORDER BY code，RoutingEngine 按此序命中枢纽）。 */
    public List<RoutingHub> hubs() {
        return hubRepo.findAllByOrderByCodeAsc();
    }

    /* ---------------- 揽收任务（pickup_tasks） ---------------- */

    /** id 升序（= 原版插入序）。 */
    public List<PickupTask> pickupTasks() {
        return pickupRepo.findAllByOrderByIdAsc();
    }

    public PickupTask pickupById(long id) {
        return pickupRepo.findById(id).orElse(null);
    }

    public PickupTask lockPickup(long id) {
        PickupTask t = pickupRepo.findForUpdate(id).orElse(null);
        if (t != null) entityManager.refresh(t, LockModeType.PESSIMISTIC_WRITE);
        return t;
    }

    public List<PickupTask> lockPickupsByOrder(long orderId) {
        return pickupRepo.findByOrderIdForUpdate(orderId);
    }

    @Transactional
    public PickupTask savePickup(PickupTask t) {
        return pickupRepo.save(t);
    }

    /* ---------------- 派件任务（delivery_tasks） ---------------- */

    /** id 升序（= 原版插入序）。 */
    public List<DeliveryTask> deliveryTasks() {
        return deliveryRepo.findAllByOrderByIdAsc();
    }

    public DeliveryTask deliveryById(long id) {
        return deliveryRepo.findById(id).orElse(null);
    }

    public DeliveryTask lockDelivery(long id) {
        DeliveryTask t = deliveryRepo.findForUpdate(id).orElse(null);
        if (t != null) entityManager.refresh(t, LockModeType.PESSIMISTIC_WRITE);
        return t;
    }

    public List<DeliveryTask> lockDeliveriesByWaybill(String waybillNo) {
        return deliveryRepo.findByWaybillNoForUpdate(waybillNo);
    }

    @Transactional
    public DeliveryTask saveDelivery(DeliveryTask t) {
        return deliveryRepo.save(t);
    }

    /* ---------------- 中转登记（transit_logs） ---------------- */

    /** id 升序（= 原版插入序）。 */
    public List<TransitLog> transitLogs() {
        return transitRepo.findAllByOrderByIdAsc();
    }

    @Transactional
    public TransitLog saveTransit(TransitLog t) {
        return transitRepo.save(t);
    }

    /** 运单是否已有 security=1 的中转登记（供 exception-service 定责判定）。 */
    public boolean transitSecurityPassed(String waybillNo) {
        return transitRepo.existsByWaybillNoAndSecurity(waybillNo, 1);
    }

    /** 对应 v_courier_load 的 load：该快递员 status IN ('待接单','已接单') 的揽收任务数（派件任务不计，同原版视图）。 */
    public long courierLoad(long employeeId) {
        return pickupRepo.countByCourierIdAndStatusIn(employeeId, List.of("待接单", "已接单"));
    }
}
