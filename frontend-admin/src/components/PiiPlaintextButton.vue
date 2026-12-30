<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { Hide, View } from '@element-plus/icons-vue'
import { useTenantAuthStore } from '@/stores/tenantAuth'
import { hasPermission } from '@/utils/permission'

interface Props {
  /** 默认展示的脱敏值 */
  maskedValue: string
  /** 按需获取明文的异步请求，仅将结果保留在组件内存 */
  fetcher: () => Promise<string>
  /** 只展示图标按钮，不展示「查看明文 / 隐藏明文」文字 */
  iconOnly?: boolean
}

const props = withDefaults(defineProps<Props>(), { iconOnly: false })

const emit = defineEmits<{
  revealed: []
  hidden: []
  error: [message: string]
}>()

const PLAINTEXT_TTL_SECONDS = 30

const tenantAuth = useTenantAuthStore()

const plaintext = ref<string | null>(null)
const loading = ref(false)
const remainingSeconds = ref(0)

let timer: ReturnType<typeof setInterval> | null = null
let requestSeq = 0

const canDecrypt = computed(() => hasPermission(tenantAuth.permissions, 'pii:decrypt'))
const isRevealed = computed(() => plaintext.value !== null && remainingSeconds.value > 0)
const displayValue = computed(() => (isRevealed.value ? (plaintext.value ?? '') : props.maskedValue))

function clearTimer() {
  if (timer !== null) {
    clearInterval(timer)
    timer = null
  }
}

function destroyPlaintext(notify = true) {
  const wasRevealed = plaintext.value !== null
  clearTimer()
  plaintext.value = null
  remainingSeconds.value = 0
  if (wasRevealed && notify) emit('hidden')
}

function startCountdown() {
  clearTimer()
  remainingSeconds.value = PLAINTEXT_TTL_SECONDS
  timer = setInterval(() => {
    remainingSeconds.value -= 1
    if (remainingSeconds.value <= 0) {
      destroyPlaintext()
    }
  }, 1000)
}

async function handleReveal() {
  if (!canDecrypt.value || loading.value || isRevealed.value) return
  loading.value = true
  const seq = ++requestSeq
  try {
    const value = await props.fetcher()
    // 组件已卸载、已关闭或已有更新请求时，丢弃迟到结果
    if (seq !== requestSeq) return
    plaintext.value = typeof value === 'string' ? value : String(value ?? '')
    startCountdown()
    emit('revealed')
  } catch (error) {
    if (seq !== requestSeq) return
    const text = error instanceof Error && error.message ? error.message : '获取明文失败，请稍后重试'
    ElMessage.error(text)
    emit('error', text)
  } finally {
    if (seq === requestSeq) loading.value = false
  }
}

function handleHide() {
  requestSeq += 1
  loading.value = false
  destroyPlaintext()
}

watch(canDecrypt, (allowed) => {
  if (!allowed) {
    requestSeq += 1
    loading.value = false
    destroyPlaintext(false)
  }
})

watch(
  () => props.maskedValue,
  () => {
    requestSeq += 1
    loading.value = false
    destroyPlaintext(false)
  },
)

onBeforeUnmount(() => {
  requestSeq += 1
  destroyPlaintext(false)
})
</script>

<template>
  <span class="pii-plaintext">
    <span class="pii-value tabular-nums" :style="{ fontVariantNumeric: 'tabular-nums' }">{{ displayValue }}</span>
    <template v-if="canDecrypt">
      <el-button
        v-if="!isRevealed"
        type="primary"
        link
        size="small"
        class="pii-action"
        :icon="View"
        :loading="loading"
        :title="props.iconOnly ? '查看明文' : undefined"
        :aria-label="props.iconOnly ? '查看明文' : undefined"
        @click="handleReveal"
      >
        <template v-if="!props.iconOnly">查看明文</template>
      </el-button>
      <template v-else>
        <span class="pii-countdown tabular-nums" :style="{ fontVariantNumeric: 'tabular-nums' }">
          {{ remainingSeconds }}s 后隐藏
        </span>
        <el-button
          type="primary"
          link
          size="small"
          class="pii-action"
          :icon="Hide"
          :title="props.iconOnly ? '隐藏明文' : undefined"
          :aria-label="props.iconOnly ? '隐藏明文' : undefined"
          @click="handleHide"
        >
          <template v-if="!props.iconOnly">隐藏明文</template>
        </el-button>
      </template>
    </template>
  </span>
</template>

<style scoped>
.pii-plaintext {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  min-width: 0;
}

.pii-value {
  font-variant-numeric: tabular-nums;
  word-break: break-all;
}

.pii-action {
  height: 22px;
  padding: 0 4px;
  font-size: 12px;
}

.pii-countdown {
  color: #86868b;
  font-size: 12px;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}
</style>
