/**
 * 顶栏/时间面板共用的时钟显示工具。
 *
 * 要点：
 * 1) 基准来自后端的 epochMillis（LocalDateTime 字符串只到秒，推进会有不到 1 秒的偏差）；
 * 2) 用「服务器基准 + 本地流逝」显示，避免每次轮询前时间静止；
 * 3) 定时器对齐到秒边界，两块时钟在同一毫秒翻转，不会一个快一秒一个慢一秒。
 */

function pad2(n) {
  return String(n).padStart(2, '0')
}

/** 毫秒时间戳 → yyyy-MM-dd HH:mm:ss（本地时区） */
export function fmtClock(epochMs) {
  const d = new Date(epochMs)
  return `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())} `
    + `${pad2(d.getHours())}:${pad2(d.getMinutes())}:${pad2(d.getSeconds())}`
}

/**
 * 每个整秒调用一次 callback（对齐到秒边界，误差 < 10ms）。
 * 返回停止函数。
 */
export function startSecondTicker(callback) {
  let timer = null
  let stopped = false

  function schedule() {
    if (stopped) return
    // 距离下一个整秒的毫秒数，+5ms 保证已经跨过边界
    const delay = 1000 - (Date.now() % 1000) + 5
    timer = window.setTimeout(() => {
      if (stopped) return
      try {
        callback()
      } catch (e) {
        // 回调里出错不能让定时器断掉，否则时钟会彻底停住
        console.error('clock tick failed', e)
      }
      schedule()
    }, delay)
  }

  schedule()
  return () => {
    stopped = true
    if (timer) window.clearTimeout(timer)
  }
}
