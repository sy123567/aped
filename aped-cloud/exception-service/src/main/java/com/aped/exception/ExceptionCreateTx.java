package com.aped.exception;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 异常单按运单幂等登记。锁内查未关闭单再插入；并发冲突由未关闭运单唯一约束挡住，
 * 调用方在新事务中读取已有单。
 */
@Service
public class ExceptionCreateTx {

    private final ExceptionRepository exceptions;

    public ExceptionCreateTx(ExceptionRepository exceptions) {
        this.exceptions = exceptions;
    }

    @Transactional(readOnly = true)
    public ExceptionRecord findOpen(String waybillNo) {
        if (waybillNo == null || waybillNo.isBlank()) return null;
        for (ExceptionRecord existing : exceptions.findByWaybillNoOrderByIdDesc(waybillNo)) {
            if (!"已关闭".equals(existing.getStatus())) return existing;
        }
        return null;
    }

    @Transactional
    public ExceptionRecord insertLocked(String waybillNo, String type, String photos, String descText) {
        if (waybillNo != null && !waybillNo.isBlank()) {
            var open = exceptions.findOpenByWaybillNoForUpdate(waybillNo);
            if (!open.isEmpty()) return open.get(0);
        }
        ExceptionRecord r = new ExceptionRecord();
        r.setWaybillNo(waybillNo);
        r.setType(type);
        r.setPhotos(photos == null ? "" : photos);
        r.setDescText(descText == null ? "" : descText);
        r.setStatus("待处理");
        r.setCreatedAt(ExceptionStore.now());
        r.setClosedAt(null);
        r.setSeverity("中度");
        return exceptions.save(r);
    }
}
