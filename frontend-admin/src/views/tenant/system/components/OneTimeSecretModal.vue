<script setup lang="ts">
import { ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { CopyDocument } from '@element-plus/icons-vue'

interface Props {
  /** 弹窗标题 */
  title?: string
  /** 渠道编码 */
  channelCode: string
  /** AppKey */
  appKey: string
  /** 一次性明文密钥；关闭后由父组件清空 */
  secret: string | null
}

const props = withDefaults(defineProps<Props>(), {
  title: '一次性密钥',
})

const emit = defineEmits<{
  closed: []
}>()

const open = defineModel<boolean>('open', { required: true })
const copying = ref(false)

async function copyText(text: string): Promise<boolean> {
  if (navigator.clipboard?.writeText) {
    try {
      await navigator.clipboard.writeText(text)
      return true
    } catch {
      // 非安全上下文或权限被拒时降级为临时文本域复制
    }
  }
  try {
    const textarea = document.createElement('textarea')
    textarea.value = text
    textarea.setAttribute('readonly', '')
    textarea.style.position = 'fixed'
    textarea.style.top = '-9999px'
    textarea.style.opacity = '0'
    document.body.appendChild(textarea)
    textarea.select()
    const ok = document.execCommand('copy')
    document.body.removeChild(textarea)
    return ok
  } catch {
    return false
  }
}

async function handleCopy() {
  if (!props.secret || copying.value) return
  copying.value = true
  try {
    const copied = await copyText(props.secret)
    if (copied) {
      ElMessage.success('密钥已复制到剪贴板')
    } else {
      ElMessage.warning('复制失败，请手动选中密钥后复制')
    }
  } finally {
    copying.value = false
  }
}

function handleClose() {
  open.value = false
}

watch(open, (value) => {
  if (!value) emit('closed')
})
</script>

<template>
  <el-dialog
    v-model="open"
    :title="props.title"
    width="560px"
    :close-on-click-modal="false"
    :close-on-press-escape="false"
    destroy-on-close
  >
    <div class="one-time-secret">
      <el-alert
        type="warning"
        show-icon
        :closable="false"
        title="该密钥仅展示一次，关闭后不可再次查看"
        description="请立即复制并妥善保存至安全位置；关闭本窗口后系统将不再回显此明文密钥。"
      />

      <dl class="secret-meta">
        <div class="secret-meta-row">
          <dt>渠道编码</dt>
          <dd class="tabular-nums">{{ props.channelCode }}</dd>
        </div>
        <div class="secret-meta-row">
          <dt>AppKey</dt>
          <dd class="tabular-nums">{{ props.appKey }}</dd>
        </div>
      </dl>

      <div class="secret-box">
        <div class="secret-box-label">Secret</div>
        <div class="secret-box-value tabular-nums">{{ props.secret }}</div>
      </div>
    </div>

    <template #footer>
      <div class="dialog-footer">
        <el-button @click="handleClose">我已保存，关闭</el-button>
        <el-button type="primary" :icon="CopyDocument" :loading="copying" :disabled="!props.secret" @click="handleCopy">
          复制密钥
        </el-button>
      </div>
    </template>
  </el-dialog>
</template>

<style scoped>
.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

.one-time-secret {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.secret-meta {
  margin: 0;
  padding: 12px 14px;
  border: 1px solid var(--apple-border);
  border-radius: var(--apple-radius);
  background: var(--apple-bg-layout);
}

.secret-meta-row {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  padding: 4px 0;
  font-size: 13px;
  line-height: 20px;
}

.secret-meta-row dt {
  flex-shrink: 0;
  color: var(--apple-text-secondary);
}

.secret-meta-row dd {
  margin: 0;
  color: var(--apple-text);
  font-weight: 500;
  text-align: right;
  word-break: break-all;
}

.secret-box {
  padding: 12px 14px;
  border: 1px solid rgba(0, 113, 227, 0.24);
  border-radius: var(--apple-radius);
  background: rgba(0, 113, 227, 0.06);
}

.secret-box-label {
  margin-bottom: 6px;
  color: var(--apple-text-secondary);
  font-size: 12px;
  font-weight: 500;
}

.secret-box-value {
  color: var(--apple-text);
  font-family: 'SF Mono', Menlo, Consolas, monospace;
  font-size: 13px;
  line-height: 20px;
  word-break: break-all;
  user-select: all;
}
</style>
