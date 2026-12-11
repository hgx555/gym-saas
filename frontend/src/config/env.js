/**
 * 前端环境开关。
 *
 * 默认连真实后端（mock 关闭）：
 * - 演示和验收必须看真数据，mock 一旦忘了关，页面上的数字全是编的；
 * - 需要脱离后端调试页面时，显式开：`VITE_USE_MOCK=true npm run dev`；
 * - 生产构建 DEV=false，永远关闭 mock。
 */
export const USE_MOCK =
  import.meta.env.DEV && import.meta.env.VITE_USE_MOCK === 'true'
