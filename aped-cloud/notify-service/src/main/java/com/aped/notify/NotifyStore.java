package com.aped.notify;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 通知服务数据层（落库版，2026-12-08）：原内存 List + AtomicLong 改为 MySQL 库
 *（spring-boot-starter-data-jpa + MySQL，库 aped_notify，重启不丢）。
 * 对外形态不变：ID 由库自增（重启后继续递增，不再从 1 重排）；列表新通知在前；
 * createdAt 仍为 "yyyy-MM-dd HH:mm:ss" 字符串。
 */
@Component
public class NotifyStore {

    static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    static String now() {
        return LocalDateTime.now().format(FMT);
    }

    private final NoticeRepository repo;

    public NotifyStore(NoticeRepository repo) {
        this.repo = repo;
    }

    @Transactional
    public Notice create(String type, String refNo, String content, String recipient) {
        return create(type, refNo, content, recipient, null);
    }

    public Notice create(String type, String refNo, String content, String recipient, String eventId) {
        Notice n = new Notice();
        n.setType(type);
        n.setRefNo(refNo);
        n.setContent(content);
        n.setRecipient(recipient);
        n.setCreatedAt(now());
        n.setRead(false);
        n.setEventId(eventId);
        return repo.save(n);
    }

    /** 新通知在前；refNo 为空时返回全部。 */
    public List<Notice> list(String refNo) {
        if (refNo == null || refNo.isEmpty()) {
            return repo.findAllByOrderByIdDesc();
        }
        return repo.findByRefNoOrderByIdDesc(refNo);
    }

    public Notice byId(long id) {
        return repo.findById(id).orElse(null);
    }

    @Transactional
    public Notice markRead(long id) {
        Notice n = repo.findById(id).orElse(null);
        if (n == null) {
            return null;
        }
        n.setRead(true);
        return repo.save(n);
    }
}
