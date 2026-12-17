import { ref } from 'vue'
import { listCoachOptions } from '../api/coach'

/**
 * 教练选项缓存：从后端 /api/coaches/options 读取，支持店长新增的教练。
 * 多个页面共用；首次调用加载，之后复用，可用 force=true 强制刷新。
 */
export const coachOptions = ref([])
let loading = null

export async function loadCoachOptions(force = false) {
  if (!force && coachOptions.value.length > 0) {
    return coachOptions.value
  }
  if (!loading) {
    loading = listCoachOptions()
      .then((list) => {
        coachOptions.value = Array.isArray(list) ? list : []
        return coachOptions.value
      })
      .catch(() => coachOptions.value)
      .finally(() => {
        loading = null
      })
  }
  return loading
}

export function coachName(coachId) {
  return coachOptions.value.find((c) => Number(c.id) === Number(coachId))?.name
    || '未知教练'
}
