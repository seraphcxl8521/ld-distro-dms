<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ApiError } from '@/api/http'
import {
  getCallbackLogDetail,
  type CallbackEventType,
  type CallbackLogDetailView,
  type CallbackProcessStatus,
} from '@/api/callbackLog'
import StatusBadge from '@/components/StatusBadge.vue'
import type { EntityId } from '@/api/types'

interface Props {
  logId: EntityId | null
}

const props = defineProps<Props>()
const open = defineModel<boolean>('open', { required: true })

const EVENT_TYPE_LABELS: Record<CallbackEventType, string> = {
  ORDER_PAID: '订单支付',
  ORDER_SHIPPED: '订单发货',
  ORDER_RECEIVED: '订单签收',
  ORDER_COMPLETED: '订单完成',
  REVERSE_APPLIED: '逆向申请',
  REVERSE_REFUNDED: '逆向退款',
  REVERSE_CLOSED: '逆向关闭',
}

const PROCESS_STATUS_META: Record<
  CallbackProcessStatus,
  { label: string; tone: 'success' | 'warning' | 'error' }
> = {
  RECEIVED: { label: '已接收（待处理）', tone: 'warning' },
  PROCESSED: { label: '处理成功', tone: 'success' },
  FAILED: { label: '处理失败', tone: 'error' },
}

const detail = ref<CallbackLogDetailView | null>(null)
const loading = ref(false)
const loadError = ref('')
let requestSeq = 0

const statusMeta = computed(() => {
  if (!detail.value) return { label: '-', tone: 'neutral' as const }
  return PROCESS_STATUS_META[detail.value.processStatus] ?? { label: detail.value.processStatus, tone: 'neutral' as const }
})

const eventTypeLabel = computed(() => {
  if (!detail.value) return '-'
  return EVENT_TYPE_LABELS[detail.value.eventType] ?? detail.value.eventType
})

const formattedPayload = computed(() => formatJsonBlock(detail.value?.payloadJson))
const formattedResult = computed(() => formatJsonBlock(detail.value?.resultSummaryJson))

const errorCode = computed(() => extractErrorCode(detail.value?.errorMessage).code)
const errorReason = computed(() => extractErrorCode(detail.value?.errorMessage).reason)

const elapsedLabel = computed(() => formatElapsed(detail.value))

function formatDateTime(value: string | null | undefined): string {
  if (!value) return '-'
  return value.replace('T', ' ')
}

function formatJsonBlock(value: string | null | undefined): string {
  if (!value || !value.trim()) return ''
  try {
    return JSON.stringify(JSON.parse(value), null, 2)
  } catch {
    return value
  }
}

/** 后端失败原因格式为「错误码: 消息」或「异常类名: 消息」，仅提取数字业务码 */
function extractErrorCode(message: string | null | undefined): { code: string; reason: string } {
  const text = message?.trim() ?? ''
  if (!text) return { code: '', reason: '' }
  const match = /^(\d{5})\s*[:：]\s*(.*)$/s.exec(text)
  if (match) return { code: match[1], reason: match[2] }
  return { code: '', reason: text }
}

function formatElapsed(item: CallbackLogDetailView | null): string {
  if (!item) return '-'
  if (item.processStatus === 'RECEIVED') return '处理中'
  const created = Date.parse(item.createdAt)
  const updated = Date.parse(item.updatedAt)
  if (Number.isNaN(created) || Number.isNaN(updated) || updated < created) return '-'
  const diff = updated - created
  if (diff < 1000) return `${diff} ms`
  if (diff < 60_000) return `${(diff / 1000).toFixed(2)} s`
  const minutes = Math.floor(diff / 60_000)
  const seconds = Math.floor((diff % 60_000) / 1000)
  return `${minutes} 分 ${seconds} 秒`
}

function resetDetail() {
  requestSeq += 1
  detail.value = null
  loading.value = false
  loadError.value = ''
}

async function loadDetail(id: EntityId) {
  const seq = ++requestSeq
  loading.value = true
  loadError.value = ''
  detail.value = null
  try {
    const result = await getCallbackLogDetail(id)
    if (seq !== requestSeq) return
    detail.value = result
  } catch (error) {
    if (seq !== requestSeq) return
    loadError.value = error instanceof ApiError ? error.message : '加载回调日志详情失败，请稍后重试'
  } finally {
    if (seq === requestSeq) loading.value = false
  }
}

function handleRetry() {
  if (props.logId !== null) {
    void loadDetail(props.logId)
  }
}

watch(
  () => [open.value, props.logId] as const,
  ([isOpen, id]) => {
    if (isOpen && id !== null) {
      void loadDetail(id)
    } else {
      resetDetail()
    }
  },
)
</script>

