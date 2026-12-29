<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { message } from 'ant-design-vue'
import { ApiError } from '@/api/http'
import type { EntityId } from '@/api/types'
import {
  createTenantUser,
  updateTenantUser,
  type TenantRoleView,
  type TenantUserView,
} from '@/api/iam'

interface Props {
  /** 可选角色列表（来自 /roles 接口） */
  roles: TenantRoleView[]
  /** 角色列表加载失败时的提示 */
  rolesError?: string
  /** 编辑目标账号；为空表示新增 */
  user: TenantUserView | null
}

const props = withDefaults(defineProps<Props>(), {
  rolesError: '',
})

const emit = defineEmits<{
  saved: []
}>()

const open = defineModel<boolean>('open', { required: true })

const form = reactive({
  username: '',
  password: '',
  mobile: '',
  roleIds: [] as EntityId[],
})
const submitting = ref(false)

const isEdit = computed(() => props.user !== null)

const roleOptions = computed(() =>
  props.roles.map((role) => ({
    label: `${role.roleName}（${role.roleCode}）`,
    value: role.id,
  })),
)

function resetForm() {
  form.username = props.user?.username ?? ''
  form.password = ''
  // 编辑时列表只返回脱敏手机号：留空表示保持原手机号不变
  form.mobile = ''
  form.roleIds = (props.user?.roles ?? []).map((role) => role.id)
}

watch(open, () => resetForm())

function validatePassword(value: string): boolean {
  if (value.length < 8 || value.length > 64) {
    message.warning('密码长度须为 8~64 位')
    return false
  }
  if (!/[A-Za-z]/.test(value) || !/\d/.test(value)) {
    message.warning('密码必须同时包含字母和数字')
    return false
  }
  return true
}

async function handleSubmit() {
  const mobile = form.mobile.trim()
  if (mobile && !/^1[3-9]\d{9}$/.test(mobile)) {
    message.warning('手机号格式不正确')
    return
  }
  submitting.value = true
  try {
    if (props.user) {
      // mobile 不传表示后端保持原手机号不变
      await updateTenantUser(props.user.id, {
        mobile: mobile || undefined,
        roleIds: form.roleIds,
      })
      message.success('租户运营账号已更新')
    } else {
      const username = form.username.trim()
      if (!username) {
        message.warning('请填写账号')
        return
      }
      if (!form.password) {
        message.warning('请填写初始密码')
        return
      }
      if (!validatePassword(form.password)) return
      await createTenantUser({
        username,
        password: form.password,
        mobile: mobile || undefined,
        roleIds: form.roleIds,
      })
      message.success('租户运营账号已创建')
    }
    open.value = false
    emit('saved')
  } catch (error) {
    message.error(error instanceof ApiError ? error.message : '保存租户运营账号失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <a-drawer
    v-model:open="open"
    :title="isEdit ? '编辑租户运营账号' : '新增租户运营账号'"
    :width="640"
    :mask-closable="false"
    destroy-on-close
  >
    <div class="user-form">
      <a-form layout="vertical">
        <a-form-item label="账号" required>
          <a-input
            v-model:value="form.username"
            :disabled="isEdit"
            :maxlength="64"
            placeholder="请输入登录账号"
            autocomplete="off"
          />
        </a-form-item>
        <a-form-item v-if="!isEdit" label="初始密码" required extra="长度 8~64 位，须同时包含字母和数字">
          <a-input-password
            v-model:value="form.password"
            :maxlength="64"
            placeholder="请输入初始密码"
            autocomplete="new-password"
          />
        </a-form-item>
        <a-form-item :label="isEdit ? '手机号' : '手机号（可选）'" :extra="isEdit ? '留空则保持原手机号不变' : undefined">
          <a-input
            v-model:value="form.mobile"
            :maxlength="11"
            placeholder="请输入 11 位手机号"
            autocomplete="off"
          />
        </a-form-item>
        <a-form-item label="分配角色">
          <a-alert v-if="props.rolesError" type="error" show-icon :message="props.rolesError" class="roles-error" />
          <a-select
            v-model:value="form.roleIds"
            mode="multiple"
            allow-clear
            :options="roleOptions"
            placeholder="请选择角色（可多选）"
            option-filter-prop="label"
            not-found-content="暂无可用角色"
          />
        </a-form-item>
      </a-form>
    </div>

    <template #footer>
      <div class="drawer-footer">
        <a-button @click="open = false">取消</a-button>
        <a-button type="primary" :loading="submitting" @click="handleSubmit">
          {{ isEdit ? '保存' : '创建' }}
        </a-button>
      </div>
    </template>
  </a-drawer>
</template>

<style scoped>
.user-form {
  display: flex;
  flex-direction: column;
}

.roles-error {
  margin-bottom: 8px;
}

.drawer-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}
</style>
