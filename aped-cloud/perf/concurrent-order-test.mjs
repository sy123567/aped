// 并发下单回归测试：验证去掉 OrderController.create 的全局 synchronized 锁后，
// 并发下单不重号、不 500。原理：order_no 由“当日计数+1”生成，列上有唯一约束，
// 撞号时靠 DataIntegrityViolationException 重试（见 OrderController.create）。
// 用法：node perf/concurrent-order-test.mjs [并发数，默认 30]
// 前置：网关 + auth/order/rate/billing 服务已启动，admin/123456 可登录。
const BASE = 'http://localhost:8080/api';
const N = parseInt(process.argv[2] || '30', 10);

async function login() {
  const r = await fetch(`${BASE}/auth/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username: 'admin', password: '123456' }),
  });
  const j = await r.json();
  if (!j.ok) throw new Error('login failed: ' + JSON.stringify(j));
  return j.data.token;
}

function orderBody(i) {
  return {
    customer_id: 2,
    sender: '测试寄件人',
    recv_name: '收件人' + i,
    recv_phone: '1380000' + String(1000 + i),
    recv_addr: '北京市朝阳区建国路1号',
    category: '文件',
    weight: 1,
    slot: '09:00-12:00',
    product: '次日达',
  };
}

const token = await login();
const results = await Promise.all(
  Array.from({ length: N }, (_, i) =>
    fetch(`${BASE}/orders`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
      body: JSON.stringify(orderBody(i)),
    })
      .then((r) => r.json().then((j) => ({ status: r.status, body: j })))
      .catch((e) => ({ status: 0, body: { error: String(e) } }))
  )
);
const ok = results.filter((r) => r.status === 200 && r.body.ok);
const nos = ok.map((r) => r.body.data.order_no);
const dupes = nos.filter((n, i) => nos.indexOf(n) !== i);
const fails = results.filter((r) => !(r.status === 200 && r.body.ok));
console.log(`并发 ${N} 单：成功 ${ok.length}，失败 ${fails.length}，重复订单号 ${dupes.length}`);
if (fails.length) console.log('失败样例：', JSON.stringify(fails.slice(0, 3)));
if (dupes.length) console.log('重复订单号：', dupes.slice(0, 5));
if (ok.length === N && dupes.length === 0) {
  console.log('PASS：并发下单无重号、无失败');
  process.exit(0);
} else {
  console.log('FAIL');
  process.exit(1);
}
