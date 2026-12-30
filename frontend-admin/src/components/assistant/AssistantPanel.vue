<script setup lang="ts">
import { nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Close } from '@element-plus/icons-vue'
import {
  useAssistant,
  validateQuestion,
  type AssistantBubble,
  type AssistantSessionSummary,
} from '@cxl-ai/ai-assistant-vue'
import { createDmsAssistantClient } from '@/api/assistant'
import type { AuthChannel } from '@/api/http'
import AssistantMessageBubble from './AssistantMessageBubble.vue'
import { resolveAssistantLinkPath } from './assistantDisplay'

const props = defineProps<{
  channel: AuthChannel
}>()

const emit = defineEmits<{
  close: []
}>()

const route = useRoute()
const router = useRouter()

const historyOpen = ref(false)
const messageListRef = ref<HTMLElement | null>(null)

const {
  suggestions,
  mode,
  modeLabel,
  sessions,
  activeSessionId,
  bubbles,
  question,
  sending,
  error,
  canSend,
  loadSuggestions,
  loadSessions,
  selectSession: selectSessionFromAssistant,
  startNewSession: startNewSessionFromAssistant,
  deleteSession: deleteSessionFromAssistant,
  ask: askAssistant,
  cancel,
  retry: retryAssistant,
  submitFeedback,
} = useAssistant({
  client: createDmsAssistantClient(() => props.channel),
  getCurrentPath: () => route.fullPath,
  onNavigate: (path) => navigateToPath(path),
})

watch(
  () => route.fullPath,
  (path) => {
    void loadSuggestions(path)
  },
)

watch(
  () => {
    const last = bubbles.value[bubbles.value.length - 1]
    return [bubbles.value.length, last?.id, last?.content, last?.streaming]
  },
  () => void scrollToBottom(),
)

void loadSuggestions(route.fullPath)
void loadSessions()

async function askQuestion(text?: string) {
  if (sending.value) return
  const target = (text ?? question.value).trim()
  const validation = validateQuestion(target)
  if (validation) {
    ElMessage.warning(validation)
    return
  }
  await askAssistant(target)
  await scrollToBottom()
}

async function retryBubble(bubble: AssistantBubble) {
  if (sending.value || !bubble.retryQuestion) return
  await retryAssistant(bubble.id)
  await scrollToBottom()
}

async function sendFeedback(bubble: AssistantBubble, type: 'UP' | 'DOWN') {
  if (bubble.streaming || bubble.id.startsWith('local-')) return
  const result = await submitFeedback(bubble.id, type)
  if (!result) {
    ElMessage.error(error.value || '提交反馈失败')
    return
  }
  ElMessage.success(type === 'UP' ? '感谢您的认可' : '已记录反馈，我们会持续完善帮助内容')
}

async function selectSession(sessionId: string) {
  if (sending.value) return
  historyOpen.value = false
  const detail = await selectSessionFromAssistant(sessionId)
  if (!detail) {
    ElMessage.error(error.value || '加载会话失败')
    return
  }
  await scrollToBottom()
}

function startNewSession() {
  if (sending.value) return
  startNewSessionFromAssistant()
  historyOpen.value = false
}

