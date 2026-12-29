<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { message } from 'ant-design-vue'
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
    message.warning('请输入租户名称')
    return
  }
  if (form.contactPhone && !PHONE_PATTERN.test(form.contactPhone.trim())) {
    message.warning('联系人手机号格式不正确')
    return
  }
  if (isCreate.value) {
    if (!form.tenantCode.trim()) {
      message.warning('请输入租户编码')
      return
    }
    if (!form.adminUsername.trim()) {
      message.warning('请输入管理员用户名')
      return
    }
    if (!form.adminPassword) {
      message.warning('请输入管理员密码')
      return
    }
    if (form.adminMobile && !PHONE_PATTERN.test(form.adminMobile.trim())) {
      message.warning('管理员手机号格式不正确')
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
      message.success(`租户「${result.tenantName}」已开通，管理员账号「${result.adminUsername}」已创建`)
      open.value = false
      emit('created', result)
    } else if (props.tenant) {
      const payload: UpdateTenantRequest = {
        tenantName: form.tenantName.trim(),
        contactName: form.contactName.trim() || undefined,
        contactPhone: form.contactPhone.trim() || undefined,
      }
      const updated = await updateTenant(props.tenant.id, payload)
      message.success('租户信息已更新')
      open.value = false
      emit('updated', updated)
    }
  } catch (error) {
    message.error(error instanceof ApiError ? error.message : '保存失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <a-drawer
    v-model:open="open"
    :title="isCreate ? '新建租户' : '编辑租户'"
    :width="640"
    :destroy-on-close="true"
    :mask-closable="false"
  >
    <a-form layout="vertical" :model="form" @submit.prevent="handleSubmit">
      <a-form-item label="租户编码" name="tenantCode" required>
        <a-input
          v-model:value="form.tenantCode"
          :disabled="!isCreate"
          placeholder="请输入租户编码"
          :maxlength="64"
        />
        <div v-if="!isCreate" class="form-hint">租户编码创建后不可修改</div>
      </a-form-item>
      <a-form-item label="租户名称" name="tenantName" required>
        <a-input v-model:value="form.tenantName" placeholder="请输入租户名称" :maxlength="128" />
      </a-form-item>
      <a-form-item label="联系人" name="contactName">
        <a-input v-model:value="form.contactName" placeholder="请输入联系人姓名" :maxlength="64" />
      </a-form-item>
      <a-form-item label="联系人手机号" name="contactPhone">
        <a-input v-model:value="form.contactPhone" placeholder="请输入 11 位手机号" :maxlength="11" />
        <div v-if="!isCreate" class="form-hint">
          <template v-if="props.tenant?.contactPhoneMasked">
            当前已登记：{{ props.tenant.contactPhoneMasked }}，留空将清除联系人手机号
          </template>
          <template v-else>留空表示不设置联系人手机号</template>
        </div>
      </a-form-item>

      <template v-if="isCreate">
        <a-divider orientation="left">租户管理员</a-divider>
        <a-form-item label="管理员用户名" name="adminUsername" required>
          <a-input v-model:value="form.adminUsername" placeholder="请输入管理员用户名" :maxlength="64" />
        </a-form-item>
        <a-form-item label="管理员密码" name="adminPassword" required>
          <a-input-password
            v-model:value="form.adminPassword"
            placeholder="请输入管理员初始密码"
            autocomplete="new-password"
          />
        </a-form-item>
        <a-form-item label="管理员手机号" name="adminMobile">
          <a-input v-model:value="form.adminMobile" placeholder="请输入 11 位手机号" :maxlength="11" />
        </a-form-item>
      </template>
    </a-form>

    <template #footer>
      <div class="drawer-footer">
        <a-button @click="open = false">取消</a-button>
        <a-button type="primary" :loading="submitting" @click="handleSubmit">
          {{ isCreate ? '开通租户' : '保存修改' }}
        </a-button>
      </div>
    </template>
  </a-drawer>
</template>

<style scoped>
.form-hint {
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
