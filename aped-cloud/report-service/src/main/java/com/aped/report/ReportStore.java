package com.aped.report;

import jakarta.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 报表服务独占数据：kpi_weights（按全量计划归 report-service）。
 * 落库版（2026-12-08）：原内存 SEED 改为 MySQL 库（spring-boot-starter-data-jpa + MySQL，
 * 库 aped_report，重启不丢）。种子照原版 db.js 全新库：四指标权重合计恰为 1。
 * getWeights() 对应原版 kpi.js——按 weight 降序取行，权重和不为 1 时按比例归一到 1
 * （此处种子和为 1，归一后不变）。KPI 原始行实时从 task/billing 取，不存库。
 */
@Component
public class ReportStore {

    public record Weight(String metric, String label, double weight, int direction, String note) {}

    static final List<Weight> SEED = List.of(
            new Weight("pickups", "揽收量", 0.20, 1, "统计期内已揽收任务数"),
            new Weight("deliveries", "签收量", 0.30, 1, "统计期内已签收任务数"),
            new Weight("on_time", "准时率", 0.35, 1, "承诺时效内签收 ÷ 签收总数"),
            new Weight("exception", "异常率", 0.15, -1, "派送异常 ÷ 作业总量（逆向指标）"));

    private final KpiWeightRepository repo;

    public ReportStore(KpiWeightRepository repo) {
        this.repo = repo;
    }

    /** 种子当且仅当表为空时播一次；已落库后重启不再播种。 */
    @PostConstruct
    @Transactional
    public void seedIfEmpty() {
        if (repo.count() == 0) {
            List<KpiWeight> rows = new ArrayList<>();
            for (Weight w : SEED) {
                rows.add(new KpiWeight(w.metric(), w.label(), w.weight(), w.direction(), w.note()));
            }
            repo.saveAll(rows);
        }
    }

    /** 对应 kpi.js getWeights()：ORDER BY weight DESC + 按比例归一。 */
    public List<Weight> getWeights() {
        List<KpiWeight> rows = repo.findAllByOrderByWeightDesc();
        double sum = rows.stream().mapToDouble(KpiWeight::getWeight).sum();
        List<Weight> out = new ArrayList<>();
        for (KpiWeight w : rows) {
            double nw = sum > 0 ? w.getWeight() / sum : 1.0 / rows.size();
            out.add(new Weight(w.getMetric(), w.getLabel(), nw, w.getDirection(), w.getNote()));
        }
        return out;
    }
}
