<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { ApiError } from '@/api/http'
import { createDistributor, type DistributorDetailView, type TierView } from '@/api/distributor'
import type { EntityId } from '@/api/types'

interface Props {
  /** 可选的租户分销商等级列表 */
  tiers: TierView[]
}

const props = defineProps<Props>()

const emit = defineEmits<{
  created: [detail: DistributorDetailView]
}>()

const open = defineModel<boolean>('open', { required: true })

const submitting = ref(false)
const form = reactive<{
  mobile: string
  password: string
  nickname: string
  parentId: EntityId | null
  tierId: EntityId | null
}>({
  mobile: '',
  password: '',
  nickname: '',
  parentId: null,
  tierId: null,
})

const tierOptions = computed(() =>
  props.tiers.map((tier) => ({ label: `${tier.tierName}（Lv.${tier.tierLevel}）`, value: tier.id })),
)

function resetForm() {
  form.mobile = ''
  form.password = ''
  form.nickname = ''
  form.parentId = null
  form.tierId = null
}

function validatePassword(value: string): string | null {
  if (value.length < 8 || value.length > 64) return '密码长度须为 8~64 位'
  if (!/[A-Za-z]/.test(value) || !/\d/.test(value)) return '密码必须同时包含字母和数字'
  return null
}

function handleCancel() {
  if (submitting.value) return
  open.value = false
}

function handleBeforeClose(done: () => void) {
  if (!submitting.value) done()
}

function setParentId(value: number | null | undefined) {
  form.parentId = value ?? null
}

function setTierId(value: EntityId | null | undefined) {
  form.tierId = value ?? null
}

async function handleSubmit() {
  if (submitting.value) return
  const mobile = form.mobile.trim()
  if (!/^1[3-9]\d{9}$/.test(mobile)) {
    ElMessage.warning('请输入正确的 11 位手机号')
    return
  }
  const passwordError = validatePassword(form.password)
  if (passwordError) {
    ElMessage.warning(passwordError)
    return
  }
  const nickname = form.nickname.trim()
  if (nickname.length > 64) {
    ElMessage.warning('昵称长度不能超过 64 个字符')
    return
  }
  if (form.parentId !== null && (!Number.isInteger(Number(form.parentId)) || Number(form.parentId) < 0)) {
    ElMessage.warning('上级分销商 ID 须为大于等于 0 的整数')
    return
  }

  submitting.value = true
  try {
    const detail = await createDistributor({
      mobile,
      password: form.password,
      nickname: nickname || undefined,
      parentId: form.parentId ?? undefined,
      tierId: form.tierId ?? undefined,
    })
    ElMessage.success('分销商建档成功')
    open.value = false
    emit('created', detail)
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '分销商建档失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}

watch(open, (visible) => {
  if (visible) resetForm()
})
</script>

<template>
  <el-drawer
    v-model="open"
    title="新建分销商"
    size="560px"
    :close-on-click-modal="false"
    :show-close="!submitting"
    :before-close="handleBeforeClose"
    destroy-on-close
  >
    <el-form label-position="top" :model="form" @submit.prevent="handleSubmit">
      <el-form-item label="手机号" required>
        <el-input v-model="form.mobile" :maxlength="11" placeholder="请输入手机号" autocomplete="off" />
        <div class="form-hint">11 位中国大陆手机号，将作为分销商登录账号</div>
      </el-form-item>

      <el-form-item label="初始密码" required>
        <el-input
          v-model="form.password"
          type="password"
          show-password
          placeholder="请输入初始密码"
          autocomplete="new-password"
        />
        <div class="form-hint">长度 8~64 位，须同时包含字母和数字</div>
      </el-form-item>

      <el-form-item label="昵称">
        <el-input v-model="form.nickname" :maxlength="64" placeholder="选填" />
      </el-form-item>

      <el-form-item label="上级分销商 ID">
        <el-input-number
          :model-value="typeof form.parentId === 'number' ? form.parentId : null"
          :min="0"
          :precision="0"
          :controls="false"
          placeholder="选填，0 表示租户根节点"
          class="full-width"
          @update:model-value="setParentId"
        />
        <div class="form-hint">选填；留空或填 0 表示挂靠至租户根节点</div>
      </el-form-item>

      <el-form-item label="分销商等级">
        <el-select
          :model-value="form.tierId"
          clearable
          placeholder="自动分配最低等级"
          class="full-width"
          @update:model-value="setTierId"
        >
          <el-option
            v-for="item in tierOptions"
            :key="item.value"
            :label="item.label"
            :value="item.value"
          />
        </el-select>
        <div class="form-hint">选填；留空时自动分配最低等级</div>
      </el-form-item>
    </el-form>

    <template #footer>
      <div class="drawer-footer">
        <el-button :disabled="submitting" @click="handleCancel">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleSubmit">确认建档</el-button>
      </div>
    </template>
  </el-drawer>
</template>

<style scoped>
.full-width {
  width: 100%;
}

.form-hint {
  color: var(--apple-text-secondary);
  font-size: 12px;
  line-height: 18px;
}

.drawer-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}
</style>
