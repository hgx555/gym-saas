import request from './request'

/**
 * 系统级接口。
 *
 * 顶栏时间用 /health（公开）：后端 ClockController 类上有 @RequireRole(MANAGER)，
 * 非店长访问 /admin/clock 会 403；/health 同时返回 serverTime 与 clockMode。
 * 时间面板仍用 /admin/clock（仅店长）。
 */
export function getHealth() {
  return request.get('/health')
}

export function getClock() {
  return request.get('/admin/clock')
}

/** 店长切换 real/mock 并设置固定时间 */
export function setClock(data) {
  return request.put('/admin/clock', data)
}
