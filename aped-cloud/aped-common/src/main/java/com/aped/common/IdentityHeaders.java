package com.aped.common;

import java.util.List;

/** 网关与下游约定的身份头。服务内过滤器会先剥除客户端值，再写入验签结果。 */
public final class IdentityHeaders {

    public static final String USER_ID = "X-User-Id";
    public static final String USER_NAME = "X-User-Name";
    public static final String USER_ROLE = "X-User-Role";
    public static final String CUSTOMER_ID = "X-User-Customer-Id";
    public static final String EMPLOYEE_ID = "X-User-Employee-Id";
    public static final String INTERNAL_TOKEN = "X-Internal-Token";
    public static final String TRACE_ID = "X-Trace-Id";

    public static final List<String> ALL = List.of(USER_ID, USER_NAME, USER_ROLE, CUSTOMER_ID, EMPLOYEE_ID);

    private IdentityHeaders() {}
}
