<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import {
  createTenant,
  updateTenant,
  type CreateTenantRequest,
  type TenantDetailView,
  type TenantProvisionResult,
  type UpdateTenantRequest,
} from '@/api/platform'
import { ApiError } from '@/api/http'

interface Props {
  /** 抽屉模式：新建或编辑 */
  mode: 'create' | 'edit'
  /** 编辑目标租户 */
  tenant?: TenantDetailView | null
}

const props = withDefaults(defineProps<Props>(), {
  tenant: null,
})

const emit = defineEmits<{
  created: [result: TenantProvisionResult]
  updated: [tenant: TenantDetailView]
}>()

const open = defineModel<boolean>('open', { required: true })

const form = reactive({
  tenantCode: '',
  tenantName: '',
  contactName: '',
  contactPhone: '',
  adminUsername: '',
  adminPassword: '',
  adminMobile: '',
})

const submitting = ref(false)
const isCreate = computed(() => props.mode === 'create')

const PHONE_PATTERN = /^$|^1\d{10}$/

function resetForm() {
  form.tenantCode = ''
  form.tenantName = ''
  form.contactName = ''
  form.contactPhone = ''
  form.adminUsername = ''
  form.adminPassword = ''
  form.adminMobile = ''
}

watch(open, (value) => {
  if (!value) return
  resetForm()
  if (props.mode === 'edit' && props.tenant) {
    form.tenantName = props.tenant.tenantName
    form.contactName = props.tenant.contactName ?? ''
  }
})

async function handleSubmit() {
  if (!form.tenantName.trim()) {
    ElMessage.warning('请输入租户名称')
    return
  }
  if (form.contactPhone && !PHONE_PATTERN.test(form.contactPhone.trim())) {
    ElMessage.warning('联系人手机号格式不正确')
    return
  }
  if (isCreate.value) {
    if (!form.tenantCode.trim()) {
      ElMessage.warning('请输入租户编码')
      return
    }
    if (!form.adminUsername.trim()) {
      ElMessage.warning('请输入管理员用户名')
      return
    }
    if (!form.adminPassword) {
      ElMessage.warning('请输入管理员密码')
      return
    }
    if (form.adminMobile && !PHONE_PATTERN.test(form.adminMobile.trim())) {
      ElMessage.warning('管理员手机号格式不正确')
      return
    }
  }

  submitting.value = true
  try {
    if (isCreate.value) {
      const payload: CreateTenantRequest = {
        tenantCode: form.tenantCode.trim(),
        tenantName: form.tenantName.trim(),
        contactName: form.contactName.trim() || undefined,
        contactPhone: form.contactPhone.trim() || undefined,
        adminUsername: form.adminUsername.trim(),
        adminPassword: form.adminPassword,
        adminMobile: form.adminMobile.trim() || undefined,
      }
      const result = await createTenant(payload)
      ElMessage.success(`租户「${result.tenantName}」已开通，管理员账号「${result.adminUsername}」已创建`)
      open.value = false
      emit('created', result)
    } else if (props.tenant) {
      const payload: UpdateTenantRequest = {
        tenantName: form.tenantName.trim(),
        contactName: form.contactName.trim() || undefined,
        contactPhone: form.contactPhone.trim() || undefined,
      }
      const updated = await updateTenant(props.tenant.id, payload)
      ElMessage.success('租户信息已更新')
      open.value = false
      emit('updated', updated)
    }
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '保存失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <el-drawer
    v-model="open"
    :title="isCreate ? '新建租户' : '编辑租户'"
    :size="640"
    :destroy-on-close="true"
    :close-on-click-modal="false"
  >
    <el-form label-position="top" :model="form" @submit.prevent="handleSubmit">
      <el-form-item label="租户编码" prop="tenantCode" required>
        <el-input
          v-model="form.tenantCode"
          :disabled="!isCreate"
          placeholder="请输入租户编码"
          :maxlength="64"
        />
        <div v-if="!isCreate" class="form-hint">租户编码创建后不可修改</div>
      </el-form-item>
      <el-form-item label="租户名称" prop="tenantName" required>
        <el-input v-model="form.tenantName" placeholder="请输入租户名称" :maxlength="128" />
      </el-form-item>
      <el-form-item label="联系人" prop="contactName">
        <el-input v-model="form.contactName" placeholder="请输入联系人姓名" :maxlength="64" />
      </el-form-item>
      <el-form-item label="联系人手机号" prop="contactPhone">
        <el-input v-model="form.contactPhone" placeholder="请输入 11 位手机号" :maxlength="11" />
        <div v-if="!isCreate" class="form-hint">
          <template v-if="props.tenant?.contactPhoneMasked">
            当前已登记：{{ props.tenant.contactPhoneMasked }}，留空将清除联系人手机号
          </template>
          <template v-else>留空表示不设置联系人手机号</template>
        </div>
      </el-form-item>

      <template v-if="isCreate">
        <el-divider content-position="left">租户管理员</el-divider>
        <el-form-item label="管理员用户名" prop="adminUsername" required>
          <el-input v-model="form.adminUsername" placeholder="请输入管理员用户名" :maxlength="64" />
        </el-form-item>
        <el-form-item label="管理员密码" prop="adminPassword" required>
          <el-input
            v-model="form.adminPassword"
            type="password"
            show-password
            placeholder="请输入管理员初始密码"
            autocomplete="new-password"
          />
        </el-form-item>
        <el-form-item label="管理员手机号" prop="adminMobile">
          <el-input v-model="form.adminMobile" placeholder="请输入 11 位手机号" :maxlength="11" />
        </el-form-item>
      </template>
    </el-form>

    <template #footer>
      <div class="drawer-footer">
        <el-button @click="open = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleSubmit">
          {{ isCreate ? '开通租户' : '保存修改' }}
        </el-button>
      </div>
    </template>
  </el-drawer>
</template>

<style scoped>
.form-hint {
  width: 100%;
  margin-top: 4px;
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
