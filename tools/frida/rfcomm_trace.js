/*
 * tools/frida/rfcomm_trace.js
 *
 * 应用层旁路：不碰 HCI，直接在「官方 App / 你自己的 App」进程里把
 * 与耳机之间的原始 SPP(RFCOMM) 字节流打出来，并就地解析 FE DC BA 帧。
 *
 * 前提：手机已 root 且跑着 frida-server；或者用 objection patchapk 重打包后再跑。
 *
 * 用法：
 *   1) 先确认包名：
 *        adb shell pm list packages | findstr -i "earbud headset buds audio mi"
 *   2) 先扫类名（MODE = 'scan'），确认这台机器上 RFCOMM 流用的是哪个类：
 *        frida -U -f APP_PKG -l rfcomm_trace.js --no-pause
 *   3) 确认后把 MODE 改回 'hook' 再跑：
 *        frida -U -f APP_PKG -l rfcomm_trace.js --no-pause
 *        frida -U -n APP_PKG -l rfcomm_trace.js          // 附着已运行的进程
 *
 * 输出示例：
 *   [TX 26B] fe dc ba c4 50 00 12 00 01 ... ef
 *            └ PHONE_REQUEST AUTH_CHALLENGE seq=0 payload=17B
 */

const MODE = 'scan';        // 'scan' | 'hook'
const VERBOSE_READ = false; // true 时连 read() 的单字节也打（很吵）

const OPCODES = {
  0x02: 'GET_DEVICE_INFO', 0x08: 'ANC', 0x09: 'GET_DEVICE_RUN_INFO',
  0x0E: 'REPORT_STATUS', 0x50: 'AUTH_CHALLENGE', 0x51: 'AUTH_CONFIRM',
  0xF2: 'SET_CONFIG', 0xF3: 'GET_CONFIG', 0xF4: 'NOTIFY_CONFIG',
};
const TYPES = { 0xc4: 'PHONE_REQUEST', 0x04: 'RESPONSE', 0xc0: 'EARBUDS_REQUEST', 0xc7: 'EARBUDS_NOTIFY' };

function hex(bytes) {
  let s = '';
  for (let i = 0; i < bytes.length; i++) s += ('0' + (bytes[i] & 0xff).toString(16)).slice(-2) + ' ';
  return s.trim();
}

function u8(buf, off) { return buf[off] & 0xff; }

/* 就地解 FE DC BA 帧；返回 null 表示这坨里没有完整帧 */
function decodeFrame(buf) {
  if (buf.length < 9) return null;
  if (!(u8(buf, 0) === 0xfe && u8(buf, 1) === 0xdc && u8(buf, 2) === 0xba)) return null;
  const type = u8(buf, 3), op = u8(buf, 4);
  const len = (u8(buf, 5) << 8) | u8(buf, 6);
  const isReq = (type & 0x40) !== 0;
  const seqOff = isReq ? 7 : 8;
  if (buf.length < seqOff + 1) return null;
  const seq = u8(buf, seqOff);
  const name = `${TYPES[type] || 'TYPE_0x' + type.toString(16)} ${OPCODES[op] || 'OP_0x' + op.toString(16)}`;
  return `${name} seq=${seq} len=${len}${isReq ? '' : ' (resp)'}`;
}

function report(tag, bytes) {
  if (!bytes || bytes.length === 0) return;
  const arr = [];
  for (let i = 0; i < bytes.length; i++) arr.push(bytes[i] & 0xff);
  let line = `[${tag} ${arr.length}B] ${hex(arr)}`;
  const dec = decodeFrame(arr);
  if (dec) line += `\n           └ ${dec}`;
  console.log(line);
}

/* 从 Java byte[] 取出 JS 数组（frida 的 Java array 不能直接给 Uint8Array） */
function toArray(jbytes, len) {
  const n = len === undefined ? jbytes.length : Math.min(len, jbytes.length);
  const out = [];
  for (let i = 0; i < n; i++) out.push(jbytes[i] & 0xff);
  return out;
}

function candidates() {
  let names = [];
  try {
    names = Java.enumerateLoadedClassesSync();
  } catch (e) {
    console.log('[-] enumerateLoadedClassesSync 失败：' + e);
    return [];
  }
  const re = /(Bluetooth(Input|Output)Stream|BluetoothSocket|LocalSocketImpl|SocketInputStream|SocketOutputStream|Rfcomm)/i;
  return names.filter((n) => re.test(n));
}

function hookClass(name) {
  let cls;
  try { cls = Java.use(name); } catch (e) { return 0; }
  let hooked = 0;
  const isOut = /Output/i.test(name);

  const hook = (method, signature, body) => {
    try {
      if (!cls[method]) return;
      cls[method].overload.apply(cls[method], signature).implementation = body;
      hooked++;
    } catch (e) { /* 该重载不存在，跳过 */ }
  };

  // 批量读
  hook('read', ['[B', 'int', 'int'], function (b, off, len) {
    const n = this.read(b, off, len);
    if (n > 0) report('RX', toArray(b, off + n).slice(off));
    return n;
  });
  hook('write', ['[B', 'int', 'int'], function (b, off, len) {
    report('TX', toArray(b, off + len).slice(off));
    return this.write(b, off, len);
  });
  hook('write', ['[B'], function (b) {
    report('TX', toArray(b));
    return this.write(b);
  });
  if (VERBOSE_READ) {
    hook('read', [], function () {
      const v = this.read();
      if (v >= 0) console.log(`[RX 1B] ${('0' + (v & 0xff).toString(16)).slice(-2)}`);
      return v;
    });
  }
  if (hooked) console.log(`[+] 已挂 ${name} 的 ${hooked} 个 read/write 重载`);
  return hooked;
}

Java.perform(function () {
  const list = candidates();
  console.log(`[*] 候选类 ${list.length} 个`);

  if (MODE === 'scan') {
    list.forEach((n) => console.log('    ' + n));
    console.log('\n[*] 如果上面没有 *BluetoothInputStream / *OutputStream，说明这台机器的 RFCOMM 走');
    console.log('    LocalSocket/Binder，改用抓 HCI（README 第 2 节）更省事。');
    console.log('[*] 确认类名后把 MODE 改成 hook 重跑。');
    return;
  }

  // 建立连接时先打一条，方便对齐时间轴
  try {
    const BS = Java.use('android.bluetooth.BluetoothSocket');
    BS.getInputStream.implementation = function () {
      try { console.log('[*] RFCOMM 输入流打开，远端=' + this.getRemoteDevice().getAddress()); } catch (e) {}
      return this.getInputStream();
    };
    BS.getOutputStream.implementation = function () {
      try { console.log('[*] RFCOMM 输出流打开，远端=' + this.getRemoteDevice().getAddress()); } catch (e) {}
      return this.getOutputStream();
    };
  } catch (e) { console.log('[!] BluetoothSocket 挂不上：' + e); }

  let total = 0;
  list.forEach((n) => { total += hookClass(n); });
  console.log(`[*] 合计挂上 ${total} 个重载。现在去 App 里点“连接”。`);
});
