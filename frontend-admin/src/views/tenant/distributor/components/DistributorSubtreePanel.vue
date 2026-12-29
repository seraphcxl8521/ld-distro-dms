<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { Loading } from '@element-plus/icons-vue'
import StatusBadge from '@/components/StatusBadge.vue'
import type { EntityId } from '@/api/types'
import {
  distributorStatusMeta,
  fetchDistributorSubtree,
  type SubtreeNode,
} from '@/api/distributorDetail'

interface Props {
  /** 当前查看的分销商 ID，面板展示其全部下级子树 */
  distributorId: EntityId
}

interface SubtreeTreeNode {
  key: EntityId
  raw: SubtreeNode
  children?: SubtreeTreeNode[]
}

const props = defineProps<Props>()

const emit = defineEmits<{
  select: [node: SubtreeNode]
}>()

const nodes = ref<SubtreeNode[]>([])
const loading = ref(false)
const error = ref('')
const treeKey = ref(0)
const selectedKey = ref<EntityId | null>(null)
let requestSeq = 0

/** 后端返回扁平节点列表，按 parentId 组装为树；找不到父节点的节点作为顶层兜底展示 */
function buildSubtreeTree(list: SubtreeNode[]): SubtreeTreeNode[] {
  const nodeMap = new Map<EntityId, SubtreeTreeNode>()
  for (const node of list) {
    nodeMap.set(node.id, { key: node.id, raw: node })
  }
  const roots: SubtreeTreeNode[] = []
  for (const node of list) {
    const current = nodeMap.get(node.id)
    if (!current) continue
    const parent = nodeMap.get(node.parentId)
    if (parent && parent !== current) {
      if (!parent.children) parent.children = []
      parent.children.push(current)
    } else {
      roots.push(current)
    }
  }
  return roots
}

const treeData = computed(() => buildSubtreeTree(nodes.value))

function errorMessage(err: unknown, fallback: string): string {
  return err instanceof Error && err.message ? err.message : fallback
}

async function load() {
  const seq = ++requestSeq
  loading.value = true
  error.value = ''
  try {
    const data = await fetchDistributorSubtree(props.distributorId)
    if (seq !== requestSeq) return
    nodes.value = Array.isArray(data) ? data : []
    selectedKey.value = null
    treeKey.value += 1
  } catch (err) {
    if (seq !== requestSeq) return
    nodes.value = []
    selectedKey.value = null
    error.value = errorMessage(err, '加载下级子树失败')
  } finally {
    if (seq === requestSeq) loading.value = false
  }
}

/** 点击节点切换选中并触发 select；再次点击当前节点取消选中，与原树选择语义一致 */
function handleNodeClick(data: SubtreeTreeNode) {
  if (selectedKey.value === data.key) {
    selectedKey.value = null
    return
  }
  selectedKey.value = data.key
  emit('select', data.raw)
}

watch(() => props.distributorId, load, { immediate: true })

onBeforeUnmount(() => {
  requestSeq += 1
})
</script>

<template>
  <div class="subtree-panel">
    <el-alert v-if="error" type="error" show-icon :closable="false" :title="error" class="subtree-alert">
      <el-button size="small" @click="load">重试</el-button>
    </el-alert>
    <div v-else-if="loading" class="subtree-state">
      <el-icon class="is-loading subtree-spin"><Loading /></el-icon>
    </div>
    <el-empty v-else-if="nodes.length === 0" description="暂无下级分销商" />
    <template v-else>
      <p class="subtree-summary">共 {{ nodes.length }} 个下级节点，点击任意节点可切换查看详情</p>
      <el-tree
        :key="treeKey"
        :data="treeData"
        node-key="key"
        :props="{ children: 'children', label: 'key' }"
        :default-expand-all="true"
        :expand-on-click-node="false"
        highlight-current
        :current-node-key="selectedKey ?? undefined"
        @node-click="handleNodeClick"
      >
        <template #default="{ data }">
          <span class="subtree-node">
            <span class="subtree-name">{{ data.raw.nickname || data.raw.distributorNo || `#${data.raw.id}` }}</span>
            <span class="subtree-no tabular-nums">{{ data.raw.distributorNo }}</span>
            <StatusBadge tone="info" :label="`等级 ${data.raw.tierLevel}`" />
            <StatusBadge
              :tone="distributorStatusMeta(data.raw.status).tone"
              :label="distributorStatusMeta(data.raw.status).label"
            />
            <span class="subtree-count tabular-nums">直推 {{ data.raw.directActiveCount }}</span>
          </span>
        </template>
      </el-tree>
    </template>
  </div>
</template>

<style scoped>
.subtree-panel {
  min-height: 120px;
}

.subtree-alert {
  margin-bottom: 12px;
}

.subtree-state {
  display: flex;
  justify-content: center;
  padding: 32px 0;
}

.subtree-spin {
  font-size: 24px;
  color: var(--apple-text-tertiary);
}

.subtree-summary {
  margin: 0 0 8px;
  color: var(--apple-text-secondary);
  font-size: 12px;
}

.subtree-node {
  display: inline-flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  padding: 1px 0;
}

.subtree-name {
  color: var(--apple-text);
  font-weight: 500;
}

.subtree-no {
  color: var(--apple-text-tertiary);
  font-size: 12px;
}

.subtree-count {
  color: var(--apple-text-secondary);
  font-size: 12px;
}

.subtree-panel :deep(.el-tree-node__content) {
  padding-top: 1px;
  padding-bottom: 1px;
}
</style>
