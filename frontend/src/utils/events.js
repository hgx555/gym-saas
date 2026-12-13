/**
 * 轻量前端事件总线。
 *
 * 用途：写操作成功后通知其它页面刷新，避免“必须退出重新登录才看到新状态”。
 * 只用于同一浏览器标签页内的页面/组件通信；跨浏览器标签页的实时同步
 * 仍由页面进入时重新拉取 + 必要的轮询兜底。
 */
export const CARD_CHANGED_EVENT = 'gym-card-changed'
export const CLOCK_CHANGED_EVENT = 'gym-clock-changed'

export function emitCardChanged(detail = null) {
  window.dispatchEvent(new CustomEvent(CARD_CHANGED_EVENT, { detail }))
}

export function onCardChanged(handler) {
  const listener = (event) => handler(event.detail)
  window.addEventListener(CARD_CHANGED_EVENT, listener)
  return () => window.removeEventListener(CARD_CHANGED_EVENT, listener)
}

export function emitClockChanged(detail = null) {
  window.dispatchEvent(new CustomEvent(CLOCK_CHANGED_EVENT, { detail }))
}

export function onClockChanged(handler) {
  const listener = (event) => handler(event.detail)
  window.addEventListener(CLOCK_CHANGED_EVENT, listener)
  return () => window.removeEventListener(CLOCK_CHANGED_EVENT, listener)
}