<template>
  <el-drawer v-model="open" title="回调日志详情" size="760px">
    <div class="callback-detail">
      <div v-if="loading" class="drawer-state" v-loading="true" />

      <el-alert v-else-if="loadError" type="error" :title="loadError" show-icon :closable="false">
        <el-button size="small" @click="handleRetry">重试</el-button>
      </el-alert>

      <template v-else-if="detail">
        <section class="apple-card summary-card">
          <div class="summary-head">
            <div class="summary-title">
              <span class="tabular-nums">#{{ detail.id }}</span>
              <span class="summary-event">{{ eventTypeLabel }}</span>
            </div>
            <StatusBadge :tone="statusMeta.tone" :label="statusMeta.label" />
          </div>

          <dl class="summary-grid">
            <div class="summary-item">
              <dt>外部渠道</dt>
              <dd>{{ detail.channelCode }}</dd>
            </div>
            <div class="summary-item">
              <dt>事件类型</dt>
              <dd>
                {{ eventTypeLabel }}
                <span class="code-hint">{{ detail.eventType }}</span>
              </dd>
            </div>
            <div class="summary-item is-wide">
              <dt>幂等键 / 外部单号</dt>
              <dd class="tabular-nums break-all">{{ detail.eventId }}</dd>
            </div>
            <div class="summary-item">
              <dt>验签状态</dt>
              <dd>
                <StatusBadge tone="success" label="验签通过" />
                <div class="field-hint">验签失败的请求不会写入回调日志</div>
              </dd>
            </div>
            <div class="summary-item">
              <dt>错误码</dt>
              <dd class="tabular-nums">{{ errorCode || '-' }}</dd>
            </div>
            <div class="summary-item">
              <dt>创建时间</dt>
              <dd class="tabular-nums">{{ formatDateTime(detail.createdAt) }}</dd>
            </div>
            <div class="summary-item">
              <dt>最近更新</dt>
              <dd class="tabular-nums">{{ formatDateTime(detail.updatedAt) }}</dd>
            </div>
            <div class="summary-item">
              <dt>处理耗时</dt>
              <dd class="tabular-nums">
                {{ elapsedLabel }}
                <div class="field-hint">由创建与更新时间推算</div>
              </dd>
            </div>
          </dl>
        </section>

        <section v-if="detail.errorMessage" class="block error-block">
          <h3 class="block-title">失败原因</h3>
          <div v-if="errorCode" class="error-code-line">
            <span class="error-code-label">错误码</span>
            <el-tag type="danger" class="tabular-nums">{{ errorCode }}</el-tag>
          </div>
          <p class="error-reason">{{ errorReason }}</p>
        </section>

        <section class="block">
          <div class="block-head">
            <h3 class="block-title">请求载荷</h3>
            <span class="block-hint">已脱敏 · 格式化展示</span>
          </div>
          <pre v-if="formattedPayload" class="json-block"><code>{{ formattedPayload }}</code></pre>
          <el-empty v-else description="无请求载荷" />
        </section>

        <section v-if="formattedResult" class="block">
          <div class="block-head">
            <h3 class="block-title">处理结果摘要</h3>
            <span class="block-hint">首次处理结果</span>
          </div>
          <pre class="json-block"><code>{{ formattedResult }}</code></pre>
        </section>
      </template>

      <el-empty v-else description="暂无回调日志详情" />
    </div>
  </el-drawer>
</template>

<style scoped>
.callback-detail {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.drawer-state {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 180px;
}

.summary-card {
  padding: 16px 18px;
}

.summary-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding-bottom: 12px;
  border-bottom: 1px solid var(--apple-border);
}

.summary-title {
  display: flex;
  align-items: baseline;
  gap: 10px;
  min-width: 0;
  color: var(--apple-text);
  font-size: 16px;
  font-weight: 600;
}

.summary-event {
  color: var(--apple-text-secondary);
  font-size: 13px;
  font-weight: 500;
}

.summary-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px 20px;
  margin: 14px 0 0;
}

.summary-item {
  min-width: 0;
}

.summary-item.is-wide {
  grid-column: 1 / -1;
}

.summary-item dt {
  margin-bottom: 4px;
  color: var(--apple-text-secondary);
  font-size: 12px;
  font-weight: 500;
  line-height: 18px;
}

.summary-item dd {
  margin: 0;
  color: var(--apple-text);
  font-size: 13px;
  line-height: 20px;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
}

.summary-item.is-wide dd {
  display: block;
}

.code-hint {
  color: var(--apple-text-tertiary);
  font-size: 12px;
}

.field-hint {
  width: 100%;
  color: var(--apple-text-tertiary);
  font-size: 12px;
  line-height: 18px;
}

.break-all {
  word-break: break-all;
}

.block {
  padding: 14px 16px;
  border: 1px solid var(--apple-border);
  border-radius: 12px;
  background: var(--apple-bg-container);
}

.block-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 10px;
}

.block-title {
  margin: 0 0 10px;
  color: var(--apple-text);
  font-size: 14px;
  font-weight: 600;
  line-height: 20px;
}

.block-head .block-title {
  margin-bottom: 0;
}

.block-hint {
  color: var(--apple-text-tertiary);
  font-size: 12px;
}

.error-block {
  border-color: rgba(255, 59, 48, 0.24);
  background: rgba(255, 59, 48, 0.04);
}

.error-block .block-title {
  color: var(--apple-error-text);
}

.error-code-line {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 8px;
}

.error-code-label {
  color: var(--apple-text-secondary);
  font-size: 12px;
}

.error-reason {
  margin: 0;
  color: var(--apple-text);
  font-size: 13px;
  line-height: 21px;
  word-break: break-word;
}

.json-block {
  margin: 0;
  max-height: 360px;
  padding: 12px 14px;
  overflow: auto;
  border: 1px solid var(--apple-border);
  border-radius: 8px;
  background: var(--apple-bg-layout);
  color: var(--apple-text);
  font-family: 'SF Mono', Menlo, Monaco, Consolas, 'Liberation Mono', monospace;
  font-size: 12px;
  line-height: 1.65;
  white-space: pre-wrap;
  word-break: break-word;
}

.json-block code {
  font-family: inherit;
}
</style>
