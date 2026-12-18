package com.aped.rate;

import jakarta.annotation.PostConstruct;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 运价/规则数据层（落库版，2026-12-08）：原静态内存副本改为 MySQL 库
 * （spring-boot-starter-data-jpa + MySQL，库 aped_rate，重启不丢），
 * PricingEngine 的静态内存仍是计费热路径，只读内存、不直接碰库。
 *
 * 启动流程（@PostConstruct）：
 * 1. 表空才播种子（种子值照 db.js 一字不动；saveAll 单次调用自带事务）；
 * 2. 把库值载入 PricingEngine 内存（replaceProducts / replaceRules，只替换数据不写库）；
 * 3. 把自己绑为 PricingEngine 的写库出口：此后 PUT 改价/改规则
 *    调 updateProduct/updateRule 时都先写库再改内存，重启后不再恢复种子值
 *    （向原版 SQLite 行为看齐，原版 PUT 就是持久的）。
 */
@Component
public class RateStore implements PricingEngine.RatePersistence {

    private final ProductRepository products;
    private final PricingRuleRepository rules;

    public RateStore(ProductRepository products, PricingRuleRepository rules) {
        this.products = products;
        this.rules = rules;
    }

    @PostConstruct
    public void init() {
        if (products.count() == 0) {
            products.saveAll(List.of(
                    new RateProduct("P_ND", "次日达", 1.2, 24, 1, 12, 4, 6000, 1, 1),
                    new RateProduct("P_GD", "隔日达", 1.0, 48, 1, 12, 4, 6000, 2, 1),
                    new RateProduct("P_JJ", "经济件", 0.85, 72, 1, 10, 3.5, 6000, 3, 1)));
        }
        if (rules.count() == 0) {
            // 种子值/单位/备注照 db.js；键顺序与 PricingEngine.seedRules 一致
            rules.saveAll(List.of(
                    new PricingRule("min_charge", 12, "元", "最低一票收费"),
                    new PricingRule("fuel_rate", 0.08, "比例", "燃油附加费，按基础运费计提"),
                    new PricingRule("insured_rate", 0.003, "比例", "保价费率（保价额×费率）"),
                    new PricingRule("pack_fee", 2, "元", "包装服务费"),
                    new PricingRule("overweight_kg", 30, "kg", "超重阈值"),
                    new PricingRule("overweight_fee", 15, "元", "超重附加费"),
                    new PricingRule("oversize_cm", 100, "cm", "超长阈值（单边）"),
                    new PricingRule("oversize_fee", 20, "元", "超长附加费"),
                    new PricingRule("monthly_discount", 0.95, "比例", "月结协议折扣"),
                    new PricingRule("zone_same_city", 0.9, "系数", "同城计费系数"),
                    new PricingRule("zone_same_province", 1.0, "系数", "省内计费系数"),
                    new PricingRule("zone_region", 1.15, "系数", "同大区（华东）计费系数"),
                    new PricingRule("zone_cross", 1.35, "系数", "跨大区计费系数"),
                    new PricingRule("zone_remote", 1.8, "系数", "偏远地区计费系数")));
        }

        List<PricingEngine.Product> loaded = products.findAllByOrderBySortAsc().stream()
                .map(p -> new PricingEngine.Product(p.getCode(), p.getName(), p.getCoef(),
                        p.getPromiseHours(), p.getFirstKg(), p.getFirstPrice(), p.getContPrice(),
                        p.getVolDivisor(), p.getSort(), p.getActive()))
                .toList();
        PricingEngine.replaceProducts(loaded);

        Map<String, PricingRule> byKey = new LinkedHashMap<>();
        for (PricingRule r : rules.findAll()) {
            byKey.put(r.getKey(), r);
        }
        LinkedHashMap<String, Double> loadedRules = new LinkedHashMap<>();
        for (String key : PricingEngine.ruleKeys()) {
            PricingRule r = byKey.get(key);
            if (r != null) {
                loadedRules.put(key, r.getValue());
            }
        }
        PricingEngine.replaceRules(loadedRules);

        PricingEngine.bindPersistence(this);
    }

    @Override
    public void saveProduct(PricingEngine.Product p) {
        products.save(new RateProduct(p.code(), p.name(), p.coef(), p.promiseHours(),
                p.firstKg(), p.firstPrice(), p.contPrice(), p.volDivisor(), p.sort(), p.active()));
    }

    @Override
    public void saveRule(String key, double value) {
        PricingRule r = rules.findById(key).orElseGet(() -> {
            PricingRule created = new PricingRule();
            created.setKey(key);
            created.setUnit(PricingEngine.ruleUnit(key));
            created.setNote(PricingEngine.ruleNote(key));
            return created;
        });
        r.setValue(value);
        rules.save(r);
    }
}
