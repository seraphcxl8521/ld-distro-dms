<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Download } from '@element-plus/icons-vue'
import { ApiError, exportCsvBlob, type AuthChannel, type ExportQueryParams } from '@/api/http'
import { useTenantAuthStore } from '@/stores/tenantAuth'
import { prepareExportRequest } from '@/utils/documentExport'
import { ExportRequestError } from '@/utils/download'
import { hasPermission } from '@/utils/permission'

interface Props {
  /** 导出接口路径（相对当前通道 baseURL，如 /orders/export） */
  url: string
  /** 导出查询参数（含 timeField/from/to/sortBy/sortDir 及业务筛选） */
  params?: ExportQueryParams
  /** 时间范围起点，优先于 params.from */
  from?: string
  /** 时间范围终点，优先于 params.to */
  to?: string
  /** 请求通道 */
  channel?: AuthChannel
}

const props = withDefaults(defineProps<Props>(), {
  params: () => ({}),
  from: undefined,
  to: undefined,
  channel: 'tenant',
})

/** 后端未返回 Retry-After 时的兜底冷却秒数（租户端导出限流窗口 10 秒） */
const DEFAULT_RETRY_AFTER_SECONDS = 10

const tenantAuth = useTenantAuthStore()

const canExport = computed(() => hasPermission(tenantAuth.permissions, 'export:execute'))

const loading = ref(false)
const cooldown = ref(0)

let timer: ReturnType<typeof setInterval> | null = null

const buttonText = computed(() => (cooldown.value > 0 ? `请等待 ${cooldown.value}s` : '导出 CSV'))

function clearTimer() {
  if (timer !== null) {
    clearInterval(timer)
    timer = null
  }
}

function startCooldown(seconds: number) {
  clearTimer()
  cooldown.value = Math.max(1, Math.ceil(seconds))
  timer = setInterval(() => {
    cooldown.value -= 1
    if (cooldown.value <= 0) {
      cooldown.value = 0
      clearTimer()
    }
  }, 1000)
}

function handleExportError(error: unknown) {
  if (error instanceof ExportRequestError) {
    // code 在响应体无法解析时回退为 HTTP 状态码，因此同时匹配业务码与 HTTP 状态
    if (error.kind === 'rate_limited' || error.code === 42900 || error.code === 429) {
      const seconds = error.retryAfter > 0 ? error.retryAfter : DEFAULT_RETRY_AFTER_SECONDS
      startCooldown(seconds)
      ElMessage.warning(error.message || `导出过于频繁，请 ${seconds} 秒后重试`)
      return
    }
    if (error.kind === 'row_limit' || error.code === 42219 || error.code === 422) {
      ElMessageBox.alert(
        '当前筛选条件下的数据量超出单次导出上限，请缩小时间范围或增加筛选条件后重试。',
        '导出数据量超出单次上限',
        { confirmButtonText: '我知道了', type: 'warning' },
      ).catch(() => undefined)
      return
    }
    ElMessage.error(error.message || '导出失败，请稍后重试')
    return
  }
  if (error instanceof ApiError) {
    ElMessage.error(error.message || '导出失败，请稍后重试')
    return
  }
  ElMessage.error(error instanceof Error && error.message ? error.message : '导出失败，请稍后重试')
}

async function handleExport() {
  if (loading.value || cooldown.value > 0) return

  const prepared = prepareExportRequest(props.params, { from: props.from, to: props.to })
  if (!prepared.valid) {
    ElMessage.warning(prepared.reason || '请选择合法的导出时间范围')
    return
  }

  loading.value = true
  try {
    await exportCsvBlob(props.channel, props.url, prepared.params)
    ElMessage.success('导出文件已开始下载')
  } catch (error) {
    handleExportError(error)
  } finally {
    loading.value = false
  }
}

watch(canExport, (allowed) => {
  if (!allowed) {
    clearTimer()
    cooldown.value = 0
    loading.value = false
  }
})

onBeforeUnmount(clearTimer)
</script>

<template>
  <el-button
    v-if="canExport"
    class="export-csv-button"
    :icon="Download"
    :loading="loading"
    :disabled="cooldown > 0"
    @click="handleExport"
  >
    {{ buttonText }}
  </el-button>
</template>
