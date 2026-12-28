package com.aped.order;

/** 当前请求已不是该幂等键的合法处理者（被超时接管或键已完成）。 */
public class LostOwnershipException extends RuntimeException {

    public LostOwnershipException() {
        super("idempotency ownership lost");
    }
}
