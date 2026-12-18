// dispatch-bench.mjs — 派单接口压测（JMeter 测不了有状态的派单，故单独立脚本）
// 用法：node perf/dispatch-bench.mjs
// 步骤：登录 → 建 30 单 → 单次批量派单计时 → 再建 30 单 → 6 路并发派单（各 5 单）计时
// 输出每步延迟与失败数；订单留在库里（压测数据）。
const BASE = process.env.APED_BASE ?? 'http://localhost:8080/api';

async function req(path, { method = 'GET', body, token } = {}) {
  const r = await fetch(BASE + path, {
    method,
    headers: {
      ...(body ? { 'Content-Type': 'application/json' } : {}),
      ...(token ? { Authorization: 'Bearer ' + token } : {}),
    },
    body: body ? JSON.stringify(body) : undefined,
  });
  const d = await r.json();
  if (!d.ok) throw new Error(`${method} ${path} -> ${d.error ?? r.status}`);
  return d.data;
}

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

(async () => {
  const { token } = await req('/auth/login', { method: 'POST', body: { username: 'admin', password: '123456' } });
  console.log('登录 OK');

  async function makeOrders(n, tag) {
    const ids = [];
    for (let i = 0; i < n; i++) {
      const o = await req('/orders', {
        method: 'POST', token,
        body: {
          customer_id: 2, sender: '压测客户', recv_name: `派单${tag}-${i}`, recv_phone: '13911112222',
          recv_addr: '北京市朝阳区建国路1号', category: '电子产品', weight: 3, slot: '10:00-12:00', product: '次日达',
        },
      });
      ids.push(o.id);
    }
    return ids;
  }

  // 1) 单次批量派单 10 单（种子数据只有 2 名快递员，各容量 20，总运力 40；批量+并发合计须 < 40）
  const ids1 = await makeOrders(10, 'A');
  let t0 = Date.now();
  const a1 = await req('/pickup/assign', { method: 'POST', token, body: { order_ids: ids1 } });
  console.log(`批量派单 10 单：${Date.now() - t0} ms，assigned=${a1.assigned}`);

  // 2) 4 路并发派单，各 5 单（合计 20 单；与批量共 30 单 < 总运力 40）
  const ids2 = await makeOrders(20, 'B');
  const groups = [];
  for (let i = 0; i < 4; i++) groups.push(ids2.slice(i * 5, i * 5 + 5));
  t0 = Date.now();
  const results = await Promise.allSettled(
    groups.map((g) => req('/pickup/assign', { method: 'POST', token, body: { order_ids: g } })),
  );
  const wall = Date.now() - t0;
  const okN = results.filter((r) => r.status === 'fulfilled').length;
  const failN = results.filter((r) => r.status === 'rejected').length;
  const assigned = results.filter((r) => r.status === 'fulfilled').reduce((s, r) => s + (r.value.assigned ?? 0), 0);
  console.log(`并发派单 4 路×5 单：总耗时 ${wall} ms，成功 ${okN} 路，失败 ${failN} 路，共派单 ${assigned}`);
  results.forEach((r, i) => { if (r.status === 'rejected') console.log(`  第 ${i + 1} 路失败：${r.reason.message}`); });

  console.log(JSON.stringify({ batch30ms: '见上', concurrentWallMs: wall, okRoutes: okN, failRoutes: failN, assigned }));
})().catch((e) => { console.error('BENCH FAIL:', e.message); process.exit(1); });
