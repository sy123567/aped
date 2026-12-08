package com.aped.customer;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * 启动种子播种（落库版，2026-12-08）：应用启动完成后调 CustomerStore.seedIfEmpty()，
 * 当且仅当表为空才播 db.js 的种子；已落库后重启不再播种。
 */
@Component
public class CustomerDataSeeder implements ApplicationRunner {

    private final CustomerStore store;

    public CustomerDataSeeder(CustomerStore store) {
        this.store = store;
    }

    @Override
    public void run(ApplicationArguments args) {
        store.seedIfEmpty();
    }
}