async function deleteSession(item: AssistantSessionSummary) {
  if (sending.value) return
  try {
    await ElMessageBox.confirm(`确认删除会话“${item.title}”？删除后不可恢复。`, '删除会话', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  const wasActive = activeSessionId.value === item.id
  const deleted = await deleteSessionFromAssistant(item.id)
  if (!deleted) {
    ElMessage.error(error.value || '删除会话失败')
    return
  }
  if (wasActive) {
    historyOpen.value = false
  }
  ElMessage.success('会话已删除')
}

function navigateToPath(path: string) {
  const safePath = resolveAssistantLinkPath(path)
  if (!safePath) return
  emit('close')
  void router.push(safePath)
}

function handleKeydown(event: KeyboardEvent) {
  if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) {
    event.preventDefault()
    void askQuestion()
  }
}

async function scrollToBottom() {
  await nextTick()
  if (messageListRef.value) {
    messageListRef.value.scrollTop = messageListRef.value.scrollHeight
  }
}

onBeforeUnmount(() => cancel())
</script>

<template>
  <div class="assistant-panel">
    <header class="assistant-header">
      <div class="assistant-heading">
        <span class="assistant-title">AI助手</span>
        <el-tag size="small" :type="mode === 'online' ? 'success' : 'warning'" effect="light" round>
          {{ modeLabel }}
        </el-tag>
      </div>
      <div class="assistant-header-actions">
        <el-button text size="small" :disabled="sending" @click="startNewSession">新建</el-button>
        <el-button text size="small" @click="historyOpen = true">历史</el-button>
        <el-button text size="small" aria-label="关闭AI助手" @click="emit('close')">
          <el-icon><Close /></el-icon>
        </el-button>
      </div>
    </header>

    <div class="assistant-privacy" role="note">请勿输入客户手机号、身份证号等敏感信息</div>

    <div ref="messageListRef" class="assistant-messages">
      <div v-if="bubbles.length === 0" class="assistant-empty">
        <p class="empty-title">你好，我可以帮你了解系统操作</p>
        <p class="empty-desc">可以点击下方推荐问题，或直接输入你想了解的操作流程、业务口径与常见问题。</p>
      </div>
      <AssistantMessageBubble
        v-for="bubble in bubbles"
        :key="bubble.id"
        :bubble="bubble"
        @navigate="navigateToPath"
        @retry="retryBubble"
        @feedback="sendFeedback"
      />
    </div>

    <div v-if="suggestions.length > 0" class="assistant-suggestions">
      <button
        v-for="item in suggestions"
        :key="item.id"
        type="button"
        class="suggestion-chip"
        :disabled="sending"
        @click="askQuestion(item.question)"
      >
        {{ item.question }}
      </button>
    </div>

    <footer class="assistant-input">
      <el-input
        v-model="question"
        type="textarea"
        :rows="2"
        resize="none"
        maxlength="1000"
        show-word-limit
        placeholder="输入你的问题，例如：订单分润如何计算？"
        @keydown="handleKeydown"
      />
      <div class="input-actions">
        <span class="input-tip">Enter 发送，Shift + Enter 换行</span>
        <div class="input-buttons">
          <el-button v-if="sending" @click="cancel">停止</el-button>
          <el-button type="primary" :loading="sending" :disabled="!canSend" @click="askQuestion()">发送</el-button>
        </div>
      </div>
    </footer>

    <el-dialog v-model="historyOpen" title="我的历史会话" width="420px" append-to-body>
      <div v-if="sessions.length === 0" class="history-empty">暂无历史会话</div>
      <ul v-else class="history-list">
        <li
          v-for="item in sessions"
          :key="item.id"
          class="history-item"
          :class="{ active: item.id === activeSessionId }"
        >
          <button type="button" class="history-main" @click="selectSession(item.id)">
            <span class="history-title">{{ item.title }}</span>
            <span class="history-meta">{{ item.messageCount }} 条消息 · {{ item.updatedAt }}</span>
          </button>
          <el-button link type="danger" size="small" @click="deleteSession(item)">删除</el-button>
        </li>
      </ul>
    </el-dialog>
  </div>
</template>

<style scoped>
.assistant-panel {
  display: flex;
  flex-direction: column;
  height: 100%;
  background: var(--apple-bg-layout);
  color: var(--apple-text);
}
.assistant-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 14px 16px;
  background: var(--apple-bg-container);
  border-bottom: 1px solid var(--apple-border);
}
.assistant-heading {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}
.assistant-title {
  font-size: 15px;
  font-weight: 600;
}
.assistant-header-actions {
  display: flex;
  align-items: center;
  gap: 2px;
  flex-shrink: 0;
}
.assistant-privacy {
  padding: 8px 16px;
  font-size: 12px;
  color: var(--apple-warning-text);
  background: var(--apple-warning-soft);
  border-bottom: 1px solid var(--apple-border);
}
.assistant-messages {
  flex: 1 1 auto;
  overflow-y: auto;
  padding: 16px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.assistant-empty {
  margin: auto 0;
  padding: 24px 8px;
  text-align: center;
  color: var(--apple-text-secondary);
}
.empty-title {
  margin: 0 0 8px;
  font-size: 14px;
  font-weight: 600;
  color: var(--apple-text);
}
.empty-desc {
  margin: 0;
  font-size: 13px;
  line-height: 1.6;
}
.assistant-suggestions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  padding: 12px 16px;
  background: var(--apple-bg-container);
  border-top: 1px solid var(--apple-border);
}
.suggestion-chip {
  padding: 5px 12px;
  border: 1px solid var(--apple-border-strong);
  border-radius: 999px;
  background: var(--apple-bg-layout);
  color: var(--apple-text-secondary);
  font-size: 12px;
  cursor: pointer;
}
.suggestion-chip:hover:not(:disabled) {
  border-color: var(--apple-primary);
  color: var(--apple-primary);
}
.suggestion-chip:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}
.assistant-input {
  padding: 12px 16px 16px;
  background: var(--apple-bg-container);
  border-top: 1px solid var(--apple-border);
}
.input-actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: 8px;
}
.input-tip {
  font-size: 12px;
  color: var(--apple-text-tertiary);
}
.input-buttons {
  display: flex;
  align-items: center;
  gap: 8px;
}
.history-empty {
  padding: 24px 0;
  text-align: center;
  color: var(--apple-text-tertiary);
}
.history-list {
  margin: 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.history-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 12px;
  border: 1px solid var(--apple-border);
  border-radius: var(--apple-radius);
  background: var(--apple-bg-layout);
}
.history-item.active {
  border-color: var(--apple-primary);
  background: rgba(0, 113, 227, 0.08);
}
.history-main {
  flex: 1 1 auto;
  min-width: 0;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 2px;
  border: none;
  background: transparent;
  color: inherit;
  cursor: pointer;
  text-align: left;
}
.history-title {
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 13px;
  color: var(--apple-text);
}
.history-meta {
  font-size: 12px;
  color: var(--apple-text-tertiary);
}
</style>
