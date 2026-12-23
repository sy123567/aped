package com.aped.order;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 下单幂等：先占坑（PROCESSING），成功后写入首次响应；失败则释放键。
 * 不带 Idempotency-Key 时调用方应直接跳过本服务。
 */
@Service
public class OrderIdempotencyService {

    static final Pattern KEY_PATTERN = Pattern.compile("^[A-Za-z0-9._:-]{8,128}$");
    private static final long STALE_MS = 30_000L;
    private static final String[] HASH_FIELDS = {
            "customer_id", "sender", "recv_name", "recv_phone", "recv_addr", "category",
            "weight", "slot", "product", "length", "width", "height", "insured", "volumeL"
    };

    private final OrderIdempotencyRepository repo;
    private final ObjectMapper mapper;

    public OrderIdempotencyService(OrderIdempotencyRepository repo, ObjectMapper mapper) {
        this.repo = repo;
        this.mapper = mapper.copy()
                .configure(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY, true)
                .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true);
    }

    public boolean validKey(String key) {
        return key != null && KEY_PATTERN.matcher(key).matches();
    }

    public String hashBody(Map<String, Object> body) {
        Map<String, Object> canon = new LinkedHashMap<>();
        Map<String, Object> src = body == null ? Map.of() : body;
        for (String field : HASH_FIELDS) {
            if (src.containsKey(field)) canon.put(field, src.get(field));
        }
        try {
            byte[] json = mapper.writeValueAsBytes(canon);
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(json);
            return HexFormat.of().formatHex(digest);
        } catch (JsonProcessingException | NoSuchAlgorithmException e) {
            throw new IllegalStateException("幂等正文哈希失败", e);
        }
    }

    public sealed interface Gate {
        record Fresh() implements Gate {}
        record Replay(Map<String, Object> data) implements Gate {}
        record Reject(String error, HttpStatus status) implements Gate {}
    }

    @Transactional
    public Gate enter(String userId, String key, String hash) {
        Optional<OrderIdempotency> existing = repo.findByUserIdAndIdemKey(userId, key);
        if (existing.isEmpty()) {
            try {
                OrderIdempotency row = new OrderIdempotency();
                row.setUserId(userId);
                row.setIdemKey(key);
                row.setRequestHash(hash);
                row.setStatus(OrderIdempotency.PROCESSING);
                row.setCreatedAtMs(System.currentTimeMillis());
                repo.saveAndFlush(row);
                return new Gate.Fresh();
            } catch (DataIntegrityViolationException e) {
                existing = repo.findByUserIdAndIdemKey(userId, key);
                if (existing.isEmpty()) {
                    return new Gate.Reject("相同下单请求正在处理，请稍后重试", HttpStatus.CONFLICT);
                }
            }
        }
        return inspect(existing.get(), hash);
    }

    private Gate inspect(OrderIdempotency row, String hash) {
        if (!hash.equals(row.getRequestHash())) {
            return new Gate.Reject("幂等键已用于另一笔下单请求", HttpStatus.UNPROCESSABLE_ENTITY);
        }
        if (OrderIdempotency.DONE.equals(row.getStatus())) {
            return new Gate.Replay(readData(row.getResponseJson()));
        }
        if (System.currentTimeMillis() - row.getCreatedAtMs() > STALE_MS) {
            row.setCreatedAtMs(System.currentTimeMillis());
            repo.save(row);
            return new Gate.Fresh();
        }
        return new Gate.Reject("相同下单请求正在处理，请稍后重试", HttpStatus.CONFLICT);
    }

    @Transactional
    public void complete(String userId, String key, Map<String, Object> data) {
        OrderIdempotency row = repo.findByUserIdAndIdemKey(userId, key).orElse(null);
        if (row == null) return;
        try {
            row.setStatus(OrderIdempotency.DONE);
            row.setResponseJson(mapper.writeValueAsString(data));
            repo.save(row);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("幂等响应写入失败", e);
        }
    }

    @Transactional
    public void abort(String userId, String key) {
        repo.findByUserIdAndIdemKey(userId, key).ifPresent(row -> {
            if (OrderIdempotency.PROCESSING.equals(row.getStatus())) {
                repo.delete(row);
            }
        });
    }

    private Map<String, Object> readData(String json) {
        if (json == null || json.isBlank()) return Map.of();
        try {
            return mapper.readValue(json, new TypeReference<LinkedHashMap<String, Object>>() {});
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("幂等响应读取失败", e);
        }
    }
}
