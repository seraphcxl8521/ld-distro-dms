<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { getTenantDetail, type TenantDetailView } from '@/api/platform'
import { ApiError } from '@/api/http'
import StatusBadge from '@/components/StatusBadge.vue'
import type { EntityId } from '@/api/types'

interface Props {
  /** 租户 ID */
  tenantId: EntityId | null
}

const props = defineProps<Props>()

const emit = defineEmits<{
  edit: [tenant: TenantDetailView]
  setting: [tenant: TenantDetailView]
}>()

const open = defineModel<boolean>('open', { required: true })

const detail = ref<TenantDetailView | null>(null)
const loading = ref(false)

const statusTone = computed(() => (detail.value?.status === 'ACTIVE' ? 'success' : 'warning'))
const statusLabel = computed(() => (detail.value?.status === 'ACTIVE' ? '启用' : '停用'))

function formatTime(value: string | null | undefined): string {
  if (!value) return '-'
  return value.replace('T', ' ').slice(0, 19)
}

async function loadDetail() {
  if (props.tenantId === null) return
  loading.value = true
  try {
    detail.value = await getTenantDetail(props.tenantId)
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '加载租户详情失败')
  } finally {
    loading.value = false
  }
}

watch(
  () => [open.value, props.tenantId] as const,
  ([isOpen]) => {
    if (!isOpen) {
      detail.value = null
      return
    }
    void loadDetail()
  },
)
</script>

<template>
  <el-drawer v-model="open" title="租户详情" :size="720" :destroy-on-close="true">
    <div v-loading="loading" class="drawer-loading">
      <div v-if="detail" class="detail-body">
        <el-descriptions :column="2" border size="small">
          <el-descriptions-item label="租户 ID">
            <span class="tabular-nums">{{ detail.id }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="租户编码">
            <span class="tabular-nums">{{ detail.tenantCode }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="租户名称">{{ detail.tenantName }}</el-descriptions-item>
          <el-descriptions-item label="状态">
            <StatusBadge :tone="statusTone" :label="statusLabel" />
          </el-descriptions-item>
          <el-descriptions-item label="联系人">{{ detail.contactName || '-' }}</el-descriptions-item>
          <el-descriptions-item label="联系人手机号">
            <span class="tabular-nums">{{ detail.contactPhoneMasked || '-' }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="创建时间">
            <span class="tabular-nums">{{ formatTime(detail.createdAt) }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="更新时间">
            <span class="tabular-nums">{{ formatTime(detail.updatedAt) }}</span>
          </el-descriptions-item>
        </el-descriptions>

        <div class="detail-actions">
          <el-button type="primary" @click="emit('edit', detail)">编辑租户信息</el-button>
          <el-button @click="emit('setting', detail)">业务配置快照</el-button>
        </div>
      </div>
    </div>
  </el-drawer>
</template>

<style scoped>
.drawer-loading {
  min-height: 120px;
}

.detail-body {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.detail-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}
</style>
