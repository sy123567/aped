package com.aped.gateway;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.web.server.ServerWebExchange;

import reactor.core.publisher.Mono;

/**
 * 网关级 Redis 限流。计数与窗口初始化在同一段 Lua 中完成，避免 INCR 成功后 EXPIRE 丢失造成永久 key。
 * Redis 不可用时按可用性策略放行并记录日志，业务服务仍有自身超时与状态保护。
 */
@Component
public class RedisRateLimitGlobalFilter implements GlobalFilter, Ordered {
  private static final Logger log = LoggerFactory.getLogger(RedisRateLimitGlobalFilter.class);
  private static final String PREFIX = "aped:gateway:rate:";
  private static final DefaultRedisScript<Long> INCREMENT_SCRIPT =
      new DefaultRedisScript<>(
          "local current = redis.call('INCR', KEYS[1]) "
              + "if current == 1 then redis.call('PEXPIRE', KEYS[1], ARGV[1]) end "
              + "return current",
          Long.class);

  private final ReactiveStringRedisTemplate redis;
  private final boolean enabled;
  private final long windowMs;
  private final long authLimit;
  private final long apiLimit;

  public RedisRateLimitGlobalFilter(
      ReactiveStringRedisTemplate redis,
      @Value("${aped.gateway.rate-limit.enabled:true}") boolean enabled,
      @Value("${aped.gateway.rate-limit.window-ms:60000}") long windowMs,
      @Value("${aped.gateway.rate-limit.auth-requests:20}") long authLimit,
      @Value("${aped.gateway.rate-limit.api-requests:600}") long apiLimit) {
    this.redis = redis;
    this.enabled = enabled;
    this.windowMs = Math.max(1000, windowMs);
    this.authLimit = Math.max(1, authLimit);
    this.apiLimit = Math.max(1, apiLimit);
  }

  @Override
  public int getOrder() {
    return -200;
  }

  @Override
  public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
    if (!enabled) return chain.filter(exchange);
    String path = exchange.getRequest().getPath().value();
    if (path.equals("/ping") || path.equals("/api/health") || path.equals("/health")) {
      return chain.filter(exchange);
    }
    String bucket = path.startsWith("/api/auth/") ? "auth" : "api";
    long limit = "auth".equals(bucket) ? authLimit : apiLimit;
    String key = PREFIX + bucket + ":" + digest(clientAddress(exchange));
    return redis
        .execute(INCREMENT_SCRIPT, List.of(key), String.valueOf(windowMs))
        .next()
        .defaultIfEmpty(0L)
        .flatMap(
            current -> {
              if (current <= limit) return chain.filter(exchange);
              return tooMany(exchange, windowMs);
            })
        .onErrorResume(
            ex -> {
              log.warn("Redis rate limiter unavailable key={}: {}", key, ex.toString());
              return chain.filter(exchange);
            });
  }

  private static String clientAddress(ServerWebExchange exchange) {
    if (exchange.getRequest().getRemoteAddress() == null
        || exchange.getRequest().getRemoteAddress().getAddress() == null) {
      return "unknown";
    }
    return exchange.getRequest().getRemoteAddress().getAddress().getHostAddress();
  }

  private static String digest(String value) {
    try {
      return HexFormat.of()
          .formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)))
          .substring(0, 24);
    } catch (Exception ex) {
      throw new IllegalStateException("无法计算限流键", ex);
    }
  }

  private static Mono<Void> tooMany(ServerWebExchange exchange, long windowMs) {
    var response = exchange.getResponse();
    response.setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
    response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
    response.getHeaders().set("Retry-After", String.valueOf(Math.max(1, windowMs / 1000)));
    byte[] body = "{\"ok\":false,\"error\":\"请求过于频繁，请稍后重试\"}".getBytes(StandardCharsets.UTF_8);
    return response.writeWith(Mono.just(response.bufferFactory().wrap(body)));
  }
}
