/**
 * 前端环境开关。
 *
 * 为什么不只依赖 .env 文件：
 * - 仓库 .gitignore 会忽略所有 .env.* 文件，新克隆的同学拿不到 .env.development；
 * - 因此开发模式默认启用 mock，保证“拉下来就能看到页面”；
 * - 需要连真实后端时：`VITE_USE_MOCK=false npm run dev`；
 * - 生产构建 DEV=false，默认关闭 mock，不会把演示数据带到线上。
 */
export const USE_MOCK =
  import.meta.env.DEV && import.meta.env.VITE_USE_MOCK !== 'false'
