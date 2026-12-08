package com.aped.customer;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 客户服务数据层（落库版，2026-12-08）：原内存 List/Map 改为 MySQL 库
 *（spring-boot-starter-data-jpa + MySQL，库 aped_customer，重启不丢）。
 * 对外形态不变：列表按 id 升序；createdAt 仍为 "yyyy-MM-dd HH:mm:ss" 字符串；
 * monthly 字段与值一字不动（order/billing 读此字段判月结）。
 * 种子只在表空时播（见 CustomerDataSeeder），已落库后重启不再播种。
 */
@Component
public class CustomerStore {

    static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    static String now() {
        return LocalDateTime.now().format(FMT);
    }

    private final CustomerRepository customers;
    private final GridRepository grids;

    public CustomerStore(CustomerRepository customers, GridRepository grids) {
        this.customers = customers;
        this.grids = grids;
    }

    /** 客户列表，按 id 升序（与原内存版顺序一致）。 */
    public List<Customer> list() {
        return customers.findAllByOrderByIdAsc();
    }

    public Customer byId(long id) {
        return customers.findById(id).orElse(null);
    }

    /** 网格列表，按 grid_code 升序（本服务暂无 grids 接口，仅供内部取用）。 */
    public List<Grid> grids() {
        return grids.findAllByOrderByGridCodeAsc();
    }

    /**
     * 种子播种：当且仅当表为空才播，两张表各自独立判断（种子值照 db.js 一字不动）。
     * 客户 3 条：张三（散客，monthly=0）/ 李四（月结）/ 王五（月结），按原版插入顺序得 id 1/2/3；
     * 网格 7 条：G-HZ-BJ / G-HZ-XH / G-HZ-GS / G-SH-PD / G-SH-XH / G-BJ-CY / G-SZ-NS。
     */
    @Transactional
    public void seedIfEmpty() {
        if (customers.count() == 0) {
            String now = now();
            customers.save(newCustomer("张三", "13800001111", "杭州市滨江区江陵路88号", 0, now));
            customers.save(newCustomer("李四", "13900002222", "杭州市西湖区文三路100号", 1, now));
            customers.save(newCustomer("王五", "13700003333", "上海市浦东新区张江路500号", 1, now));
        }
        if (grids.count() == 0) {
            grids.saveAll(List.of(
                    newGrid("G-HZ-BJ", "浙江省", "杭州市", "滨江区"),
                    newGrid("G-HZ-XH", "浙江省", "杭州市", "西湖区"),
                    newGrid("G-HZ-GS", "浙江省", "杭州市", "拱墅区"),
                    newGrid("G-SH-PD", "上海市", "上海市", "浦东新区"),
                    newGrid("G-SH-XH", "上海市", "上海市", "徐汇区"),
                    newGrid("G-BJ-CY", "北京市", "北京市", "朝阳区"),
                    newGrid("G-SZ-NS", "广东省", "深圳市", "南山区")));
        }
    }

    private static Customer newCustomer(String name, String phone, String addr, int monthly, String createdAt) {
        Customer c = new Customer();
        c.setName(name);
        c.setPhone(phone);
        c.setAddr(addr);
        c.setMonthly(monthly);
        c.setCreatedAt(createdAt);
        return c;
    }

    private static Grid newGrid(String gridCode, String province, String city, String district) {
        Grid g = new Grid();
        g.setGridCode(gridCode);
        g.setProvince(province);
        g.setCity(city);
        g.setDistrict(district);
        return g;
    }
}
