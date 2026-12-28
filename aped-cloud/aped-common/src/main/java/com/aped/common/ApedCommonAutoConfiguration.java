package com.aped.common;

import feign.RequestInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;

/** 业务服务（Servlet）自动装配鉴权过滤器、traceId、Feign 透传与统一异常处理。 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class ApedCommonAutoConfiguration {

    @Bean
    public JwtVerifier jwtVerifier(@Value("${aped.jwt.secret}") String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("aped.jwt.secret 未配置");
        }
        return new JwtVerifier(secret);
    }

    @Bean
    public FilterRegistrationBean<TraceIdFilter> traceIdFilter() {
        FilterRegistrationBean<TraceIdFilter> bean = new FilterRegistrationBean<>(new TraceIdFilter());
        bean.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return bean;
    }

    @Bean
    public FilterRegistrationBean<InternalAuthFilter> internalAuthFilter(
            @Value("${aped.internal.token}") String token) {
        if (token == null || token.isBlank()) {
            throw new IllegalStateException("aped.internal.token 未配置");
        }
        FilterRegistrationBean<InternalAuthFilter> bean = new FilterRegistrationBean<>(new InternalAuthFilter(token));
        bean.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        return bean;
    }

    @Bean
    public FilterRegistrationBean<JwtAuthFilter> jwtAuthFilter(JwtVerifier verifier) {
        FilterRegistrationBean<JwtAuthFilter> bean = new FilterRegistrationBean<>(new JwtAuthFilter(verifier));
        bean.setOrder(Ordered.HIGHEST_PRECEDENCE + 20);
        return bean;
    }

    @Bean
    public GlobalExceptionHandler globalExceptionHandler() {
        return new GlobalExceptionHandler();
    }

    @Bean
    @ConditionalOnClass(RequestInterceptor.class)
    public RequestInterceptor feignAuthInterceptor(@Value("${aped.internal.token}") String token) {
        return new FeignAuthInterceptor(token);
    }
}
