<script setup lang="ts">
import { computed } from 'vue'
import { splitAssistantContent, type AssistantBubble, type AssistantRoute } from '@cxl-ai/ai-assistant-vue'
import { fallbackModeLabel } from './assistantDisplay'

const props = defineProps<{
  bubble: AssistantBubble
}>()

const emit = defineEmits<{
  navigate: [path: string]
  retry: [bubble: AssistantBubble]
  feedback: [bubble: AssistantBubble, type: 'UP' | 'DOWN']
}>()

const segments = computed(() => splitAssistantContent(props.bubble.content))
const isUser = computed(() => props.bubble.role === 'USER')
const fallbackLabel = computed(() => fallbackModeLabel(props.bubble.fallbackMode))
const canFeedback = computed(
  () => props.bubble.role === 'ASSISTANT' && !props.bubble.streaming && !props.bubble.id.startsWith('local-'),
)

function navigateRoute(routeItem: AssistantRoute) {
  emit('navigate', routeItem.path)
}
</script>

<template>
  <div class="bubble-row" :class="isUser ? 'bubble-row-user' : 'bubble-row-assistant'">
    <div class="bubble" :class="isUser ? 'bubble-user' : 'bubble-assistant'">
      <div class="bubble-content">
        <template v-for="(segment, segIndex) in segments" :key="segIndex">
          <button
            v-if="!bubble.streaming && segment.type === 'link' && segment.path"
            type="button"
            class="content-link"
            @click="emit('navigate', segment.path)"
          >
            {{ segment.text }}
          </button>
          <template v-else>{{ segment.text }}</template>
        </template>
      </div>
      <div v-if="!isUser && bubble.streaming && !bubble.content" class="bubble-typing">正在整理帮助内容…</div>
      <div v-if="bubble.error" class="bubble-error" :class="{ 'bubble-error-rate-limit': bubble.error.includes('频繁') }">
        <span>{{ bubble.error }}</span>
        <el-button
          v-if="!isUser && bubble.retryQuestion"
          link
          type="primary"
          size="small"
          @click="emit('retry', bubble)"
        >
          重试
        </el-button>
      </div>
      <template v-if="!isUser && !bubble.streaming">
        <div v-if="fallbackLabel" class="bubble-mode">
          <el-tag size="small" type="warning" effect="plain">{{ fallbackLabel }}</el-tag>
          <el-button v-if="bubble.retryQuestion" link type="primary" size="small" @click="emit('retry', bubble)">
            重试 AI 回答
          </el-button>
        </div>
        <div v-if="bubble.routes.length > 0" class="bubble-routes">
          <button
            v-for="routeItem in bubble.routes"
            :key="routeItem.path"
            type="button"
            class="route-card"
            @click="navigateRoute(routeItem)"
          >
            <span class="route-title">{{ routeItem.title }}</span>
            <span class="route-path">{{ routeItem.path }}</span>
          </button>
        </div>
        <details v-if="bubble.references.length > 0" class="bubble-references">
          <summary>参考来源（{{ bubble.references.length }}）</summary>
          <ul>
            <li v-for="reference in bubble.references" :key="`${reference.docId}-${reference.sectionId}`">
              {{ reference.docTitle }} · {{ reference.sectionTitle }}
            </li>
          </ul>
        </details>
        <div v-if="canFeedback" class="bubble-actions">
          <button
            type="button"
            class="feedback-button"
            :class="{ active: bubble.feedback === 'UP' }"
            :aria-label="bubble.feedback === 'UP' ? '已点赞' : '点赞'"
            @click="emit('feedback', bubble, 'UP')"
          >
            👍
          </button>
          <button
            type="button"
            class="feedback-button"
            :class="{ active: bubble.feedback === 'DOWN' }"
            :aria-label="bubble.feedback === 'DOWN' ? '已点踩' : '点踩'"
            @click="emit('feedback', bubble, 'DOWN')"
          >
            👎
          </button>
        </div>
      </template>
    </div>
  </div>
</template>

<style scoped>
.bubble-row {
  display: flex;
}
.bubble-row-user {
  justify-content: flex-end;
}
.bubble-row-assistant {
  justify-content: flex-start;
}
.bubble {
  max-width: 92%;
  padding: 10px 12px;
  border-radius: var(--apple-radius-lg);
  font-size: 13px;
  line-height: 1.6;
  color: var(--apple-text);
}
.bubble-user {
  background: rgba(0, 113, 227, 0.1);
  border: 1px solid rgba(0, 113, 227, 0.2);
  border-bottom-right-radius: 4px;
}
.bubble-assistant {
  background: var(--apple-bg-container);
  border: 1px solid var(--apple-border);
  border-bottom-left-radius: 4px;
  box-shadow: var(--apple-shadow-card);
}
.bubble-content {
  white-space: pre-wrap;
  word-break: break-word;
}
.content-link {
  display: inline;
  padding: 0;
  border: none;
  background: transparent;
  color: var(--apple-primary);
  font: inherit;
  text-decoration: underline;
  text-underline-offset: 2px;
  cursor: pointer;
}
.content-link:hover {
  color: var(--apple-primary-hover);
}
.bubble-typing {
  margin-top: 6px;
  font-size: 12px;
  color: var(--apple-text-tertiary);
}
.bubble-error {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 6px;
  font-size: 12px;
  color: var(--apple-error-text);
}
.bubble-error-rate-limit {
  color: var(--apple-warning-text);
}
.bubble-mode {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 10px;
}
.bubble-routes {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin-top: 10px;
}
.route-card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  width: 100%;
  padding: 6px 10px;
  background: var(--apple-bg-layout);
  border: 1px solid var(--apple-border);
  border-radius: var(--apple-radius);
  color: var(--apple-text);
  font-size: 13px;
  cursor: pointer;
  text-align: left;
}
.route-card:hover {
  border-color: var(--apple-primary);
  background: rgba(0, 113, 227, 0.06);
}
.route-title {
  font-weight: 500;
}
.route-path {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 11px;
  color: var(--apple-text-tertiary);
}
.bubble-references {
  margin-top: 10px;
  font-size: 12px;
  color: var(--apple-text-secondary);
}
.bubble-references summary {
  cursor: pointer;
}
.bubble-references ul {
  margin: 6px 0 0;
  padding-left: 18px;
}
.bubble-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 10px;
  padding-top: 8px;
  border-top: 1px solid var(--apple-border);
}
.feedback-button {
  padding: 2px 8px;
  border: 1px solid var(--apple-border);
  border-radius: 999px;
  background: transparent;
  font-size: 12px;
  cursor: pointer;
  line-height: 1.5;
}
.feedback-button:hover {
  border-color: var(--apple-primary);
}
.feedback-button.active {
  background: rgba(0, 113, 227, 0.1);
  border-color: var(--apple-primary);
}
</style>
