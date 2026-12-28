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
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 下单幂等：占坑时发放 owner_token；落单必须仍持有该令牌。
 * 超时接管会换新令牌，旧请求即使计费晚到也不能再写订单或覆盖完成结果。
 */
@Service
public class OrderIdempotencyService {

    static final Pattern KEY_PATTERN = Pattern.compile("^[A-Za-z0-9._:-]{8,128}$");
    /** 大于计费超时 + 发号重试上限，降低误接管；真正防覆盖靠 owner_token。 */
    static final long STALE_MS = 60_000L;
    private static final String[] HASH_FIELDS = {
            "customer_id", "sender", "recv_name", "recv_phone", "recv_addr", "category",
            "weight", "slot", "product", "length", "width", "height", "insured", "volumeL"
    };

    private final OrderIdempotencyRepository repo;
    private final OrderRepository orders;
    private final ObjectMapper mapper;

    public OrderIdempotencyService(OrderIdempotencyRepository repo, OrderRepository orders, ObjectMapper mapper) {
        this.repo = repo;
        this.orders = orders;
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
        record Fresh(String ownerToken) implements Gate {}
        record Replay(Map<String, Object> data) implements Gate {}
        record Reject(String error, HttpStatus status) implements Gate {}
    }

    @Transactional
    public Gate enter(String userId, String endpoint, String key, String hash) {
        Optional<OrderIdempotency> existing = repo.findByUserIdAndEndpointAndIdemKey(userId, endpoint, key);
        if (existing.isEmpty()) {
            try {
                String token = newToken();
                OrderIdempotency row = new OrderIdempotency();
                row.setUserId(userId);
                row.setEndpoint(endpoint);
                row.setIdemKey(key);
                row.setRequestHash(hash);
                row.setStatus(OrderIdempotency.PROCESSING);
                row.setOwnerToken(token);
                row.setGeneration(1);
                row.setCreatedAtMs(System.currentTimeMillis());
                repo.saveAndFlush(row);
                return new Gate.Fresh(token);
            } catch (DataIntegrityViolationException e) {
                existing = repo.findByUserIdAndEndpointAndIdemKey(userId, endpoint, key);
                if (existing.isEmpty()) {
                    return new Gate.Reject("相同下单请求正在处理，请稍后重试", HttpStatus.CONFLICT);
                }
            }
        }
        return inspect(existing.get(), userId, endpoint, key, hash);
    }

    /** 落单失败或失去所有权后，再看一次键的最新状态。 */
    @Transactional
    public Gate recheck(String userId, String endpoint, String key, String hash) {
        return repo.findByUserIdAndEndpointAndIdemKey(userId, endpoint, key)
                .map(row -> inspect(row, userId, endpoint, key, hash))
                .orElseGet(() -> new Gate.Reject("相同下单请求正在处理，请稍后重试", HttpStatus.CONFLICT));
    }

    private Gate inspect(OrderIdempotency row, String userId, String endpoint, String key, String hash) {
        if (!hash.equals(row.getRequestHash())) {
            return new Gate.Reject("幂等键已用于另一笔下单请求", HttpStatus.UNPROCESSABLE_ENTITY);
        }
        if (row.getOrderId() != null || OrderIdempotency.DONE.equals(row.getStatus())) {
            Map<String, Object> data = replayData(row);
            if (data != null) return new Gate.Replay(data);
            return new Gate.Reject("相同下单请求正在处理，请稍后重试", HttpStatus.CONFLICT);
        }
        long now = System.currentTimeMillis();
        if (now - row.getCreatedAtMs() > STALE_MS) {
            String newToken = newToken();
            int n = repo.takeOverStale(userId, endpoint, key, row.getCreatedAtMs(), row.getGeneration(), newToken, now);
            if (n == 1) return new Gate.Fresh(newToken);
            return repo.findByUserIdAndEndpointAndIdemKey(userId, endpoint, key)
                    .map(latest -> {
                        if (latest.getOrderId() != null || OrderIdempotency.DONE.equals(latest.getStatus())) {
                            Map<String, Object> data = replayData(latest);
                            if (data != null) return new Gate.Replay(data);
                        }
                        return new Gate.Reject("相同下单请求正在处理，请稍后重试", HttpStatus.CONFLICT);
                    })
                    .orElseGet(() -> new Gate.Reject("相同下单请求正在处理，请稍后重试", HttpStatus.CONFLICT));
        }
        return new Gate.Reject("相同下单请求正在处理，请稍后重试", HttpStatus.CONFLICT);
    }

    /**
     * 在已加锁的幂等行上确认仍持有令牌。调用方须处于落单事务内。
     * 失去所有权时抛 LostOwnershipException，由上层回放或返回 409。
     */
    public void assertOwner(String userId, String endpoint, String key, String ownerToken) {
        OrderIdempotency row = repo.findForUpdate(userId, endpoint, key).orElseThrow(LostOwnershipException::new);
        if (!OrderIdempotency.PROCESSING.equals(row.getStatus())
                || row.getOrderId() != null
                || ownerToken == null
                || !ownerToken.equals(row.getOwnerToken())) {
            throw new LostOwnershipException();
        }
    }

    public void completeOwned(String userId, String endpoint, String key, String ownerToken, long orderId, Map<String, Object> data) {
        OrderIdempotency row = repo.findForUpdate(userId, endpoint, key).orElseThrow(LostOwnershipException::new);
        if (!ownerToken.equals(row.getOwnerToken())
                || !OrderIdempotency.PROCESSING.equals(row.getStatus())
                || row.getOrderId() != null) {
            throw new LostOwnershipException();
        }
        try {
            row.setStatus(OrderIdempotency.DONE);
            row.setOrderId(orderId);
            row.setResponseJson(mapper.writeValueAsString(data));
            repo.save(row);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("幂等响应写入失败", e);
        }
    }

    @Transactional
    public void abort(String userId, String endpoint, String key, String ownerToken) {
        if (ownerToken == null) return;
        repo.abortIfOwner(userId, endpoint, key, ownerToken);
    }

    private Map<String, Object> replayData(OrderIdempotency row) {
        if (row.getResponseJson() != null && !row.getResponseJson().isBlank()) {
            return readData(row.getResponseJson());
        }
        if (row.getOrderId() == null) return null;
        return orders.findById(row.getOrderId()).map(this::dataFromOrder).orElse(null);
    }

    private Map<String, Object> dataFromOrder(Order o) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", o.getId());
        data.put("order_no", o.getOrderNo());
        data.put("est_fee", o.getEstFee());
        data.put("est_detail", null);
        data.put("zone", null);
        data.put("zone_label", null);
        data.put("items", null);
        data.put("area_note", o.getAreaNote());
        return data;
    }

    private Map<String, Object> readData(String json) {
        try {
            return mapper.readValue(json, new TypeReference<LinkedHashMap<String, Object>>() {});
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("幂等响应读取失败", e);
        }
    }

    private static String newToken() {
        return UUID.randomUUID().toString();
    }
}
