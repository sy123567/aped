package com.aped.common;

import feign.RequestInterceptor;
import feign.RequestTemplate;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.MDC;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Feign 调用透传：Authorization（下游再验签）、内部令牌、traceId。
 * 不转发客户端 X-User-*，下游只认自己验出的身份。
 */
public class FeignAuthInterceptor implements RequestInterceptor {

    private final String internalToken;

    public FeignAuthInterceptor(String internalToken) {
        this.internalToken = internalToken;
    }

    @Override
    public void apply(RequestTemplate template) {
        template.header(IdentityHeaders.INTERNAL_TOKEN, internalToken);
        String traceId = MDC.get("traceId");
        if (traceId != null && !traceId.isBlank()) {
            template.header(IdentityHeaders.TRACE_ID, traceId);
        }
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            HttpServletRequest req = attrs.getRequest();
            String auth = req.getHeader("Authorization");
            if (auth != null && !auth.isBlank()) {
                template.header("Authorization", auth);
            }
        }
    }
}
