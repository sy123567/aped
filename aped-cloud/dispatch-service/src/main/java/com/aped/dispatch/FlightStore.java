package com.aped.dispatch;

import java.util.List;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 航班主数据层（落库版，2026-12-08）：原 DispatchStore.FLIGHTS 静态列表改为 MySQL 库
 *（spring-boot-starter-data-jpa + MySQL，库 aped_dispatch，重启不丢）。
 * 对外形态不变：列表按 flight_no 排序；航班是只读主数据，本服务无写入接口。
 * 种子一字不动（db.js 原样，见 DispatchStore.FLIGHTS），启动时当且仅当表为空才播种，
 * 已落库后重启不再播种。
 */
@Component
public class FlightStore implements CommandLineRunner {

    private final FlightRepository repo;

    public FlightStore(FlightRepository repo) {
        this.repo = repo;
    }

    /** 启动播种：表空才播（db.js 的 `if (cnt('flights') === 0)` 口径）。 */
    @Override
    @Transactional
    public void run(String... args) {
        if (repo.count() == 0) {
            for (DispatchStore.Flight seed : DispatchStore.FLIGHTS) {
                Flight f = new Flight();
                f.setFlightNo(seed.flightNo());
                f.setDep(seed.dep());
                f.setArr(seed.arr());
                f.setEtd(seed.etd());
                f.setAtd(seed.atd());
                repo.save(f);
            }
        }
    }

    /** 按 flight_no 排序（同原版 ORDER BY flight_no）。 */
    public List<Flight> list() {
        return repo.findAllByOrderByFlightNoAsc();
    }

    public Flight byNo(String flightNo) {
        return repo.findById(flightNo).orElse(null);
    }
}
